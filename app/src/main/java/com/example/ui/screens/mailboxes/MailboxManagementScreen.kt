package com.example.ui.screens.mailboxes

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MailboxStatusPill
import com.example.ui.components.MidnightPrimaryButton
import com.example.ui.components.ProviderStatusBanner
import com.example.ui.theme.MidnightDimensions
import com.example.ui.theme.MidnightMonoStyles
import com.example.ui.theme.MidnightMotion
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.MidnightSpacing
import com.example.ui.theme.midnightColors
import com.example.ui.theme.reducedMotion
import com.example.ui.util.TimeFormatter

@Composable
fun MailboxManagementScreen(
  uiState: MailboxManagementUiState,
  onGenerateMailbox: () -> Unit,
  onSelectMailbox: (String) -> Unit,
  onCopyAddress: (String) -> Unit = {},
  onSearchQueryChange: (String) -> Unit = {},
  onRequestDeleteMailbox: (String) -> Unit,
  onConfirmDeleteMailbox: () -> Unit = {},
  onDismissDeleteConfirmation: () -> Unit = {},
  onClearExpired: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors
  var showHeaderOverflow by remember { mutableStateOf(false) }
  val totalSessions = uiState.activeCount + uiState.expiredCount
  val showSearch = totalSessions >= 3 || uiState.searchQuery.isNotEmpty()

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
              end = if (uiState.expiredCount > 0) 12.dp else MidnightSpacing.screenHorizontal,
              top = 20.dp,
              bottom = 12.dp,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.mailboxes_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.primaryText,
          )
          Text(
            text = "${uiState.activeCount} active · ${uiState.expiredCount} expired",
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryText,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          MidnightPrimaryButton(
            onClick = onGenerateMailbox,
            enabled = !uiState.isGenerating,
            isLoading = uiState.isGenerating,
            modifier = Modifier.testTag("mailboxes_generate_button"),
          ) {
            if (!uiState.isGenerating) {
              Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
            }
            Text(stringResource(R.string.generate_new_email), maxLines = 1)
          }

          if (uiState.expiredCount > 0) {
            Box {
              IconButton(
                onClick = { showHeaderOverflow = true },
                modifier =
                  Modifier.minimumInteractiveComponentSize().testTag("mailboxes_more_menu"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.MoreVert,
                  contentDescription = stringResource(R.string.mailboxes_more_actions_cd),
                  tint = colors.secondaryText,
                )
              }
              DropdownMenu(
                expanded = showHeaderOverflow,
                onDismissRequest = { showHeaderOverflow = false },
                containerColor = colors.surface,
              ) {
                DropdownMenuItem(
                  text = {
                    Text(
                      text = "Clear Expired (${uiState.expiredCount})",
                      color = colors.danger,
                    )
                  },
                  leadingIcon = {
                    Icon(
                      imageVector = Icons.Outlined.DeleteSweep,
                      contentDescription = null,
                      tint = colors.danger,
                    )
                  },
                  onClick = {
                    showHeaderOverflow = false
                    onClearExpired()
                  },
                  modifier = Modifier.testTag("clear_expired_button"),
                )
              }
            }
          }
        }
      }

      ProviderStatusBanner(
        connectionState = uiState.connectionState,
        errorMessage = uiState.errorMessage,
        onRetry = if (uiState.isGenerating) null else onGenerateMailbox,
        compact = uiState.errorMessage == null,
        modifier = Modifier.padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 6.dp),
      )

      if (showSearch) {
        OutlinedTextField(
          value = uiState.searchQuery,
          onValueChange = onSearchQueryChange,
          placeholder = {
            Text(
              text = stringResource(R.string.mailboxes_search_placeholder),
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
                  Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("mailboxes_clear_search_button"),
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
              .padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 4.dp)
              .heightIn(min = MidnightDimensions.inputHeight)
              .testTag("mailboxes_search_input"),
        )
      }

      when {
        totalSessions == 0 -> {
          EmptyStateView(
            icon = Icons.Outlined.MailOutline,
            title = stringResource(R.string.mailboxes_empty_title),
            subtitle = stringResource(R.string.mailboxes_empty_subtitle),
            actionLabel =
              if (uiState.isGenerating) "Creating…" else stringResource(R.string.generate_email),
            onAction = if (uiState.isGenerating) null else onGenerateMailbox,
            actionTestTag = "mailboxes_empty_generate_button",
          )
        }
        uiState.sessions.isEmpty() -> {
          EmptyStateView(
            icon = Icons.Outlined.SearchOff,
            title = stringResource(R.string.inbox_search_empty_title),
            subtitle = stringResource(R.string.inbox_search_empty_subtitle),
            actionLabel = stringResource(R.string.inbox_clear_filters),
            onAction = { onSearchQueryChange("") },
            actionTestTag = "mailboxes_clear_filters_button",
          )
        }
        else -> {
          LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("mailbox_sessions_list"),
            contentPadding =
              PaddingValues(
                horizontal = MidnightSpacing.screenHorizontal,
                vertical = MidnightSpacing.component,
              ),
            verticalArrangement = Arrangement.spacedBy(MidnightSpacing.compact),
          ) {
            if (uiState.activeSessions.isNotEmpty()) {
              item(key = "header_active") {
                Text(
                  text = stringResource(R.string.mailboxes_active_group, uiState.activeSessions.size),
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.secondaryText,
                  fontWeight = FontWeight.SemiBold,
                  modifier =
                    Modifier
                      .padding(top = 2.dp, bottom = 2.dp)
                      .testTag("mailboxes_active_group_header"),
                )
              }
              items(uiState.activeSessions, key = { it.mailbox.id }) { item ->
                MailboxSessionRow(
                  item = item,
                  onSelect = { onSelectMailbox(item.mailbox.id) },
                  onCopyAddress = { onCopyAddress(item.mailbox.address) },
                  onRequestDelete = { onRequestDeleteMailbox(item.mailbox.id) },
                )
              }
            }

            if (uiState.expiredSessions.isNotEmpty()) {
              item(key = "header_expired") {
                Spacer(modifier = Modifier.height(if (uiState.activeSessions.isNotEmpty()) 6.dp else 0.dp))
                Text(
                  text = stringResource(R.string.mailboxes_expired_group, uiState.expiredSessions.size),
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.secondaryText,
                  fontWeight = FontWeight.SemiBold,
                  modifier =
                    Modifier
                      .padding(top = 2.dp, bottom = 2.dp)
                      .testTag("mailboxes_expired_group_header"),
                )
              }
              items(uiState.expiredSessions, key = { it.mailbox.id }) { item ->
                MailboxSessionRow(
                  item = item,
                  onSelect = { onSelectMailbox(item.mailbox.id) },
                  onCopyAddress = { onCopyAddress(item.mailbox.address) },
                  onRequestDelete = { onRequestDeleteMailbox(item.mailbox.id) },
                )
              }
            }
          }
        }
      }
    }
  }

  uiState.pendingDeleteMailbox?.let { pending ->
    AlertDialog(
      onDismissRequest = onDismissDeleteConfirmation,
      containerColor = colors.surface,
      titleContentColor = colors.primaryText,
      textContentColor = colors.secondaryText,
      shape = RoundedCornerShape(MidnightRadius.dialog),
      modifier = Modifier.testTag("delete_mailbox_confirm_dialog"),
      icon = {
        Icon(
          imageVector = Icons.Outlined.DeleteOutline,
          contentDescription = null,
          tint = colors.danger,
        )
      },
      title = {
        Text(
          text = stringResource(R.string.delete_mailbox_confirm_title),
          style = MaterialTheme.typography.titleLarge,
        )
      },
      text = {
        Text(
          text = stringResource(R.string.delete_mailbox_confirm_body, pending.mailbox.address),
          style = MaterialTheme.typography.bodyMedium,
          color = colors.secondaryText,
        )
      },
      confirmButton = {
        Button(
          onClick = onConfirmDeleteMailbox,
          shape = RoundedCornerShape(MidnightRadius.input),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = colors.danger,
              contentColor = Color.White,
            ),
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("confirm_delete_mailbox_button"),
        ) {
          Text(stringResource(R.string.delete_confirm_action))
        }
      },
      dismissButton = {
        TextButton(
          onClick = onDismissDeleteConfirmation,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("cancel_delete_mailbox_button"),
        ) {
          Text(stringResource(R.string.cancel_action), color = colors.secondaryText)
        }
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MailboxSessionRow(
  item: MailboxSessionItem,
  onSelect: () -> Unit,
  onCopyAddress: () -> Unit,
  onRequestDelete: () -> Unit,
) {
  val colors = MaterialTheme.midnightColors
  val reducedMotion = MaterialTheme.reducedMotion
  var showRowMenu by remember { mutableStateOf(false) }

  val targetBorder =
    when {
      item.isSelected -> colors.signalBlue
      else -> colors.divider
    }
  val targetBg =
    when {
      item.isSelected -> colors.signalBlueContainer.copy(alpha = 0.25f)
      item.isExpired -> colors.surfaceMuted.copy(alpha = 0.55f)
      else -> colors.surface
    }

  val borderColor by
    animateColorAsState(
      targetValue = targetBorder,
      animationSpec = MidnightMotion.smallTransitionTween(reducedMotion),
      label = "mailbox_border",
    )
  val containerColor by
    animateColorAsState(
      targetValue = targetBg,
      animationSpec = MidnightMotion.smallTransitionTween(reducedMotion),
      label = "mailbox_bg",
    )

  Surface(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onSelect)
        .testTag("mailbox_session_${item.mailbox.id}"),
    shape = RoundedCornerShape(MidnightRadius.card),
    color = containerColor,
    border =
      BorderStroke(
        if (item.isSelected) 1.5.dp else MidnightDimensions.hairlineBorder,
        borderColor,
      ),
  ) {
    Row(
      modifier =
        Modifier
          .padding(start = 18.dp, end = 6.dp, top = 16.dp, bottom = 16.dp)
          .alpha(if (item.isExpired && !item.isSelected) 0.72f else 1f),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          MailboxStatusPill(
            isExpired = item.isExpired,
            remainingMillis = item.remainingMillis,
          )
          Text(
            text = item.mailbox.providerType.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondaryText,
          )
          if (item.isSelected) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = colors.signalBlue,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = stringResource(R.string.active_session_badge),
                style = MaterialTheme.typography.labelSmall,
                color = colors.signalBlue,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
          if (item.unreadCount > 0) {
            Surface(
              shape = CircleShape,
              color = colors.accentOrangeContainer,
              border =
                BorderStroke(
                  MidnightDimensions.hairlineBorder,
                  colors.accentOrange.copy(alpha = 0.35f),
                ),
              modifier = Modifier.testTag("mailbox_unread_badge_${item.mailbox.id}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.MarkEmailUnread,
                  contentDescription = null,
                  tint = colors.accentOrange,
                  modifier = Modifier.size(11.dp),
                )
                Text(
                  text = stringResource(R.string.unread_badge_count, item.unreadCount),
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.accentOrange,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }
          }
        }

        Text(
          text = item.mailbox.address,
          style = MidnightMonoStyles.addressHero,
          color = colors.primaryText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text =
              if (item.isExpired) {
                "Session expired"
              } else {
                "${TimeFormatter.formatCountdown(item.remainingMillis)} left"
              },
            style = MidnightMonoStyles.metadata,
            color = if (item.isExpired) colors.danger else colors.secondaryText,
          )
          Text(
            text = "${item.messageCount} message(s)",
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryText,
          )
        }
      }

      Box {
        IconButton(
          onClick = { showRowMenu = true },
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("mailbox_more_${item.mailbox.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.MoreVert,
            contentDescription = stringResource(R.string.mailboxes_more_actions_cd),
            tint = colors.secondaryText,
          )
        }
        DropdownMenu(
          expanded = showRowMenu,
          onDismissRequest = { showRowMenu = false },
          containerColor = colors.surface,
        ) {
          DropdownMenuItem(
            text = {
              Text(
                text = stringResource(R.string.mailbox_copy_address_action),
                color = colors.primaryText,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = null,
                tint = colors.secondaryText,
              )
            },
            onClick = {
              showRowMenu = false
              onCopyAddress()
            },
            modifier = Modifier.testTag("copy_mailbox_${item.mailbox.id}"),
          )
          DropdownMenuItem(
            text = {
              Text(
                text = stringResource(R.string.mailbox_open_inbox_action),
                color = colors.primaryText,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.Inbox,
                contentDescription = null,
                tint = colors.signalBlue,
              )
            },
            onClick = {
              showRowMenu = false
              onSelect()
            },
            modifier = Modifier.testTag("open_mailbox_${item.mailbox.id}"),
          )
          DropdownMenuItem(
            text = {
              Text(
                text = stringResource(R.string.delete_mailbox),
                color = colors.danger,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = colors.danger,
              )
            },
            onClick = {
              showRowMenu = false
              onRequestDelete()
            },
            modifier = Modifier.testTag("delete_mailbox_${item.mailbox.id}"),
          )
        }
      }
    }
  }
}
