package com.example.domain.model

const val MAILBOX_TTL_MILLIS: Long = 30L * 60L * 1000L

/**
 * Public domain representation of a temporary mailbox session.
 * Intentionally omits passwords and access tokens so credentials never leak to UI or logs.
 */
data class Mailbox(
  val id: String,
  val address: String,
  val createdAtMillis: Long,
  val expiresAtMillis: Long,
  val isMock: Boolean = true,
  val providerType: ProviderType = if (isMock) ProviderType.MOCK else ProviderType.MAIL_TM,
) {
  fun isExpired(nowMillis: Long): Boolean = nowMillis >= expiresAtMillis

  fun remainingMillis(nowMillis: Long): Long = (expiresAtMillis - nowMillis).coerceAtLeast(0L)

  fun progressFraction(nowMillis: Long): Float {
    val total = (expiresAtMillis - createdAtMillis).coerceAtLeast(1L)
    return (remainingMillis(nowMillis).toFloat() / total.toFloat()).coerceIn(0f, 1f)
  }
}
