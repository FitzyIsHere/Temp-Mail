package com.example.data.repository

import com.example.data.local.LocalMailboxDataSource
import com.example.data.local.LocalMailboxRecord
import com.example.data.local.MailboxAddressGenerator
import com.example.data.local.TimeProvider
import com.example.data.mock.MockEmailProvider
import com.example.data.mock.RawIncomingEmail
import com.example.data.provider.EmailServiceProvider
import com.example.data.provider.ProviderMessageDetail
import com.example.data.provider.ProviderMessageSummary
import com.example.data.security.CredentialStore
import com.example.data.security.InMemoryCredentialStore
import com.example.data.security.MailboxCredentials
import com.example.domain.model.ConnectionState
import com.example.domain.model.EmailMessage
import com.example.domain.model.MAILBOX_TTL_MILLIS
import com.example.domain.model.Mailbox
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderType
import com.example.domain.parser.HtmlSanitizer
import com.example.domain.parser.OtpExtractor
import com.example.domain.parser.VerificationUrlDetector
import com.example.domain.repository.IncomingMessagesArrival
import com.example.domain.repository.MockEmailScenario
import com.example.domain.repository.SessionRestoreSummary
import com.example.domain.repository.TempMailRepository
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LocalTempMailRepository(
  private val dataSource: LocalMailboxDataSource,
  private val addressGenerator: MailboxAddressGenerator = MailboxAddressGenerator(),
  private val mockProvider: MockEmailProvider = MockEmailProvider(addressGenerator),
  private val mailTmProvider: EmailServiceProvider? = null,
  private val credentialStore: CredentialStore = InMemoryCredentialStore(),
  private val timeProvider: TimeProvider,
  initialProviderType: ProviderType =
    if (mailTmProvider != null) ProviderType.MAIL_TM else ProviderType.MOCK,
  private val allowMockProvider: Boolean = true,
) : TempMailRepository {

  // Backwards-compatible convenience constructor for Phase 1 unit tests
  constructor(
    dataSource: LocalMailboxDataSource,
    addressGenerator: MailboxAddressGenerator,
    emailServiceProvider: MockEmailProvider,
    timeProvider: TimeProvider,
  ) : this(
    dataSource = dataSource,
    addressGenerator = addressGenerator,
    mockProvider = emailServiceProvider,
    mailTmProvider = null,
    credentialStore = InMemoryCredentialStore(),
    timeProvider = timeProvider,
    initialProviderType = ProviderType.MOCK,
    allowMockProvider = true,
  )

  companion object {
    private const val DEFAULT_RATE_LIMIT_SECONDS = 30
    private const val CLOCK_BACKWARD_TOLERANCE_MS = 60_000L
  }

  private val resolvedInitialProvider =
    if (!allowMockProvider) ProviderType.MAIL_TM else initialProviderType

  private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val sequenceCounter = AtomicInteger(0)
  private val isRefreshInFlight = AtomicBoolean(false)
  private val isGenerateInFlight = AtomicBoolean(false)
  private val maxObservedNowMillis = AtomicLong(timeProvider.nowMillis())
  private val rateLimitedUntilMillis = AtomicLong(0L)

  private val _isRefreshing = MutableStateFlow(false)
  private val _lastRefreshedAtMillis = MutableStateFlow<Long?>(null)
  private val _activeProviderType = MutableStateFlow(resolvedInitialProvider)
  private val _connectionState =
    MutableStateFlow(
      if (resolvedInitialProvider == ProviderType.MOCK) {
        ConnectionState.LOCAL_MOCK
      } else {
        ConnectionState.CONNECTING
      },
    )
  private val _lastErrorMessage = MutableStateFlow<String?>(null)

  private val _incomingMessagesArrivals =
    MutableSharedFlow<IncomingMessagesArrival>(extraBufferCapacity = 16)

  override val mailboxes: StateFlow<List<Mailbox>> = dataSource.publicMailboxes
  override val activeMailboxId: StateFlow<String?> = dataSource.activeMailboxId
  override val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
  override val lastRefreshedAtMillis: StateFlow<Long?> = _lastRefreshedAtMillis.asStateFlow()
  override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
  override val lastErrorMessage: StateFlow<String?> = _lastErrorMessage.asStateFlow()
  override val activeProviderType: StateFlow<ProviderType> = _activeProviderType.asStateFlow()
  override val incomingMessagesArrivals: Flow<IncomingMessagesArrival> =
    _incomingMessagesArrivals.asSharedFlow()

  override fun observeMessages(mailboxId: String): Flow<List<EmailMessage>> =
    dataSource.observeMessages(mailboxId)

  override fun observeMessageCounts(): Flow<Map<String, Int>> = dataSource.observeMessageCounts()

  override fun observeUnreadCounts(): Flow<Map<String, Int>> = dataSource.observeUnreadCounts()

  override fun setProviderType(providerType: ProviderType) {
    val resolved =
      when {
        !allowMockProvider -> ProviderType.MAIL_TM
        providerType == ProviderType.MAIL_TM && mailTmProvider == null -> ProviderType.MOCK
        else -> providerType
      }
    _activeProviderType.value = resolved
    _lastErrorMessage.value = null
    _connectionState.value =
      if (resolved == ProviderType.MOCK) ConnectionState.LOCAL_MOCK else ConnectionState.CONNECTING
  }

  override fun clearError() {
    _lastErrorMessage.value = null
  }

  override suspend fun restorePersistedSessions(): SessionRestoreSummary {
    val now = effectiveNowMillis()
    val snapshot =
      dataSource.restoreFromDatabase(
        nowMillis = now,
        allowMockProvider = allowMockProvider,
      ) { entity ->
        credentialStore.getCredentials(entity.id) != null
      }

    (snapshot.purgedExpiredIds + snapshot.purgedInvalidCredentialIds + snapshot.purgedMockIds)
      .forEach { id -> credentialStore.removeCredentials(id) }

    val activeId = snapshot.activeMailboxId
    val activeMailbox = snapshot.restoredMailboxes.firstOrNull { it.id == activeId }
    if (activeMailbox != null) {
      _activeProviderType.value = activeMailbox.providerType
      _connectionState.value =
        if (activeMailbox.isMock) ConnectionState.LOCAL_MOCK else ConnectionState.CONNECTED
      _lastErrorMessage.value = null
    } else {
      if (!allowMockProvider) {
        _activeProviderType.value = ProviderType.MAIL_TM
      }
      if (snapshot.purgedInvalidCredentialIds.isNotEmpty()) {
        _lastErrorMessage.value =
          "Saved mailbox credentials were unavailable. Create a new mailbox to continue."
      }
    }

    return SessionRestoreSummary(
      restoredCount = snapshot.restoredMailboxes.size,
      activeMailboxId = activeId,
      purgedExpiredCount = snapshot.purgedExpiredIds.size,
      purgedInvalidCredentialCount = snapshot.purgedInvalidCredentialIds.size,
    )
  }

  override suspend fun generateMailbox(): Result<Mailbox> {
    if (!isGenerateInFlight.compareAndSet(false, true)) {
      return Result.failure(
        ProviderException.ValidationException("Mailbox creation is already in progress."),
      )
    }

    return try {
      val useMailTm = !allowMockProvider || (_activeProviderType.value == ProviderType.MAIL_TM && mailTmProvider != null)
      val provider: EmailServiceProvider =
        if (useMailTm) {
          mailTmProvider ?: throw ProviderException.ProviderUnavailableException()
        } else {
          mockProvider
        }

      val now = effectiveNowMillis()
      if (useMailTm) {
        val retryAfterRemaining = remainingRateLimitSeconds(now)
        if (retryAfterRemaining != null) {
          val err = ProviderException.RateLimitedException(retryAfterSeconds = retryAfterRemaining)
          applyProviderError(err, now)
          return Result.failure(err)
        }
        _connectionState.value = ConnectionState.CONNECTING
      } else {
        _connectionState.value = ConnectionState.LOCAL_MOCK
      }
      _lastErrorMessage.value = null

      val created = provider.createMailbox(dataSource.currentAddresses())
      val createdAt = effectiveNowMillis()
      val mailboxId = UUID.randomUUID().toString()
      val mailbox =
        Mailbox(
          id = mailboxId,
          address = created.address,
          createdAtMillis = createdAt,
          expiresAtMillis = createdAt + MAILBOX_TTL_MILLIS,
          isMock = created.isMock,
          providerType = if (created.isMock) ProviderType.MOCK else ProviderType.MAIL_TM,
        )

      if (!created.isMock && created.remoteAccountId != null && created.password != null) {
        credentialStore.saveCredentials(
          MailboxCredentials(
            mailboxId = mailboxId,
            remoteAccountId = created.remoteAccountId,
            address = created.address,
            password = created.password,
          ),
        )
      }

      dataSource.addMailboxAndPersist(
        LocalMailboxRecord(
          mailbox = mailbox,
          accessToken = created.accessToken.orEmpty(),
          remoteAccountId = created.remoteAccountId,
        ),
      )

      if (!created.isMock) {
        rateLimitedUntilMillis.set(0L)
      }
      _connectionState.value =
        if (created.isMock) ConnectionState.LOCAL_MOCK else ConnectionState.CONNECTED
      Result.success(mailbox)
    } catch (c: CancellationException) {
      throw c
    } catch (e: ProviderException) {
      applyProviderError(e)
      Result.failure(e)
    } catch (_: Exception) {
      val wrapped = ProviderException.ProviderUnavailableException()
      applyProviderError(wrapped)
      Result.failure(wrapped)
    } finally {
      isGenerateInFlight.set(false)
    }
  }

  override suspend fun selectMailbox(mailboxId: String) {
    dataSource.selectMailboxAndPersist(mailboxId)
    val mailbox = dataSource.getMailbox(mailboxId)
    if (mailbox != null) {
      _activeProviderType.value = if (!allowMockProvider) ProviderType.MAIL_TM else mailbox.providerType
      _connectionState.value =
        if (mailbox.isMock && allowMockProvider) ConnectionState.LOCAL_MOCK else ConnectionState.CONNECTED
      _lastErrorMessage.value = null
    }
  }

  override suspend fun deleteMailbox(mailboxId: String) {
    credentialStore.removeCredentials(mailboxId)
    val removed = dataSource.deleteMailboxAndPersist(mailboxId) ?: return
    if (!removed.mailbox.isMock && removed.remoteAccountId != null && removed.accessToken.isNotBlank()) {
      attemptRemoteAccountCleanup(removed.accessToken, removed.remoteAccountId)
    }
  }

  override suspend fun clearExpiredMailboxes(): Int {
    val now = effectiveNowMillis()
    val expired = dataSource.clearExpiredAndPersist(now)
    expired.forEach { record ->
      credentialStore.removeCredentials(record.mailbox.id)
      if (!record.mailbox.isMock && record.remoteAccountId != null && record.accessToken.isNotBlank()) {
        attemptRemoteAccountCleanup(record.accessToken, record.remoteAccountId)
      }
    }
    return expired.size
  }

  override suspend fun refreshInbox(mailboxId: String): Result<Int> {
    val record =
      dataSource.getRecord(mailboxId)
        ?: return Result.failure(IllegalStateException("Mailbox not found"))

    val now = effectiveNowMillis()
    if (isMailboxEffectivelyExpired(record.mailbox, now)) {
      purgeExpiredSensitiveContent()
      return Result.failure(ProviderException.MailboxExpiredException())
    }

    if (record.mailbox.isMock || record.mailbox.providerType == ProviderType.MOCK) {
      if (!allowMockProvider) {
        return Result.failure(
          ProviderException.ValidationException("Mock mailboxes are disabled in production builds."),
        )
      }
      if (!isRefreshInFlight.compareAndSet(false, true)) {
        return Result.success(0)
      }
      return try {
        refreshMockMailbox(record.mailbox, now)
      } finally {
        isRefreshInFlight.set(false)
        _isRefreshing.value = false
      }
    }

    val retryAfterRemaining = remainingRateLimitSeconds(now)
    if (retryAfterRemaining != null) {
      val err = ProviderException.RateLimitedException(retryAfterSeconds = retryAfterRemaining)
      applyProviderError(err, now)
      return Result.failure(err)
    }

    if (!isRefreshInFlight.compareAndSet(false, true)) {
      return Result.success(0)
    }

    return try {
      if (mailTmProvider == null) {
        val err = ProviderException.ProviderUnavailableException()
        applyProviderError(err, now)
        Result.failure(err)
      } else {
        refreshMailTmMailbox(record, now)
      }
    } finally {
      isRefreshInFlight.set(false)
      _isRefreshing.value = false
    }
  }

  private suspend fun refreshMailTmMailbox(
    record: LocalMailboxRecord,
    now: Long,
  ): Result<Int> {
    val mailboxId = record.mailbox.id
    _isRefreshing.value = true
    _lastErrorMessage.value = null
    return try {
      val summaries =
        executeWithTokenRetry(record) { token -> mailTmProvider!!.fetchMessages(token) }

      val currentMessages = dataSource.currentMessages(mailboxId)
      val existingByRemoteId =
        currentMessages.mapNotNull { msg -> msg.remoteId?.let { it to msg } }.toMap()

      val newMessages = mutableListOf<EmailMessage>()
      val existingUpdates = mutableListOf<EmailMessage>()

      summaries.forEach { summary ->
        val existing = existingByRemoteId[summary.remoteId]
        if (existing != null) {
          if (existing.isRead != summary.isRead) {
            existingUpdates += existing.copy(isRead = summary.isRead)
          }
        } else {
          if (newMessages.isNotEmpty()) {
            // Respect Mail.tm 8 QPS rate limit during initial multi-message hydration
            delay(150L)
          }
          val hydrated =
            try {
              val detail =
                executeWithTokenRetry(record) { token ->
                  mailTmProvider!!.fetchMessageDetail(token, summary.remoteId)
                }
              mapDetailToEmail(mailboxId, detail)
            } catch (c: CancellationException) {
              throw c
            } catch (_: Exception) {
              mapSummaryToEmail(mailboxId, summary)
            }
          newMessages += hydrated
        }
      }

      if (existingUpdates.isNotEmpty()) {
        dataSource.upsertMessagesAndPersist(mailboxId, existingUpdates)
      }
      if (newMessages.isNotEmpty()) {
        dataSource.upsertMessagesAndPersist(mailboxId, newMessages)
        val unreadNew = newMessages.filter { !it.isRead }
        if (unreadNew.isNotEmpty()) {
          _incomingMessagesArrivals.tryEmit(
            IncomingMessagesArrival(mailbox = record.mailbox, messages = unreadNew),
          )
        }
      }

      rateLimitedUntilMillis.set(0L)
      _lastRefreshedAtMillis.value = now
      _connectionState.value = ConnectionState.CONNECTED
      Result.success(newMessages.size)
    } catch (c: CancellationException) {
      throw c
    } catch (e: ProviderException) {
      applyProviderError(e)
      Result.failure(e)
    } catch (_: Exception) {
      val err = ProviderException.ProviderUnavailableException()
      applyProviderError(err)
      Result.failure(err)
    }
  }

  override suspend fun loadFullMessage(emailId: String): Result<EmailMessage> {
    val existing =
      dataSource.getEmailById(emailId)
        ?: return Result.failure(IllegalStateException("Message not found"))
    if (existing.hasLoadedFullBody || existing.isMockData || existing.remoteId == null || mailTmProvider == null) {
      return Result.success(existing)
    }
    val record =
      dataSource.getRecord(existing.mailboxId)
        ?: return Result.failure(IllegalStateException("Mailbox not found"))
    val now = effectiveNowMillis()
    if (isMailboxEffectivelyExpired(record.mailbox, now)) {
      purgeExpiredSensitiveContent()
      return Result.failure(ProviderException.MailboxExpiredException())
    }

    return try {
      val detail =
        executeWithTokenRetry(record) { token ->
          mailTmProvider.fetchMessageDetail(token, existing.remoteId)
        }
      val mapped = mapDetailToEmail(existing.mailboxId, detail, existingLocalId = existing.id)
      dataSource.replaceMessageAndPersist(mapped)
      rateLimitedUntilMillis.set(0L)
      _connectionState.value = ConnectionState.CONNECTED
      Result.success(mapped)
    } catch (c: CancellationException) {
      throw c
    } catch (e: ProviderException) {
      applyProviderError(e)
      Result.failure(e)
    } catch (_: Exception) {
      val err = ProviderException.ProviderUnavailableException()
      applyProviderError(err)
      Result.failure(err)
    }
  }

  override suspend fun deleteMessage(emailId: String): Result<Unit> {
    val removed = dataSource.deleteMessageAndPersist(emailId) ?: return Result.success(Unit)
    if (removed.isMockData || removed.remoteId == null || mailTmProvider == null) {
      return Result.success(Unit)
    }
    val record = dataSource.getRecord(removed.mailboxId) ?: return Result.success(Unit)
    val now = effectiveNowMillis()
    if (record.accessToken.isBlank() || isMailboxEffectivelyExpired(record.mailbox, now)) {
      return Result.success(Unit)
    }
    return try {
      executeWithTokenRetry(record) { token ->
        mailTmProvider.deleteMessage(token, removed.remoteId)
      }
      Result.success(Unit)
    } catch (c: CancellationException) {
      throw c
    } catch (e: ProviderException) {
      applyProviderError(e)
      Result.failure(e)
    } catch (_: Exception) {
      val err = ProviderException.ProviderUnavailableException()
      applyProviderError(err)
      Result.failure(err)
    }
  }

  override suspend fun injectMockEmail(
    mailboxId: String,
    scenario: MockEmailScenario,
  ): Result<EmailMessage> {
    if (!allowMockProvider) {
      return Result.failure(
        ProviderException.ValidationException("Mock email simulation is disabled in production builds."),
      )
    }
    val mailbox =
      dataSource.getMailbox(mailboxId)
        ?: return Result.failure(IllegalStateException("Mailbox not found"))
    if (!mailbox.isMock || mailbox.providerType != ProviderType.MOCK) {
      return Result.failure(
        ProviderException.ValidationException("Simulated emails can only be injected into a Mock mailbox."),
      )
    }
    val now = effectiveNowMillis()
    if (isMailboxEffectivelyExpired(mailbox, now)) {
      purgeExpiredSensitiveContent()
      return Result.failure(ProviderException.MailboxExpiredException())
    }

    val seq = sequenceCounter.getAndIncrement()
    val raw =
      mockProvider.generateSimulatedEmail(
        recipientAddress = mailbox.address,
        scenario = scenario,
        sequenceIndex = seq,
      )
    val message = processRawMockEmail(mailboxId = mailbox.id, raw = raw, receivedAtMillis = now)
    dataSource.upsertMessagesAndPersist(mailbox.id, listOf(message))
    _lastRefreshedAtMillis.value = now
    if (allowMockProvider && mailbox.isMock) {
      _incomingMessagesArrivals.tryEmit(
        IncomingMessagesArrival(mailbox = mailbox, messages = listOf(message)),
      )
    }
    return Result.success(message)
  }

  override suspend fun injectCustomMockEmail(
    mailboxId: String,
    senderName: String,
    senderAddress: String,
    subject: String,
    plainTextBody: String,
    htmlBody: String,
  ): Result<EmailMessage> {
    if (!allowMockProvider) {
      return Result.failure(
        ProviderException.ValidationException("Mock email simulation is disabled in production builds."),
      )
    }
    val mailbox =
      dataSource.getMailbox(mailboxId)
        ?: return Result.failure(IllegalStateException("Mailbox not found"))
    if (!mailbox.isMock || mailbox.providerType != ProviderType.MOCK) {
      return Result.failure(
        ProviderException.ValidationException("Simulated emails can only be injected into a Mock mailbox."),
      )
    }
    val now = effectiveNowMillis()
    if (isMailboxEffectivelyExpired(mailbox, now)) {
      purgeExpiredSensitiveContent()
      return Result.failure(ProviderException.MailboxExpiredException())
    }

    val raw =
      RawIncomingEmail(
        senderName = senderName.ifBlank { "Custom Mock Sender" },
        senderAddress = senderAddress.ifBlank { "custom@mock.example.invalid" },
        subject = subject.ifBlank { "Simulated Custom Message" },
        plainTextBody = plainTextBody,
        rawHtmlBody = htmlBody.ifBlank { "<p>${escapeBasicHtml(plainTextBody)}</p>" },
      )
    val message = processRawMockEmail(mailboxId = mailbox.id, raw = raw, receivedAtMillis = now)
    dataSource.upsertMessagesAndPersist(mailbox.id, listOf(message))
    _lastRefreshedAtMillis.value = now
    if (allowMockProvider && mailbox.isMock) {
      _incomingMessagesArrivals.tryEmit(
        IncomingMessagesArrival(mailbox = mailbox, messages = listOf(message)),
      )
    }
    return Result.success(message)
  }

  override suspend fun markAsRead(emailId: String) {
    val existing = dataSource.getEmailById(emailId) ?: return
    val wasRead = existing.isRead
    dataSource.markAsReadAndPersist(emailId)
    if (!wasRead && !existing.isMockData && existing.remoteId != null && mailTmProvider != null) {
      val record = dataSource.getRecord(existing.mailboxId) ?: return
      val now = effectiveNowMillis()
      if (record.accessToken.isNotBlank() && !isMailboxEffectivelyExpired(record.mailbox, now)) {
        try {
          executeWithTokenRetry(record) { token ->
            mailTmProvider.markMessageAsRead(token, existing.remoteId)
          }
        } catch (_: Exception) {
          // Non-fatal: local read state stays updated even if network is briefly unavailable
        }
      }
    }
  }

  override suspend fun getEmailById(emailId: String): EmailMessage? {
    return dataSource.getEmailById(emailId)
  }

  override fun purgeExpiredSensitiveContent() {
    val now = effectiveNowMillis()
    dataSource.publicMailboxes.value.forEach { mailbox ->
      isMailboxEffectivelyExpired(mailbox, now)
    }
    val newlyExpired = dataSource.scrubExpiredTokensAndReturnAffected(now)
    newlyExpired.forEach { record ->
      credentialStore.removeCredentials(record.mailbox.id)
      if (!record.mailbox.isMock && record.remoteAccountId != null && record.accessToken.isNotBlank()) {
        attemptRemoteAccountCleanup(record.accessToken, record.remoteAccountId)
      }
    }
  }

  private suspend fun refreshMockMailbox(mailbox: Mailbox, now: Long): Result<Int> {
    _isRefreshing.value = true
    return try {
      val seq = sequenceCounter.getAndIncrement()
      val raw =
        mockProvider.generateSimulatedEmail(
          recipientAddress = mailbox.address,
          scenario = MockEmailScenario.RANDOM,
          sequenceIndex = seq,
        )
      val message = processRawMockEmail(mailboxId = mailbox.id, raw = raw, receivedAtMillis = now)
      dataSource.upsertMessagesAndPersist(mailbox.id, listOf(message))
      _lastRefreshedAtMillis.value = now
      _connectionState.value = ConnectionState.LOCAL_MOCK
      if (allowMockProvider && mailbox.isMock) {
        _incomingMessagesArrivals.tryEmit(
          IncomingMessagesArrival(mailbox = mailbox, messages = listOf(message)),
        )
      }
      Result.success(1)
    } finally {
      _isRefreshing.value = false
    }
  }

  private suspend fun <T> executeWithTokenRetry(
    record: LocalMailboxRecord,
    block: suspend (String) -> T,
  ): T {
    val provider = mailTmProvider ?: throw ProviderException.ProviderUnavailableException()
    val currentToken = dataSource.getRecord(record.mailbox.id)?.accessToken ?: record.accessToken
    if (currentToken.isBlank()) {
      val refreshed = tryReauthenticate(record.mailbox.id, provider)
      return block(refreshed)
    }

    return try {
      block(currentToken)
    } catch (authErr: ProviderException.AuthenticationExpiredException) {
      val refreshed = tryReauthenticate(record.mailbox.id, provider, fallbackError = authErr)
      block(refreshed)
    }
  }

  private suspend fun tryReauthenticate(
    mailboxId: String,
    provider: EmailServiceProvider,
    fallbackError: ProviderException.AuthenticationExpiredException =
      ProviderException.AuthenticationExpiredException(),
  ): String {
    val creds = credentialStore.getCredentials(mailboxId) ?: throw fallbackError
    return try {
      val newToken = provider.authenticate(creds.address, creds.password)
      dataSource.updateAccessToken(mailboxId, newToken)
      newToken
    } catch (e: ProviderException.AuthenticationExpiredException) {
      credentialStore.removeCredentials(mailboxId)
      dataSource.updateAccessToken(mailboxId, "")
      throw e
    } catch (e: ProviderException.ProviderUnavailableException) {
      if (e.httpCode == 404) {
        credentialStore.removeCredentials(mailboxId)
        dataSource.updateAccessToken(mailboxId, "")
        throw ProviderException.AuthenticationExpiredException(
          "Mailbox account is no longer valid on Mail.tm. Generate a new mailbox.",
        )
      }
      throw e
    }
  }

  private fun attemptRemoteAccountCleanup(accessToken: String, remoteAccountId: String) {
    val provider = mailTmProvider ?: return
    cleanupScope.launch {
      try {
        provider.deleteMailbox(accessToken, remoteAccountId)
      } catch (_: Exception) {
        // Safe best-effort remote cleanup; local credentials are already destroyed
      }
    }
  }

  private fun effectiveNowMillis(): Long {
    val rawNow = timeProvider.nowMillis()
    return maxObservedNowMillis.updateAndGet { prev -> maxOf(prev, rawNow) }
  }

  private fun isMailboxEffectivelyExpired(mailbox: Mailbox, effectiveNow: Long): Boolean {
    val rawNow = timeProvider.nowMillis()
    if (rawNow + CLOCK_BACKWARD_TOLERANCE_MS < mailbox.createdAtMillis) {
      dataSource.latchExpired(mailbox.id)
      return true
    }
    return dataSource.isMailboxExpired(mailbox, effectiveNow)
  }

  private fun remainingRateLimitSeconds(nowMillis: Long): Int? {
    val until = rateLimitedUntilMillis.get()
    if (nowMillis >= until) return null
    return (((until - nowMillis) + 999L) / 1000L).toInt().coerceAtLeast(1)
  }

  private fun applyProviderError(
    error: ProviderException,
    nowMillis: Long = effectiveNowMillis(),
  ) {
    if (error is ProviderException.RateLimitedException) {
      val seconds = (error.retryAfterSeconds ?: DEFAULT_RATE_LIMIT_SECONDS).coerceAtLeast(1)
      rateLimitedUntilMillis.set(nowMillis + seconds * 1000L)
    }
    _lastErrorMessage.value = error.message
    _connectionState.value =
      when (error) {
        is ProviderException.OfflineException -> ConnectionState.OFFLINE
        is ProviderException.RateLimitedException -> ConnectionState.RATE_LIMITED
        is ProviderException.AuthenticationExpiredException -> ConnectionState.AUTH_EXPIRED
        is ProviderException.ProviderUnavailableException -> ConnectionState.PROVIDER_UNAVAILABLE
        is ProviderException.ValidationException -> ConnectionState.PROVIDER_UNAVAILABLE
        is ProviderException.MailboxExpiredException -> ConnectionState.AUTH_EXPIRED
      }
  }

  private fun mapSummaryToEmail(
    mailboxId: String,
    summary: ProviderMessageSummary,
  ): EmailMessage {
    val otp = OtpExtractor.extract(summary.subject, summary.intro)
    val links = VerificationUrlDetector.detect(summary.intro)
    return EmailMessage(
      id = "mailtm_${summary.remoteId}",
      mailboxId = mailboxId,
      senderName = summary.senderName,
      senderAddress = summary.senderAddress,
      subject = summary.subject,
      plainTextBody = summary.intro,
      sanitizedHtmlBody = "",
      receivedAtMillis = summary.receivedAtMillis,
      isRead = summary.isRead,
      extractedOtp = otp,
      verificationLinks = links,
      isMockData = false,
      providerType = ProviderType.MAIL_TM,
      remoteId = summary.remoteId,
      intro = summary.intro,
      hasLoadedFullBody = false,
    )
  }

  private fun mapDetailToEmail(
    mailboxId: String,
    detail: ProviderMessageDetail,
    existingLocalId: String? = null,
  ): EmailMessage {
    val sanitizedHtml = HtmlSanitizer.sanitize(detail.rawHtmlBody)
    val otp = OtpExtractor.extract(detail.subject, detail.plainTextBody, sanitizedHtml)
    val links = VerificationUrlDetector.detect(detail.plainTextBody, sanitizedHtml)
    return EmailMessage(
      id = existingLocalId ?: "mailtm_${detail.remoteId}",
      mailboxId = mailboxId,
      senderName = detail.senderName,
      senderAddress = detail.senderAddress,
      subject = detail.subject,
      plainTextBody = detail.plainTextBody,
      sanitizedHtmlBody = sanitizedHtml,
      receivedAtMillis = detail.receivedAtMillis,
      isRead = detail.isRead,
      extractedOtp = otp,
      verificationLinks = links,
      isMockData = false,
      providerType = ProviderType.MAIL_TM,
      remoteId = detail.remoteId,
      intro = detail.plainTextBody.take(140),
      hasLoadedFullBody = true,
    )
  }

  private fun processRawMockEmail(
    mailboxId: String,
    raw: RawIncomingEmail,
    receivedAtMillis: Long,
  ): EmailMessage {
    val sanitizedHtml = HtmlSanitizer.sanitize(raw.rawHtmlBody)
    val otp = OtpExtractor.extract(raw.subject, raw.plainTextBody, sanitizedHtml)
    val links = VerificationUrlDetector.detect(raw.plainTextBody, sanitizedHtml)
    return EmailMessage(
      id = UUID.randomUUID().toString(),
      mailboxId = mailboxId,
      senderName = raw.senderName,
      senderAddress = raw.senderAddress,
      subject = raw.subject,
      plainTextBody = raw.plainTextBody,
      sanitizedHtmlBody = sanitizedHtml,
      receivedAtMillis = receivedAtMillis,
      isRead = false,
      extractedOtp = otp,
      verificationLinks = links,
      isMockData = true,
      providerType = ProviderType.MOCK,
      remoteId = null,
      intro = raw.plainTextBody.take(140),
      hasLoadedFullBody = true,
    )
  }

  private fun escapeBasicHtml(text: String): String {
    return text
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\n", "<br/>")
  }
}
