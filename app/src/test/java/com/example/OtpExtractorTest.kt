package com.example

import com.example.domain.parser.OtpExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpExtractorTest {

  @Test
  fun `extracts 6 digit numeric otp with verification keyword`() {
    val otp =
      OtpExtractor.extract(
        subject = "Sign-in request",
        plainText = "Hello, your verification code is 492817. Do not share it.",
      )
    assertEquals("492817", otp)
  }

  @Test
  fun `extracts 4 digit pin from subject or body`() {
    val otp =
      OtpExtractor.extract(
        subject = "Your PIN: 7391",
        plainText = "Use this code within 10 minutes.",
      )
    assertEquals("7391", otp)
  }

  @Test
  fun `extracts hyphenated security code like G-482910`() {
    val otp =
      OtpExtractor.extract(
        subject = "Security alert",
        plainText = "One-time passcode: G-482910",
      )
    assertEquals("G-482910", otp)
  }

  @Test
  fun `extracts alphanumeric verification code`() {
    val otp =
      OtpExtractor.extract(
        subject = "Confirm access",
        plainText = "Enter OTP: A7K9M2 to verify your login.",
      )
    assertEquals("A7K9M2", otp)
  }

  @Test
  fun `extracts code appearing before keyword`() {
    val otp =
      OtpExtractor.extract(
        subject = "Login",
        plainText = "839201 is your verification code for ExampleApp.",
      )
    assertEquals("839201", otp)
  }

  @Test
  fun `ignores years and digits inside urls when no otp exists`() {
    val otp =
      OtpExtractor.extract(
        subject = "Welcome to 2026 Release",
        plainText =
          "Thanks for joining! Visit https://example.com/verify/987654 to explore our 2026 roadmap.",
      )
    assertNull(otp)
  }
}
