package com.example

import android.content.Context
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
import com.example.data.security.AndroidKeystoreCredentialStore
import com.example.data.security.InMemoryCredentialStore
import com.example.data.security.MailboxCredentials
import com.example.di.TempMailAppContainer
import com.example.domain.model.ConnectionState
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.ProviderType
import com.example.domain.repository.MockEmailScenario
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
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
class SessionPersistenceAndSecurityTest {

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

  private fun newRepository(
    dataSource: LocalMailboxDataSource =
      LocalMailboxDataSource(database.mailboxDao(), database.emailMessageDao()),
  ): LocalTempMailRepository {
    val api = MailTmApiFactory.createService(baseUrl = server.url("/").toString())
    return LocalTempMailRepository(
      dataSource = dataSource,
      addressGenerator = MailboxAddressGenerator(),
      mockProvider = MockEmailProvider(timeProvider = timeProvider),
      mailTmProvider = MailTmEmailProvider(api = api, timeProvider = timeProvider),
      credentialStore = credentialStore,
      timeProvider = timeProvider,
      initialProviderType = ProviderType.MAIL_TM,
    )
  }

  @Test
  fun `room schema and entities strictly omit passwords and jwt tokens`() = runTest {
    val mailboxFields = MailboxEntity::class.java.declaredFields.map { it.name.lowercase() }
    val messageFields = EmailMessageEntity::class.java.declaredFields.map { it.name.lowercase() }

    val forbidden = listOf("password", "token", "accesstoken", "jwt", "secret")
    forbidden.forEach { term ->
      assertFalse(
        "MailboxEntity must not contain $term",
        mailboxFields.any { it.contains(term) },
      )
      assertFalse(
        "EmailMessageEntity must not contain $term",
        messageFields.any { it.contains(term) },
      )
    }

    // Verify SQLite table columns directly via PRAGMA table_info
    val writableDb = database.openHelper.writableDatabase
    val columnNames = mutableListOf<String>()
    writableDb.query("PRAGMA table_info(mailboxes)").use { cursor ->
      val nameIndex = cursor.getColumnIndex("name")
      while (cursor.moveToNext()) {
        columnNames += cursor.getString(nameIndex).lowercase()
      }
    }
    forbidden.forEach { term ->
      assertFalse(
        "SQLite mailboxes table must not contain $term",
        columnNames.any { it.contains(term) },
      )
    }
  }

