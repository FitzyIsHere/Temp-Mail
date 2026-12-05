package com.example.domain.model

data class EmailMessage(
  val id: String,
  val mailboxId: String,
  val senderName: String,
  val senderAddress: String,
  val subject: String,
  val plainTextBody: String,
  val sanitizedHtmlBody: String,
  val receivedAtMillis: Long,
  val isRead: Boolean = false,
  val extractedOtp: String? = null,
  val verificationLinks: List<VerificationLink> = emptyList(),
  val isMockData: Boolean = true,
  val providerType: ProviderType = if (isMockData) ProviderType.MOCK else ProviderType.MAIL_TM,
  val remoteId: String? = null,
  val intro: String = "",
  val hasLoadedFullBody: Boolean = true,
) {
  val hasVerificationLink: Boolean
    get() = verificationLinks.any { it.isSafeToOpen }
}
