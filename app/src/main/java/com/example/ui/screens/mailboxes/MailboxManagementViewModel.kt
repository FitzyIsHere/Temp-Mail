package com.example.ui.screens.mailboxes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.di.TempMailAppContainer
import com.example.domain.model.ConnectionState
import com.example.domain.model.Mailbox
import com.example.domain.repository.TempMailRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MailboxSessionItem(
  val mailbox: Mailbox,
  val isSelected: Boolean,
  val isExpired: Boolean,
  val remainingMillis: Long,
  val progressFraction: Float,
  val messageCount: Int,
  val unreadCount: Int = 0,
)

data class MailboxManagementUiState(
  val sessions: List<MailboxSessionItem> = emptyList(),
  val activeSessions: List<MailboxSessionItem> = emptyList(),
  val expiredSessions: List<MailboxSessionItem> = emptyList(),
  val activeCount: Int = 0,
  val expiredCount: Int = 0,
  val searchQuery: String = "",
  val pendingDeleteMailbox: MailboxSessionItem? = null,
  val isGenerating: Boolean = false,
  val connectionState: ConnectionState = ConnectionState.CONNECTING,
  val errorMessage: String? = null,
)

private data class MailboxViewControls(
  val searchQuery: String,
  val pendingDeleteMailboxId: String?,
  val isGenerating: Boolean,
)

class MailboxManagementViewModel(
  private val repository: TempMailRepository,
  private val container: TempMailAppContainer,
) : ViewModel() {

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events = _events.asSharedFlow()

  private val _isGenerating = MutableStateFlow(false)
  private val _searchQuery = MutableStateFlow("")
  private val _pendingDeleteMailboxId = MutableStateFlow<String?>(null)

  private val controlsFlow =
    combine(_searchQuery, _pendingDeleteMailboxId, _isGenerating) { query, pendingId, generating ->
      MailboxViewControls(
        searchQuery = query,
        pendingDeleteMailboxId = pendingId,
        isGenerating = generating,
      )
    }

  val uiState: StateFlow<MailboxManagementUiState> =
    combine(
        repository.mailboxes,
        repository.activeMailboxId,
        repository.observeMessageCounts(),
        repository.observeUnreadCounts(),
        container.tickerNowMillis,
        repository.connectionState,
        repository.lastErrorMessage,
        controlsFlow,
      ) { values ->
        @Suppress("UNCHECKED_CAST")
        val mailboxes = values[0] as List<Mailbox>
        val activeId = values[1] as String?
        @Suppress("UNCHECKED_CAST")
        val counts = values[2] as Map<String, Int>
        @Suppress("UNCHECKED_CAST")
        val unreadCounts = values[3] as Map<String, Int>
        val now = values[4] as Long
        val connState = values[5] as ConnectionState
        val errMsg = values[6] as String?
        val controls = values[7] as MailboxViewControls

        val allItems =
          mailboxes.map { mailbox ->
            val expired = mailbox.isExpired(now)
            MailboxSessionItem(
              mailbox = mailbox,
              isSelected = mailbox.id == activeId,
              isExpired = expired,
              remainingMillis = mailbox.remainingMillis(now),
              progressFraction = mailbox.progressFraction(now),
              messageCount = counts[mailbox.id] ?: 0,
              unreadCount = unreadCounts[mailbox.id] ?: 0,
            )
          }

        val trimmed = controls.searchQuery.trim()
        val filteredItems =
          if (trimmed.isEmpty()) {
            allItems
          } else {
            allItems.filter { it.mailbox.address.contains(trimmed, ignoreCase = true) }
          }

        val activeGrouped =
          filteredItems
            .filter { !it.isExpired }
            .sortedWith(compareByDescending<MailboxSessionItem> { it.isSelected }.thenByDescending { it.mailbox.createdAtMillis })
        val expiredGrouped =
          filteredItems
            .filter { it.isExpired }
            .sortedByDescending { it.mailbox.createdAtMillis }

        MailboxManagementUiState(
          sessions = activeGrouped + expiredGrouped,
          activeSessions = activeGrouped,
          expiredSessions = expiredGrouped,
          activeCount = allItems.count { !it.isExpired },
          expiredCount = allItems.count { it.isExpired },
          searchQuery = controls.searchQuery,
          pendingDeleteMailbox = allItems.firstOrNull { it.mailbox.id == controls.pendingDeleteMailboxId },
          isGenerating = controls.isGenerating,
          connectionState = connState,
          errorMessage = errMsg,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MailboxManagementUiState(),
      )

  fun onSearchQueryChange(query: String) {
    _searchQuery.value = query
  }

  fun generateMailbox() {
    if (_isGenerating.value) return
    viewModelScope.launch {
      _isGenerating.value = true
      container.cancelPendingAutoPoll()
      try {
        repository
          .generateMailbox()
          .onSuccess { mailbox ->
            container.resetAutoRefreshCountdown(resetBackoff = true)
            _events.tryEmit("Created ${mailbox.address}")
          }
          .onFailure { err -> _events.tryEmit(err.message ?: "Failed to create mailbox") }
      } finally {
        _isGenerating.value = false
      }
    }
  }

  fun selectMailbox(mailboxId: String) {
    viewModelScope.launch {
      container.cancelPendingAutoPoll()
      repository.selectMailbox(mailboxId)
      container.resetAutoRefreshCountdown(resetBackoff = true)
    }
  }

  fun requestDeleteMailbox(mailboxId: String) {
    _pendingDeleteMailboxId.value = mailboxId
  }

  fun dismissDeleteConfirmation() {
    _pendingDeleteMailboxId.value = null
  }

  fun confirmDeleteMailbox() {
    val targetId = _pendingDeleteMailboxId.value ?: return
    _pendingDeleteMailboxId.value = null
    deleteMailbox(targetId)
  }

  fun deleteMailbox(mailboxId: String) {
    viewModelScope.launch {
      if (repository.activeMailboxId.value == mailboxId) {
        container.cancelPendingAutoPoll()
      }
      repository.deleteMailbox(mailboxId)
      _events.tryEmit("Mailbox deleted and credentials removed")
    }
  }

  fun clearExpiredMailboxes() {
    viewModelScope.launch {
      val removed = repository.clearExpiredMailboxes()
      if (removed > 0) {
        _events.tryEmit("Cleared $removed expired mailbox(es)")
      }
    }
  }

  class Factory(
    private val container: TempMailAppContainer,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return MailboxManagementViewModel(container.repository, container) as T
    }
  }
}
