package com.example

import com.example.data.local.SystemTimeProvider
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.remote.mailtm.MailTmEmailProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Optional live Mail.tm API smoke test.
 * Never runs during standard deterministic unit test execution unless -DrunLiveMailTmTest=true is set.
 */
class LiveMailTmSmokeTest {

  @Test
  fun `live MailTm domain discovery account creation auth message list and account deletion`() =
    runTest {
      assumeTrue(
        "Live Mail.tm test skipped unless RUN_LIVE_MAILTM_TEST=true",
        System.getenv("RUN_LIVE_MAILTM_TEST") == "true",
      )

      val api = MailTmApiFactory.createService()
      val provider = MailTmEmailProvider(api = api, timeProvider = SystemTimeProvider())

      val created = provider.createMailbox(emptySet())
      assertTrue(created.address.contains("@"))
      assertFalse(created.accessToken.isNullOrBlank())
      assertFalse(created.remoteAccountId.isNullOrBlank())

      val token = created.accessToken!!
      val messages = provider.fetchMessages(token)
      // Freshly created mailbox should start with 0 messages
      assertTrue(messages.isEmpty())

      // Clean up test account on Mail.tm
      provider.deleteMailbox(token, created.remoteAccountId!!)
    }
}
