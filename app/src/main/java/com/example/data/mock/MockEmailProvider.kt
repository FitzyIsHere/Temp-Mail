package com.example.data.mock

import com.example.data.local.MailboxAddressGenerator
import com.example.data.local.TimeProvider
import com.example.data.local.SystemTimeProvider
import com.example.data.provider.CreatedMailboxResult
import com.example.data.provider.EmailServiceProvider
import com.example.data.provider.ProviderMessageDetail
import com.example.data.provider.ProviderMessageSummary
import com.example.domain.model.ProviderType
import com.example.domain.repository.MockEmailScenario
import java.security.SecureRandom
import java.util.UUID

data class RawIncomingEmail(
  val senderName: String,
  val senderAddress: String,
  val subject: String,
  val plainTextBody: String,
  val rawHtmlBody: String,
)

class MockEmailProvider(
  private val addressGenerator: MailboxAddressGenerator = MailboxAddressGenerator(),
  private val timeProvider: TimeProvider = SystemTimeProvider(),
  private val random: SecureRandom = SecureRandom(),
) : EmailServiceProvider {

  override val providerType: ProviderType = ProviderType.MOCK

  override suspend fun createMailbox(existingAddresses: Set<String>): CreatedMailboxResult {
    return CreatedMailboxResult(
      address = addressGenerator.generateAddress(existingAddresses),
      remoteAccountId = null,
      password = null,
      accessToken = addressGenerator.generateInternalAccessToken(),
      isMock = true,
    )
  }

  override suspend fun authenticate(address: String, password: String): String {
    return addressGenerator.generateInternalAccessToken()
  }

  override suspend fun fetchMessages(accessToken: String): List<ProviderMessageSummary> {
    return emptyList()
  }

  override suspend fun fetchMessageDetail(
    accessToken: String,
    messageId: String,
  ): ProviderMessageDetail {
    val now = timeProvider.nowMillis()
    val raw = generateSimulatedEmail("local@mock.tempmail.local", MockEmailScenario.RANDOM, 0)
    return ProviderMessageDetail(
      remoteId = messageId.ifBlank { UUID.randomUUID().toString() },
      senderName = raw.senderName,
      senderAddress = raw.senderAddress,
      subject = raw.subject,
      plainTextBody = raw.plainTextBody,
      rawHtmlBody = raw.rawHtmlBody,
      receivedAtMillis = now,
      isRead = false,
      isMockData = true,
    )
  }

  override suspend fun markMessageAsRead(accessToken: String, messageId: String) = Unit

  override suspend fun deleteMessage(accessToken: String, messageId: String) = Unit

  override suspend fun deleteMailbox(accessToken: String, remoteAccountId: String) = Unit

  fun generateSimulatedEmail(
    recipientAddress: String,
    scenario: MockEmailScenario,
    sequenceIndex: Int,
  ): RawIncomingEmail {
    val resolvedScenario =
      if (scenario == MockEmailScenario.RANDOM) {
        val pool =
          listOf(
            MockEmailScenario.OTP_LOGIN,
            MockEmailScenario.VERIFICATION_LINK,
            MockEmailScenario.SECURITY_ALERT_COMBINED,
            MockEmailScenario.HTML_RICH_WELCOME,
          )
        pool[sequenceIndex % pool.size]
      } else {
        scenario
      }

    return when (resolvedScenario) {
      MockEmailScenario.OTP_LOGIN -> buildOtpEmail(recipientAddress)
      MockEmailScenario.VERIFICATION_LINK -> buildVerificationLinkEmail(recipientAddress)
      MockEmailScenario.SECURITY_ALERT_COMBINED -> buildCombinedSecurityEmail(recipientAddress)
      MockEmailScenario.HTML_RICH_WELCOME -> buildSanitizedHtmlTestEmail(recipientAddress)
      MockEmailScenario.RANDOM -> buildOtpEmail(recipientAddress)
    }
  }

  private fun buildOtpEmail(recipientAddress: String): RawIncomingEmail {
    val otp = (100000 + random.nextInt(900000)).toString()
    val plainText =
      """
      [SIMULATED MOCK EMAIL — NOT REAL DELIVERY]

      Hi there,

      A sign-in attempt was simulated for $recipientAddress.
      Your verification code: $otp

      This simulated code expires in 10 minutes.
      """.trimIndent()

    val html =
      """
      <div>
        <p>[Simulated Local Mock Message]</p>
        <h2>Verify your sign-in</h2>
        <p>Use the one-time verification code below for <strong>$recipientAddress</strong>:</p>
        <div class="code-box">$otp</div>
        <p>Your verification code is valid for 10 minutes.</p>
      </div>
      """.trimIndent()

    return RawIncomingEmail(
      senderName = "CloudAuth Demo",
      senderAddress = "noreply@mock-auth.example.invalid",
      subject = "Your verification code: $otp",
      plainTextBody = plainText,
      rawHtmlBody = html,
    )
  }

  private fun buildVerificationLinkEmail(recipientAddress: String): RawIncomingEmail {
    val token = randomHex(12)
    val verifyUrl = "https://auth.example.com/verify?token=$token&source=mock"
    val plainText =
      """
      [SIMULATED MOCK EMAIL — NOT REAL DELIVERY]

      Welcome! Please confirm your email address ($recipientAddress).
      Confirm your email here: $verifyUrl
      """.trimIndent()

    val html =
      """
      <div>
        <p>[Simulated Local Mock Message]</p>
        <h2>Confirm your email address</h2>
        <p>Tap the verification link below to confirm <strong>$recipientAddress</strong>:</p>
        <p><a href="$verifyUrl">Verify Email Address</a></p>
      </div>
      """.trimIndent()

    return RawIncomingEmail(
      senderName = "DevPortal Sandbox",
      senderAddress = "verify@mock-devportal.example.invalid",
      subject = "Confirm your email address",
      plainTextBody = plainText,
      rawHtmlBody = html,
    )
  }

  private fun buildCombinedSecurityEmail(recipientAddress: String): RawIncomingEmail {
    val otp = "G-${100000 + random.nextInt(900000)}"
    val token = randomHex(10)
    val magicLink = "https://accounts.example.org/auth/magic-signin?code=$token"
    val plainText =
      """
      [SIMULATED MOCK EMAIL — NOT REAL DELIVERY]

      Security check for $recipientAddress.
      One-time passcode: $otp
      Or approve directly: $magicLink
      """.trimIndent()

    val html =
      """
      <div>
        <p>[Simulated Local Mock Message]</p>
        <h2>Security Verification</h2>
        <p>One-time passcode for your session:</p>
        <div class="code-box">$otp</div>
        <p>Alternatively, <a href="$magicLink">Sign in with magic link</a>.</p>
      </div>
      """.trimIndent()

    return RawIncomingEmail(
      senderName = "Workspace Guard (Sim)",
      senderAddress = "security@mock-workspace.example.invalid",
      subject = "Security code & sign-in verification",
      plainTextBody = plainText,
      rawHtmlBody = html,
    )
  }

  private fun buildSanitizedHtmlTestEmail(recipientAddress: String): RawIncomingEmail {
    val otp = (1000 + random.nextInt(9000)).toString()
    val activateUrl = "https://newsletter.example.net/activate?id=${randomHex(8)}"
    val plainText =
      """
      [SIMULATED MOCK EMAIL — NOT REAL DELIVERY]

      Hello $recipientAddress,
      Your PIN code: $otp
      Activate subscription: $activateUrl
      """.trimIndent()

    val html =
      """
      <div>
        <script>alert('xss-should-be-stripped');</script>
        <iframe src="https://evil.example.invalid/frame"></iframe>
        <p>[Simulated Local Mock Message — HTML Sanitized]</p>
        <h2 onclick="stealData()">Welcome to Dispatch Weekly</h2>
        <p>Your temporary inbox <strong>$recipientAddress</strong> is working cleanly.</p>
        <p>Quick PIN: <span class="code-box">$otp</span></p>
        <p><a href="$activateUrl" onmouseover="alert(1)">Activate Demo Subscription</a></p>
        <p><a href="javascript:alert('blocked')">Blocked Unsafe Action Test</a></p>
      </div>
      """.trimIndent()

    return RawIncomingEmail(
      senderName = "Dispatch Weekly (Sim)",
      senderAddress = "digest@mock-dispatch.example.invalid",
      subject = "Welcome & HTML Sanitization Test (PIN: $otp)",
      plainTextBody = plainText,
      rawHtmlBody = html,
    )
  }

  private fun randomHex(bytes: Int): String {
    val buf = ByteArray(bytes)
    random.nextBytes(buf)
    return buf.joinToString("") { "%02x".format(it) }
  }
}
