package com.example.ui.screens.inbox

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.EmailMessage
import com.example.domain.model.ProviderType
import com.example.domain.repository.MockEmailScenario
import com.example.ui.components.AnimatedCopyIcon
import com.example.ui.components.EmptyStateView
import com.example.ui.components.InjectMockEmailSheet
import com.example.ui.components.MailboxStatusPill
import com.example.ui.components.MockBadgePill
import com.example.ui.components.ProviderStatusBanner
import com.example.ui.components.rememberCopyFeedbackController
import com.example.ui.theme.MidnightDimensions
import com.example.ui.theme.MidnightMonoStyles
import com.example.ui.theme.MidnightMotion
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.MidnightSpacing
import com.example.ui.theme.midnightColors
import com.example.ui.theme.reducedMotion
import com.example.ui.util.TimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
  uiState: InboxUiState,
  onEmailClick: (String) -> Unit,
  onCopyOtp: (String) -> Unit,
  onRequestDeleteMessage: (EmailMessage) -> Unit,
  onConfirmDeleteMessage: () -> Unit,
  onDismissDeleteConfirmation: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onFilterSelected: (InboxFilter) -> Unit,
  onClearFilters: () -> Unit,
  onRefreshInbox: () -> Unit,
  onSelectMailbox: (String) -> Unit,
  onGenerateMailbox: () -> Unit,
  onInjectMockScenario: (MockEmailScenario) -> Unit,
  onInjectCustomMock: (String, String, String, String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showInjectSheet by remember { mutableStateOf(false) }
  var showMailboxDropdown by remember { mutableStateOf(false) }
  val colors = MaterialTheme.midnightColors

  Column(
    modifier = modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = MidnightDimensions.maxContentWidth)) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(
              start = MidnightSpacing.screenHorizontal,
              end = 12.dp,
              top = 12.dp,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.inbox_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.primaryText,
          )
          val active = uiState.activeMailbox
          if (active != null) {
            Box {
              Row(
                modifier =
                  Modifier
                    .clickable(enabled = uiState.allMailboxes.size > 1) {
                      showMailboxDropdown = true
                    }
                    .padding(vertical = 4.dp)
                    .testTag("inbox_mailbox_switcher"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = active.address,
                  style = MidnightMonoStyles.metadata,
                  color = colors.signalBlue,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
                if (uiState.allMailboxes.size > 1) {
                  Icon(
                    imageVector = Icons.Outlined.SwapHoriz,
                    contentDescription = stringResource(R.string.switch_mailbox_cd),
                    tint = colors.signalBlue,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
              DropdownMenu(
                expanded = showMailboxDropdown,
                onDismissRequest = { showMailboxDropdown = false },
                containerColor = colors.surface,
              ) {
                uiState.allMailboxes.forEach { mailbox ->
                  val isExpiredMailbox = mailbox.isExpired(uiState.nowMillis)
                  val isCurrent = mailbox.id == active.id
                  val mailboxUnread = uiState.unreadCountsByMailbox[mailbox.id] ?: 0
                  DropdownMenuItem(
                    text = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Box(
                          modifier =
                            Modifier
                              .size(7.dp)
                              .clip(CircleShape)
                              .background(if (isExpiredMailbox) colors.danger else colors.success),
                        )
                        Text(
                          text = mailbox.address,
                          style = MidnightMonoStyles.metadata,
                          color = if (isCurrent) colors.signalBlue else colors.primaryText,
                          fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isCurrent) {
                          Text(
                            text = stringResource(R.string.active_session_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.signalBlue,
                            fontWeight = FontWeight.SemiBold,
                          )
                        }
                        if (mailboxUnread > 0) {
                          Surface(
                            shape = CircleShape,
                            color = colors.accentOrangeContainer,
                            border =
                              BorderStroke(
                                MidnightDimensions.hairlineBorder,
                                colors.accentOrange.copy(alpha = 0.35f),
                              ),
                          ) {
                            Text(
                              text = "$mailboxUnread",
                              style = MaterialTheme.typography.labelSmall,
                              color = colors.accentOrange,
                              fontWeight = FontWeight.Bold,
                              modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                          }
                        }
                      }
                    },
                    onClick = {
                      onSelectMailbox(mailbox.id)
                      showMailboxDropdown = false
                    },
                    modifier = Modifier.testTag("inbox_switcher_item_${mailbox.id}"),
                  )
                }
              }
            }
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          val canInjectDebugMock =
            uiState.isDebugMode &&
              uiState.activeMailbox != null &&
              uiState.activeMailbox.providerType == ProviderType.MOCK &&
              !uiState.isExpired
          if (canInjectDebugMock) {
            IconButton(
              onClick = { showInjectSheet = true },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("inbox_inject_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Science,
                contentDescription = stringResource(R.string.inject_mock_email),
                tint = colors.signalBlue,
              )
            }
          }
          IconButton(
            onClick = onRefreshInbox,
            enabled = uiState.activeMailbox != null && !uiState.isExpired && !uiState.isRefreshing,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("inbox_refresh_button"),
          ) {
            if (uiState.isRefreshing) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = colors.signalBlue,
              )
            } else {
              Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = stringResource(R.string.refresh_inbox),
                tint =
                  if (uiState.activeMailbox != null && !uiState.isExpired) {
                    colors.primaryText
                  } else {
                    colors.secondaryText.copy(alpha = 0.4f)
                  },
              )
            }
          }
        }
      }

      if (uiState.activeMailbox != null) {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          MailboxStatusPill(
            isExpired = uiState.isExpired,
            remainingMillis = uiState.remainingMillis,
          )
          Text(
            text =
              if (uiState.isExpired) {
                stringResource(R.string.mailbox_expired_label)
              } else {
                "${TimeFormatter.formatCountdown(uiState.remainingMillis)} remaining"
              },
            style = MidnightMonoStyles.metadata,
            color = if (uiState.isExpired) colors.danger else colors.secondaryText,
          )
        }
      }

      ProviderStatusBanner(
        connectionState = uiState.connectionState,
        errorMessage = uiState.errorMessage,
        onRetry =
          if (uiState.activeMailbox == null || uiState.isExpired) {
            onGenerateMailbox
          } else {
            onRefreshInbox
          },
        compact = uiState.errorMessage == null,
        modifier = Modifier.padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 4.dp),
      )

      val showSearchAndFilters =
        uiState.activeMailbox != null &&
          (uiState.totalMessageCount > 0 ||
            uiState.searchQuery.isNotEmpty() ||
            uiState.selectedFilter != InboxFilter.ALL)

      if (showSearchAndFilters) {
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = {
              Text(
                text = stringResource(R.string.inbox_search_placeholder),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = colors.secondaryText,
              )
            },
            trailingIcon = {
              if (uiState.searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { onSearchQueryChange("") },
                  modifier =
                    Modifier.minimumInteractiveComponentSize().testTag("inbox_clear_search_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Clear,
                    contentDescription = stringResource(R.string.inbox_clear_search_cd),
                    tint = colors.secondaryText,
                  )
                }
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(MidnightRadius.input),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surface,
                unfocusedContainerColor = colors.surface,
                focusedBorderColor = colors.signalBlue,
                unfocusedBorderColor = colors.divider,
                focusedTextColor = colors.primaryText,
                unfocusedTextColor = colors.primaryText,
                cursorColor = colors.signalBlue,
              ),
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = MidnightDimensions.inputHeight)
                .testTag("inbox_search_input"),
          )

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(MidnightSpacing.tight),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            val readCount = (uiState.totalMessageCount - uiState.unreadCount).coerceAtLeast(0)
            InboxFilterChip(
              selected = uiState.selectedFilter == InboxFilter.ALL,
              onClick = { onFilterSelected(InboxFilter.ALL) },
              label = "${stringResource(R.string.inbox_filter_all)} (${uiState.totalMessageCount})",
              testTag = "inbox_filter_all",
            )
            InboxFilterChip(
              selected = uiState.selectedFilter == InboxFilter.UNREAD,
              onClick = { onFilterSelected(InboxFilter.UNREAD) },
              label = "${stringResource(R.string.inbox_filter_unread)} (${uiState.unreadCount})",
              testTag = "inbox_filter_unread",
            )
            InboxFilterChip(
              selected = uiState.selectedFilter == InboxFilter.READ,
              onClick = { onFilterSelected(InboxFilter.READ) },
              label = "${stringResource(R.string.inbox_filter_read)} ($readCount)",
              testTag = "inbox_filter_read",
            )
          }
        }
      }

      if (uiState.isRefreshing && uiState.activeMailbox != null) {
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth().testTag("inbox_loading_indicator"),
          color = colors.signalBlue,
          trackColor = colors.surfaceMuted,
        )
      }

      HorizontalDivider(thickness = MidnightDimensions.hairlineBorder, color = colors.divider)

      val canPullRefresh = uiState.activeMailbox != null && !uiState.isExpired
      PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = { if (canPullRefresh) onRefreshInbox() },
        modifier = Modifier.fillMaxSize().weight(1f),
      ) {
        when {
          uiState.activeMailbox == null -> {
            Column(
              modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.Center,
            ) {
              EmptyStateView(
                icon = Icons.Outlined.MailOutline,
                title = stringResource(R.string.inbox_no_mailbox_title),
                subtitle = stringResource(R.string.inbox_no_mailbox_subtitle),
                actionLabel =
                  if (uiState.isGeneratingMailbox) "Creating…" else stringResource(R.string.generate_email),
                onAction = if (uiState.isGeneratingMailbox) null else onGenerateMailbox,
                actionTestTag = "inbox_generate_mailbox_button",
              )
            }
          }
          uiState.totalMessageCount == 0 && uiState.isExpired -> {
            Column(
              modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.Center,
            ) {
              EmptyStateView(
                icon = Icons.Outlined.Schedule,
                title = stringResource(R.string.inbox_expired_title),
                subtitle = stringResource(R.string.inbox_expired_subtitle),
                actionLabel =
                  if (uiState.isGeneratingMailbox) "Creating…" else stringResource(R.string.generate_new_email),
                onAction = if (uiState.isGeneratingMailbox) null else onGenerateMailbox,
                actionTestTag = "inbox_expired_generate_button",
                useAccentAction = true,
              )
            }
          }
          uiState.totalMessageCount == 0 -> {
            Column(
              modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.Center,
            ) {
              EmptyStateView(
                icon = Icons.Outlined.Inbox,
                title = stringResource(R.string.inbox_empty_title),
                subtitle = stringResource(R.string.inbox_empty_subtitle),
                actionLabel =
                  if (uiState.isRefreshing) "Refreshing…" else stringResource(R.string.refresh_inbox),
                onAction = if (uiState.isRefreshing) null else onRefreshInbox,
                actionTestTag = "inbox_empty_refresh_button",
              )
            }
          }
          uiState.messages.isEmpty() -> {
            Column(
              modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.Center,
            ) {
              EmptyStateView(
                icon = Icons.Outlined.SearchOff,
                title = stringResource(R.string.inbox_search_empty_title),
                subtitle = stringResource(R.string.inbox_search_empty_subtitle),
                actionLabel = stringResource(R.string.inbox_clear_filters),
                onAction = onClearFilters,
                actionTestTag = "inbox_clear_filters_button",
              )
            }
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("inbox_message_list"),
              contentPadding = PaddingValues(bottom = 24.dp),
            ) {
              items(uiState.messages, key = { it.id }) { email ->
                InboxMessageRow(
                  email = email,
                  nowMillis = uiState.nowMillis,
                  isDebugMode = uiState.isDebugMode,
                  isRefreshing = uiState.isRefreshing,
                  onClick = { onEmailClick(email.id) },
                  onCopyOtp = onCopyOtp,
                  onRequestDelete = { onRequestDeleteMessage(email) },
                )
                HorizontalDivider(
                  thickness = MidnightDimensions.hairlineBorder,
                  color = colors.divider,
                  modifier = Modifier.padding(horizontal = MidnightSpacing.screenHorizontal),
                )
              }
            }
          }
        }
      }
    }
  }

  uiState.pendingDeleteEmail?.let { pending ->
    AlertDialog(
      onDismissRequest = onDismissDeleteConfirmation,
      containerColor = colors.surface,
      titleContentColor = colors.primaryText,
      textContentColor = colors.secondaryText,
      shape = RoundedCornerShape(MidnightRadius.dialog),
      modifier = Modifier.testTag("delete_message_confirm_dialog"),
      icon = {
        Icon(
          imageVector = Icons.Outlined.DeleteOutline,
          contentDescription = null,
          tint = colors.danger,
        )
      },
      title = {
        Text(
          text = stringResource(R.string.delete_message_confirm_title),
          style = MaterialTheme.typography.titleLarge,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = pending.subject,
            style = MaterialTheme.typography.titleSmall,
            color = colors.primaryText,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = stringResource(R.string.delete_message_confirm_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryText,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = onConfirmDeleteMessage,
          shape = RoundedCornerShape(MidnightRadius.input),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = colors.danger,
              contentColor = Color.White,
            ),
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("confirm_delete_message_button"),
        ) {
          Text(stringResource(R.string.delete_confirm_action))
        }
      },
      dismissButton = {
        TextButton(
          onClick = onDismissDeleteConfirmation,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("cancel_delete_message_button"),
        ) {
          Text(stringResource(R.string.cancel_action), color = colors.secondaryText)
        }
      },
    )
  }

  if (showInjectSheet && uiState.isDebugMode) {
    InjectMockEmailSheet(
      onDismiss = { showInjectSheet = false },
      onInjectScenario = onInjectMockScenario,
      onInjectCustom = onInjectCustomMock,
    )
  }
}

