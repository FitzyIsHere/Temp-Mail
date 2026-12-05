package com.example.data.local

import java.security.SecureRandom

class MailboxAddressGenerator(
  private val random: SecureRandom = SecureRandom(),
) {
  private val prefixes =
    listOf(
      "amber",
      "atlas",
      "breeze",
      "cedar",
      "cipher",
      "cobalt",
      "delta",
      "echo",
      "ember",
      "frost",
      "harbor",
      "iris",
      "lumen",
      "maple",
      "nova",
      "orbit",
      "pulse",
      "quartz",
      "river",
      "zephyr",
    )

  private val mockDomains =
    listOf(
      "mock.tempmail.local",
      "sim.tempmail.dev",
      "sandbox.tempmail.invalid",
    )

  private val alphaNum = "abcdefghijklmnopqrstuvwxyz0123456789"
  private val tokenChars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

  fun generateAddress(existingAddresses: Set<String> = emptySet()): String {
    repeat(20) {
      val prefix = prefixes[random.nextInt(prefixes.size)]
      val suffix = buildString(5) {
        repeat(5) { append(alphaNum[random.nextInt(alphaNum.length)]) }
      }
      val domain = mockDomains[random.nextInt(mockDomains.size)]
      val candidate = "$prefix.$suffix@$domain"
      if (candidate !in existingAddresses) {
        return candidate
      }
    }
    val fallbackToken = buildString(8) {
      repeat(8) { append(alphaNum[random.nextInt(alphaNum.length)]) }
    }
    return "temp.$fallbackToken@${mockDomains.first()}"
  }

  /**
   * Generates an internal session token that stays strictly inside LocalMailboxRecord
   * and is never exposed in domain or UI models.
   */
  fun generateInternalAccessToken(): String {
    return buildString(32) {
      repeat(32) { append(tokenChars[random.nextInt(tokenChars.length)]) }
    }
  }
}
