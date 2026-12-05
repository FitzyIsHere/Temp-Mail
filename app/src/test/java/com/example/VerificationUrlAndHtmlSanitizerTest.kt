package com.example

import com.example.domain.parser.HtmlSanitizer
import com.example.domain.parser.UrlValidator
import com.example.domain.parser.VerificationUrlDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationUrlAndHtmlSanitizerTest {

  @Test
  fun `detects valid https verification url from plaintext`() {
    val links =
      VerificationUrlDetector.detect(
        plainText =
          "Confirm your account here: https://accounts.example.com/verify?token=abc123. Unsubscribe: https://accounts.example.com/unsubscribe",
      )

    assertEquals(1, links.size)
    assertEquals("https://accounts.example.com/verify?token=abc123", links.first().url)
    assertEquals("accounts.example.com", links.first().host)
    assertTrue(links.first().isSafeToOpen)
  }

  @Test
  fun `detects verification anchor link from html and extracts label`() {
    val html =
      """
      <p>Welcome!</p>
      <a href="https://portal.example.org/auth/confirm?id=xyz">Confirm Email Address</a>
      <a href="https://portal.example.org/privacy">Privacy Policy</a>
      """.trimIndent()

    val links = VerificationUrlDetector.detect(plainText = "", htmlBody = html)

    assertEquals(1, links.size)
    assertEquals("Confirm Email Address", links.first().label)
    assertTrue(links.first().isSafeToOpen)
  }

  @Test
  fun `url validator rejects insecure http javascript data and embedded credentials`() {
    val httpLink = UrlValidator.validate("http://example.com/verify?token=1")
    val jsLink = UrlValidator.validate("javascript:alert(1)")
    val dataLink = UrlValidator.validate("data:text/html,<script>alert(1)</script>")
    val phishLink = UrlValidator.validate("https://user:pass@evil.example.com/verify")

    assertFalse(httpLink.isSafeToOpen)
    assertFalse(jsLink.isSafeToOpen)
    assertFalse(dataLink.isSafeToOpen)
    assertFalse(phishLink.isSafeToOpen)
  }

  @Test
  fun `html sanitizer strips script iframe event handlers and javascript hrefs`() {
    val dirtyHtml =
      """
      <div>
        <script>alert('xss')</script>
        <iframe src="https://evil.example/embed"></iframe>
        <p onclick="steal()">Hello <strong onerror="bad()">World</strong></p>
        <a href="javascript:alert(1)">Bad</a>
        <a href="https://safe.example.com/verify?t=1">Verify</a>
      </div>
      """.trimIndent()

    val clean = HtmlSanitizer.sanitize(dirtyHtml)

    assertFalse(clean.contains("<script", ignoreCase = true))
    assertFalse(clean.contains("<iframe", ignoreCase = true))
    assertFalse(clean.contains("onclick", ignoreCase = true))
    assertFalse(clean.contains("onerror", ignoreCase = true))
    assertFalse(clean.contains("javascript:", ignoreCase = true))
    assertTrue(clean.contains("href=\"#blocked\""))
    assertTrue(clean.contains("https://safe.example.com/verify?t=1"))
  }

  @Test
  fun `mailto content file intent and unknown schemes are consistently blocked across sanitizer and validator`() {
    val htmlWithMailtoAndContent =
      """
      <div>
        <a href="mailto:support@example.com">Email Support</a>
        <a href="content://com.example.provider/secret">Local Provider</a>
        <a href="file:///etc/passwd">Local File</a>
        <a href="intent://scan/#Intent;scheme=zxing;end">Intent</a>
        <a href="https://accounts.example.com/confirm">Valid HTTPS</a>
      </div>
      """.trimIndent()

    val clean = HtmlSanitizer.sanitize(htmlWithMailtoAndContent)
    assertFalse(clean.contains("mailto:", ignoreCase = true))
    assertFalse(clean.contains("content://", ignoreCase = true))
    assertFalse(clean.contains("file://", ignoreCase = true))
    assertFalse(clean.contains("intent://", ignoreCase = true))
    assertTrue(clean.contains("https://accounts.example.com/confirm"))

    val mailtoResult = UrlValidator.validate("mailto:support@example.com")
    val contentResult = UrlValidator.validate("content://com.example.provider/secret")
    val fileResult = UrlValidator.validate("file:///etc/passwd")
    val intentResult = UrlValidator.validate("intent://scan/#Intent;scheme=zxing;end")
    val customResult = UrlValidator.validate("myapp://callback?token=123")

    assertFalse(mailtoResult.isSafeToOpen)
    assertTrue(mailtoResult.rejectionReason.orEmpty().contains("mailto", ignoreCase = true))
    assertFalse(contentResult.isSafeToOpen)
    assertFalse(fileResult.isSafeToOpen)
    assertFalse(intentResult.isSafeToOpen)
    assertFalse(customResult.isSafeToOpen)
  }
}