@Composable
private fun InboxFilterChip(
  selected: Boolean,
  onClick: () -> Unit,
  label: String,
  testTag: String,
) {
  val colors = MaterialTheme.midnightColors
  FilterChip(
    selected = selected,
    onClick = onClick,
    shape = CircleShape,
    label = {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
      )
    },
    colors =
      FilterChipDefaults.filterChipColors(
        containerColor = colors.surface,
        labelColor = colors.secondaryText,
        selectedContainerColor = colors.signalBlueContainer,
        selectedLabelColor = colors.onSignalBlueContainer,
      ),
    border =
      FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = colors.divider,
        selectedBorderColor = colors.signalBlue.copy(alpha = 0.45f),
      ),
    modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag),
  )
}

@Composable
private fun InboxMessageRow(
  email: EmailMessage,
  nowMillis: Long,
  isDebugMode: Boolean,
  isRefreshing: Boolean,
  onClick: () -> Unit,
  onCopyOtp: (String) -> Unit,
  onRequestDelete: () -> Unit,
) {
  val colors = MaterialTheme.midnightColors
  val reducedMotion = MaterialTheme.reducedMotion
  val (otpCopied, triggerOtpCopied) = rememberCopyFeedbackController()

  val rowBackground by
    animateColorAsState(
      targetValue =
        if (!email.isRead) {
          colors.signalBlueContainer.copy(alpha = 0.20f)
        } else {
          colors.background
        },
      animationSpec = MidnightMotion.smallTransitionTween(reducedMotion),
      label = "inbox_row_bg",
    )
  val unreadDesc = stringResource(R.string.unread_message_cd)

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(rowBackground)
        .clickable(onClick = onClick)
        .padding(start = MidnightSpacing.screenHorizontal, end = 10.dp, top = 12.dp, bottom = 12.dp)
        .testTag("email_row_${email.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (!email.isRead) {
          Box(
            modifier =
              Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(colors.signalBlue)
                .semantics { contentDescription = unreadDesc }
                .testTag("unread_dot_${email.id}"),
          )
        }
        Text(
          text = email.senderName.ifBlank { email.senderAddress },
          style = MaterialTheme.typography.titleSmall,
          fontWeight = if (email.isRead) FontWeight.Medium else FontWeight.Bold,
          color = if (email.isRead) colors.secondaryText else colors.primaryText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (isDebugMode && email.isMockData) {
          MockBadgePill()
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = TimeFormatter.formatRelativeOrClock(email.receivedAtMillis, nowMillis),
          style = MidnightMonoStyles.metadata,
          color = if (email.isRead) colors.secondaryText else colors.signalBlue,
        )
        IconButton(
          onClick = onRequestDelete,
          enabled = !isRefreshing,
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("delete_email_${email.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.delete_message_cd),
            tint =
              if (isRefreshing) {
                colors.secondaryText.copy(alpha = 0.35f)
              } else {
                colors.secondaryText
              },
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }

    Text(
      text = email.subject,
      style = MaterialTheme.typography.bodyLarge,
      fontWeight = if (email.isRead) FontWeight.Normal else FontWeight.SemiBold,
      color = colors.primaryText,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(end = 14.dp),
    )

    Spacer(modifier = Modifier.height(3.dp))

    val previewText =
      email.plainTextBody.ifBlank { email.intro }.replace(Regex("\\s+"), " ").trim()
    if (previewText.isNotBlank()) {
      Text(
        text = previewText,
        style = MaterialTheme.typography.bodySmall,
        color = colors.secondaryText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 14.dp),
      )
    }

    if (email.extractedOtp != null || email.hasVerificationLink) {
      Spacer(modifier = Modifier.height(10.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        email.extractedOtp?.let { otp ->
          Surface(
            shape = RoundedCornerShape(MidnightRadius.chip),
            color = if (otpCopied) colors.successContainer else colors.signalBlueContainer,
            border =
              BorderStroke(
                MidnightDimensions.hairlineBorder,
                if (otpCopied) colors.success.copy(alpha = 0.45f) else colors.signalBlue.copy(alpha = 0.35f),
              ),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .clickable {
                  onCopyOtp(otp)
                  triggerOtpCopied()
                }
                .testTag("inbox_otp_chip_${email.id}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Password,
                contentDescription = null,
                tint = if (otpCopied) colors.success else colors.signalBlue,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "${stringResource(R.string.otp_preview_prefix)}: $otp",
                style = MidnightMonoStyles.metadata,
                color = if (otpCopied) colors.success else colors.onSignalBlueContainer,
                fontWeight = FontWeight.Bold,
              )
              AnimatedCopyIcon(
                isCopied = otpCopied,
                copyContentDescription = stringResource(R.string.copy_otp_button),
                defaultTint = colors.signalBlue,
                size = 14.dp,
              )
            }
          }
        }

        if (email.hasVerificationLink) {
          Surface(
            shape = RoundedCornerShape(MidnightRadius.chip),
            color = colors.surfaceMuted,
            border = BorderStroke(MidnightDimensions.hairlineBorder, colors.divider),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Link,
                contentDescription = null,
                tint = colors.accentOrange,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = stringResource(R.string.verification_link_indicator),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primaryText,
              )
            }
          }
        }
      }
    }
  }
}
