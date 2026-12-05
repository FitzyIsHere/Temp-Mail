package com.example

import com.example.data.local.LocalMailboxDataSource
import com.example.data.local.LocalMailboxRecord
import com.example.data.local.MailboxAddressGenerator
import com.example.data.local.TimeProvider
import com.example.data.mock.MockEmailProvider
import com.example.data.repository.LocalTempMailRepository
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.Mailbox
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeTimeProvider(var currentTime: Long = 1_700_000_000_000L) : TimeProvider {
  override fun nowMillis(): Long = currentTime
}

class MailboxGenerationAndExpirationTest {

  @Test
  fun `mailbox generation creates unique mock address with exact 30 minute expiration`() = runTest {
    val timeProvider = FakeTimeProvider(1_700_000_000_000L)
    val dataSource = LocalMailboxDataSource()
    val repo =
      LocalTempMailRepository(
        dataSource = dataSource,
        addressGenerator = MailboxAddressGenerator(),
        emailServiceProvider = MockEmailProvider(),
        timeProvider = timeProvider,
      )

    val first = repo.generateMailbox().getOrThrow()
    val second = repo.generateMailbox().getOrThrow()

    assertNotEquals(first.id, second.id)
    assertNotEquals(first.address, second.address)
    assertTrue(first.isMock)
    assertTrue(first.address.contains("@"))
    assertEquals(30L * 60L * 1000L, MAILBOX_TTL_MILLIS)
    assertEquals(first.createdAtMillis + MAILBOX_TTL_MILLIS, first.expiresAtMillis)
    assertEquals(MAILBOX_TTL_MILLIS, first.remainingMillis(timeProvider.nowMillis()))
  }

  @Test
  fun `mailbox access token is never exposed in domain model or record toString`() = runTest {
    val generator = MailboxAddressGenerator()
    val secretToken = "secret_token_should_never_leak_12345"
    val mailbox =
      Mailbox(
        id = "mb-1",
        address = generator.generateAddress(),
        createdAtMillis = 1000L,
        expiresAtMillis = 1000L + MAILBOX_TTL_MILLIS,
      )
    val record = LocalMailboxRecord(mailbox = mailbox, accessToken = secretToken)

    assertFalse(mailbox.toString().contains(secretToken))
    assertFalse(record.toString().contains(secretToken))
    assertTrue(record.toString().contains("[REDACTED]"))
  }

  @Test
  fun `expiration boundary transitions accurately at exactly 30 minutes`() {
    val created = 1_000_000L
    val mailbox =
      Mailbox(
        id = "mb-exp",
        address = "test.abc@mock.tempmail.local",
        createdAtMillis = created,
        expiresAtMillis = created + MAILBOX_TTL_MILLIS,
      )

    // 1 millisecond before 30 minutes
    val justBefore = created + MAILBOX_TTL_MILLIS - 1L
    assertFalse(mailbox.isExpired(justBefore))
    assertEquals(1L, mailbox.remainingMillis(justBefore))
    assertTrue(mailbox.progressFraction(justBefore) > 0f)

    // Exactly at 30 minutes
    val exactExpiry = created + MAILBOX_TTL_MILLIS
    assertTrue(mailbox.isExpired(exactExpiry))
    assertEquals(0L, mailbox.remainingMillis(exactExpiry))
    assertEquals(0f, mailbox.progressFraction(exactExpiry), 0.0001f)

    // After 30 minutes
    val afterExpiry = exactExpiry + 60_000L
    assertTrue(mailbox.isExpired(afterExpiry))
    assertEquals(0L, mailbox.remainingMillis(afterExpiry))
  }

  @Test
  fun `expired mailbox rejects inbox refresh and scrubs internal token`() = runTest {
    val timeProvider = FakeTimeProvider(1_700_000_000_000L)
    val dataSource = LocalMailboxDataSource()
    val repo =
      LocalTempMailRepository(
        dataSource = dataSource,
        addressGenerator = MailboxAddressGenerator(),
        emailServiceProvider = MockEmailProvider(),
        timeProvider = timeProvider,
      )

    val mailbox = repo.generateMailbox().getOrThrow()
    assertTrue(dataSource.hasNonBlankTokenForTesting(mailbox.id))

    // Advance time by 30 minutes
    timeProvider.currentTime += MAILBOX_TTL_MILLIS

    val refreshResult = repo.refreshInbox(mailbox.id)
    assertTrue(refreshResult.isFailure)
    assertFalse(dataSource.hasNonBlankTokenForTesting(mailbox.id))
  }
}
