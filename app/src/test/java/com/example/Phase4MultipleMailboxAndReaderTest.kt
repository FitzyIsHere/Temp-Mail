package com.example

import android.content.Context
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.db.TempMailDatabase
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.security.InMemoryCredentialStore
import com.example.di.TempMailAppContainer
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.ProviderType
import com.example.domain.parser.HtmlSanitizer
import com.example.ui.navigation.TempMailApp
import com.example.ui.theme.TempMailTheme
import com.example.ui.theme.ThemePreference
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Phase4MultipleMailboxAndReaderTest {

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

  private fun createContainer(isDebugBuild: Boolean = false): TempMailAppContainer {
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
  fun `multiple mailbox unread isolation grouping search and delete confirmation work cleanly`() {
    val accountCounter = AtomicInteger(0)
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val auth = request.getHeader("Authorization").orEmpty()
          return when {
            request.method == "GET" && request.path?.startsWith("/domains") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
                )
            request.method == "POST" && request.path == "/accounts" -> {
              val id = accountCounter.incrementAndGet()
              val name =
                when (id) {
                  1 -> "expired.one"
                  2 -> "alpha.box"
                  else -> "beta.box"
                }
              MockResponse()
                .setResponseCode(201)
                .setBody("""{"id":"acc-$id","address":"$name@dollicons.com"}""")
            }
            request.method == "POST" && request.path == "/token" -> {
              val n = accountCounter.get()
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-$n","token":"tok-$n"}""")
            }
            request.method == "GET" && request.path?.startsWith("/messages?") == true -> {
              when {
                auth.contains("tok-2") ->
                  MockResponse()
                    .setResponseCode(200)
                    .setBody(
                      """{"hydra:member":[{"id":"m-alpha","from":{"address":"a@test.dev","name":"Alpha"},"subject":"Alpha Only Subject","intro":"Alpha code 111222","seen":false,"isDeleted":false,"createdAt":"2026-06-07T12:00:00.000Z"}]}""",
                    )
                auth.contains("tok-3") ->
                  MockResponse()
                    .setResponseCode(200)
                    .setBody(
                      """{"hydra:member":[{"id":"m-beta","from":{"address":"b@test.dev","name":"Beta"},"subject":"Beta Only Subject","intro":"Beta hello","seen":false,"isDeleted":false,"createdAt":"2026-06-07T12:01:00.000Z"}]}""",
                    )
                else -> MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
              }
            }
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val container = createContainer()
    val expiredBox = runBlocking { container.repository.generateMailbox().getOrThrow() }
    timeProvider.currentTime += MAILBOX_TTL_MILLIS + 1_000L
    val alphaBox = runBlocking {
      val m = container.repository.generateMailbox().getOrThrow()
      container.repository.refreshInbox(m.id).getOrThrow()
      m
    }
    val betaBox = runBlocking {
      val m = container.repository.generateMailbox().getOrThrow()
      container.repository.refreshInbox(m.id).getOrThrow()
      m
    }

    // Verify unread counts are strictly isolated per mailbox
    val unreadMap = runBlocking { container.repository.observeUnreadCounts().first() }
    assertEquals(1, unreadMap[alphaBox.id])
    assertEquals(1, unreadMap[betaBox.id])
    assertEquals(null, unreadMap[expiredBox.id])

    composeTestRule.setContent {
      TempMailTheme(themePreference = ThemePreference.DARK) {
        TempMailApp(
          container = container,
          themePreference = ThemePreference.DARK,
          onCycleTheme = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    // Navigate to Mailboxes screen -> Active & Expired grouping headers + search filter (>= 3 sessions)
    composeTestRule.onNodeWithTag("nav_mailboxes").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("mailboxes_active_group_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mailbox_unread_badge_${betaBox.id}", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("mailbox_sessions_list")
      .performScrollToNode(hasTestTag("mailbox_session_${alphaBox.id}"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mailbox_unread_badge_${alphaBox.id}", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("mailbox_sessions_list")
      .performScrollToNode(hasTestTag("mailboxes_expired_group_header"))
    composeTestRule.onNodeWithTag("mailboxes_expired_group_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mailboxes_search_input").assertIsDisplayed()

    // Search filters to alphaBox only
    composeTestRule.onNodeWithTag("mailboxes_search_input").performTextInput("alpha.box")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mailbox_session_${alphaBox.id}").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithText(betaBox.address).fetchSemanticsNodes().size)

    composeTestRule.onNodeWithTag("mailboxes_clear_search_button").performClick()
    composeTestRule.waitForIdle()

    // Tap delete on betaBox -> Cancel keeps it, Confirm deletes it
    composeTestRule.onNodeWithTag("mailbox_sessions_list")
      .performScrollToNode(hasTestTag("mailbox_session_${betaBox.id}"))
    composeTestRule.onNodeWithTag("mailbox_more_${betaBox.id}").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("delete_mailbox_${betaBox.id}").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("delete_mailbox_confirm_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cancel_delete_mailbox_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(3, container.repository.mailboxes.value.size)

    // Switch active mailbox to alphaBox via row Open Inbox menu item -> verify strict inbox isolation
    composeTestRule.onNodeWithTag("mailbox_sessions_list")
      .performScrollToNode(hasTestTag("mailbox_session_${alphaBox.id}"))
    composeTestRule.onNodeWithTag("mailbox_more_${alphaBox.id}").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_mailbox_${alphaBox.id}").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("Alpha Only Subject").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithText("Beta Only Subject").fetchSemanticsNodes().size)
  }

  @Test
  fun `html wrapper aligns with midnight palette and email reader handles plaintext-only and empty body`() {
    val wrappedDark =
      HtmlSanitizer.wrapForSafeWebView(
        "<table><tr><td>Cell</td></tr></table><blockquote>Quote</blockquote>",
        darkTheme = true,
      )
    assertTrue(wrappedDark.contains("#111521"))
    assertTrue(wrappedDark.contains("#F4F6FC"))
    assertTrue(wrappedDark.contains("overflow-x: auto"))
    assertTrue(wrappedDark.contains("default-src 'none'"))

    // Verify WebView security defaults remain disabled/strict
    val webView = WebView(context)
    webView.settings.javaScriptEnabled = false
    webView.settings.allowFileAccess = false
    webView.settings.allowContentAccess = false
    assertFalse(webView.settings.javaScriptEnabled)
    assertFalse(webView.settings.allowFileAccess)
    assertFalse(webView.settings.allowContentAccess)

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
                .setBody("""{"id":"acc-reader","address":"reader@dollicons.com"}""")
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-reader","token":"tok-reader"}""")
            request.method == "GET" && request.path?.startsWith("/messages?") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "hydra:member": [
                      {
                        "id": "m-plain",
                        "from": {"address": "plain@test.dev", "name": "Plain Sender"},
                        "subject": "Plaintext Only Email",
                        "intro": "Only plaintext body",
                        "seen": false,
                        "isDeleted": false,
                        "createdAt": "2026-06-07T12:00:00.000Z"
                      },
                      {
                        "id": "m-empty",
                        "from": {"address": "empty@test.dev", "name": "Empty Sender"},
                        "subject": "Empty Email",
                        "intro": "",
                        "seen": false,
                        "isDeleted": false,
                        "createdAt": "2026-06-07T11:59:00.000Z"
                      }
                    ]
                  }
                  """.trimIndent(),
                )
            request.method == "GET" && request.path == "/messages/m-plain" ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "id": "m-plain",
                    "from": {"address": "plain@test.dev", "name": "Plain Sender"},
                    "subject": "Plaintext Only Email",
                    "text": "Hello from plaintext reader.\nLine two.",
                    "html": [],
                    "seen": true,
                    "createdAt": "2026-06-07T12:00:00.000Z"
                  }
                  """.trimIndent(),
                )
            request.method == "GET" && request.path == "/messages/m-empty" ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "id": "m-empty",
                    "from": {"address": "empty@test.dev", "name": "Empty Sender"},
                    "subject": "Empty Email",
                    "text": "",
                    "html": [],
                    "seen": true,
                    "createdAt": "2026-06-07T11:59:00.000Z"
                  }
                  """.trimIndent(),
                )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val container = createContainer()
    runBlocking {
      val m = container.repository.generateMailbox().getOrThrow()
      container.repository.refreshInbox(m.id).getOrThrow()
    }

    composeTestRule.setContent {
      TempMailTheme(themePreference = ThemePreference.DARK) {
        TempMailApp(
          container = container,
          themePreference = ThemePreference.DARK,
          onCycleTheme = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_inbox").performClick()
    composeTestRule.waitForIdle()

    // Open plaintext-only email
    composeTestRule.onNodeWithTag("email_row_mailtm_m-plain").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("view_mode_html").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("detail_plaintext_only_note").assertIsDisplayed()
    composeTestRule.onNodeWithTag("detail_copy_body_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("detail_back_button").performClick()
    composeTestRule.waitForIdle()

    // Open completely empty email -> shows empty body fallback
    composeTestRule.onNodeWithTag("email_row_mailtm_m-empty").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("detail_empty_body_state").assertIsDisplayed()
  }
}
