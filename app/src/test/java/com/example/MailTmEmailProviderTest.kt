package com.example

import com.example.data.remote.mailtm.MailTmAccountRequest
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.remote.mailtm.MailTmEmailProvider
import com.example.data.remote.mailtm.MailTmTokenRequest
import com.example.data.remote.mailtm.MailTmTokenResponse
import com.example.domain.model.ProviderException
import com.example.domain.parser.HtmlSanitizer
import com.example.domain.parser.OtpExtractor
import com.example.domain.parser.VerificationUrlDetector
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MailTmEmailProviderTest {

  private lateinit var server: MockWebServer
  private lateinit var provider: MailTmEmailProvider
  private lateinit var timeProvider: FakeTimeProvider

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    timeProvider = FakeTimeProvider(1_750_000_000_000L)
    val api = MailTmApiFactory.createService(baseUrl = server.url("/").toString())
    provider = MailTmEmailProvider(api = api, timeProvider = timeProvider)
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun `domain discovery mailbox creation and authentication succeed with active public domain`() =
    runTest {
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody(
            """
            {
              "hydra:member": [
                {"id": "d-priv", "domain": "private.mail.tm", "isActive": true, "isPrivate": true},
                {"id": "d-pub", "domain": "dollicons.com", "isActive": true, "isPrivate": false}
              ],
              "hydra:totalItems": 2
            }
            """.trimIndent(),
          ),
      )
      server.enqueue(
        MockResponse()
          .setResponseCode(201)
          .setBody(
            """
            {
              "id": "acc-101",
              "address": "nova.abc123@dollicons.com",
              "quota": 40000000,
              "used": 0,
              "isDisabled": false,
              "isDeleted": false
            }
            """.trimIndent(),
          ),
      )
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody("""{"id": "acc-101", "token": "jwt.secret.token.value"}"""),
      )

      val created = provider.createMailbox(emptySet())

      assertEquals("nova.abc123@dollicons.com", created.address)
      assertEquals("acc-101", created.remoteAccountId)
      assertFalse(created.isMock)
      assertFalse(created.password.isNullOrBlank())
      assertEquals("jwt.secret.token.value", created.accessToken)
      // Verify sensitive credentials are redacted in toString
      assertFalse(created.toString().contains("jwt.secret.token.value"))
      assertFalse(created.toString().contains(created.password!!))

      val domainsReq = server.takeRequest()
      assertEquals("GET", domainsReq.method)
      assertTrue(domainsReq.path!!.startsWith("/domains"))

      val accountReq = server.takeRequest()
      assertEquals("POST", accountReq.method)
      assertEquals("/accounts", accountReq.path)
      assertTrue(accountReq.body.readUtf8().contains("@dollicons.com"))

      val tokenReq = server.takeRequest()
      assertEquals("POST", tokenReq.method)
      assertEquals("/token", tokenReq.path)
    }

  @Test
  fun `dto toString redacts password and token`() {
    val req1 = MailTmAccountRequest("a@b.com", "MySuperSecret123!")
    val req2 = MailTmTokenRequest("a@b.com", "MySuperSecret123!")
    val res = MailTmTokenResponse("id-1", "eyJhbGciOiJIUzI1NiJ9.secret")

    assertFalse(req1.toString().contains("MySuperSecret123!"))
    assertFalse(req2.toString().contains("MySuperSecret123!"))
    assertFalse(res.toString().contains("eyJhbGciOiJIUzI1NiJ9"))
  }

  @Test
  fun `message collection and full message parsing extract otp verification link and sanitize html`() =
    runTest {
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody(
            """
            {
              "hydra:member": [
                {
                  "id": "msg-500",
                  "accountId": "acc-101",
                  "from": {"address": "no-reply@github.com", "name": "GitHub"},
                  "to": [{"address": "nova.abc123@dollicons.com", "name": ""}],
                  "subject": "[GitHub] Please verify your device",
                  "intro": "Verification code: 749201",
                  "seen": false,
                  "isDeleted": false,
                  "createdAt": "2026-06-07T12:30:00.000Z"
                }
              ],
              "hydra:totalItems": 1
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
              "id": "msg-500",
              "accountId": "acc-101",
              "from": {"address": "no-reply@github.com", "name": "GitHub"},
              "to": [{"address": "nova.abc123@dollicons.com", "name": ""}],
              "subject": "[GitHub] Please verify your device",
              "seen": false,
              "isDeleted": false,
              "text": "Verification code: 749201\nOr verify here: https://github.com/sessions/verified-device?token=tok_999\nUnsubscribe: https://github.com/unsubscribe",
              "html": [
                "<div><script>alert('xss')</script><p>Verification code: <b>749201</b></p>",
                "<a href=\"https://github.com/sessions/verified-device?token=tok_999\" onclick=\"evil()\">Verify Device</a></div>"
              ],
              "createdAt": "2026-06-07T12:30:00.000Z"
            }
            """.trimIndent(),
          ),
      )

      val summaries = provider.fetchMessages("jwt-token")
      assertEquals(1, summaries.size)
      assertEquals("msg-500", summaries.first().remoteId)
      assertEquals("GitHub", summaries.first().senderName)
      assertFalse(summaries.first().isMockData)

      val detail = provider.fetchMessageDetail("jwt-token", "msg-500")
      val sanitizedHtml = HtmlSanitizer.sanitize(detail.rawHtmlBody)
      val otp = OtpExtractor.extract(detail.subject, detail.plainTextBody, sanitizedHtml)
      val links = VerificationUrlDetector.detect(detail.plainTextBody, sanitizedHtml)

      assertEquals("749201", otp)
      assertEquals(1, links.size)
      assertEquals("https://github.com/sessions/verified-device?token=tok_999", links.first().url)
      assertTrue(links.first().isSafeToOpen)
      assertFalse(sanitizedHtml.contains("<script", ignoreCase = true))
      assertFalse(sanitizedHtml.contains("onclick", ignoreCase = true))

      val listReq = server.takeRequest()
      assertEquals("Bearer jwt-token", listReq.getHeader("Authorization"))
    }

  @Test
  fun `maps 429 rate limit 401 auth expired 422 validation 503 unavailable and network io errors`() =
    runTest {
      // 429 Rate Limit
      server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "12"))
      val rateErr =
        runCatching { provider.fetchMessages("tok") }.exceptionOrNull()
          as? ProviderException.RateLimitedException
      assertNotNull(rateErr)
      assertEquals(12, rateErr?.retryAfterSeconds)

      // 401 Auth Expired
      server.enqueue(MockResponse().setResponseCode(401))
      val authErr =
        runCatching { provider.fetchMessages("bad-tok") }.exceptionOrNull()
          as? ProviderException.AuthenticationExpiredException
      assertNotNull(authErr)
      assertFalse(authErr!!.message!!.contains("bad-tok"))

      // 422 Validation Error on account create
      server.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody("""{"hydra:member": [{"id":"1","domain":"dollicons.com","isActive":true,"isPrivate":false}]}"""),
      )
      repeat(3) {
        server.enqueue(
          MockResponse()
            .setResponseCode(422)
            .setBody("""{"hydra:description": "address: This value is already used."}"""),
        )
      }
      val valErr =
        runCatching { provider.createMailbox(emptySet()) }.exceptionOrNull()
          as? ProviderException.ValidationException
      assertNotNull(valErr)
      assertTrue(valErr!!.detail.contains("already used"))

      // 503 Unavailable
      server.enqueue(MockResponse().setResponseCode(503))
      val unavailErr =
        runCatching { provider.fetchMessages("tok") }.exceptionOrNull()
          as? ProviderException.ProviderUnavailableException
      assertNotNull(unavailErr)
      assertEquals(503, unavailErr?.httpCode)

      // Network disconnect -> OfflineException
      server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
      val offlineErr =
        runCatching { provider.fetchMessages("tok") }.exceptionOrNull()
          as? ProviderException.OfflineException
      assertNotNull(offlineErr)
    }
}
