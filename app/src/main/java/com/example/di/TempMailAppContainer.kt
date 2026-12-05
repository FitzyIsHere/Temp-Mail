package com.example.di

import android.content.Context
import com.example.BuildConfig
import com.example.data.local.LocalMailboxDataSource
import com.example.data.local.MailboxAddressGenerator
import com.example.data.local.SystemTimeProvider
import com.example.data.local.TimeProvider
import com.example.data.local.db.TempMailDatabase
import com.example.data.mock.MockEmailProvider
import com.example.data.network.AndroidNetworkStatusProvider
import com.example.data.network.NetworkStatusProvider
import com.example.data.notifications.NotificationPreferencesStore
import com.example.data.notifications.SharedPreferencesNotificationPreferencesStore
import com.example.data.remote.mailtm.MailTmApiFactory
import com.example.data.remote.mailtm.MailTmApiService
import com.example.data.remote.mailtm.MailTmEmailProvider
import com.example.data.repository.LocalTempMailRepository
import com.example.data.security.AndroidKeystoreCredentialStore
import com.example.data.security.CredentialStore
import com.example.domain.model.ConnectionState
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderType
import com.example.domain.repository.TempMailRepository
import com.example.notifications.AndroidEmailNotificationDispatcher
import com.example.notifications.EmailNotificationDispatcher
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class TempMailAppContainer(
  context: Context,
  val isDebugBuild: Boolean = BuildConfig.DEBUG,
  val timeProvider: TimeProvider = SystemTimeProvider(),
  database: TempMailDatabase = TempMailDatabase.getInstance(context),
  mailTmApiService: MailTmApiService = MailTmApiFactory.createService(),
  credentialStore: CredentialStore = AndroidKeystoreCredentialStore(context),
  private val networkStatusProvider: NetworkStatusProvider = AndroidNetworkStatusProvider(context),
  private val notificationPreferencesStore: NotificationPreferencesStore =
    SharedPreferencesNotificationPreferencesStore(context),
  private val notificationDispatcher: EmailNotificationDispatcher =
    AndroidEmailNotificationDispatcher(context, notificationPreferencesStore),
  autoStart: Boolean = true,
) {

  companion object {
    const val FOREGROUND_POLL_INTERVAL_SECONDS = 15
    const val RATE_LIMIT_BACKOFF_SECONDS = 30
    const val MAX_AUTO_POLL_BACKOFF_SECONDS = 120
  }

  private val dataSource =
    LocalMailboxDataSource(
      mailboxDao = database.mailboxDao(),
      emailMessageDao = database.emailMessageDao(),
    )
  private val addressGenerator = MailboxAddressGenerator()
  private val mockEmailProvider = MockEmailProvider(addressGenerator, timeProvider)
  private val mailTmProvider =
    MailTmEmailProvider(
      api = mailTmApiService,
      timeProvider = timeProvider,
    )

  val repository: TempMailRepository =
    LocalTempMailRepository(
      dataSource = dataSource,
      addressGenerator = addressGenerator,
      mockProvider = mockEmailProvider,
      mailTmProvider = mailTmProvider,
      credentialStore = credentialStore,
      timeProvider = timeProvider,
      initialProviderType = ProviderType.MAIL_TM,
      allowMockProvider = isDebugBuild,
    )

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val consecutiveAutoPollFailures = AtomicInteger(0)

  @Volatile private var activeAutoPollJob: Job? = null

  private val _tickerNowMillis = MutableStateFlow(timeProvider.nowMillis())
  val tickerNowMillis: StateFlow<Long> = _tickerNowMillis.asStateFlow()

  private val _autoRefreshEnabled = MutableStateFlow(true)
  val autoRefreshEnabled: StateFlow<Boolean> = _autoRefreshEnabled.asStateFlow()

  private val _autoRefreshCountdownSeconds = MutableStateFlow(FOREGROUND_POLL_INTERVAL_SECONDS)
  val autoRefreshCountdownSeconds: StateFlow<Int> = _autoRefreshCountdownSeconds.asStateFlow()

  private val _currentPollIntervalSeconds = MutableStateFlow(FOREGROUND_POLL_INTERVAL_SECONDS)
  val currentPollIntervalSeconds: StateFlow<Int> = _currentPollIntervalSeconds.asStateFlow()

  private val _isAppInForeground = MutableStateFlow(true)

  val notificationsEnabled: StateFlow<Boolean> = notificationPreferencesStore.notificationsEnabled

  init {
    startIncomingNotificationObserver()
    if (autoStart) {
      startInitialMailboxSession()
      startForegroundSessionTicker()
    }
  }

  fun setAppForeground(inForeground: Boolean) {
    val wasBackground = !_isAppInForeground.value
    _isAppInForeground.value = inForeground
    if (!inForeground) {
      cancelPendingAutoPoll()
      return
    }
    val now = maxOf(_tickerNowMillis.value, timeProvider.nowMillis())
    if (now != _tickerNowMillis.value) {
      _tickerNowMillis.value = now
    }
    repository.purgeExpiredSensitiveContent()
    if (wasBackground) {
      resetAutoRefreshCountdown(resetBackoff = true)
    }
  }

  fun setAutoRefreshEnabled(enabled: Boolean) {
    _autoRefreshEnabled.value = enabled
    if (!enabled) {
      cancelPendingAutoPoll()
    } else {
      resetAutoRefreshCountdown(resetBackoff = true)
    }
  }

  fun setNotificationsEnabled(enabled: Boolean) {
    notificationPreferencesStore.setNotificationsEnabled(enabled)
  }

  fun hasNotificationPermission(): Boolean = notificationDispatcher.hasNotificationPermission()

  fun cancelPendingAutoPoll() {
    activeAutoPollJob?.cancel()
    activeAutoPollJob = null
  }

  fun resetAutoRefreshCountdown(resetBackoff: Boolean = true) {
    if (resetBackoff) {
      consecutiveAutoPollFailures.set(0)
    }
    val nextInterval = computeNextPollIntervalSeconds()
    _currentPollIntervalSeconds.value = nextInterval
    _autoRefreshCountdownSeconds.value = nextInterval
  }

  internal fun startForegroundTickerForTesting() {
    startForegroundSessionTicker()
  }

  internal suspend fun performAutoPollStep(mailboxId: String): Int {
    if (!networkStatusProvider.isOnline()) {
      consecutiveAutoPollFailures.incrementAndGet()
      resetAutoRefreshCountdown(resetBackoff = false)
      return _autoRefreshCountdownSeconds.value
    }

    val result = repository.refreshInbox(mailboxId)
    if (result.isSuccess) {
      consecutiveAutoPollFailures.set(0)
    } else {
      val failure = result.exceptionOrNull()
      if (failure is ProviderException.RateLimitedException) {
        consecutiveAutoPollFailures.set(0)
        val retryAfter =
          (failure.retryAfterSeconds ?: RATE_LIMIT_BACKOFF_SECONDS)
            .coerceIn(RATE_LIMIT_BACKOFF_SECONDS, MAX_AUTO_POLL_BACKOFF_SECONDS)
        _currentPollIntervalSeconds.value = retryAfter
        _autoRefreshCountdownSeconds.value = retryAfter
        return retryAfter
      }
      consecutiveAutoPollFailures.incrementAndGet()
    }
    resetAutoRefreshCountdown(resetBackoff = false)
    return _autoRefreshCountdownSeconds.value
  }

  private fun computeNextPollIntervalSeconds(): Int {
    if (repository.connectionState.value == ConnectionState.RATE_LIMITED) {
      return RATE_LIMIT_BACKOFF_SECONDS
    }
    val failures = consecutiveAutoPollFailures.get()
    if (failures <= 0) return FOREGROUND_POLL_INTERVAL_SECONDS
    val multiplier = 1 shl failures.coerceAtMost(3)
    return (FOREGROUND_POLL_INTERVAL_SECONDS * multiplier).coerceAtMost(MAX_AUTO_POLL_BACKOFF_SECONDS)
  }

  fun switchProvider(providerType: ProviderType) {
    if (!isDebugBuild) return
    cancelPendingAutoPoll()
    repository.setProviderType(providerType)
    appScope.launch {
      repository.generateMailbox()
      resetAutoRefreshCountdown(resetBackoff = true)
    }
  }

  private fun startIncomingNotificationObserver() {
    appScope.launch {
      repository.incomingMessagesArrivals.collect { arrival ->
        val activeId = repository.activeMailboxId.value
        val now = maxOf(_tickerNowMillis.value, timeProvider.nowMillis())
        if (arrival.mailbox.id == activeId && !arrival.mailbox.isExpired(now)) {
          notificationDispatcher.notifyIncomingEmails(
            mailbox = arrival.mailbox,
            newUnreadMessages = arrival.messages,
            isDebugBuild = isDebugBuild,
            nowMillis = now,
          )
        }
      }
    }
  }

  private fun startInitialMailboxSession() {
    appScope.launch {
      try {
        val summary = repository.restorePersistedSessions()
        val restoredId = summary.activeMailboxId
        if (restoredId == null) {
          repository.generateMailbox()
        } else {
          val active = repository.mailboxes.value.firstOrNull { it.id == restoredId }
          val now = maxOf(_tickerNowMillis.value, timeProvider.nowMillis())
          if (active != null && active.providerType == ProviderType.MAIL_TM && !active.isExpired(now)) {
            repository.refreshInbox(restoredId)
          }
          resetAutoRefreshCountdown(resetBackoff = true)
        }
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        // Keep container alive if startup restoration hits an unexpected error
      }
    }
  }

  /**
   * Runs the 1-second session countdown ONLY while the app is in foreground.
   * When `_isAppInForeground` flips to false, `collectLatest` cancels this block immediately,
   * resulting in zero background timer wakeups and cancelling any active auto-poll job.
   */
  private fun startForegroundSessionTicker() {
    appScope.launch {
      _isAppInForeground.collectLatest { inForeground ->
        if (!inForeground) return@collectLatest

        while (currentCoroutineContext().isActive && _isAppInForeground.value) {
          delay(1_000L)
          if (!_isAppInForeground.value) break

          try {
            val now = maxOf(_tickerNowMillis.value, timeProvider.nowMillis())
            _tickerNowMillis.value = now
            repository.purgeExpiredSensitiveContent()

            val activeId = repository.activeMailboxId.value
            val activeMailbox = repository.mailboxes.value.firstOrNull { it.id == activeId }

            val shouldPoll =
              _autoRefreshEnabled.value &&
                activeMailbox != null &&
                !activeMailbox.isExpired(now) &&
                activeMailbox.providerType == ProviderType.MAIL_TM

            if (shouldPoll) {
              val nextSec = _autoRefreshCountdownSeconds.value - 1
              if (nextSec <= 0) {
                val job =
                  appScope.launch {
                    performAutoPollStep(activeMailbox.id)
                  }
                activeAutoPollJob = job
                try {
                  job.join()
                } finally {
                  if (activeAutoPollJob === job) {
                    activeAutoPollJob = null
                  }
                }
              } else {
                _autoRefreshCountdownSeconds.value = nextSec
              }
            } else {
              consecutiveAutoPollFailures.set(0)
              _currentPollIntervalSeconds.value = FOREGROUND_POLL_INTERVAL_SECONDS
              _autoRefreshCountdownSeconds.value = FOREGROUND_POLL_INTERVAL_SECONDS
            }
          } catch (c: CancellationException) {
            throw c
          } catch (_: Exception) {
            // Keep foreground ticker alive if a transient background check fails
          }
        }
      }
    }
  }
}
