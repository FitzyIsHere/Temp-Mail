package com.example.domain.parser

object OtpExtractor {

  private val htmlTagRegex = Regex("<[^>]+>")
  private val urlRegex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
  private val yearRange = 1900..2099

  private val keywordBeforeCodeRegex =
    Regex(
      """(?i)\b(?:verification\s+code|verify\s+code|security\s+code|login\s+code|auth(?:entication)?\s+code|confirmation\s+code|one[- ]time\s+(?:password|passcode|code)|passcode|otp|2fa(?:\s+code)?|pin(?:\s+code)?|kode(?:\s+verifikasi)?)\b[^A-Za-z0-9\n]{0,12}(?:(?:is|are|:|=)\s*)?([A-Z]-\d{4,8}|(?=[A-Z0-9]{5,8}\b)(?=.*\d)(?=.*[A-Z])[A-Z0-9]{5,8}|\d{4,8})\b"""
    )

  private val codeBeforeKeywordRegex =
    Regex(
      """(?i)\b(\d{4,8}|[A-Z]-\d{4,8})\b\s+(?:is|as)\s+(?:your|the)\s+(?:verification|security|login|one[- ]time|otp|2fa|confirmation|auth(?:entication)?)\s+(?:code|pin|passcode|otp)\b"""
    )

  private val standaloneCodeLineRegex =
    Regex("""(?m)^\s*([A-Z]-\d{4,8}|\d{5,8})\s*$""")

  fun extract(subject: String, plainText: String, htmlBody: String = ""): String? {
    val strippedHtml = htmlBody.replace(htmlTagRegex, " ")
    val combinedRaw = "$subject\n$plainText\n$strippedHtml"
    val sanitizedForScan = combinedRaw.replace(urlRegex, " ")

    keywordBeforeCodeRegex.find(sanitizedForScan)?.let { match ->
      val candidate = match.groupValues[1].trim()
      if (isValidCandidate(candidate, strongAnchor = true)) return candidate
    }

    codeBeforeKeywordRegex.find(sanitizedForScan)?.let { match ->
      val candidate = match.groupValues[1].trim()
      if (isValidCandidate(candidate, strongAnchor = true)) return candidate
    }

    // Fallback: only match standalone 5-8 digit lines if message context mentions verification/code
    val hasContextKeyword =
      Regex("""(?i)\b(code|otp|verify|verification|passcode|login|2fa|confirm)\b""")
        .containsMatchIn(sanitizedForScan)
    if (hasContextKeyword) {
      standaloneCodeLineRegex.find(sanitizedForScan)?.let { match ->
        val candidate = match.groupValues[1].trim()
        if (isValidCandidate(candidate, strongAnchor = false)) return candidate
      }
    }

    return null
  }

  private fun isValidCandidate(candidate: String, strongAnchor: Boolean): Boolean {
    if (candidate.isBlank()) return false
    val numericOnly = candidate.toIntOrNull()
    if (!strongAnchor && numericOnly != null && numericOnly in yearRange) {
      return false
    }
    return true
  }
}
