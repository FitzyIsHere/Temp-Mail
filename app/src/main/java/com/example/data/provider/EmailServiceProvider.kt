package com.example.data.provider

import com.example.domain.model.ProviderType

data class CreatedMailboxResult(
  val address: String,
  val remoteAccountId: String?,
  val password: String?,
  val accessToken: String?,
  val isMock: Boolean,
) {
  override fun toString(): String {
    return "CreatedMailboxResult(address=$address, remoteAccountId=$remoteAccountId, password=[REDACTED], accessToken=[REDACTED], isMock=$isMock)"
  }
}

data class ProviderMessageSummary(
  val remoteId: String,
  val senderName: String,
  val senderAddress: String,
  val subject: String,
  val intro: String,
  val receivedAtMillis: Long,
  val isRead: Boolean,
  val isMockData: Boolean,
)

data class ProviderMessageDetail(
  val remoteId: String,
  val senderName: String,
  val senderAddress: String,
  val subject: String,
  val plainTextBody: String,
  val rawHtmlBody: String,
  val receivedAtMillis: Long,
  val isRead: Boolean,
  val isMockData: Boolean,
)

/**
 * Provider abstraction decoupling repository and domain logic from specific email backends
 * (Mail.tm REST API vs local MockEmailProvider).
 */
interface EmailServiceProvider {
  val providerType: ProviderType

  suspend fun createMailbox(existingAddresses: Set<String>): CreatedMailboxResult

  suspend fun authenticate(address: String, password: String): String

  suspend fun fetchMessages(accessToken: String): List<ProviderMessageSummary>

  suspend fun fetchMessageDetail(accessToken: String, messageId: String): ProviderMessageDetail

  suspend fun markMessageAsRead(accessToken: String, messageId: String)

  suspend fun deleteMessage(accessToken: String, messageId: String)

  suspend fun deleteMailbox(accessToken: String, remoteAccountId: String)
}
