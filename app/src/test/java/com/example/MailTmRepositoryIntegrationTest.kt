package com.example

import com.example.data.local.LocalMailboxDataSource
import com.example.data.local.MailboxAddressGenerator
import com.example.data.mock.MockEmailProvider
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.remote.mailtm.MailTmEmailProvider
import com.example.data.repository.LocalTempMailRepository
import com.example.data.security.InMemoryCredentialStore
import com.example.domain.model.ConnectionState
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.ProviderType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MailTmRepositoryIntegrationTest {

  private lateinit var server: MockWebServer
  private lateinit var timeProvider: FakeTimeProvider
  private lateinit var dataSource: LocalMailboxDataSource
  private lateinit var credentialStore: InMemoryCredentialStore
  private lateinit var repository: LocalTempMailRepository

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    timeProvider = FakeTimeProvider(1_750_000_000_000L)
    dataSource = LocalMailboxDataSource()
    credentialStore = InMemoryCredentialStore()
    val api = MailTmApiFactory.createService(baseUrl = server.url("/").toString())
    val mailTmProvider = MailTmEmailProvider(api = api, timeProvider = timeProvider)

    repository =
      LocalTempMailRepository(
        dataSource = dataSource,
        addressGenerator = MailboxAddressGenerator(),
        mockProvider = MockEmailProvider(timeProvider = timeProvider),
        mailTmProvider = mailTmProvider,
        credentialStore = credentialStore,
        timeProvider = timeProvider,
        initialProviderType = ProviderType.MAIL_TM,
      )
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  private fun enqueueCreateMailboxSuccess(address: String = "atlas.z99@dollicons.com") {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}"""),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(201)
        .setBody("""{"id":"acc-1","address":"$address"}"""),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"id":"acc-1","token":"token-initial"}"""),
    )
  }

  @Test
  fun `failed mailbox creation never adds fake mailbox and sets error state`() = runTest {
    server.enqueue(MockResponse().setResponseCode(503))

    val result = repository.generateMailbox()

    assertTrue(result.isFailure)
    assertTrue(repository.mailboxes.value.isEmpty())
    assertNull(repository.activeMailboxId.value)
    assertEquals(ConnectionState.PROVIDER_UNAVAILABLE, repository.connectionState.value)
  }

  @Test
  fun `expired token triggers automatic re-authentication and retries inbox sync`() = runTest {
    enqueueCreateMailboxSuccess()
    val mailbox = repository.generateMailbox().getOrThrow()
    assertNotNull(credentialStore.getCredentials(mailbox.id))

    // First GET /messages returns 401 -> repository re-auths via POST /token -> retries GET /messages -> GET /messages/{id}
    server.enqueue(MockResponse().setResponseCode(401))
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"acc-1","token":"token-refreshed"}"""))
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "hydra:member": [
              {
                "id": "m-1",
                "from": {"address": "bot@service.com", "name": "Service Bot"},
                "subject": "OTP 551092",
                "intro": "Your OTP is 551092",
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
            "id": "m-1",
            "from": {"address": "bot@service.com", "name": "Service Bot"},
            "subject": "OTP 551092",
            "seen": false,
            "text": "Your OTP is 551092",
            "html": ["<p>Your OTP is <b>551092</b></p>"],
            "createdAt": "2026-06-07T12:00:00.000Z"
          }
          """.trimIndent(),
        ),
    )

    val refreshResult = repository.refreshInbox(mailbox.id)

    assertTrue(refreshResult.isSuccess)
    assertEquals(1, refreshResult.getOrThrow())
    assertEquals(ConnectionState.CONNECTED, repository.connectionState.value)

    val messages = repository.observeMessages(mailbox.id).first()
    assertEquals(1, messages.size)
    assertEquals("551092", messages.first().extractedOtp)
  }

  @Test
  fun `duplicate messages are prevented across repeated inbox refreshes`() = runTest {
    enqueueCreateMailboxSuccess()
    val mailbox = repository.generateMailbox().getOrThrow()

    val collectionJson =
      """
      {
        "hydra:member": [
          {
            "id": "m-dup",
            "from": {"address": "a@b.com", "name": "Sender"},
            "subject": "Verify",
            "intro": "Code 112233",
            "seen": false,
            "isDeleted": false,
            "createdAt": "2026-06-07T12:00:00.000Z"
          }
        ]
      }
      """.trimIndent()

    // First refresh fetches list + detail
    server.enqueue(MockResponse().setResponseCode(200).setBody(collectionJson))
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"id":"m-dup","from":{"address":"a@b.com","name":"Sender"},"subject":"Verify","text":"Code 112233","html":["<p>Code 112233</p>"]}"""),
    )
    val firstCount = repository.refreshInbox(mailbox.id).getOrThrow()
    assertEquals(1, firstCount)

    // Second refresh receives the same remote message id -> skips duplicate & avoids re-fetching detail
    server.enqueue(MockResponse().setResponseCode(200).setBody(collectionJson))
    val secondCount = repository.refreshInbox(mailbox.id).getOrThrow()
    assertEquals(0, secondCount)

    val messages = repository.observeMessages(mailbox.id).first()
    assertEquals(1, messages.size)
  }

  @Test
  fun `expiration and deletion clean up local credentials and handle remote cleanup failures safely`() =
    runTest {
      server.dispatcher =
        object : okhttp3.mockwebserver.Dispatcher() {
          override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
            return when {
              request.method == "GET" && request.path?.startsWith("/domains") == true ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody("""{"hydra:member":[{"id":"d1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}""")
              request.method == "POST" && request.path == "/accounts" ->
                MockResponse()
                  .setResponseCode(201)
                  .setBody("""{"id":"acc-1","address":"atlas.z99@dollicons.com"}""")
              request.method == "POST" && request.path == "/token" ->
                MockResponse()
                  .setResponseCode(200)
                  .setBody("""{"id":"acc-1","token":"token-initial"}""")
              request.method == "DELETE" && request.path?.startsWith("/accounts/") == true ->
                MockResponse().setResponseCode(500)
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      val mb1 = repository.generateMailbox().getOrThrow()
      assertNotNull(credentialStore.getCredentials(mb1.id))

      // Remote DELETE /accounts/{id} returns 500 -> must NOT throw or leave local credentials behind
      repository.deleteMailbox(mb1.id)
      assertNull(credentialStore.getCredentials(mb1.id))
      assertTrue(repository.mailboxes.value.isEmpty())

      // Test expiration credential cleanup after 30 minutes
      val mb2 = repository.generateMailbox().getOrThrow()
      assertNotNull(credentialStore.getCredentials(mb2.id))

      timeProvider.currentTime += MAILBOX_TTL_MILLIS
      repository.purgeExpiredSensitiveContent()

      assertNull(credentialStore.getCredentials(mb2.id))
      assertFalse(dataSource.hasNonBlankTokenForTesting(mb2.id))
      assertTrue(repository.refreshInbox(mb2.id).isFailure)
    }

  @Test
  fun `provider switching toggles cleanly between MailTm and Mock`() = runTest {
    assertEquals(ProviderType.MAIL_TM, repository.activeProviderType.value)

    repository.setProviderType(ProviderType.MOCK)
    assertEquals(ProviderType.MOCK, repository.activeProviderType.value)
    assertEquals(ConnectionState.LOCAL_MOCK, repository.connectionState.value)

    val mockMailbox = repository.generateMailbox().getOrThrow()
    assertTrue(mockMailbox.isMock)
    assertEquals(ProviderType.MOCK, mockMailbox.providerType)

    repository.setProviderType(ProviderType.MAIL_TM)
    assertEquals(ProviderType.MAIL_TM, repository.activeProviderType.value)
    assertEquals(ConnectionState.CONNECTING, repository.connectionState.value)
  }
}
