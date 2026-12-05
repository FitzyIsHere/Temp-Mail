package com.example.ui.screens.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SyncDisabled
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.di.TempMailAppContainer
import com.example.domain.model.ProviderType
import com.example.domain.repository.MockEmailScenario
import com.example.ui.components.AnimatedCopyIcon
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpirationCountdownBar
import com.example.ui.components.InjectMockEmailSheet
import com.example.ui.components.MailboxStatusPill
import com.example.ui.components.MidnightPanel
import com.example.ui.components.MidnightPrimaryButton
import com.example.ui.components.MidnightSecondaryButton
import com.example.ui.components.ProviderStatusBanner
import com.example.ui.components.ThemeToggleButton
import com.example.ui.components.rememberCopyFeedbackController
import com.example.ui.theme.MidnightDimensions
import com.example.ui.theme.MidnightMonoStyles
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.MidnightSpacing
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.midnightColors

@Composable
fun HomeScreen(
  uiState: HomeUiState,
  themePreference: ThemePreference,
  onCycleTheme: () -> Unit,
  onGenerateEmail: () -> Unit,
  onCopyEmail: (String) -> Unit,
  onRefreshInbox: () -> Unit,
  onRetryConnection: () -> Unit,
  onToggleAutoRefresh: () -> Unit,
  onToggleNotifications: (Boolean) -> Unit = {},
  onNotificationPermissionDenied: (String) -> Unit = {},
  onOpenInbox: () -> Unit,
  onOpenMailboxes: () -> Unit,
  onSwitchProvider: (ProviderType) -> Unit,
  onInjectMockScenario: (MockEmailScenario) -> Unit,
  onInjectCustomMock: (String, String, String, String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showInjectSheet by remember { mutableStateOf(false) }
  val colors = MaterialTheme.midnightColors
  val context = LocalContext.current
  val permissionDeniedMessage = stringResource(R.string.notifications_permission_denied)
  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        onToggleNotifications(true)
      } else {
        onNotificationPermissionDenied(permissionDeniedMessage)
      }
    }

  val handleToggleNotifications: (Boolean) -> Unit = { checked ->
    if (!checked) {
      onToggleNotifications(false)
    } else if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
    ) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      onToggleNotifications(true)
    }
  }

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxSize()
        .drawBehind {
          val haloColor =
            if (colors.isDark) colors.signalBlue.copy(alpha = 0.11f) else colors.signalBlue.copy(alpha = 0.05f)
          val center = Offset(x = size.width * 0.5f, y = size.height * 0.22f)
          val radius = size.width.coerceAtLeast(320f) * 0.85f
          drawRect(
            brush =
              Brush.radialGradient(
                colors = listOf(haloColor, Color.Transparent),
                center = center,
                radius = radius,
              ),
          )
        },
  ) {
    val isWide = maxWidth >= 720.dp

    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(modifier = Modifier.fillMaxWidth().widthIn(max = MidnightDimensions.maxContentWidth)) {
        // Minimal Midnight Signal Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.home_title),
              style = MaterialTheme.typography.headlineMedium,
              color = colors.primaryText,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = stringResource(R.string.home_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = colors.secondaryText,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (uiState.isDebugMode) {
              FilterChip(
                selected = uiState.activeProviderType == ProviderType.MOCK,
                onClick = {
                  val next =
                    if (uiState.activeProviderType == ProviderType.MAIL_TM) {
                      ProviderType.MOCK
                    } else {
                      ProviderType.MAIL_TM
                    }
                  onSwitchProvider(next)
                },
                label = {
                  Text(
                    text = if (uiState.activeProviderType == ProviderType.MOCK) "Mock" else "Mail.tm",
                    style = MaterialTheme.typography.labelSmall,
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
                    selected = uiState.activeProviderType == ProviderType.MOCK,
                    borderColor = colors.divider,
                    selectedBorderColor = colors.signalBlue.copy(alpha = 0.45f),
                  ),
                modifier =
                  Modifier
                    .padding(end = 4.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("debug_provider_switch"),
              )
            }
            ThemeToggleButton(
              themePreference = themePreference,
              onCycleTheme = onCycleTheme,
            )
          }
        }

        Spacer(modifier = Modifier.height(MidnightSpacing.component))

        ProviderStatusBanner(
          connectionState = uiState.connectionState,
          errorMessage = uiState.errorMessage,
          onRetry = onRetryConnection,
          compact = uiState.errorMessage.isNullOrBlank(),
        )

        Spacer(modifier = Modifier.height(MidnightSpacing.section))

        val active = uiState.activeMailbox
        if (active == null) {
          EmptyStateView(
            icon = Icons.Outlined.MailOutline,
            title = stringResource(R.string.no_active_mailbox),
            subtitle =
              uiState.errorMessage
                ?: stringResource(R.string.inbox_no_mailbox_subtitle),
            actionLabel =
              if (uiState.isCreatingMailbox) "Creating…" else stringResource(R.string.generate_email),
            onAction = if (uiState.isCreatingMailbox) null else onGenerateEmail,
            actionTestTag = "generate_email_button",
          )
        } else {
          if (isWide) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(MidnightSpacing.component),
              verticalAlignment = Alignment.Top,
            ) {
              ActiveMailboxPanel(
                uiState = uiState,
                address = active.address,
                onCopyEmail = { onCopyEmail(active.address) },
                onGenerateEmail = onGenerateEmail,
                onRefreshInbox = onRefreshInbox,
                onToggleAutoRefresh = onToggleAutoRefresh,
                modifier = Modifier.weight(1.35f),
              )
              HomeQuickSummaryPanel(
                uiState = uiState,
                onOpenInbox = onOpenInbox,
                onOpenMailboxes = onOpenMailboxes,
                onOpenInjectSheet = { showInjectSheet = true },
                onToggleNotifications = handleToggleNotifications,
                modifier = Modifier.weight(1f),
              )
            }
          } else {
            ActiveMailboxPanel(
              uiState = uiState,
              address = active.address,
              onCopyEmail = { onCopyEmail(active.address) },
              onGenerateEmail = onGenerateEmail,
              onRefreshInbox = onRefreshInbox,
              onToggleAutoRefresh = onToggleAutoRefresh,
            )
            Spacer(modifier = Modifier.height(MidnightSpacing.component))
            HomeQuickSummaryPanel(
              uiState = uiState,
              onOpenInbox = onOpenInbox,
              onOpenMailboxes = onOpenMailboxes,
              onOpenInjectSheet = { showInjectSheet = true },
              onToggleNotifications = handleToggleNotifications,
            )
          }
        }
      }
    }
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
private fun ActiveMailboxPanel(
  uiState: HomeUiState,
  address: String,
  onCopyEmail: () -> Unit,
  onGenerateEmail: () -> Unit,
  onRefreshInbox: () -> Unit,
  onToggleAutoRefresh: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors
  val (isCopied, triggerCopyFeedback) = rememberCopyFeedbackController()

  MidnightPanel(
    modifier = modifier,
    borderColor = if (uiState.isExpired) colors.danger.copy(alpha = 0.45f) else colors.divider,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.current_mailbox_label),
        style = MaterialTheme.typography.labelLarge,
        color = colors.secondaryText,
      )
      MailboxStatusPill(
        isExpired = uiState.isExpired,
        remainingMillis = uiState.remainingMillis,
      )
    }

    // Recessed Midnight Signal Address Well
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(MidnightRadius.input),
      color = colors.surfaceMuted,
      border =
        BorderStroke(
          MidnightDimensions.hairlineBorder,
          if (isCopied) colors.success.copy(alpha = 0.55f) else colors.divider,
        ),
    ) {
      Row(
        modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SelectionContainer(modifier = Modifier.weight(1f)) {
          Text(
            text = address,
            style = MidnightMonoStyles.addressHero,
            color = colors.primaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("current_mailbox_address"),
          )
        }
        IconButton(
          onClick = {
            onCopyEmail()
            triggerCopyFeedback()
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("copy_email_button"),
        ) {
          AnimatedCopyIcon(
            isCopied = isCopied,
            copyContentDescription = stringResource(R.string.copy_email),
            size = 20.dp,
          )
        }
      }
    }

    ExpirationCountdownBar(
      remainingMillis = uiState.remainingMillis,
      progressFraction = uiState.progressFraction,
      isExpired = uiState.isExpired,
    )

    if (uiState.activeMailbox?.providerType == ProviderType.MAIL_TM) {
      FilterChip(
        selected = uiState.autoRefreshEnabled && !uiState.isExpired,
        onClick = onToggleAutoRefresh,
        enabled = !uiState.isExpired,
        leadingIcon = {
          Icon(
            imageVector =
              if (uiState.autoRefreshEnabled && !uiState.isExpired) {
                Icons.Outlined.Sync
              } else {
                Icons.Outlined.SyncDisabled
              },
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
        },
        label = {
          val backoffNote =
            if (uiState.currentPollIntervalSeconds > TempMailAppContainer.FOREGROUND_POLL_INTERVAL_SECONDS) {
              " (backoff ${uiState.currentPollIntervalSeconds}s)"
            } else {
              ""
            }
          Text(
            text =
              when {
                uiState.isExpired -> stringResource(R.string.auto_refresh_paused)
                uiState.autoRefreshEnabled ->
                  "Polling in ${uiState.autoRefreshSecondsRemaining}s$backoffNote"
                else -> "Polling paused"
              },
            style = MaterialTheme.typography.labelMedium,
          )
        },
        colors =
          FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceMuted,
            labelColor = colors.secondaryText,
            iconColor = colors.secondaryText,
            selectedContainerColor = colors.signalBlueContainer.copy(alpha = 0.7f),
            selectedLabelColor = colors.onSignalBlueContainer,
            selectedLeadingIconColor = colors.signalBlue,
          ),
        border =
          FilterChipDefaults.filterChipBorder(
            enabled = !uiState.isExpired,
            selected = uiState.autoRefreshEnabled && !uiState.isExpired,
            borderColor = colors.divider,
            selectedBorderColor = colors.signalBlue.copy(alpha = 0.35f),
          ),
        modifier = Modifier.testTag("auto_refresh_chip"),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(MidnightSpacing.compact),
    ) {
      MidnightPrimaryButton(
        onClick = onGenerateEmail,
        enabled = !uiState.isCreatingMailbox,
        isLoading = uiState.isCreatingMailbox,
        useAccentHighlight = uiState.isExpired,
        modifier = Modifier.weight(1f).testTag("generate_email_button"),
      ) {
        if (!uiState.isCreatingMailbox) {
          Icon(
            imageVector = Icons.Outlined.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
          text = stringResource(R.string.generate_email),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      MidnightSecondaryButton(
        onClick = onRefreshInbox,
        enabled = !uiState.isRefreshing && !uiState.isExpired,
        isLoading = uiState.isRefreshing,
        modifier = Modifier.weight(1f).testTag("refresh_inbox_button"),
      ) {
        if (!uiState.isRefreshing) {
          Icon(
            imageVector = Icons.Outlined.Refresh,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
          text = stringResource(R.string.refresh_inbox),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun HomeQuickSummaryPanel(
  uiState: HomeUiState,
  onOpenInbox: () -> Unit,
  onOpenMailboxes: () -> Unit,
  onOpenInjectSheet: () -> Unit,
  onToggleNotifications: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors

  MidnightPanel(modifier = modifier) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable(onClick = onOpenInbox)
          .padding(vertical = 4.dp)
          .testTag("inbox_summary_row"),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(MidnightRadius.chip),
          color = colors.signalBlueContainer,
          modifier = Modifier.size(42.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Outlined.Inbox,
              contentDescription = null,
              tint = colors.signalBlue,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Column {
          Text(
            text = stringResource(R.string.messages_count_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.secondaryText,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "${uiState.messageCount}",
              style = MaterialTheme.typography.headlineSmall,
              color = colors.primaryText,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.testTag("inbox_message_count"),
            )
            if (uiState.unreadCount > 0) {
              Surface(
                shape = CircleShape,
                color = colors.accentOrangeContainer,
                border = BorderStroke(MidnightDimensions.hairlineBorder, colors.accentOrange.copy(alpha = 0.3f)),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.MarkEmailUnread,
                    contentDescription = null,
                    tint = colors.accentOrange,
                    modifier = Modifier.size(12.dp),
                  )
                  Text(
                    text = "${uiState.unreadCount} unread",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accentOrange,
                    fontWeight = FontWeight.SemiBold,
                  )
                }
              }
            }
          }
        }
      }
      Icon(
        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
        contentDescription = stringResource(R.string.view_inbox_cta),
        tint = colors.secondaryText,
      )
    }

    HorizontalDivider(thickness = MidnightDimensions.hairlineBorder, color = colors.divider)

    MidnightSecondaryButton(
      onClick = onOpenInbox,
      modifier = Modifier.fillMaxWidth().testTag("open_inbox_button"),
    ) {
      Text(stringResource(R.string.view_inbox_cta))
    }

    HorizontalDivider(thickness = MidnightDimensions.hairlineBorder, color = colors.divider)

    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable { onToggleNotifications(!uiState.notificationsEnabled) }
          .padding(vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(MidnightRadius.chip),
        color =
          if (uiState.notificationsEnabled) {
            colors.accentOrangeContainer
          } else {
            colors.surfaceMuted
          },
        modifier = Modifier.size(36.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector =
              if (uiState.notificationsEnabled) {
                Icons.Outlined.NotificationsActive
              } else {
                Icons.Outlined.NotificationsNone
              },
            contentDescription = null,
            tint = if (uiState.notificationsEnabled) colors.accentOrange else colors.secondaryText,
            modifier = Modifier.size(18.dp),
          )
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.notifications_section_title),
          style = MaterialTheme.typography.labelLarge,
          color = colors.primaryText,
        )
        Text(
          text = stringResource(R.string.notifications_toggle_desc),
          style = MaterialTheme.typography.bodySmall,
          color = colors.secondaryText,
        )
      }
      Switch(
        checked = uiState.notificationsEnabled,
        onCheckedChange = onToggleNotifications,
        colors =
          SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = colors.accentOrange,
            uncheckedThumbColor = colors.secondaryText,
            uncheckedTrackColor = colors.surfaceMuted,
            uncheckedBorderColor = colors.divider,
          ),
        modifier = Modifier.testTag("notifications_switch"),
      )
    }

    HorizontalDivider(thickness = MidnightDimensions.hairlineBorder, color = colors.divider)

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (uiState.isDebugMode && uiState.activeMailbox?.providerType == ProviderType.MOCK) {
        TextButton(
          onClick = onOpenInjectSheet,
          enabled = !uiState.isExpired,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("inject_mock_email_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Science,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.inject_mock_email))
        }
      } else {
        Spacer(modifier = Modifier.width(1.dp))
      }

      TextButton(
        onClick = onOpenMailboxes,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("manage_mailboxes_button"),
      ) {
        Text(
          text = "Sessions (${uiState.totalMailboxCount})",
          color = colors.signalBlue,
        )
      }
    }
  }
}
