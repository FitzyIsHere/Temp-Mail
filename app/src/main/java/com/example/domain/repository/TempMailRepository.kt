package com.example.domain.repository

import com.example.domain.model.ConnectionState
import com.example.domain.model.EmailMessage
import com.example.domain.model.Mailbox
import com.example.domain.model.ProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class MockEmailScenario(val displayName: String, val description: String) {
  OTP_LOGIN("2FA Login Code", "6-digit numeric OTP from a cloud service"),
  VERIFICATION_LINK("Account Verification Link", "HTTPS confirmation link with button & URL"),
  SECURITY_ALERT_COMBINED("Combined OTP + Magic Link", "Alphanumeric code and HTTPS sign-in link"),
  HTML_RICH_WELCOME("Sanitized HTML Email", "Formatted HTML email with stripped script tags"),
  RANDOM("Random Mock Email", "Varied simulated message for general testing"),
}

data class SessionRestoreSummary(
  val restoredCount: Int,
  val activeMailboxId: String?,
  val purgedExpiredCount: Int,
  val purgedInvalidCredentialCount: Int,
)

data class IncomingMessagesArrival(
  val mailbox: Mailbox,
  val messages: List<EmailMessage>,
)

interface TempMailRepository {
  val mailboxes: StateFlow<List<Mailbox>>
  val activeMailboxId: StateFlow<String?>
  val isRefreshing: StateFlow<Boolean>
  val lastRefreshedAtMillis: StateFlow<Long?>
  val connectionState: StateFlow<ConnectionState>
  val lastErrorMessage: StateFlow<String?>
  val activeProviderType: StateFlow<ProviderType>
  val incomingMessagesArrivals: Flow<IncomingMessagesArrival>

  fun observeMessages(mailboxId: String): Flow<List<EmailMessage>>

  fun observeMessageCounts(): Flow<Map<String, Int>>

  fun observeUnreadCounts(): Flow<Map<String, Int>>

  fun setProviderType(providerType: ProviderType)

  fun clearError()

  suspend fun restorePersistedSessions(): SessionRestoreSummary

  suspend fun generateMailbox(): Result<Mailbox>

  suspend fun selectMailbox(mailboxId: String)

  suspend fun deleteMailbox(mailboxId: String)

  suspend fun clearExpiredMailboxes(): Int

  suspend fun refreshInbox(mailboxId: String): Result<Int>

  suspend fun loadFullMessage(emailId: String): Result<EmailMessage>

  suspend fun deleteMessage(emailId: String): Result<Unit>

  suspend fun injectMockEmail(
    mailboxId: String,
    scenario: MockEmailScenario = MockEmailScenario.RANDOM,
  ): Result<EmailMessage>

  suspend fun injectCustomMockEmail(
    mailboxId: String,
    senderName: String,
    senderAddress: String,
    subject: String,
    plainTextBody: String,
    htmlBody: String = "",
  ): Result<EmailMessage>

  suspend fun markAsRead(emailId: String)

  suspend fun getEmailById(emailId: String): EmailMessage?

  fun purgeExpiredSensitiveContent()
}
