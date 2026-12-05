package com.example.ui.screens.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.di.TempMailAppContainer
import com.example.domain.model.ConnectionState
import com.example.domain.model.EmailMessage
import com.example.domain.model.Mailbox
import com.example.domain.repository.MockEmailScenario
import com.example.domain.repository.TempMailRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class InboxFilter {
  ALL,
  UNREAD,
  READ,
}

data class InboxUiState(
  val activeMailbox: Mailbox? = null,
  val allMailboxes: List<Mailbox> = emptyList(),
  val unreadCountsByMailbox: Map<String, Int> = emptyMap(),
  val messages: List<EmailMessage> = emptyList(),
  val totalMessageCount: Int = 0,
  val unreadCount: Int = 0,
  val searchQuery: String = "",
  val selectedFilter: InboxFilter = InboxFilter.ALL,
  val pendingDeleteEmail: EmailMessage? = null,
  val isExpired: Boolean = false,
  val remainingMillis: Long = 0L,
  val nowMillis: Long = System.currentTimeMillis(),
  val isRefreshing: Boolean = false,
  val isGeneratingMailbox: Boolean = false,
  val autoRefreshEnabled: Boolean = true,
  val autoRefreshSecondsRemaining: Int = TempMailAppContainer.FOREGROUND_POLL_INTERVAL_SECONDS,
  val connectionState: ConnectionState = ConnectionState.CONNECTING,
  val errorMessage: String? = null,
  val isDebugMode: Boolean = false,
)

