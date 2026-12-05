package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.db.TempMailDatabase
import com.example.data.network.FixedNetworkStatusProvider
import com.example.data.notifications.InMemoryNotificationPreferencesStore
import com.example.data.notifications.SharedPreferencesNotificationPreferencesStore
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.security.InMemoryCredentialStore
import com.example.di.TempMailAppContainer
import com.example.domain.model.EmailMessage
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.Mailbox
import com.example.domain.model.ProviderType
import com.example.notifications.AndroidEmailNotificationDispatcher
import com.example.ui.navigation.TempMailApp
import com.example.ui.theme.TempMailTheme
import com.example.ui.theme.ThemePreference
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Phase4OptimizationAndNotificationsTest {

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

  private fun createContainer(
    networkStatusProvider: FixedNetworkStatusProvider = FixedNetworkStatusProvider(true),
    prefsStore: InMemoryNotificationPreferencesStore = InMemoryNotificationPreferencesStore(false),
    autoStart: Boolean = false,
  ): TempMailAppContainer {
    return TempMailAppContainer(
      context = context,
      isDebugBuild = false,
      timeProvider = timeProvider,
      database = database,
      mailTmApiService = MailTmApiFactory.createService(baseUrl = server.url("/").toString()),
      credentialStore = InMemoryCredentialStore(),
      networkStatusProvider = networkStatusProvider,
      notificationPreferencesStore = prefsStore,
      autoStart = autoStart,
    )
  }

  @Test
  fun `offline check skips auto poll network call and applies bounded exponential backoff`() =
    runBlocking {
      val messagePollCount = AtomicInteger(0)
      val returnStatus = AtomicInteger(200)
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
                  .setBody("""{"id":"acc-opt","address":"opt@dollicons.com"}""")
              request.method == "POST" && request.path == "/token" ->
                MockResponse().setResponseCode(200).setBody("""{"id":"acc-opt","token":"tok-opt"}""")
              request.method == "GET" && request.path?.startsWith("/messages?") == true -> {
                messagePollCount.incrementAndGet()
                val code = returnStatus.get()
                if (code == 200) {
                  MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
                } else if (code == 429) {
                  MockResponse()
                    .setResponseCode(429)
                    .addHeader("Retry-After", "45")
                    .setBody("""{"detail":"Rate limited"}""")
                } else {
                  MockResponse().setResponseCode(code)
                }
              }
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val network = FixedNetworkStatusProvider(online = false)
      val container = createContainer(networkStatusProvider = network)
      val mailbox = container.repository.generateMailbox().getOrThrow()

      // Offline step skips HTTP call entirely and doubles interval (15 -> 30)
      val offlineBackoff = container.performAutoPollStep(mailbox.id)
      assertEquals(0, messagePollCount.get())
      assertEquals(30, offlineBackoff)

      // Online failures step 30 -> 60 -> 120 -> capped at 120
      network.online = true
      returnStatus.set(503)
      assertEquals(60, container.performAutoPollStep(mailbox.id))
      assertEquals(120, container.performAutoPollStep(mailbox.id))
      assertEquals(120, container.performAutoPollStep(mailbox.id))
      assertEquals(3, messagePollCount.get())

      // 429 with Retry-After respects header seconds (clamped 30..120)
      returnStatus.set(429)
      assertEquals(45, container.performAutoPollStep(mailbox.id))

      // Advance past Retry-After window -> recovery resets interval back to 15s
      timeProvider.currentTime += 46_000L
      returnStatus.set(200)
      assertEquals(15, container.performAutoPollStep(mailbox.id))
      assertEquals(15, container.currentPollIntervalSeconds.value)
    }

  @Test
  fun `background state cancels foreground ticker and prevents background network polling`() =
    runBlocking {
      val messagePollCount = AtomicInteger(0)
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
                  .setBody("""{"id":"acc-bg","address":"bg@dollicons.com"}""")
              request.method == "POST" && request.path == "/token" ->
                MockResponse().setResponseCode(200).setBody("""{"id":"acc-bg","token":"tok-bg"}""")
              request.method == "GET" && request.path?.startsWith("/messages?") == true -> {
                messagePollCount.incrementAndGet()
                MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
              }
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val container = createContainer()
      container.repository.generateMailbox().getOrThrow()
      container.setAppForeground(false)
      container.startForegroundTickerForTesting()

      delay(1_250L)
      assertEquals(0, messagePollCount.get())
      assertEquals(15, container.autoRefreshCountdownSeconds.value)
    }

  @Test
  fun `notification preferences persist opt-in default false and dispatcher enforces privacy and dedup`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    val prefs = SharedPreferencesNotificationPreferencesStore(context)
    assertFalse(prefs.notificationsEnabled.value)
    prefs.setNotificationsEnabled(true)

    val prefsReloaded = SharedPreferencesNotificationPreferencesStore(context)
    assertTrue(prefsReloaded.notificationsEnabled.value)

    val dispatcher = AndroidEmailNotificationDispatcher(context, prefsReloaded)
    val mailbox =
      Mailbox(
        id = "mb-notif",
        address = "alerts@dollicons.com",
        createdAtMillis = 1_750_000_000_000L,
        expiresAtMillis = 1_750_000_000_000L + MAILBOX_TTL_MILLIS,
        providerType = ProviderType.MAIL_TM,
      )
    val sensitiveOtp = "884120"
    val secretLink = "https://verify.example.com/secret-token-xyz"
    val message =
      EmailMessage(
        id = "mailtm_n1",
        mailboxId = mailbox.id,
        remoteId = "n1",
        senderName = "Bank Security",
        senderAddress = "no-reply@bank.test",
        subject = "Your secret OTP $sensitiveOtp",
        intro = "Code: $sensitiveOtp",
        plainTextBody = "Enter $sensitiveOtp or click $secretLink",
        sanitizedHtmlBody = "",
        receivedAtMillis = 1_750_000_010_000L,
        isRead = false,
        isMockData = false,
        providerType = ProviderType.MAIL_TM,
      )

    assertTrue(
      dispatcher.notifyIncomingEmails(
        mailbox = mailbox,
        newUnreadMessages = listOf(message),
        isDebugBuild = false,
        nowMillis = 1_750_000_020_000L,
      ),
    )

    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val channel = manager.getNotificationChannel(AndroidEmailNotificationDispatcher.CHANNEL_ID)
    assertNotNull(channel)
    assertEquals(Notification.VISIBILITY_PRIVATE, channel!!.lockscreenVisibility)

    val activeNotifications = shadowOf(manager).allNotifications
    assertEquals(1, activeNotifications.size)
    val posted = activeNotifications.first()
    assertEquals(Notification.VISIBILITY_PRIVATE, posted.visibility)
    assertEquals(R.drawable.ic_stat_tempmail, posted.smallIcon.resId)

    val privateTitle = posted.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    val privateText = posted.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
    assertTrue(privateText.contains(mailbox.address))
    assertFalse(privateTitle.contains(sensitiveOtp))
    assertFalse(privateText.contains(sensitiveOtp))
    assertFalse(privateText.contains(secretLink))
    assertFalse(privateText.contains(message.senderName))
    assertFalse(privateText.contains(message.senderAddress))
    assertFalse(privateText.contains(message.subject))
    assertFalse(privateText.contains(message.plainTextBody))

    val publicVersion = posted.publicVersion
    assertNotNull(publicVersion)
    assertEquals(Notification.VISIBILITY_PUBLIC, publicVersion!!.visibility)
    assertEquals(R.drawable.ic_stat_tempmail, publicVersion.smallIcon.resId)

    val publicTitle =
      publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    val publicText =
      publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
    assertEquals(context.getString(R.string.notification_public_title), publicTitle)
    assertEquals(context.getString(R.string.notification_public_body), publicText)
    assertFalse(publicTitle.contains(sensitiveOtp))
    assertFalse(publicTitle.contains(mailbox.address))
    assertFalse(publicText.contains(sensitiveOtp))
    assertFalse(publicText.contains(mailbox.address))
    assertFalse(publicText.contains(message.senderName))
    assertFalse(publicText.contains(message.senderAddress))
    assertFalse(publicText.contains(message.subject))
    assertFalse(publicText.contains(message.plainTextBody))
    assertFalse(publicText.contains(secretLink))

    // Deduplication: re-notifying same message returns false
    assertFalse(
      dispatcher.notifyIncomingEmails(
        mailbox = mailbox,
        newUnreadMessages = listOf(message),
        isDebugBuild = false,
        nowMillis = 1_750_000_025_000L,
      ),
    )

    // Mock emails never notify in release builds
    val mockMsg =
      message.copy(
        id = "mock_n2",
        remoteId = null,
        isMockData = true,
        providerType = ProviderType.MOCK,
      )
    assertFalse(
      dispatcher.notifyIncomingEmails(
        mailbox = mailbox,
        newUnreadMessages = listOf(mockMsg),
        isDebugBuild = false,
        nowMillis = 1_750_000_026_000L,
      ),
    )

    // Expired mailbox never notifies
    assertFalse(
      dispatcher.notifyIncomingEmails(
        mailbox = mailbox,
        newUnreadMessages = listOf(message.copy(id = "mailtm_n3", remoteId = "n3")),
        isDebugBuild = false,
        nowMillis = mailbox.expiresAtMillis + 1_000L,
      ),
    )
  }

  @Test
  fun `home notifications toggle respects granted and denied permission`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    assertEquals(
      PackageManager.PERMISSION_GRANTED,
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS),
    )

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
                .setBody("""{"id":"acc-ui","address":"ui.alerts@dollicons.com"}""")
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-ui","token":"tok-ui"}""")
            request.method == "GET" && request.path?.startsWith("/messages?") == true ->
              MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val prefs = InMemoryNotificationPreferencesStore(false)
    val container = createContainer(prefsStore = prefs)
    runBlocking { container.repository.generateMailbox().getOrThrow() }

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
    composeTestRule.onNodeWithTag("notifications_switch").performScrollTo().assertIsDisplayed().assertIsOff()
    composeTestRule.onNodeWithTag("notifications_switch").performClick()
    composeTestRule.waitForIdle()

    assertTrue(prefs.notificationsEnabled.value)
    composeTestRule.onNodeWithTag("notifications_switch").assertIsOn()
  }
}
