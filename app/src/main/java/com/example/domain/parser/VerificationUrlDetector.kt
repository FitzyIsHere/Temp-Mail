package com.example.domain.parser

import com.example.domain.model.VerificationLink
import java.net.URI

object UrlValidator {

  fun validate(rawUrl: String, label: String = "Verification Link"): VerificationLink {
    val cleaned = rawUrl.trim().trimEnd('.', ',', ';', ')', ']', '"', '\'')
    if (cleaned.isEmpty()) {
      return VerificationLink(
        url = rawUrl,
        host = "",
        label = label,
        isSafeToOpen = false,
        rejectionReason = "URL is empty",
      )
    }

    val uri =
      try {
        URI(cleaned)
      } catch (_: Exception) {
        return VerificationLink(
          url = cleaned,
          host = "",
          label = label,
          isSafeToOpen = false,
          rejectionReason = "Malformed URL syntax",
        )
      }

    val scheme = uri.scheme?.lowercase()
    if (scheme != "https") {
      val reason =
        when (scheme) {
          "http" -> "Insecure HTTP scheme is blocked; only HTTPS links are allowed"
          "mailto" -> "Email links (mailto:) are intentionally blocked to protect your anonymity; only HTTPS links are allowed"
          "javascript",
          "data",
          "file",
          "content",
          "vbscript",
          "intent" -> "Dangerous '$scheme:' URI scheme blocked"
          null -> "Missing URL scheme"
          else -> "Unsupported '$scheme:' scheme"
        }
      return VerificationLink(
        url = cleaned,
        host = uri.host.orEmpty(),
        label = label,
        isSafeToOpen = false,
        rejectionReason = reason,
      )
    }

    if (!uri.userInfo.isNullOrBlank()) {
      return VerificationLink(
        url = cleaned,
        host = uri.host.orEmpty(),
        label = label,
        isSafeToOpen = false,
        rejectionReason = "Embedded credentials in URL are not permitted",
      )
    }

    val host = uri.host?.lowercase().orEmpty()
    if (host.isBlank() || !host.contains('.')) {
      return VerificationLink(
        url = cleaned,
        host = host,
        label = label,
        isSafeToOpen = false,
        rejectionReason = "Invalid or missing destination domain",
      )
    }

    return VerificationLink(
      url = cleaned,
      host = host,
      label = label.ifBlank { host },
      isSafeToOpen = true,
      rejectionReason = null,
    )
  }
}

object VerificationUrlDetector {

  private val anchorRegex =
    Regex("""<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val htmlTagRegex = Regex("<[^>]+>")
  private val plainUrlRegex =
    Regex("""\b(?:https?|javascript|data|file|intent):[^\s<>"'()]+""", RegexOption.IGNORE_CASE)

  private val verificationKeywords =
    listOf(
      "verify",
      "verification",
      "confirm",
      "activate",
      "activation",
      "auth",
      "token",
      "magic",
      "signin",
      "sign-in",
      "login",
      "reset",
      "validate",
      "approve",
      "accept",
    )

  private val excludedKeywords =
    listOf("unsubscribe", "opt-out", "optout", "privacy", "terms", "preferences")

  fun detect(plainText: String, htmlBody: String = ""): List<VerificationLink> {
    val candidates = linkedMapOf<String, String>()

    anchorRegex.findAll(htmlBody).forEach { match ->
      val href = match.groupValues[1].trim()
      val innerText = match.groupValues[2].replace(htmlTagRegex, " ").replace(Regex("\\s+"), " ").trim()
      if (href.isNotEmpty() && isVerificationCandidate(href, innerText)) {
        candidates.putIfAbsent(href, innerText.ifBlank { inferLabel(href) })
      }
    }

    plainUrlRegex.findAll(plainText).forEach { match ->
      val url = match.value.trim().trimEnd('.', ',', ';', ')', ']')
      if (url.isNotEmpty() && isVerificationCandidate(url, "")) {
        candidates.putIfAbsent(url, inferLabel(url))
      }
    }

    return candidates.entries
      .map { (url, label) -> UrlValidator.validate(url, label) }
      .sortedByDescending { it.isSafeToOpen }
  }

  private fun isVerificationCandidate(url: String, anchorText: String): Boolean {
    val lowerUrl = url.lowercase()
    val lowerText = anchorText.lowercase()
    if (excludedKeywords.any { lowerUrl.contains(it) || lowerText.contains(it) }) {
      return false
    }
    if (lowerUrl.startsWith("javascript:") || lowerUrl.startsWith("data:") || lowerUrl.startsWith("file:")) {
      return verificationKeywords.any { lowerText.contains(it) || lowerUrl.contains(it) } ||
        lowerText.isNotBlank()
    }
    return verificationKeywords.any { lowerUrl.contains(it) || lowerText.contains(it) }
  }

  private fun inferLabel(url: String): String {
    val lower = url.lowercase()
    return when {
      lower.contains("reset") -> "Reset Password Link"
      lower.contains("activate") -> "Activate Account"
      lower.contains("confirm") -> "Confirm Email"
      lower.contains("magic") || lower.contains("signin") || lower.contains("login") ->
        "Sign-In Verification"
      else -> "Verify Email Link"
    }
  }
}
