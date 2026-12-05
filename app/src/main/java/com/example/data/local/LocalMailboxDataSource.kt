package com.example.data.local

import com.example.data.local.db.EmailMessageDao
import com.example.data.local.db.MailboxDao
import com.example.data.local.db.MailboxEntity
import com.example.data.local.db.toEntity
import com.example.domain.model.EmailMessage
import com.example.domain.model.Mailbox
import com.example.domain.model.ProviderType
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Internal storage record holding in-memory access tokens and remote account IDs.
 * `toString()` explicitly redacts sensitive credentials so they never leak in logs.
 */
data class LocalMailboxRecord(
  val mailbox: Mailbox,
  internal val accessToken: String,
  internal val remoteAccountId: String? = null,
) {
  override fun toString(): String {
    return "LocalMailboxRecord(mailbox=$mailbox, remoteAccountId=$remoteAccountId, accessToken=[REDACTED])"
  }
}

internal data class RestoredSessionSnapshot(
  val restoredMailboxes: List<Mailbox>,
  val activeMailboxId: String?,
  val purgedExpiredIds: List<String>,
  val purgedInvalidCredentialIds: List<String>,
  val purgedMockIds: List<String> = emptyList(),
)

class LocalMailboxDataSource(
  private val mailboxDao: MailboxDao? = null,
  private val emailMessageDao: EmailMessageDao? = null,
) {

  private val displayOrderCounter = AtomicLong(0L)
  private val _records = MutableStateFlow<List<LocalMailboxRecord>>(emptyList())
  private val _messagesByMailbox = MutableStateFlow<Map<String, List<EmailMessage>>>(emptyMap())
  private val _activeMailboxId = MutableStateFlow<String?>(null)
  private val latchedExpiredIds = Collections.synchronizedSet(mutableSetOf<String>())
  private val cleanedExpiredIds = Collections.synchronizedSet(mutableSetOf<String>())

  private val _publicMailboxes = MutableStateFlow<List<Mailbox>>(emptyList())
  val publicMailboxes: StateFlow<List<Mailbox>> = _publicMailboxes.asStateFlow()
  val activeMailboxId: StateFlow<String?> = _activeMailboxId.asStateFlow()

  fun currentAddresses(): Set<String> = _records.value.map { it.mailbox.address }.toSet()

  fun getMailbox(mailboxId: String): Mailbox? =
    _records.value.firstOrNull { it.mailbox.id == mailboxId }?.mailbox

  internal fun getRecord(mailboxId: String): LocalMailboxRecord? =
    _records.value.firstOrNull { it.mailbox.id == mailboxId }

  fun addMailbox(record: LocalMailboxRecord, selectAsActive: Boolean = true) {
    _records.update { current -> listOf(record) + current }
    _publicMailboxes.value = _records.value.map { it.mailbox }
    if (selectAsActive || _activeMailboxId.value == null) {
      _activeMailboxId.value = record.mailbox.id
    }
  }

  internal suspend fun addMailboxAndPersist(
    record: LocalMailboxRecord,
    selectAsActive: Boolean = true,
  ) {
    addMailbox(record, selectAsActive)
    val dao = mailboxDao ?: return
    val isSelected = _activeMailboxId.value == record.mailbox.id
    if (isSelected) {
      dao.clearSelected()
    }
    dao.insertOrReplace(
      record.mailbox.toEntity(
        remoteAccountId = record.remoteAccountId,
        isSelected = isSelected,
        displayOrder = displayOrderCounter.incrementAndGet(),
      ),
    )
  }

  internal fun updateAccessToken(mailboxId: String, newToken: String) {
    _records.update { current ->
      current.map { rec ->
        if (rec.mailbox.id == mailboxId) rec.copy(accessToken = newToken) else rec
      }
    }
  }

  fun selectMailbox(mailboxId: String) {
    if (_records.value.any { it.mailbox.id == mailboxId }) {
      _activeMailboxId.value = mailboxId
    }
  }

  internal suspend fun selectMailboxAndPersist(mailboxId: String) {
    selectMailbox(mailboxId)
    if (_activeMailboxId.value == mailboxId) {
      mailboxDao?.selectMailbox(mailboxId)
    }
  }

  internal fun deleteMailboxAndReturnRecord(mailboxId: String): LocalMailboxRecord? {
    val removed = _records.value.firstOrNull { it.mailbox.id == mailboxId }
    _records.update { current -> current.filterNot { it.mailbox.id == mailboxId } }
    _publicMailboxes.value = _records.value.map { it.mailbox }
    _messagesByMailbox.update { map -> map - mailboxId }
    if (_activeMailboxId.value == mailboxId) {
      _activeMailboxId.value = _records.value.firstOrNull()?.mailbox?.id
    }
    return removed
  }

  internal suspend fun deleteMailboxAndPersist(mailboxId: String): LocalMailboxRecord? {
    val removed = deleteMailboxAndReturnRecord(mailboxId)
    latchedExpiredIds.remove(mailboxId)
    cleanedExpiredIds.remove(mailboxId)
    val dao = mailboxDao
    if (dao != null) {
      dao.deleteById(mailboxId)
      _activeMailboxId.value?.let { nextActive -> dao.selectMailbox(nextActive) }
    }
    return removed
  }

  fun deleteMailbox(mailboxId: String) {
    deleteMailboxAndReturnRecord(mailboxId)
    latchedExpiredIds.remove(mailboxId)
    cleanedExpiredIds.remove(mailboxId)
  }

  fun isMailboxExpired(mailbox: Mailbox, effectiveNowMillis: Long): Boolean {
    if (mailbox.id in latchedExpiredIds) return true
    val expiredByTime = mailbox.isExpired(effectiveNowMillis)
    if (expiredByTime) {
      latchedExpiredIds.add(mailbox.id)
    }
    return expiredByTime
  }

  internal fun latchExpired(mailboxId: String) {
    latchedExpiredIds.add(mailboxId)
  }

  internal fun clearExpiredAndReturnRecords(nowMillis: Long): List<LocalMailboxRecord> {
    val expired = _records.value.filter { isMailboxExpired(it.mailbox, nowMillis) }
    if (expired.isEmpty()) return emptyList()
    val expiredIds = expired.map { it.mailbox.id }.toSet()

    _records.update { current -> current.filterNot { it.mailbox.id in expiredIds } }
    _publicMailboxes.value = _records.value.map { it.mailbox }
    _messagesByMailbox.update { map -> map - expiredIds }
    latchedExpiredIds.removeAll(expiredIds)
    cleanedExpiredIds.removeAll(expiredIds)

    if (_activeMailboxId.value in expiredIds) {
      _activeMailboxId.value = _records.value.firstOrNull()?.mailbox?.id
    }
    return expired
  }

  internal suspend fun clearExpiredAndPersist(nowMillis: Long): List<LocalMailboxRecord> {
    val expired = clearExpiredAndReturnRecords(nowMillis)
    if (expired.isNotEmpty() && mailboxDao != null) {
      mailboxDao.deleteByIds(expired.map { it.mailbox.id })
      _activeMailboxId.value?.let { nextActive -> mailboxDao.selectMailbox(nextActive) }
    }
    return expired
  }

  fun clearExpiredMailboxes(nowMillis: Long): Int {
    return clearExpiredAndReturnRecords(nowMillis).size
  }

  fun observeMessages(mailboxId: String): Flow<List<EmailMessage>> =
    _messagesByMailbox.map { map -> map[mailboxId].orEmpty() }

  fun observeMessageCounts(): Flow<Map<String, Int>> =
    _messagesByMailbox.map { map -> map.mapValues { (_, list) -> list.size } }

  fun observeUnreadCounts(): Flow<Map<String, Int>> =
    _messagesByMailbox.map { map -> map.mapValues { (_, list) -> list.count { !it.isRead } } }

  fun currentMessages(mailboxId: String): List<EmailMessage> =
    _messagesByMailbox.value[mailboxId].orEmpty()

  fun appendMessages(mailboxId: String, newMessages: List<EmailMessage>) {
    upsertMessages(mailboxId, newMessages)
  }

  /**
   * Inserts or updates messages without creating duplicates.
   * Deduplicates by remoteId (when present) or local id.
   */
  fun upsertMessages(mailboxId: String, incoming: List<EmailMessage>) {
    if (incoming.isEmpty()) return
    val targetMailbox = getMailbox(mailboxId)
    val filteredIncoming =
      if (targetMailbox != null && (!targetMailbox.isMock || targetMailbox.providerType == ProviderType.MAIL_TM)) {
        incoming.filter { !it.isMockData && it.providerType != ProviderType.MOCK }
      } else {
        incoming
      }
    if (filteredIncoming.isEmpty()) return

    _messagesByMailbox.update { map ->
      val existing = map[mailboxId].orEmpty()
      val mergedByKey = LinkedHashMap<String, EmailMessage>()
      existing.forEach { msg ->
        val key = msg.remoteId ?: msg.id
        mergedByKey[key] = msg
      }
      filteredIncoming.forEach { msg ->
        val key = msg.remoteId ?: msg.id
        val prev = mergedByKey[key]
        if (prev == null) {
          mergedByKey[key] = msg
        } else {
          mergedByKey[key] =
            if (prev.hasLoadedFullBody && !msg.hasLoadedFullBody) {
              prev.copy(isRead = prev.isRead || msg.isRead)
            } else {
              msg.copy(isRead = prev.isRead || msg.isRead)
            }
        }
      }
      val sorted = mergedByKey.values.sortedByDescending { it.receivedAtMillis }
      map + (mailboxId to sorted)
    }
  }

  internal suspend fun upsertMessagesAndPersist(
    mailboxId: String,
    incoming: List<EmailMessage>,
  ) {
    if (incoming.isEmpty()) return
    val targetMailbox = getMailbox(mailboxId)
    val filteredIncoming =
      if (targetMailbox != null && (!targetMailbox.isMock || targetMailbox.providerType == ProviderType.MAIL_TM)) {
        incoming.filter { !it.isMockData && it.providerType != ProviderType.MOCK }
      } else {
        incoming
      }
    if (filteredIncoming.isEmpty()) return

    upsertMessages(mailboxId, filteredIncoming)
    val dao = emailMessageDao ?: return
    val current = _messagesByMailbox.value[mailboxId].orEmpty()
    if (current.isNotEmpty()) {
      dao.upsertAll(current.map { it.toEntity() })
    }
  }

  fun replaceMessage(updated: EmailMessage) {
    val targetMailbox = getMailbox(updated.mailboxId)
    if (
      targetMailbox != null &&
        (!targetMailbox.isMock || targetMailbox.providerType == ProviderType.MAIL_TM) &&
        (updated.isMockData || updated.providerType == ProviderType.MOCK)
    ) {
      return
    }
    _messagesByMailbox.update { map ->
      val current = map[updated.mailboxId].orEmpty()
      val next =
        if (current.any { it.id == updated.id }) {
          current.map { if (it.id == updated.id) updated else it }
        } else {
          (listOf(updated) + current).sortedByDescending { it.receivedAtMillis }
        }
      map + (updated.mailboxId to next)
    }
  }

  internal suspend fun replaceMessageAndPersist(updated: EmailMessage) {
    val targetMailbox = getMailbox(updated.mailboxId)
    if (
      targetMailbox != null &&
        (!targetMailbox.isMock || targetMailbox.providerType == ProviderType.MAIL_TM) &&
        (updated.isMockData || updated.providerType == ProviderType.MOCK)
    ) {
      return
    }
    replaceMessage(updated)
    emailMessageDao?.insertOrReplace(updated.toEntity())
  }

  fun deleteMessage(emailId: String): EmailMessage? {
    var removed: EmailMessage? = null
    _messagesByMailbox.update { map ->
      map.mapValues { (_, list) ->
        val match = list.firstOrNull { it.id == emailId }
        if (match != null) {
          removed = match
          list.filterNot { it.id == emailId }
        } else {
          list
        }
      }
    }
    return removed
  }

  internal suspend fun deleteMessageAndPersist(emailId: String): EmailMessage? {
    val removed = deleteMessage(emailId)
    if (removed != null) {
      emailMessageDao?.deleteById(emailId)
    }
    return removed
  }

  fun markAsRead(emailId: String) {
    _messagesByMailbox.update { map ->
      map.mapValues { (_, list) ->
        list.map { msg -> if (msg.id == emailId && !msg.isRead) msg.copy(isRead = true) else msg }
      }
    }
  }

  internal suspend fun markAsReadAndPersist(emailId: String) {
    markAsRead(emailId)
    emailMessageDao?.markAsRead(emailId)
  }

  fun getEmailById(emailId: String): EmailMessage? {
    return _messagesByMailbox.value.values.asSequence().flatten().firstOrNull { it.id == emailId }
  }

  /**
   * Restores non-expired sessions and cached messages from Room on app launch.
   * Already-expired sessions and Mail.tm sessions missing Keystore credentials are purged.
   * Access tokens are never read from disk and always initialize blank until re-authenticated.
   */
  internal suspend fun restoreFromDatabase(
    nowMillis: Long,
    allowMockProvider: Boolean = true,
    hasValidCredentials: (MailboxEntity) -> Boolean,
  ): RestoredSessionSnapshot {
    val mDao = mailboxDao
    val msgDao = emailMessageDao
    if (mDao == null || msgDao == null) {
      if (!allowMockProvider) {
        val mockIds =
          _records.value
            .filter { it.mailbox.isMock || it.mailbox.providerType == ProviderType.MOCK }
            .map { it.mailbox.id }
            .toSet()
        if (mockIds.isNotEmpty()) {
          _records.update { it.filterNot { rec -> rec.mailbox.id in mockIds } }
          _publicMailboxes.value = _records.value.map { it.mailbox }
          _messagesByMailbox.update { it - mockIds }
          if (_activeMailboxId.value in mockIds) {
            _activeMailboxId.value = _records.value.firstOrNull()?.mailbox?.id
          }
        }
        _messagesByMailbox.update { map ->
          map.mapValues { (_, list) ->
            list.filter { !it.isMockData && it.providerType != ProviderType.MOCK }
          }
        }
      }
      return RestoredSessionSnapshot(
        restoredMailboxes = _records.value.map { it.mailbox },
        activeMailboxId = _activeMailboxId.value,
        purgedExpiredIds = emptyList(),
        purgedInvalidCredentialIds = emptyList(),
      )
    }

    val allEntities = mDao.getAll()
    val maxOrder = allEntities.maxOfOrNull { it.displayOrder } ?: 0L
    displayOrderCounter.updateAndGet { current -> maxOf(current, maxOrder) }

    val expiredIds = mutableListOf<String>()
    val invalidCredIds = mutableListOf<String>()
    val purgedMockIds = mutableListOf<String>()
    val validEntities = mutableListOf<MailboxEntity>()

    allEntities.forEach { entity ->
      val entityIsMock = entity.isMock || entity.providerType == ProviderType.MOCK.name
      when {
        !allowMockProvider && entityIsMock -> purgedMockIds += entity.id
        nowMillis >= entity.expiresAtMillis -> expiredIds += entity.id
        !entityIsMock && !hasValidCredentials(entity) -> invalidCredIds += entity.id
        else -> validEntities += entity
      }
    }

    val toPurge = expiredIds + invalidCredIds + purgedMockIds
    if (toPurge.isNotEmpty()) {
      mDao.deleteByIds(toPurge)
    }

    val restoredRecords =
      validEntities.map { entity ->
        LocalMailboxRecord(
          mailbox = entity.toDomain(),
          accessToken = "",
          remoteAccountId = entity.remoteAccountId,
        )
      }

    val restoredMessages = LinkedHashMap<String, List<EmailMessage>>()
    validEntities.forEach { entity ->
      val entityIsMock = entity.isMock || entity.providerType == ProviderType.MOCK.name
      val rawCached = msgDao.getForMailbox(entity.id)
      val filteredCached = mutableListOf<EmailMessage>()
      rawCached.forEach { msgEntity ->
        val domain = msgEntity.toDomain()
        val msgIsMock = domain.isMockData || domain.providerType == ProviderType.MOCK
        if ((!allowMockProvider || !entityIsMock) && msgIsMock) {
          msgDao.deleteById(msgEntity.id)
        } else {
          filteredCached += domain
        }
      }
      if (filteredCached.isNotEmpty()) {
        restoredMessages[entity.id] = filteredCached
      }
    }

    val selectedEntity =
      validEntities.firstOrNull { it.isSelected } ?: validEntities.firstOrNull()
    val nextActiveId = selectedEntity?.id
    if (nextActiveId != null && selectedEntity.isSelected.not()) {
      mDao.selectMailbox(nextActiveId)
    }

    _records.value = restoredRecords
    _publicMailboxes.value = restoredRecords.map { it.mailbox }
    _messagesByMailbox.value = restoredMessages
    _activeMailboxId.value = nextActiveId

    return RestoredSessionSnapshot(
      restoredMailboxes = _publicMailboxes.value,
      activeMailboxId = nextActiveId,
      purgedExpiredIds = expiredIds,
      purgedInvalidCredentialIds = invalidCredIds,
      purgedMockIds = purgedMockIds,
    )
  }

  /**
   * Scrubs in-memory tokens from newly-expired records and returns those records once
   * so persisted encrypted credentials and remote accounts can be cleaned up without duplicates.
   */
  internal fun scrubExpiredTokensAndReturnAffected(nowMillis: Long): List<LocalMailboxRecord> {
    val newlyExpired = mutableListOf<LocalMailboxRecord>()
    _records.update { current ->
      current.map { record ->
        val expired = isMailboxExpired(record.mailbox, nowMillis)
        if (expired && cleanedExpiredIds.add(record.mailbox.id)) {
          newlyExpired += record
          record.copy(accessToken = "")
        } else if (expired && record.accessToken.isNotEmpty()) {
          record.copy(accessToken = "")
        } else {
          record
        }
      }
    }
    return newlyExpired
  }

  fun scrubExpiredTokens(nowMillis: Long) {
    scrubExpiredTokensAndReturnAffected(nowMillis)
  }

  internal fun hasNonBlankTokenForTesting(mailboxId: String): Boolean =
    _records.value.firstOrNull { it.mailbox.id == mailboxId }?.accessToken?.isNotBlank() == true
}
