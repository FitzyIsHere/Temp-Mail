package com.example.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.di.TempMailAppContainer
import com.example.domain.model.EmailMessage
import com.example.domain.model.VerificationLink
import com.example.domain.parser.UrlValidator
import com.example.domain.repository.TempMailRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class EmailContentMode {
  SANITIZED_HTML,
  PLAINTEXT,
}

data class EmailDetailUiState(
  val email: EmailMessage? = null,
  val recipientAddress: String = "",
  val isLoadingBody: Boolean = false,
  val loadError: String? = null,
  val contentMode: EmailContentMode = EmailContentMode.SANITIZED_HTML,
  val pendingLinkConfirmation: VerificationLink? = null,
  val blockedLinkAlert: VerificationLink? = null,
  val showDeleteConfirmation: Boolean = false,
  val isDebugMode: Boolean = false,
)

class EmailDetailViewModel(
  private val emailId: String,
  private val repository: TempMailRepository,
  private val isDebugMode: Boolean = false,
) : ViewModel() {

  private val _uiState = MutableStateFlow(EmailDetailUiState(isDebugMode = isDebugMode))
  val uiState: StateFlow<EmailDetailUiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events = _events.asSharedFlow()

  init {
    loadEmail()
  }

  fun loadEmail() {
    viewModelScope.launch {
      val initial = repository.getEmailById(emailId)
      if (initial != null && !isDebugMode && initial.isMockData) {
        _uiState.update { it.copy(email = null, isLoadingBody = false, loadError = null) }
        return@launch
      }
      val recipient =
        initial?.let { msg ->
          repository.mailboxes.value.firstOrNull { it.id == msg.mailboxId }?.address.orEmpty()
        }.orEmpty()

      _uiState.update {
        it.copy(
          email = initial,
          recipientAddress = recipient,
          isLoadingBody = initial != null && !initial.hasLoadedFullBody,
          loadError = null,
          contentMode =
            if (initial?.sanitizedHtmlBody?.isNotBlank() == true) {
              EmailContentMode.SANITIZED_HTML
            } else {
              EmailContentMode.PLAINTEXT
            },
        )
      }

      if (initial != null && !initial.hasLoadedFullBody) {
        repository
          .loadFullMessage(emailId)
          .onSuccess { hydrated ->
            _uiState.update {
              it.copy(
                email = hydrated,
                isLoadingBody = false,
                loadError = null,
                contentMode =
                  if (hydrated.sanitizedHtmlBody.isNotBlank()) {
                    EmailContentMode.SANITIZED_HTML
                  } else {
                    EmailContentMode.PLAINTEXT
                  },
              )
            }
          }
          .onFailure { err ->
            _uiState.update {
              it.copy(
                isLoadingBody = false,
                loadError = err.message ?: "Failed to load full message",
              )
            }
          }
      }

      repository.markAsRead(emailId)
    }
  }

  fun requestDeleteMessage() {
    _uiState.update { it.copy(showDeleteConfirmation = true) }
  }

  fun dismissDeleteConfirmation() {
    _uiState.update { it.copy(showDeleteConfirmation = false) }
  }

  fun deleteCurrentMessage(onDeleted: () -> Unit) {
    _uiState.update { it.copy(showDeleteConfirmation = false) }
    viewModelScope.launch {
      repository
        .deleteMessage(emailId)
        .onSuccess {
          _events.tryEmit("Message deleted")
          onDeleted()
        }
        .onFailure { err ->
          _events.tryEmit(err.message ?: "Could not delete message")
          onDeleted()
        }
    }
  }

  fun setContentMode(mode: EmailContentMode) {
    _uiState.update { it.copy(contentMode = mode) }
  }

  fun requestOpenLink(link: VerificationLink) {
    val revalidated = UrlValidator.validate(link.url, link.label)
    if (revalidated.isSafeToOpen) {
      _uiState.update { it.copy(pendingLinkConfirmation = revalidated, blockedLinkAlert = null) }
    } else {
      _uiState.update { it.copy(blockedLinkAlert = revalidated, pendingLinkConfirmation = null) }
    }
  }

  fun requestOpenRawUrlFromWebView(rawUrl: String) {
    val validated = UrlValidator.validate(rawUrl, "Link from email")
    requestOpenLink(validated)
  }

  fun dismissLinkConfirmation() {
    _uiState.update { it.copy(pendingLinkConfirmation = null) }
  }

  fun dismissBlockedLinkAlert() {
    _uiState.update { it.copy(blockedLinkAlert = null) }
  }

  class Factory(
    private val emailId: String,
    private val container: TempMailAppContainer,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return EmailDetailViewModel(emailId, container.repository, container.isDebugBuild) as T
    }
  }
}
