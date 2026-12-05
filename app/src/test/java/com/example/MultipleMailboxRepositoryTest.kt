package com.example

import com.example.data.local.LocalMailboxDataSource
import com.example.data.local.MailboxAddressGenerator
import com.example.data.mock.MockEmailProvider
import com.example.data.repository.LocalTempMailRepository
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.repository.MockEmailScenario
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultipleMailboxRepositoryTest {

  private fun createRepo(timeProvider: FakeTimeProvider = FakeTimeProvider()): LocalTempMailRepository {
    return LocalTempMailRepository(
      dataSource = LocalMailboxDataSource(),
      addressGenerator = MailboxAddressGenerator(),
      emailServiceProvider = MockEmailProvider(),
      timeProvider = timeProvider,
    )
  }

  @Test
  fun `supports multiple isolated mailboxes and switching active mailbox`() = runTest {
    val repo = createRepo()

    val mb1 = repo.generateMailbox().getOrThrow()
    val mb2 = repo.generateMailbox().getOrThrow()

    assertEquals(2, repo.mailboxes.value.size)
    // Latest generated mailbox becomes active
    assertEquals(mb2.id, repo.activeMailboxId.value)

    repo.injectMockEmail(mb1.id, MockEmailScenario.OTP_LOGIN).getOrThrow()
    repo.injectMockEmail(mb2.id, MockEmailScenario.VERIFICATION_LINK).getOrThrow()
    repo.injectMockEmail(mb2.id, MockEmailScenario.HTML_RICH_WELCOME).getOrThrow()

    val mb1Messages = repo.observeMessages(mb1.id).first()
    val mb2Messages = repo.observeMessages(mb2.id).first()

    assertEquals(1, mb1Messages.size)
    assertNotNull(mb1Messages.first().extractedOtp)
    assertEquals(2, mb2Messages.size)
    assertTrue(mb2Messages.any { it.hasVerificationLink })

    repo.selectMailbox(mb1.id)
    assertEquals(mb1.id, repo.activeMailboxId.value)
  }

  @Test
  fun `deleting mailbox purges its messages and updates active selection`() = runTest {
    val repo = createRepo()

    val mb1 = repo.generateMailbox().getOrThrow()
    val mb2 = repo.generateMailbox().getOrThrow()
    val injected = repo.injectMockEmail(mb2.id, MockEmailScenario.OTP_LOGIN).getOrThrow()

    repo.deleteMailbox(mb2.id)

    assertEquals(1, repo.mailboxes.value.size)
    assertEquals(mb1.id, repo.activeMailboxId.value)
    assertTrue(repo.observeMessages(mb2.id).first().isEmpty())
    assertNull(repo.getEmailById(injected.id))
  }

  @Test
  fun `clearExpiredMailboxes removes only expired sessions`() = runTest {
    val timeProvider = FakeTimeProvider(1_700_000_000_000L)
    val repo = createRepo(timeProvider)

    val expiredMailbox = repo.generateMailbox().getOrThrow()
    timeProvider.currentTime += MAILBOX_TTL_MILLIS + 1_000L
    val activeMailbox = repo.generateMailbox().getOrThrow()

    val removedCount = repo.clearExpiredMailboxes()

    assertEquals(1, removedCount)
    assertEquals(listOf(activeMailbox.id), repo.mailboxes.value.map { it.id })
    assertTrue(repo.observeMessages(expiredMailbox.id).first().isEmpty())
  }
}