  @Test
  fun `multiple active sessions selected mailbox messages and original 30m expiration restore across restart`() =
    runTest {
      var accSeq = 0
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
                accSeq += 1
                MockResponse()
                  .setResponseCode(201)
                  .setBody("""{"id":"acc-$accSeq","address":"user.$accSeq@dollicons.com"}""")
              }
              request.method == "POST" && request.path == "/token" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody("""{"id":"acc-1","token":"jwt-reauth-token"}""")
              request.method == "GET" && request.path?.startsWith("/messages?") == true ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "hydra:member": [
                        {
                          "id": "m-persisted",
                          "from": {"address": "auth@cloud.test", "name": "Cloud Auth"},
                          "subject": "Verify code 918273",
                          "intro": "Your verification code is 918273",
                          "seen": false,
                          "isDeleted": false,
                          "createdAt": "2026-06-07T12:00:00.000Z"
                        }
                      ]
                    }
                    """.trimIndent(),
                  )
              request.method == "GET" && request.path == "/messages/m-persisted" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    """
                    {
                      "id": "m-persisted",
                      "from": {"address": "auth@cloud.test", "name": "Cloud Auth"},
                      "subject": "Verify code 918273",
                      "text": "Your verification code is 918273\nVerify: https://cloud.test/verify?t=xyz",
                      "html": ["<p>Code <b>918273</b></p><a href=\"https://cloud.test/verify?t=xyz\">Verify</a>"],
                      "seen": false,
                      "createdAt": "2026-06-07T12:00:00.000Z"
                    }
                    """.trimIndent(),
                  )
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val repo1 = newRepository()
      val mb1 = repo1.generateMailbox().getOrThrow()
      timeProvider.currentTime += 60_000L // +1 min
      val mb2 = repo1.generateMailbox().getOrThrow()

      // Switch back to mb1 and fetch a real message into Room cache
      repo1.selectMailbox(mb1.id)
      repo1.refreshInbox(mb1.id).getOrThrow()

      // Advance clock by 10 minutes while app was closed
      timeProvider.currentTime += 10L * 60L * 1000L

      // Simulate cold app restart: brand new DataSource & Repository on same DB + CredentialStore
      val restartedDataSource =
        LocalMailboxDataSource(database.mailboxDao(), database.emailMessageDao())
      val repo2 = newRepository(restartedDataSource)
      val summary = repo2.restorePersistedSessions()

      assertEquals(2, summary.restoredCount)
      assertEquals(mb1.id, summary.activeMailboxId)
      assertEquals(mb1.id, repo2.activeMailboxId.value)
      assertEquals(2, repo2.mailboxes.value.size)

      // Verify original createdAt & expiresAt were preserved (NOT extended on restart)
      val restoredMb1 = repo2.mailboxes.value.first { it.id == mb1.id }
      val restoredMb2 = repo2.mailboxes.value.first { it.id == mb2.id }
      assertEquals(mb1.createdAtMillis, restoredMb1.createdAtMillis)
      assertEquals(mb1.expiresAtMillis, restoredMb1.expiresAtMillis)
      assertEquals(MAILBOX_TTL_MILLIS - 11L * 60L * 1000L, restoredMb1.remainingMillis(timeProvider.nowMillis()))
      assertEquals(mb2.expiresAtMillis, restoredMb2.expiresAtMillis)

      // Verify JWT was NOT persisted on disk -> starts blank until re-auth
      assertFalse(restartedDataSource.hasNonBlankTokenForTesting(mb1.id))

      // Verify cached messages restored immediately offline
      val cachedMessages = repo2.observeMessages(mb1.id).first()
      assertEquals(1, cachedMessages.size)
      assertEquals("918273", cachedMessages.first().extractedOtp)
      assertTrue(cachedMessages.first().hasVerificationLink)

      // Refreshing after restart re-authenticates automatically via POST /token using Keystore credentials
      val refreshAfterRestart = repo2.refreshInbox(mb1.id)
      assertTrue(refreshAfterRestart.isSuccess)
      assertTrue(restartedDataSource.hasNonBlankTokenForTesting(mb1.id))
    }

  @Test
  fun `already expired sessions are not restored on restart and credentials plus messages are purged`() =
    runTest {
      val repo1 = newRepository()
      repo1.setProviderType(ProviderType.MOCK)
      val expiredMailbox = repo1.generateMailbox().getOrThrow()
      repo1.injectMockEmail(expiredMailbox.id, MockEmailScenario.OTP_LOGIN).getOrThrow()
      // Save synthetic Keystore creds too to verify purge
      credentialStore.saveCredentials(
        MailboxCredentials(expiredMailbox.id, "acc-exp", expiredMailbox.address, "pw-exp"),
      )

      timeProvider.currentTime += 10L * 60L * 1000L
      val activeMailbox = repo1.generateMailbox().getOrThrow()

      // Advance so first mailbox is past 30 min, second still has 10 min left
      timeProvider.currentTime += 20L * 60L * 1000L
      assertTrue(expiredMailbox.isExpired(timeProvider.nowMillis()))
      assertFalse(activeMailbox.isExpired(timeProvider.nowMillis()))

      val repo2 = newRepository()
      val summary = repo2.restorePersistedSessions()

      assertEquals(1, summary.restoredCount)
      assertEquals(1, summary.purgedExpiredCount)
      assertEquals(activeMailbox.id, summary.activeMailboxId)
      assertEquals(listOf(activeMailbox.id), repo2.mailboxes.value.map { it.id })
      assertNull(credentialStore.getCredentials(expiredMailbox.id))
      assertNull(database.mailboxDao().getById(expiredMailbox.id))
      assertTrue(database.emailMessageDao().getForMailbox(expiredMailbox.id).isEmpty())
    }

  @Test
  fun `missing or corrupted credentials and remotely deleted MailTm accounts fail safely without crash`() =
    runTest {
      // Part 1: AndroidKeystoreCredentialStore handles tampered/corrupted Base64 gracefully
      val realKeystore = AndroidKeystoreCredentialStore(context)
      val corruptedPrefs =
        context.getSharedPreferences("tempmail_encrypted_credentials", Context.MODE_PRIVATE)
      corruptedPrefs.edit().putString("mb-corrupt", "not_valid_cipher_bytes!!!").apply()
      assertNull(realKeystore.getCredentials("mb-corrupt"))
      assertFalse(corruptedPrefs.contains("mb-corrupt"))

      // Part 2: Mail.tm session whose credentials disappeared before restart is purged safely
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
                  .setBody("""{"id":"acc-del","address":"deleted.acct@dollicons.com"}""")
              request.method == "POST" && request.path == "/token" ->
                MockResponse().setResponseCode(200).setBody("""{"id":"acc-del","token":"tok-1"}""")
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val repo1 = newRepository()
      val mbMissingCreds = repo1.generateMailbox().getOrThrow()
      credentialStore.removeCredentials(mbMissingCreds.id)

      val repo2 = newRepository()
      val missingSummary = repo2.restorePersistedSessions()
      assertEquals(0, missingSummary.restoredCount)
      assertEquals(1, missingSummary.purgedInvalidCredentialCount)
      assertNotNull(repo2.lastErrorMessage.value)
      assertNull(database.mailboxDao().getById(mbMissingCreds.id))

      // Part 3: Account exists locally with credentials, but was deleted remotely (POST /token -> 401 after restart)
      val repo3 = newRepository()
      val mbRemoteDeleted = repo3.generateMailbox().getOrThrow()
      assertNotNull(credentialStore.getCredentials(mbRemoteDeleted.id))

      // Switch server /token to return 401 on restart
      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            return if (request.path == "/token") {
              MockResponse().setResponseCode(401)
            } else {
              MockResponse().setResponseCode(404)
            }
          }
        }

      val repo4 = newRepository()
      val restoredSummary = repo4.restorePersistedSessions()
      assertEquals(1, restoredSummary.restoredCount)

      val refreshAfterRemoteDelete = repo4.refreshInbox(mbRemoteDeleted.id)
      assertTrue(refreshAfterRemoteDelete.isFailure)
      assertEquals(ConnectionState.AUTH_EXPIRED, repo4.connectionState.value)
      // Invalid credentials are cleaned up safely
      assertNull(credentialStore.getCredentials(mbRemoteDeleted.id))
    }

  @Test
  fun `app container startup restores persisted session without generating a replacement mailbox`() =
    runTest {
      val createCalls = AtomicInteger(0)
      val tokenCalls = AtomicInteger(0)
      val messageCalls = AtomicInteger(0)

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
                createCalls.incrementAndGet()
                MockResponse()
                  .setResponseCode(201)
                  .setBody("""{"id":"acc-persist","address":"persist.me@dollicons.com"}""")
              }
              request.method == "POST" && request.path == "/token" -> {
                tokenCalls.incrementAndGet()
                MockResponse()
                  .setResponseCode(200)
                  .setBody("""{"id":"acc-persist","token":"tok-restored"}""")
              }
              request.method == "GET" && request.path?.startsWith("/messages") == true -> {
                messageCalls.incrementAndGet()
                MockResponse().setResponseCode(200).setBody("""{"hydra:member":[]}""")
              }
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      // First session creates mailbox and persists to Room + CredentialStore
      val firstContainer =
        TempMailAppContainer(
          context = context,
          isDebugBuild = false,
          timeProvider = timeProvider,
          database = database,
          mailTmApiService = MailTmApiFactory.createService(baseUrl = server.url("/").toString()),
          credentialStore = credentialStore,
          autoStart = false,
        )
      val original = firstContainer.repository.generateMailbox().getOrThrow()
      assertEquals(1, createCalls.get())
      assertEquals(1, tokenCalls.get())

      // Simulated cold launch with autoStart = true on same Room DB + CredentialStore
      val relaunchedContainer =
        TempMailAppContainer(
          context = context,
          isDebugBuild = false,
          timeProvider = timeProvider,
          database = database,
          mailTmApiService = MailTmApiFactory.createService(baseUrl = server.url("/").toString()),
          credentialStore = credentialStore,
          autoStart = true,
        )

      val deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline) {
        if (
          relaunchedContainer.repository.activeMailboxId.value == original.id &&
            messageCalls.get() >= 1
        ) {
          break
        }
        delay(50L)
      }

      // Must NOT have called POST /accounts again; must have re-authenticated & refreshed original mailbox
      assertEquals(1, createCalls.get())
      assertTrue(tokenCalls.get() >= 2)
      assertTrue(messageCalls.get() >= 1)
      assertEquals(original.id, relaunchedContainer.repository.activeMailboxId.value)
      assertEquals(
        original.address,
        relaunchedContainer.repository.mailboxes.value.firstOrNull()?.address,
      )
    }
}
