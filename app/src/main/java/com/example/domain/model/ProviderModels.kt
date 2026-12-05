package com.example.domain.model

enum class ProviderType(val displayName: String) {
  MAIL_TM("Mail.tm"),
  MOCK("Local Mock"),
}

enum class ConnectionState(val label: String) {
  CONNECTING("Connecting"),
  CONNECTED("Connected"),
  OFFLINE("Offline"),
  AUTH_EXPIRED("Authentication expired"),
  PROVIDER_UNAVAILABLE("Provider unavailable"),
  RATE_LIMITED("Rate limited"),
  LOCAL_MOCK("Local Simulation"),
}

sealed class ProviderException(message: String) : Exception(message) {
  class OfflineException(
    message: String = "No internet connection. Check your network and retry.",
  ) : ProviderException(message)

  class RateLimitedException(
    val retryAfterSeconds: Int? = null,
    message: String =
      if (retryAfterSeconds != null) {
        "Rate limit reached. Try again in ${retryAfterSeconds}s."
      } else {
        "Rate limit reached. Please wait a moment before refreshing."
      },
  ) : ProviderException(message)

  class AuthenticationExpiredException(
    message: String = "Mailbox authentication expired. Generate a new mailbox to continue.",
  ) : ProviderException(message)

  class ProviderUnavailableException(
    val httpCode: Int? = null,
    message: String =
      if (httpCode != null) {
        "Email provider temporarily unavailable (HTTP $httpCode)."
      } else {
        "Email provider temporarily unavailable."
      },
  ) : ProviderException(message)

  class ValidationException(
    val detail: String,
    message: String = detail,
  ) : ProviderException(message)

  class MailboxExpiredException(
    message: String = "This mailbox has expired after 30 minutes.",
  ) : ProviderException(message)
}
