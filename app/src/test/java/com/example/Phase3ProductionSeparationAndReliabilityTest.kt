package com.example

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.LocalMailboxDataSource
import com.example.data.local.MailboxAddressGenerator
import com.example.data.local.db.EmailMessageEntity
import com.example.data.local.db.MailboxEntity
import com.example.data.local.db.TempMailDatabase
import com.example.data.mock.MockEmailProvider
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.remote.mailtm.MailTmEmailProvider
import com.example.data.repository.LocalTempMailRepository
import com.example.data.security.InMemoryCredentialStore
import com.example.data.security.MailboxCredentials
import com.example.domain.model.ConnectionState
import com.example.domain.model.EmailMessage
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderType
import com.example.domain.parser.UrlValidator
import com.example.domain.repository.MockEmailScenario
import com.example.ui.util.ClipboardHelper
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3ProductionSeparationAndReliabilityTest {

  private lateinit var context: Context
  private lateinit var database: TempMailDatabase
  private lateinit var credentialStore: InMemoryCredentialStore
  private lateinit var timeProvider: FakeTimeProvider
  private lateinit var server: MockWebServer

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = TempMailDatabase.createInMemory(context)
    credentialStore = InMemoryCredentialStore()
    timeProvider = FakeTimeProvider(1_750_000_000_000L)
    server = MockWebServer()
    server.start()
  }

  @After
  fun tearDown() {
    database.close()
    server.shutdown()
  }

  private fun createRepository(
    allowMockProvider: Boolean,
    withRemoteProvider: Boolean = true,
  ): LocalTempMailRepository {
    val api = MailTmApiFactory.createService(baseUrl = server.url("/").toString())
    val mailTmProvider =
      if (withRemoteProvider) {
        MailTmEmailProvider(api = api, timeProvider = timeProvider)
      } else {
        null
      }
    return LocalTempMailRepository(
      dataSource = LocalMailboxDataSource(database.mailboxDao(), database.emailMessageDao()),
      addressGenerator = MailboxAddressGenerator(),
      mockProvider = MockEmailProvider(timeProvider = timeProvider),
      mailTmProvider = mailTmProvider,
      credentialStore = credentialStore,
      timeProvider = timeProvider,
      initialProviderType = ProviderType.MAIL_TM,
      allowMockProvider = allowMockProvider,
    )
  }

  @Test
  fun `production repository disables mock provider switching fallback and injection`() = runTest {
    val prodRepo = createRepository(allowMockProvider = false, withRemoteProvider = false)

    prodRepo.setProviderType(ProviderType.MOCK)
    assertEquals(ProviderType.MAIL_TM, prodRepo.activeProviderType.value)

    // Without remote provider in production mode, generateMailbox fails instead of falling back to mock
    val genFailure = prodRepo.generateMailbox()
    assertTrue(genFailure.isFailure)
    assertTrue(genFailure.exceptionOrNull() is ProviderException.ProviderUnavailableException)
    assertTrue(prodRepo.mailboxes.value.isEmpty())

    // With remote provider, create real Mail.tm mailbox and verify mock injection is rejected
    val liveProdRepo = createRepository(allowMockProvider = false, withRemoteProvider = true)
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
        ),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(201)
        .setBody("""{"id":"acc-prod","address":"atlas.prod@dollicons.com"}"""),
    )
    server.enqueue(
      MockResponse().setResponseCode(200).setBody("""{"id":"acc-prod","token":"jwt-prod"}"""),
    )

    val mailbox = liveProdRepo.generateMailbox().getOrThrow()
    assertFalse(mailbox.isMock)
    assertEquals(ProviderType.MAIL_TM, mailbox.providerType)

    val injectScenarioResult = liveProdRepo.injectMockEmail(mailbox.id, MockEmailScenario.OTP_LOGIN)
    val injectCustomResult =
      liveProdRepo.injectCustomMockEmail(
        mailboxId = mailbox.id,
        senderName = "Test",
        senderAddress = "t@mock.invalid",
        subject = "Subject",
        plainTextBody = "Body 123456",
      )
    assertTrue(injectScenarioResult.isFailure)
    assertTrue(injectCustomResult.isFailure)
    assertTrue(liveProdRepo.observeMessages(mailbox.id).first().isEmpty())
  }

  @Test
  fun `real MailTm mailbox rejects mock messages even in debug mode and production restore purges cached mock data`() =
    runTest {
      // Seed Room with: 1) a cached MOCK mailbox + mock message, and 2) a real MAIL_TM mailbox polluted with a legacy mock row
      val expiresAt = timeProvider.nowMillis() + MAILBOX_TTL_MILLIS
      database.mailboxDao().insertOrReplace(
        MailboxEntity(
          id = "mb-mock-cached",
          address = "sim.cached@mock.tempmail.local",
          createdAtMillis = timeProvider.nowMillis(),
          expiresAtMillis = expiresAt,
          isMock = true,
          providerType = ProviderType.MOCK.name,
          remoteAccountId = null,
          isSelected = true,
          displayOrder = 1L,
        ),
      )
      database.emailMessageDao().upsertAll(
        listOf(
          EmailMessageEntity(
            id = "msg-in-mock-mb",
            mailboxId = "mb-mock-cached",
            senderName = "Mock",
            senderAddress = "mock@tempmail.local",
            subject = "Simulated OTP",
            plainTextBody = "Code 111222",
            sanitizedHtmlBody = "",
            receivedAtMillis = timeProvider.nowMillis(),
            isRead = false,
            extractedOtp = "111222",
            verificationLinksJson = "[]",
            isMockData = true,
            providerType = ProviderType.MOCK.name,
            remoteId = null,
            intro = "Code 111222",
            hasLoadedFullBody = true,
          ),
        ),
      )

      database.mailboxDao().insertOrReplace(
        MailboxEntity(
          id = "mb-real-cached",
          address = "real.user@dollicons.com",
          createdAtMillis = timeProvider.nowMillis(),
          expiresAtMillis = expiresAt,
          isMock = false,
          providerType = ProviderType.MAIL_TM.name,
          remoteAccountId = "acc-real",
          isSelected = false,
          displayOrder = 2L,
        ),
      )
      credentialStore.saveCredentials(
        MailboxCredentials("mb-real-cached", "acc-real", "real.user@dollicons.com", "pw-real"),
      )
      database.emailMessageDao().upsertAll(
        listOf(
          EmailMessageEntity(
            id = "msg-leaked-mock",
            mailboxId = "mb-real-cached",
            senderName = "Leaked Mock",
            senderAddress = "leak@mock.invalid",
            subject = "Should Be Purged",
            plainTextBody = "Fake 999888",
            sanitizedHtmlBody = "",
            receivedAtMillis = timeProvider.nowMillis(),
            isRead = false,
            extractedOtp = "999888",
            verificationLinksJson = "[]",
            isMockData = true,
            providerType = ProviderType.MOCK.name,
            remoteId = null,
            intro = "Fake 999888",
            hasLoadedFullBody = true,
          ),
          EmailMessageEntity(
            id = "mailtm_real-1",
            mailboxId = "mb-real-cached",
            senderName = "GitHub",
            senderAddress = "noreply@github.com",
            subject = "Real verification",
            plainTextBody = "Code 445566",
            sanitizedHtmlBody = "",
            receivedAtMillis = timeProvider.nowMillis(),
            isRead = false,
            extractedOtp = "445566",
            verificationLinksJson = "[]",
            isMockData = false,
            providerType = ProviderType.MAIL_TM.name,
            remoteId = "real-1",
            intro = "Code 445566",
            hasLoadedFullBody = true,
          ),
        ),
      )

      // Debug mode cannot inject mock emails into the real Mail.tm mailbox
      val debugRepo = createRepository(allowMockProvider = true)
      debugRepo.restorePersistedSessions()
      assertTrue(debugRepo.injectMockEmail("mb-real-cached", MockEmailScenario.OTP_LOGIN).isFailure)

      // Production restore purges mock mailboxes and strips mock messages out of real mailboxes
      val prodRepo = createRepository(allowMockProvider = false)
      val summary = prodRepo.restorePersistedSessions()

      assertEquals(1, summary.restoredCount)
      assertEquals("mb-real-cached", summary.activeMailboxId)
      assertNull(database.mailboxDao().getById("mb-mock-cached"))
      val survivingMessages = prodRepo.observeMessages("mb-real-cached").first()
      assertEquals(1, survivingMessages.size)
      assertEquals("mailtm_real-1", survivingMessages.first().id)
      assertEquals(ProviderType.MAIL_TM, survivingMessages.first().providerType)
      assertFalse(survivingMessages.first().isMockData)
    }

  @Test
  fun `database migration 1 to 2 adds providerType column and backfills mock rows`() {
    val dbFile = File(context.cacheDir, "migration_1_2_test.db")
    if (dbFile.exists()) dbFile.delete()

    val v1Db =
      SQLiteDatabase.openOrCreateDatabase(dbFile, null).apply {
        execSQL(
          """
          CREATE TABLE email_messages (
            id TEXT NOT NULL PRIMARY KEY,
            mailboxId TEXT NOT NULL,
            senderName TEXT NOT NULL,
            senderAddress TEXT NOT NULL,
            subject TEXT NOT NULL,
            plainTextBody TEXT NOT NULL,
            sanitizedHtmlBody TEXT NOT NULL,
            receivedAtMillis INTEGER NOT NULL,
            isRead INTEGER NOT NULL,
            extractedOtp TEXT,
            isMockData INTEGER NOT NULL,
            remoteId TEXT,
            intro TEXT NOT NULL,
            hasLoadedFullBody INTEGER NOT NULL
          )
          """.trimIndent(),
        )
        execSQL(
          """
          INSERT INTO email_messages VALUES (
            'm-real', 'mb-1', 'Real', 'real@example.com', 'Subj', 'Body', '', 1000, 0, NULL, 0, 'r1', 'Body', 1
          )
          """.trimIndent(),
        )
        execSQL(
          """
          INSERT INTO email_messages VALUES (
            'm-mock', 'mb-1', 'Mock', 'mock@example.com', 'Subj', 'Body', '', 1000, 0, NULL, 1, NULL, 'Body', 1
          )
          """.trimIndent(),
        )
        version = 1
        close()
      }
    assertNotNull(v1Db)

    val helper =
      FrameworkSQLiteOpenHelperFactory()
        .create(
          androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(
              object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit

                override fun onUpgrade(
                  db: androidx.sqlite.db.SupportSQLiteDatabase,
                  oldVersion: Int,
                  newVersion: Int,
                ) {
                  TempMailDatabase.MIGRATION_1_2.migrate(db)
                }
              },
            )
            .build(),
        )

    val migrated = helper.writableDatabase
    migrated.query("SELECT id, providerType FROM email_messages ORDER BY id").use { cursor ->
      val results = mutableMapOf<String, String>()
      while (cursor.moveToNext()) {
        results[cursor.getString(0)] = cursor.getString(1)
      }
      assertEquals("MOCK", results["m-mock"])
      assertEquals("MAIL_TM", results["m-real"])
    }
    helper.close()
    dbFile.delete()
  }

  @Test
  fun `domain retrieval rejects empty or private-only lists and retries 422 address collisions`() =
    runTest {
      val repo = createRepository(allowMockProvider = false)

      // Empty domain list
      server.enqueue(MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}"""))
      val emptyResult = repo.generateMailbox()
      assertTrue(emptyResult.isFailure)
      assertEquals(ConnectionState.PROVIDER_UNAVAILABLE, repo.connectionState.value)

      // Private-only domain list
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody(
            """{"hydra:member":[{"id":"d-priv","domain":"private.org","isActive":true,"isPrivate":true}]}""",
          ),
      )
      val privateResult = repo.generateMailbox()
      assertTrue(privateResult.isFailure)
      assertEquals(ConnectionState.PROVIDER_UNAVAILABLE, repo.connectionState.value)

      // Collision 422 on first 2 attempts, succeeds on 3rd attempt
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody(
            """{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""",
          ),
      )
      server.enqueue(MockResponse().setResponseCode(422).setBody("""{"detail":"Address taken"}"""))
      server.enqueue(MockResponse().setResponseCode(422).setBody("""{"detail":"Address taken"}"""))
      server.enqueue(
        MockResponse()
          .setResponseCode(201)
          .setBody("""{"id":"acc-retry3","address":"atlas.retry3@dollicons.com"}"""),
      )
      server.enqueue(
        MockResponse().setResponseCode(200).setBody("""{"id":"acc-retry3","token":"tok-retry3"}"""),
      )

      val successAfterCollisions = repo.generateMailbox()
      assertTrue(successAfterCollisions.isSuccess)
      assertEquals("atlas.retry3@dollicons.com", successAfterCollisions.getOrThrow().address)
      assertEquals(ConnectionState.CONNECTED, repo.connectionState.value)
    }

  @Test
  fun `HTTP 429 Retry-After blocks premature requests until cooldown expires`() = runTest {
    val apiCalls = AtomicInteger(0)
    var returnRateLimit = true
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          apiCalls.incrementAndGet()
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
                .setBody("""{"id":"acc-rl","address":"atlas.rl@dollicons.com"}""")
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-rl","token":"tok-rl"}""")
            request.method == "GET" && request.path?.startsWith("/messages") == true ->
              if (returnRateLimit) {
                MockResponse().setResponseCode(429).addHeader("Retry-After", "25")
              } else {
                MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
              }
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val repo = createRepository(allowMockProvider = false)
    val mailbox = repo.generateMailbox().getOrThrow()
    val baselineCalls = apiCalls.get()

    val first429 = repo.refreshInbox(mailbox.id)
    assertTrue(first429.isFailure)
    assertEquals(ConnectionState.RATE_LIMITED, repo.connectionState.value)
    assertEquals(baselineCalls + 1, apiCalls.get())

    // Immediate retry within 25s window MUST NOT hit the network
    val blockedRefresh = repo.refreshInbox(mailbox.id)
    val blockedGenerate = repo.generateMailbox()
    assertTrue(blockedRefresh.isFailure)
    assertTrue(blockedRefresh.exceptionOrNull() is ProviderException.RateLimitedException)
    assertTrue(blockedGenerate.isFailure)
    assertEquals(baselineCalls + 1, apiCalls.get())

    // Advance 25 seconds -> next request executes and recovers
    timeProvider.currentTime += 25_000L
    returnRateLimit = false
    val recovered = repo.refreshInbox(mailbox.id)
    assertTrue(recovered.isSuccess)
    assertEquals(ConnectionState.CONNECTED, repo.connectionState.value)
    assertEquals(baselineCalls + 2, apiCalls.get())
  }

  @Test
  fun `concurrent generateMailbox calls allow only one remote account creation`() = runTest {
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
                .setBodyDelay(250, TimeUnit.MILLISECONDS)
                .setBody("""{"id":"acc-once","address":"atlas.once@dollicons.com"}""")
            }
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-once","token":"tok-once"}""")
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val repo = createRepository(allowMockProvider = false)
    val results =
      listOf(
          async { repo.generateMailbox() },
          async { repo.generateMailbox() },
          async { repo.generateMailbox() },
        )
        .awaitAll()

    assertEquals(1, accountCreateCalls.get())
    assertEquals(1, results.count { it.isSuccess })
    assertEquals(1, repo.mailboxes.value.size)
  }

  @Test
  fun `backward clock tampering latches expiration and expired cleanup deduplicates`() = runTest {
    val deleteAccountCalls = AtomicInteger(0)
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
                .setBody("""{"id":"acc-exp","address":"atlas.exp@dollicons.com"}""")
            request.method == "POST" && request.path == "/token" ->
              MockResponse().setResponseCode(200).setBody("""{"id":"acc-exp","token":"tok-exp"}""")
            request.method == "DELETE" && request.path == "/accounts/acc-exp" -> {
              deleteAccountCalls.incrementAndGet()
              MockResponse().setResponseCode(204)
            }
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val repo = createRepository(allowMockProvider = false)
    val mailbox = repo.generateMailbox().getOrThrow()

    // Simulate user turning device clock backwards by 1 hour after mailbox expires
    timeProvider.currentTime += MAILBOX_TTL_MILLIS
    repo.purgeExpiredSensitiveContent()
    assertNull(credentialStore.getCredentials(mailbox.id))

    timeProvider.currentTime -= 60L * 60L * 1000L
    // Refresh must stay blocked (never silently reactivate an expired session)
    val refreshAfterClockRewind = repo.refreshInbox(mailbox.id)
    assertTrue(refreshAfterClockRewind.isFailure)
    assertTrue(refreshAfterClockRewind.exceptionOrNull() is ProviderException.MailboxExpiredException)

    // Repeated purge calls do not issue duplicate remote cleanups
    repo.purgeExpiredSensitiveContent()
    repo.purgeExpiredSensitiveContent()
    kotlinx.coroutines.delay(100L)
    assertTrue(deleteAccountCalls.get() <= 1)
  }

  @Test
  fun `clipboard marks sensitive OTP copies and credential toString redacts secrets`() {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    ClipboardHelper.copyText(context, label = "TempMail OTP", text = "904215", isSensitive = true)
    val otpClip = clipboard.primaryClip
    assertNotNull(otpClip)
    assertEquals("904215", otpClip?.getItemAt(0)?.text?.toString())
    assertEquals(
      true,
      otpClip?.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false),
    )

    ClipboardHelper.copyText(
      context,
      label = "TempMail Address",
      text = "user@dollicons.com",
      isSensitive = false,
    )
    val addrClip = clipboard.primaryClip
    assertFalse(
      addrClip?.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true,
    )

    // Sensitive fields must never appear in toString()
    val creds = MailboxCredentials("mb-1", "acc-1", "user@dollicons.com", "SuperSecretPassword!99")
    assertFalse(creds.toString().contains("SuperSecretPassword"))
    assertTrue(creds.toString().contains("[REDACTED]"))

    // Additional dangerous schemes rejected by UrlValidator
    assertFalse(UrlValidator.validate("file:///etc/passwd").isSafeToOpen)
    assertFalse(UrlValidator.validate("intent://verify#Intent;end").isSafeToOpen)
    assertFalse(UrlValidator.validate("vbscript:msgbox(1)").isSafeToOpen)
    assertTrue(UrlValidator.validate("https://auth.example.com/verify?code=abc").isSafeToOpen)
  }
}