private data class InboxViewControls(
  val searchQuery: String,
  val selectedFilter: InboxFilter,
  val pendingDeleteEmail: EmailMessage?,
  val isGeneratingMailbox: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class InboxViewModel(
  private val repository: TempMailRepository,
  private val container: TempMailAppContainer,
) : ViewModel() {

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events = _events.asSharedFlow()

  private val _searchQuery = MutableStateFlow("")
  private val _selectedFilter = MutableStateFlow(InboxFilter.ALL)
  private val _pendingDeleteEmail = MutableStateFlow<EmailMessage?>(null)
  private val _isGeneratingMailbox = MutableStateFlow(false)

  private val viewControls =
    combine(
      _searchQuery,
      _selectedFilter,
      _pendingDeleteEmail,
      _isGeneratingMailbox,
    ) { query, filter, pendingDelete, isGenerating ->
      InboxViewControls(
        searchQuery = query,
        selectedFilter = filter,
        pendingDeleteEmail = pendingDelete,
        isGeneratingMailbox = isGenerating,
      )
    }

  private val activeMessages =
    repository.activeMailboxId.flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
    }

  val uiState: StateFlow<InboxUiState> =
    combine(
        repository.mailboxes,
        repository.activeMailboxId,
        activeMessages,
        repository.observeUnreadCounts(),
        container.tickerNowMillis,
        repository.isRefreshing,
        container.autoRefreshEnabled,
        container.autoRefreshCountdownSeconds,
        repository.connectionState,
        repository.lastErrorMessage,
        viewControls,
      ) { values ->
        @Suppress("UNCHECKED_CAST")
        val mailboxes = values[0] as List<Mailbox>
        val activeId = values[1] as String?
        @Suppress("UNCHECKED_CAST")
        val allMessages = values[2] as List<EmailMessage>
        @Suppress("UNCHECKED_CAST")
        val unreadByMailbox = values[3] as Map<String, Int>
        val now = values[4] as Long
        val isRefreshing = values[5] as Boolean
        val autoRefreshEnabled = values[6] as Boolean
        val countdownSec = values[7] as Int
        val connState = values[8] as ConnectionState
        val errMsg = values[9] as String?
        val controls = values[10] as InboxViewControls

        val active = mailboxes.firstOrNull { it.id == activeId }
        val sanitizedMessages =
          if (container.isDebugBuild) {
            allMessages
          } else {
            allMessages.filter { !it.isMockData }
          }

        val filtered =
          filterMessages(
            messages = sanitizedMessages,
            query = controls.searchQuery,
            filter = controls.selectedFilter,
          )

        val validPendingDelete =
          controls.pendingDeleteEmail?.takeIf { pending ->
            sanitizedMessages.any { it.id == pending.id } && !isRefreshing
          }

        InboxUiState(
          activeMailbox = active,
          allMailboxes = mailboxes,
          unreadCountsByMailbox = unreadByMailbox,
          messages = filtered,
          totalMessageCount = sanitizedMessages.size,
          unreadCount = sanitizedMessages.count { !it.isRead },
          searchQuery = controls.searchQuery,
          selectedFilter = controls.selectedFilter,
          pendingDeleteEmail = validPendingDelete,
          isExpired = active?.isExpired(now) ?: false,
          remainingMillis = active?.remainingMillis(now) ?: 0L,
          nowMillis = now,
          isRefreshing = isRefreshing,
          isGeneratingMailbox = controls.isGeneratingMailbox,
          autoRefreshEnabled = autoRefreshEnabled,
          autoRefreshSecondsRemaining = countdownSec,
          connectionState = connState,
          errorMessage = errMsg,
          isDebugMode = container.isDebugBuild,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = InboxUiState(isDebugMode = container.isDebugBuild),
      )

  fun onSearchQueryChange(query: String) {
    _searchQuery.value = query
  }

  fun onFilterSelected(filter: InboxFilter) {
    _selectedFilter.value = filter
  }

  fun clearFilters() {
    _searchQuery.value = ""
    _selectedFilter.value = InboxFilter.ALL
  }

  fun requestDeleteMessage(email: EmailMessage) {
    if (repository.isRefreshing.value) return
    _pendingDeleteEmail.value = email
  }

  fun dismissDeleteConfirmation() {
    _pendingDeleteEmail.value = null
  }

  fun confirmDeleteMessage() {
    val target = _pendingDeleteEmail.value ?: return
    if (repository.isRefreshing.value) return
    _pendingDeleteEmail.value = null
    deleteMessage(target.id)
  }

  fun refreshInbox() {
    val activeId = repository.activeMailboxId.value ?: uiState.value.activeMailbox?.id ?: return
    if (repository.isRefreshing.value) return
    viewModelScope.launch {
      container.cancelPendingAutoPoll()
      container.resetAutoRefreshCountdown(resetBackoff = true)
      repository
        .refreshInbox(activeId)
        .onSuccess { count ->
          if (count > 0) _events.tryEmit("$count new message(s) synced")
        }
        .onFailure { err -> _events.tryEmit(err.message ?: "Could not refresh inbox") }
    }
  }

  fun deleteMessage(emailId: String) {
    if (repository.isRefreshing.value) return
    viewModelScope.launch {
      repository
        .deleteMessage(emailId)
        .onSuccess { _events.tryEmit("Message deleted") }
        .onFailure { err -> _events.tryEmit(err.message ?: "Failed to delete message remotely") }
    }
  }

  fun selectMailbox(mailboxId: String) {
    viewModelScope.launch {
      container.cancelPendingAutoPoll()
      _pendingDeleteEmail.value = null
      _searchQuery.value = ""
      _selectedFilter.value = InboxFilter.ALL
      repository.selectMailbox(mailboxId)
      container.resetAutoRefreshCountdown(resetBackoff = true)
    }
  }

  fun generateMailbox() {
    if (_isGeneratingMailbox.value) return
    viewModelScope.launch {
      _isGeneratingMailbox.value = true
      container.cancelPendingAutoPoll()
      try {
        repository
          .generateMailbox()
          .onSuccess { mailbox ->
            _searchQuery.value = ""
            _selectedFilter.value = InboxFilter.ALL
            _pendingDeleteEmail.value = null
            _events.tryEmit("Ready: ${mailbox.address}")
          }
          .onFailure { err -> _events.tryEmit(err.message ?: "Failed to create mailbox") }
        container.resetAutoRefreshCountdown(resetBackoff = true)
      } finally {
        _isGeneratingMailbox.value = false
      }
    }
  }

  fun injectMockEmail(scenario: MockEmailScenario) {
    if (!container.isDebugBuild) return
    val activeId = uiState.value.activeMailbox?.id ?: return
    viewModelScope.launch {
      repository
        .injectMockEmail(activeId, scenario)
        .onFailure { err -> _events.tryEmit(err.message ?: "Cannot inject into selected mailbox") }
    }
  }

  fun injectCustomMockEmail(
    senderName: String,
    senderAddress: String,
    subject: String,
    body: String,
  ) {
    if (!container.isDebugBuild) return
    val activeId = uiState.value.activeMailbox?.id ?: return
    viewModelScope.launch {
      repository
        .injectCustomMockEmail(
          mailboxId = activeId,
          senderName = senderName,
          senderAddress = senderAddress,
          subject = subject,
          plainTextBody = body,
        )
        .onFailure { err -> _events.tryEmit(err.message ?: "Cannot inject into selected mailbox") }
    }
  }

  private fun filterMessages(
    messages: List<EmailMessage>,
    query: String,
    filter: InboxFilter,
  ): List<EmailMessage> {
    val trimmed = query.trim()
    return messages.filter { msg ->
      val matchesFilter =
        when (filter) {
          InboxFilter.ALL -> true
          InboxFilter.UNREAD -> !msg.isRead
          InboxFilter.READ -> msg.isRead
        }
      if (!matchesFilter) return@filter false
      if (trimmed.isEmpty()) return@filter true

      msg.senderName.contains(trimmed, ignoreCase = true) ||
        msg.senderAddress.contains(trimmed, ignoreCase = true) ||
        msg.subject.contains(trimmed, ignoreCase = true) ||
        msg.plainTextBody.contains(trimmed, ignoreCase = true) ||
        msg.intro.contains(trimmed, ignoreCase = true) ||
        (msg.extractedOtp?.contains(trimmed, ignoreCase = true) == true)
    }
  }

  class Factory(
    private val container: TempMailAppContainer,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return InboxViewModel(container.repository, container) as T
    }
  }
}
