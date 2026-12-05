package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.db.TempMailDatabase
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.security.InMemoryCredentialStore
import com.example.di.TempMailAppContainer
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.ProviderType
import com.example.ui.navigation.TempMailApp
import com.example.ui.theme.TempMailTheme
import com.example.ui.theme.ThemePreference
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Phase3InboxAndSecurityUiTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: TempMailDatabase
  private lateinit var timeProvider: FakeTimeProvider
  private lateinit var server: MockWebServer

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = TempMailDatabase.createInMemory(context)
    timeProvider = FakeTimeProvider(1_750_000_000_000L)
    server = MockWebServer()
    server.start()
  }

  @After
  fun tearDown() {
    database.close()
    server.shutdown()
  }

  private fun createContainer(isDebugBuild: Boolean): TempMailAppContainer {
    return TempMailAppContainer(
      context = context,
      isDebugBuild = isDebugBuild,
      timeProvider = timeProvider,
      database = database,
      mailTmApiService = MailTmApiFactory.createService(baseUrl = server.url("/").toString()),
      credentialStore = InMemoryCredentialStore(),
      autoStart = false,
    )
  }

  @Test
  fun `release UI hides all debug provider switches and mock injection controls`() {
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
                .setBody("""{"id":"acc-rel","address":"atlas.rel@dollicons.com"}""")
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-rel","token":"tok-rel"}""")
            request.method == "GET" && request.path?.startsWith("/messages?") == true ->
              MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val container = createContainer(isDebugBuild = false)
    runBlocking { container.repository.generateMailbox().getOrThrow() }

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
    assertEquals(0, composeTestRule.onAllNodesWithTag("debug_provider_switch").fetchSemanticsNodes().size)
    assertEquals(0, composeTestRule.onAllNodesWithTag("inject_mock_email_button").fetchSemanticsNodes().size)
    assertEquals(0, composeTestRule.onAllNodesWithText("SIMULATED").fetchSemanticsNodes().size)

    composeTestRule.onNodeWithTag("nav_inbox").performClick()
    composeTestRule.waitForIdle()
    assertEquals(0, composeTestRule.onAllNodesWithTag("inbox_inject_button").fetchSemanticsNodes().size)
  }

  @Test
  fun `inbox search filters unread read status and delete confirmation dialog work end to end`() {
    val deleteMessageCalls = AtomicInteger(0)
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
                .setBody("""{"id":"acc-ux","address":"atlas.ux@dollicons.com"}""")
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-ux","token":"tok-ux"}""")
            request.method == "GET" && request.path?.startsWith("/messages?") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "hydra:member": [
                      {
                        "id": "m-unread",
                        "from": {"address": "security@acme.com", "name": "Acme Auth"},
                        "subject": "Sign in verification",
                        "intro": "Your OTP code is 882190",
                        "seen": false,
                        "isDeleted": false,
                        "createdAt": "2026-06-07T12:05:00.000Z"
                      },
                      {
                        "id": "m-read",
                        "from": {"address": "team@newsletter.org", "name": "Digest Team"},
                        "subject": "Weekly digest",
                        "intro": "Top developer links",
                        "seen": true,
                        "isDeleted": false,
                        "createdAt": "2026-06-07T12:00:00.000Z"
                      }
                    ]
                  }
                  """.trimIndent(),
                )
            request.method == "GET" && request.path == "/messages/m-unread" ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "id": "m-unread",
                    "from": {"address": "security@acme.com", "name": "Acme Auth"},
                    "subject": "Sign in verification",
                    "text": "Your OTP code is 882190",
                    "html": ["<p>Your OTP code is <b>882190</b></p>"],
                    "seen": false,
                    "createdAt": "2026-06-07T12:05:00.000Z"
                  }
                  """.trimIndent(),
                )
            request.method == "GET" && request.path == "/messages/m-read" ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "id": "m-read",
                    "from": {"address": "team@newsletter.org", "name": "Digest Team"},
                    "subject": "Weekly digest",
                    "text": "Top developer links",
                    "html": ["<p>Top developer links</p>"],
                    "seen": true,
                    "createdAt": "2026-06-07T12:00:00.000Z"
                  }
                  """.trimIndent(),
                )
            request.method == "DELETE" && request.path?.startsWith("/messages/") == true -> {
              deleteMessageCalls.incrementAndGet()
              MockResponse().setResponseCode(204)
            }
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val container = createContainer(isDebugBuild = false)
    runBlocking {
      val mailbox = container.repository.generateMailbox().getOrThrow()
      container.repository.refreshInbox(mailbox.id).getOrThrow()
    }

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
    composeTestRule.onNodeWithTag("nav_inbox").performClick()
    composeTestRule.waitForIdle()

    // Unread dot appears on unread item only
    composeTestRule.onNodeWithText("Sign in verification").assertIsDisplayed()
    composeTestRule.onNodeWithTag("unread_dot_mailtm_m-unread", useUnmergedTree = true).assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithTag("unread_dot_mailtm_m-read", useUnmergedTree = true).fetchSemanticsNodes().size)

    // Filter Unread / Read
    composeTestRule.onNodeWithTag("inbox_filter_unread").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Sign in verification").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithText("Weekly digest").fetchSemanticsNodes().size)

    composeTestRule.onNodeWithTag("inbox_filter_read").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Weekly digest").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithText("Sign in verification").fetchSemanticsNodes().size)

    // Switch back to All and search by OTP
    composeTestRule.onNodeWithTag("inbox_filter_all").performClick()
    composeTestRule.onNodeWithTag("inbox_search_input").performTextInput("882190")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Sign in verification").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithText("Weekly digest").fetchSemanticsNodes().size)

    // Non-matching search shows clear filters CTA
    composeTestRule.onNodeWithTag("inbox_clear_search_button").performClick()
    composeTestRule.onNodeWithTag("inbox_search_input").performTextInput("nomatchkeyword")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("inbox_clear_filters_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Weekly digest").assertIsDisplayed()

    // Tapping delete opens confirmation dialog; cancel keeps message
    composeTestRule.onNodeWithTag("delete_email_mailtm_m-read").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("delete_message_confirm_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cancel_delete_message_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Weekly digest").assertIsDisplayed()
    assertEquals(0, deleteMessageCalls.get())

    // Confirming deletion removes the message locally and triggers remote delete
    composeTestRule.onNodeWithTag("delete_email_mailtm_m-read").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("confirm_delete_message_button").performClick()

    val deadline = System.currentTimeMillis() + 3_000L
    while (System.currentTimeMillis() < deadline && deleteMessageCalls.get() == 0) {
      composeTestRule.waitForIdle()
      Thread.sleep(40L)
    }
    composeTestRule.waitForIdle()
    assertEquals(1, deleteMessageCalls.get())
    assertEquals(0, composeTestRule.onAllNodesWithText("Weekly digest").fetchSemanticsNodes().size)
  }

  @Test
  fun `expired empty inbox disables refresh and prompts generating new address`() {
    val accountCreateCalls = AtomicInteger(0)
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
                .setBody("""{"id":"acc-expui","address":"atlas.expui@dollicons.com"}""")
            }
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-expui","token":"tok-expui"}""")
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val prodContainer = createContainer(isDebugBuild = false)
    runBlocking { prodContainer.repository.generateMailbox().getOrThrow() }
    timeProvider.currentTime += MAILBOX_TTL_MILLIS + 1_000L
    prodContainer.setAppForeground(true)

    composeTestRule.setContent {
      TempMailTheme(themePreference = ThemePreference.LIGHT) {
        TempMailApp(
          container = prodContainer,
          themePreference = ThemePreference.LIGHT,
          onCycleTheme = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("refresh_inbox_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("nav_inbox").performClick()
    composeTestRule.waitForIdle()

    // Expired empty inbox displays generate new address CTA and tapping creates replacement
    composeTestRule.onNodeWithTag("inbox_expired_generate_button").assertIsDisplayed().performClick()
    val deadline = System.currentTimeMillis() + 3_000L
    while (System.currentTimeMillis() < deadline && accountCreateCalls.get() < 2) {
      composeTestRule.waitForIdle()
      Thread.sleep(40L)
    }
    assertEquals(2, accountCreateCalls.get())
  }

  @Test
  fun `delete button is disabled while inbox refresh is in progress`() {
    var delayMessages = false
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
                .setBody("""{"id":"acc-sync","address":"atlas.sync@dollicons.com"}""")
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-sync","token":"tok-sync"}""")
            request.method == "GET" && request.path?.startsWith("/messages?") == true -> {
              val body =
                """
                {
                  "hydra:member": [
                    {
                      "id": "m-sync-1",
                      "from": {"address": "noreply@service.com", "name": "Service"},
                      "subject": "Code 331122",
                      "intro": "Your code is 331122",
                      "seen": false,
                      "isDeleted": false,
                      "createdAt": "2026-06-07T12:00:00.000Z"
                    }
                  ]
                }
                """.trimIndent()
              if (delayMessages) {
                MockResponse().setResponseCode(200).setBodyDelay(500, TimeUnit.MILLISECONDS).setBody(body)
              } else {
                MockResponse().setResponseCode(200).setBody(body)
              }
            }
            request.method == "GET" && request.path == "/messages/m-sync-1" ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """{"id":"m-sync-1","from":{"address":"noreply@service.com","name":"Service"},"subject":"Code 331122","text":"Your code is 331122","html":["<p>331122</p>"],"seen":false,"createdAt":"2026-06-07T12:00:00.000Z"}""",
                )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val container = createContainer(isDebugBuild = false)
    runBlocking {
      val mailbox = container.repository.generateMailbox().getOrThrow()
      container.repository.refreshInbox(mailbox.id).getOrThrow()
    }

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
    composeTestRule.onNodeWithTag("nav_inbox").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("delete_email_mailtm_m-sync-1").assertIsDisplayed()

    delayMessages = true
    composeTestRule.onNodeWithTag("inbox_refresh_button").performClick()

    val startDeadline = System.currentTimeMillis() + 2_000L
    while (System.currentTimeMillis() < startDeadline && !container.repository.isRefreshing.value) {
      composeTestRule.waitForIdle()
      Thread.sleep(20L)
    }
    assertTrue(container.repository.isRefreshing.value)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("inbox_loading_indicator").assertIsDisplayed()
    composeTestRule.onNodeWithTag("delete_email_mailtm_m-sync-1").assertIsNotEnabled()

    // Wait for refresh to finish cleanly before MockWebServer shutdown
    val endDeadline = System.currentTimeMillis() + 3_000L
    while (System.currentTimeMillis() < endDeadline && container.repository.isRefreshing.value) {
      composeTestRule.waitForIdle()
      Thread.sleep(30L)
    }
    assertEquals(false, container.repository.isRefreshing.value)
  }
}
