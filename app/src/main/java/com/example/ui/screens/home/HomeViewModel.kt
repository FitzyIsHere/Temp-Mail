package com.example.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.di.TempMailAppContainer
import com.example.domain.model.ConnectionState
import com.example.domain.model.EmailMessage
import com.example.domain.model.Mailbox
import com.example.domain.model.ProviderType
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

data class HomeUiState(
  val activeMailbox: Mailbox? = null,
  val remainingMillis: Long = 0L,
  val progressFraction: Float = 0f,
  val isExpired: Boolean = false,
  val messageCount: Int = 0,
  val unreadCount: Int = 0,
  val isRefreshing: Boolean = false,
  val isCreatingMailbox: Boolean = false,
  val autoRefreshEnabled: Boolean = true,
  val autoRefreshSecondsRemaining: Int = TempMailAppContainer.FOREGROUND_POLL_INTERVAL_SECONDS,
  val currentPollIntervalSeconds: Int = TempMailAppContainer.FOREGROUND_POLL_INTERVAL_SECONDS,
  val notificationsEnabled: Boolean = false,
  val totalMailboxCount: Int = 0,
  val connectionState: ConnectionState = ConnectionState.CONNECTING,
  val errorMessage: String? = null,
  val activeProviderType: ProviderType = ProviderType.MAIL_TM,
  val isDebugMode: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
  private val repository: TempMailRepository,
  private val container: TempMailAppContainer,
) : ViewModel() {

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events = _events.asSharedFlow()

  private val _isCreatingMailbox = MutableStateFlow(false)

  private val activeMessages =
    repository.activeMailboxId.flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
    }

  val uiState: StateFlow<HomeUiState> =
    combine(
        repository.mailboxes,
        repository.activeMailboxId,
        activeMessages,
        container.tickerNowMillis,
        repository.isRefreshing,
        _isCreatingMailbox,
        container.autoRefreshEnabled,
        container.autoRefreshCountdownSeconds,
        repository.connectionState,
        repository.lastErrorMessage,
        repository.activeProviderType,
        container.notificationsEnabled,
        container.currentPollIntervalSeconds,
      ) { values ->
        @Suppress("UNCHECKED_CAST")
        val mailboxes = values[0] as List<Mailbox>
        val activeId = values[1] as String?
        @Suppress("UNCHECKED_CAST")
        val messages = values[2] as List<EmailMessage>
        val now = values[3] as Long
        val isRefreshing = values[4] as Boolean
        val isCreating = values[5] as Boolean
        val autoRefreshEnabled = values[6] as Boolean
        val countdownSec = values[7] as Int
        val connState = values[8] as ConnectionState
        val errMsg = values[9] as String?
        val providerType = values[10] as ProviderType
        val notificationsEnabled = values[11] as Boolean
        val currentPollInterval = values[12] as Int

        val active = mailboxes.firstOrNull { it.id == activeId }
        val remaining = active?.remainingMillis(now) ?: 0L
        val progress = active?.progressFraction(now) ?: 0f
        val expired = active?.isExpired(now) ?: false

        HomeUiState(
          activeMailbox = active,
          remainingMillis = remaining,
          progressFraction = progress,
          isExpired = expired,
          messageCount = messages.size,
          unreadCount = messages.count { !it.isRead },
          isRefreshing = isRefreshing,
          isCreatingMailbox = isCreating,
          autoRefreshEnabled = autoRefreshEnabled,
          autoRefreshSecondsRemaining = countdownSec,
          currentPollIntervalSeconds = currentPollInterval,
          notificationsEnabled = notificationsEnabled,
          totalMailboxCount = mailboxes.size,
          connectionState = connState,
          errorMessage = errMsg,
          activeProviderType = providerType,
          isDebugMode = container.isDebugBuild,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(isDebugMode = container.isDebugBuild),
      )

  fun generateNewMailbox() {
    if (_isCreatingMailbox.value) return
    viewModelScope.launch {
      _isCreatingMailbox.value = true
      container.cancelPendingAutoPoll()
      try {
        repository
          .generateMailbox()
          .onSuccess { mailbox ->
            container.resetAutoRefreshCountdown(resetBackoff = true)
            _events.tryEmit("Ready: ${mailbox.address}")
          }
          .onFailure { err ->
            _events.tryEmit(err.message ?: "Failed to create mailbox")
          }
      } finally {
        _isCreatingMailbox.value = false
      }
    }
  }

  fun refreshInbox() {
    val activeId = repository.activeMailboxId.value ?: uiState.value.activeMailbox?.id
    if (activeId == null) {
      _events.tryEmit("No active mailbox to refresh")
      return
    }
    if (repository.isRefreshing.value) return
    viewModelScope.launch {
      container.cancelPendingAutoPoll()
      container.resetAutoRefreshCountdown(resetBackoff = true)
      repository
        .refreshInbox(activeId)
        .onSuccess { newCount ->
          if (newCount > 0) {
            _events.tryEmit("$newCount new message(s) received")
          } else {
            _events.tryEmit("Inbox is up to date")
          }
        }
        .onFailure { err -> _events.tryEmit(err.message ?: "Refresh failed") }
    }
  }

  fun retryConnection() {
    val activeId = repository.activeMailboxId.value ?: uiState.value.activeMailbox?.id
    if (activeId == null) {
      generateNewMailbox()
    } else {
      refreshInbox()
    }
  }

  fun switchProvider(providerType: ProviderType) {
    container.switchProvider(providerType)
  }

  fun injectMockEmail(scenario: MockEmailScenario) {
    if (!container.isDebugBuild) return
    val activeId = uiState.value.activeMailbox?.id ?: return
    viewModelScope.launch {
      repository
        .injectMockEmail(activeId, scenario)
        .onSuccess { msg -> _events.tryEmit("Injected debug mock email: ${msg.subject}") }
        .onFailure { err -> _events.tryEmit(err.message ?: "Failed to inject mock email") }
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
        .onSuccess { _events.tryEmit("Injected custom debug email") }
        .onFailure { err -> _events.tryEmit(err.message ?: "Failed to inject custom email") }
    }
  }

  fun toggleAutoRefresh() {
    container.setAutoRefreshEnabled(!container.autoRefreshEnabled.value)
  }

  fun setNotificationsEnabled(enabled: Boolean) {
    container.setNotificationsEnabled(enabled)
  }

  fun hasNotificationPermission(): Boolean = container.hasNotificationPermission()

  fun notifyPermissionDenied(message: String) {
    container.setNotificationsEnabled(false)
    _events.tryEmit(message)
  }

  class Factory(
    private val container: TempMailAppContainer,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return HomeViewModel(container.repository, container) as T
    }
  }
}
