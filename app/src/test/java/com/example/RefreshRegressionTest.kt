package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.LocalMailboxDataSource
import com.example.data.local.MailboxAddressGenerator
import com.example.data.local.db.TempMailDatabase
import com.example.data.mock.MockEmailProvider
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.remote.mailtm.MailTmEmailProvider
import com.example.data.repository.LocalTempMailRepository
import com.example.data.security.InMemoryCredentialStore
import com.example.di.TempMailAppContainer
import com.example.domain.model.ConnectionState
import com.example.domain.model.ProviderType
import com.example.ui.navigation.TempMailApp
import com.example.ui.screens.home.HomeViewModel
import com.example.ui.screens.inbox.InboxViewModel
import com.example.ui.theme.TempMailTheme
import com.example.ui.theme.ThemePreference
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RefreshRegressionTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var server: MockWebServer
  private lateinit var timeProvider: FakeTimeProvider
  private lateinit var context: Context
  private lateinit var database: TempMailDatabase

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    timeProvider = FakeTimeProvider(1_750_000_000_000L)
    context = ApplicationProvider.getApplicationContext()
    database = TempMailDatabase.createInMemory(context)
  }

  @After
  fun tearDown() {
    database.close()
    server.shutdown()
  }

  private fun createContainer(): TempMailAppContainer {
    return TempMailAppContainer(
      context = context,
      isDebugBuild = false,
      timeProvider = timeProvider,
      database = database,
      mailTmApiService = MailTmApiFactory.createService(baseUrl = server.url("/").toString()),
      credentialStore = InMemoryCredentialStore(),
      autoStart = false,
    )
  }

  private fun enqueueCreateAccount(address: String = "atlas.refresh@dollicons.com") {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
        ),
    )
    server.enqueue(
      MockResponse().setResponseCode(201).setBody("""{"id":"acc-1","address":"$address"}"""),
    )
    server.enqueue(
      MockResponse().setResponseCode(200).setBody("""{"id":"acc-1","token":"tok-1"}"""),
    )
  }

  @Test
  fun `home refresh when active mailbox is null never creates a new mailbox`() = runTest {
    val accountCreateCalls = AtomicInteger(0)
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          if (request.path == "/accounts" && request.method == "POST") {
            accountCreateCalls.incrementAndGet()
          }
          return MockResponse().setResponseCode(503)
        }
      }

    val container = createContainer()
    val homeVm = HomeViewModel(container.repository, container)

    // No active mailbox yet; calling refreshInbox() must NOT invoke generateNewMailbox()
    homeVm.refreshInbox()
    delay(50L)

    assertEquals(0, accountCreateCalls.get())
    assertTrue(container.repository.mailboxes.value.isEmpty())
    assertNull(container.repository.activeMailboxId.value)
  }

  @Test
  fun `refresh preserves selected mailbox and existing messages on API failure`() = runTest {
    enqueueCreateAccount("atlas.keep@dollicons.com")
    val container = createContainer()
    val repo = container.repository

    val first = repo.generateMailbox().getOrThrow()
    enqueueCreateAccount("nova.other@dollicons.com")
    val second = repo.generateMailbox().getOrThrow()

    // Select the first mailbox explicitly
    repo.selectMailbox(first.id)
    assertEquals(first.id, repo.activeMailboxId.value)

    // Initial refresh succeeds with 1 message
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "hydra:member": [
              {
                "id": "msg-keep",
                "from": {"address": "noreply@example.com", "name": "Example"},
                "subject": "Existing OTP 839201",
                "intro": "Your code is 839201",
                "seen": false,
                "isDeleted": false,
                "createdAt": "2026-06-07T12:00:00.000Z"
              }
            ]
          }
          """.trimIndent(),
        ),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "id": "msg-keep",
            "from": {"address": "noreply@example.com", "name": "Example"},
            "subject": "Existing OTP 839201",
            "text": "Your code is 839201",
            "html": ["<p>Your code is <b>839201</b></p>"],
            "seen": false,
            "createdAt": "2026-06-07T12:00:00.000Z"
          }
          """.trimIndent(),
        ),
    )

    assertTrue(repo.refreshInbox(first.id).isSuccess)
    assertEquals(1, repo.observeMessages(first.id).first().size)

    // Subsequent refreshes fail with 503, 429, and network disconnect
    server.enqueue(MockResponse().setResponseCode(503))
    val fail503 = repo.refreshInbox(first.id)
    assertTrue(fail503.isFailure)
    assertEquals(ConnectionState.PROVIDER_UNAVAILABLE, repo.connectionState.value)

    server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "10"))
    val fail429 = repo.refreshInbox(first.id)
    assertTrue(fail429.isFailure)
    assertEquals(ConnectionState.RATE_LIMITED, repo.connectionState.value)

    // Advance past 10s Retry-After cooldown so the subsequent offline request executes
    timeProvider.currentTime += 10_000L

    server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
    val failOffline = repo.refreshInbox(first.id)
    assertTrue(failOffline.isFailure)
    assertEquals(ConnectionState.OFFLINE, repo.connectionState.value)

    // Selected mailbox, total mailbox count, and cached messages remain completely intact
    assertEquals(first.id, repo.activeMailboxId.value)
    assertEquals(listOf(second.id, first.id), repo.mailboxes.value.map { it.id })
    val persisted = repo.observeMessages(first.id).first()
    assertEquals(1, persisted.size)
    assertEquals("839201", persisted.first().extractedOtp)
  }

  @Test
  fun `retryConnection after AUTH_EXPIRED attempts refresh instead of replacing active mailbox`() =
    runTest {
      enqueueCreateAccount("atlas.retry@dollicons.com")
      val accountCreateCalls = AtomicInteger(0)
      val tokenCalls = AtomicInteger(0)
      var force401 = true

      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            return when {
              request.method == "GET" && request.path?.startsWith("/domains") == true ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
                  )
              request.method == "POST" && request.path == "/accounts" -> {
                accountCreateCalls.incrementAndGet()
                MockResponse()
                  .setResponseCode(201)
                  .setBody("""{"id":"acc-1","address":"atlas.retry@dollicons.com"}""")
              }
              request.method == "POST" && request.path == "/token" -> {
                val count = tokenCalls.incrementAndGet()
                if (count == 2 && force401) {
                  MockResponse().setResponseCode(401)
                } else {
                  MockResponse().setResponseCode(200).setBody("""{"id":"acc-1","token":"tok-$count"}""")
                }
              }
              request.method == "GET" && request.path?.startsWith("/messages") == true ->
                if (force401) {
                  MockResponse().setResponseCode(401)
                } else {
                  MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
                }
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val container = createContainer()
      val mailbox = container.repository.generateMailbox().getOrThrow()
      assertEquals(1, accountCreateCalls.get())

      // Refresh triggers 401 -> re-auth also 401 -> AUTH_EXPIRED
      val failed = container.repository.refreshInbox(mailbox.id)
      assertTrue(failed.isFailure)
      assertEquals(ConnectionState.AUTH_EXPIRED, container.repository.connectionState.value)

      val homeVm = HomeViewModel(container.repository, container)
      force401 = false
      homeVm.retryConnection()
      delay(80L)

      // Must NOT have generated a second mailbox; active mailbox stays identical
      assertEquals(1, accountCreateCalls.get())
      assertEquals(mailbox.id, container.repository.activeMailboxId.value)
    }

  @Test
  fun `overlapping refresh calls are deduplicated and do not trigger duplicate network requests`() =
    runTest {
      val fetchCount = AtomicInteger(0)
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            return when {
              request.method == "GET" && request.path?.startsWith("/domains") == true ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
                  )
              request.method == "POST" && request.path == "/accounts" ->
                MockResponse()
                  .setResponseCode(201)
                  .setBody("""{"id":"acc-1","address":"atlas.overlap@dollicons.com"}""")
              request.method == "POST" && request.path == "/token" ->
                MockResponse().setResponseCode(200).setBody("""{"id":"acc-1","token":"tok-1"}""")
              request.method == "GET" && request.path?.startsWith("/messages") == true -> {
                fetchCount.incrementAndGet()
                MockResponse()
                  .setResponseCode(200)
                  .setBodyDelay(250, TimeUnit.MILLISECONDS)
                  .setBody("""{"hydra:member":[]}""")
              }
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val api = MailTmApiFactory.createService(baseUrl = server.url("/").toString())
      val repo =
        LocalTempMailRepository(
          dataSource = LocalMailboxDataSource(),
          addressGenerator = MailboxAddressGenerator(),
          mockProvider = MockEmailProvider(timeProvider = timeProvider),
          mailTmProvider = MailTmEmailProvider(api = api, timeProvider = timeProvider),
          credentialStore = InMemoryCredentialStore(),
          timeProvider = timeProvider,
          initialProviderType = ProviderType.MAIL_TM,
        )

      val mailbox = repo.generateMailbox().getOrThrow()

      val results =
        listOf(
            async { repo.refreshInbox(mailbox.id) },
            async { repo.refreshInbox(mailbox.id) },
            async { repo.refreshInbox(mailbox.id) },
          )
          .awaitAll()

      assertTrue(results.all { it.isSuccess })
      assertEquals(1, fetchCount.get())
      assertFalse(repo.isRefreshing.value)
    }

  @Test
  fun `tapping refresh in InboxScreen preserves inbox destination selected mailbox and displays errors safely`() {
    val accountCreateCalls = AtomicInteger(0)
    val messageFetchCalls = AtomicInteger(0)
    var failNextFetch = false

    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          return when {
            request.method == "GET" && request.path?.startsWith("/domains") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
                )
            request.method == "POST" && request.path == "/accounts" -> {
              accountCreateCalls.incrementAndGet()
              MockResponse()
                .setResponseCode(201)
                .setBody("""{"id":"acc-ui","address":"atlas.ui@dollicons.com"}""")
            }
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-ui","token":"tok-ui"}""")
            request.method == "GET" && request.path == "/messages?page=1" -> {
              val n = messageFetchCalls.incrementAndGet()
              if (failNextFetch) {
                MockResponse().setResponseCode(500)
              } else {
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "hydra:member": [
                        {
                          "id": "msg-ui-1",
                          "from": {"address": "security@app.test", "name": "Security"},
                          "subject": "Login code 445566",
                          "intro": "Code 445566",
                          "seen": false,
                          "isDeleted": false,
                          "createdAt": "2026-06-07T12:00:00.000Z"
                        }
                      ]
                    }
                    """.trimIndent(),
                  )
              }
            }
            request.method == "GET" && request.path == "/messages/msg-ui-1" ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "id": "msg-ui-1",
                    "from": {"address": "security@app.test", "name": "Security"},
                    "subject": "Login code 445566",
                    "text": "Code 445566",
                    "html": ["<p>Code <b>445566</b></p>"],
                    "seen": false,
                    "createdAt": "2026-06-07T12:00:00.000Z"
                  }
                  """.trimIndent(),
                )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val container = createContainer()
    kotlinx.coroutines.runBlocking {
      container.repository.generateMailbox().getOrThrow()
    }
    val initialMailboxId = container.repository.activeMailboxId.value
    assertNotNull(initialMailboxId)

    composeTestRule.setContent {
      TempMailTheme(themePreference = ThemePreference.LIGHT) {
        TempMailApp(
          container = container,
          themePreference = ThemePreference.LIGHT,
          onCycleTheme = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("current_mailbox_address").assertIsDisplayed()

    // Navigate to Inbox screen
    composeTestRule.onNodeWithTag("nav_inbox").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("inbox_refresh_button").assertIsDisplayed()

    // Tap Refresh on Inbox -> stays on Inbox, fetches 1 message, keeps same mailbox
    composeTestRule.onNodeWithTag("inbox_refresh_button").performClick()
    val deadline = System.currentTimeMillis() + 5_000L
    while (System.currentTimeMillis() < deadline) {
      composeTestRule.waitForIdle()
      if (
        messageFetchCalls.get() >= 1 &&
          container.repository.lastRefreshedAtMillis.value != null &&
          !container.repository.isRefreshing.value
      ) {
        break
      }
      Thread.sleep(50L)
    }
    assertTrue(
      "Expected fetch>=1 and refreshed!=null, but fetch=${messageFetchCalls.get()}, refreshed=${container.repository.lastRefreshedAtMillis.value}, refreshing=${container.repository.isRefreshing.value}, conn=${container.repository.connectionState.value}, err=${container.repository.lastErrorMessage.value}",
      messageFetchCalls.get() >= 1 &&
        container.repository.lastRefreshedAtMillis.value != null &&
        !container.repository.isRefreshing.value,
    )
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("inbox_message_list").assertIsDisplayed()
    composeTestRule.onNodeWithText("Login code 445566").assertIsDisplayed()
    assertEquals(initialMailboxId, container.repository.activeMailboxId.value)
    assertEquals(1, accountCreateCalls.get())

    // Now force server 500 on Refresh -> must stay on Inbox, keep cached message, show error banner
    failNextFetch = true
    composeTestRule.onNodeWithTag("inbox_refresh_button").performClick()
    val errDeadline = System.currentTimeMillis() + 5_000L
    while (System.currentTimeMillis() < errDeadline) {
      composeTestRule.waitForIdle()
      if (
        messageFetchCalls.get() >= 2 &&
          container.repository.connectionState.value == ConnectionState.PROVIDER_UNAVAILABLE &&
          !container.repository.isRefreshing.value
      ) {
        break
      }
      Thread.sleep(50L)
    }
    assertTrue(
      "Expected fetch>=2 and PROVIDER_UNAVAILABLE, but fetch=${messageFetchCalls.get()}, conn=${container.repository.connectionState.value}, refreshing=${container.repository.isRefreshing.value}",
      messageFetchCalls.get() >= 2 &&
        container.repository.connectionState.value == ConnectionState.PROVIDER_UNAVAILABLE &&
        !container.repository.isRefreshing.value,
    )
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("inbox_refresh_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("provider_status_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("provider_retry_button").assertIsDisplayed()
    composeTestRule.onNodeWithText("Login code 445566").assertIsDisplayed()
    assertEquals(initialMailboxId, container.repository.activeMailboxId.value)
    assertEquals(1, accountCreateCalls.get())
  }

  @Test
  fun `malformed JSON on loadFullMessage does not throw uncaught exception`() = runTest {
    enqueueCreateAccount()
    val container = createContainer()
    val mailbox = container.repository.generateMailbox().getOrThrow()

    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "hydra:member": [
              {
                "id": "m-bad-detail",
                "from": {"address": "a@b.com", "name": "Sender"},
                "subject": "Bad Detail",
                "intro": "Intro text",
                "seen": false,
                "isDeleted": false,
                "createdAt": "2026-06-07T12:00:00.000Z"
              }
            ]
          }
          """.trimIndent(),
        ),
    )
    // Detail fails during refresh -> summary falls back cleanly
    server.enqueue(MockResponse().setResponseCode(200).setBody("NOT_VALID_JSON"))
    assertTrue(container.repository.refreshInbox(mailbox.id).isSuccess)

    // loadFullMessage receives malformed JSON -> must return Result.failure instead of crashing
    server.enqueue(MockResponse().setResponseCode(200).setBody("NOT_VALID_JSON"))
    val result = container.repository.loadFullMessage("mailtm_m-bad-detail")
    assertTrue(result.isFailure)
    assertEquals(ConnectionState.PROVIDER_UNAVAILABLE, container.repository.connectionState.value)
  }
}
