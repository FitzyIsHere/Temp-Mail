package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.db.TempMailDatabase
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.security.InMemoryCredentialStore
import com.example.di.TempMailAppContainer
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.ui.navigation.TempMailApp
import com.example.ui.theme.TempMailTheme
import com.example.ui.theme.ThemePreference
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class MidnightSignalUiTest {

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

  @Test
  fun `dark mode home detail otp copy morph and mailbox overflow menu actions work`() {
    val accountCounter = AtomicInteger(0)
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val n = accountCounter.get()
          return when {
            request.method == "GET" && request.path?.startsWith("/domains") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
                )
            request.method == "POST" && request.path == "/accounts" -> {
              val id = accountCounter.incrementAndGet()
              MockResponse()
                .setResponseCode(201)
                .setBody("""{"id":"acc-$id","address":"signal$id@dollicons.com"}""")
            }
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-$n","token":"tok-$n"}""")
            request.method == "GET" && request.path?.startsWith("/messages?") == true ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "hydra:member": [
                      {
                        "id": "m-signal",
                        "from": {"address": "auth@signal.dev", "name": "Signal Auth"},
                        "subject": "Verification code 914720",
                        "intro": "Your OTP is 914720",
                        "seen": false,
                        "isDeleted": false,
                        "createdAt": "2026-06-07T12:05:00.000Z"
                      }
                    ]
                  }
                  """.trimIndent(),
                )
            request.method == "GET" && request.path == "/messages/m-signal" ->
              MockResponse()
                .setResponseCode(200)
                .setBody(
                  """
                  {
                    "id": "m-signal",
                    "from": {"address": "auth@signal.dev", "name": "Signal Auth"},
                    "subject": "Verification code 914720",
                    "text": "Your OTP is 914720",
                    "html": ["<p>Your OTP is <b>914720</b></p>"],
                    "seen": false,
                    "createdAt": "2026-06-07T12:05:00.000Z"
                  }
                  """.trimIndent(),
                )
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val container = createContainer()
    val expiredMailbox = runBlocking { container.repository.generateMailbox().getOrThrow() }
    timeProvider.currentTime += MAILBOX_TTL_MILLIS + 1_000L
    val activeMailbox = runBlocking {
      val created = container.repository.generateMailbox().getOrThrow()
      container.repository.refreshInbox(created.id).getOrThrow()
      created
    }
    container.setAppForeground(true)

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
    composeTestRule.onNodeWithTag("current_mailbox_address").assertIsDisplayed()
    composeTestRule.onNodeWithTag("copy_email_button").performClick()
    composeTestRule.waitForIdle()

    // Navigate to Inbox -> Detail -> verify OTP copy feedback morph
    composeTestRule.onNodeWithTag("nav_inbox").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("email_row_mailtm_m-signal").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("detail_extracted_otp_text").assertIsDisplayed()
    composeTestRule.onNodeWithTag("detail_copy_otp_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Copied").assertIsDisplayed()

    composeTestRule.onNodeWithTag("detail_back_button").performClick()
    composeTestRule.waitForIdle()

    // Navigate to Mailboxes -> use overflow menu to clear expired mailbox
    composeTestRule.onNodeWithTag("nav_mailboxes").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mailbox_session_${expiredMailbox.id}").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mailbox_session_${activeMailbox.id}").assertIsDisplayed()

    composeTestRule.onNodeWithTag("mailboxes_more_menu").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("clear_expired_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, container.repository.mailboxes.value.size)
    assertEquals(0, composeTestRule.onAllNodesWithText(expiredMailbox.address).fetchSemanticsNodes().size)

    // Delete remaining mailbox via row overflow menu + safe confirmation dialog
    composeTestRule.onNodeWithTag("mailbox_more_${activeMailbox.id}").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("delete_mailbox_${activeMailbox.id}").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("delete_mailbox_confirm_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("confirm_delete_mailbox_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(0, container.repository.mailboxes.value.size)
    composeTestRule.onNodeWithTag("mailboxes_empty_generate_button").assertIsDisplayed()
  }
}
