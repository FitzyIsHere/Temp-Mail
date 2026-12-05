package com.example.ui.screens.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.EmailMessage
import com.example.domain.model.VerificationLink
import com.example.ui.components.AnimatedCopyIcon
import com.example.ui.components.BlockedUrlDialog
import com.example.ui.components.CopiedFeedbackText
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MidnightPanel
import com.example.ui.components.MidnightPrimaryButton
import com.example.ui.components.MidnightSecondaryButton
import com.example.ui.components.MockBadgePill
import com.example.ui.components.SafeEmailWebView
import com.example.ui.components.UrlConfirmationDialog
import com.example.ui.components.rememberCopyFeedbackController
import com.example.ui.theme.MidnightDimensions
import com.example.ui.theme.MidnightMonoStyles
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.MidnightSpacing
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.midnightColors
import com.example.ui.util.TimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailDetailScreen(
  uiState: EmailDetailUiState,
  themePreference: ThemePreference,
  onBack: () -> Unit,
  onRetryLoad: () -> Unit,
  onRequestDeleteMessage: () -> Unit,
  onConfirmDeleteMessage: () -> Unit,
  onDismissDeleteConfirmation: () -> Unit,
  onCopyOtp: (String) -> Unit,
  onCopyBody: (String) -> Unit = {},
  onSelectContentMode: (EmailContentMode) -> Unit,
  onRequestOpenLink: (VerificationLink) -> Unit,
  onRequestOpenRawUrl: (String) -> Unit,
  onConfirmOpenLink: (VerificationLink) -> Unit,
  onDismissLinkConfirmation: () -> Unit,
  onDismissBlockedAlert: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark =
    when (themePreference) {
      ThemePreference.SYSTEM -> isSystemInDarkTheme()
      ThemePreference.LIGHT -> false
      ThemePreference.DARK -> true
    }
  val colors = MaterialTheme.midnightColors

  Column(modifier = modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    TopAppBar(
      colors =
        TopAppBarDefaults.topAppBarColors(
          containerColor = colors.background,
          titleContentColor = colors.primaryText,
          navigationIconContentColor = colors.primaryText,
          actionIconContentColor = colors.secondaryText,
        ),
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = stringResource(R.string.email_detail_title),
            style = MaterialTheme.typography.titleLarge,
          )
          if (uiState.isDebugMode && uiState.email?.isMockData == true) {
            MockBadgePill()
          }
        }
      },
      navigationIcon = {
        IconButton(
          onClick = onBack,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.back_content_description),
          )
        }
      },
      actions = {
        if (uiState.email != null) {
          IconButton(
            onClick = onRequestDeleteMessage,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("detail_delete_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.delete_message_cd),
            )
          }
        }
      },
    )

    if (uiState.isLoadingBody) {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth(),
        color = colors.signalBlue,
        trackColor = colors.surfaceMuted,
      )
    }

    val email = uiState.email
    if (email == null) {
      Column(
        modifier = Modifier.fillMaxSize().padding(MidnightSpacing.screenHorizontal),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = "Message is no longer available",
          style = MaterialTheme.typography.titleMedium,
          color = colors.secondaryText,
        )
      }
      return@Column
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useTwoPaneReader = maxWidth >= 840.dp

      if (useTwoPaneReader) {
        Row(
          modifier =
            Modifier
              .fillMaxSize()
              .widthIn(max = 1120.dp)
              .padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
          Column(
            modifier = Modifier.weight(0.42f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(MidnightSpacing.component),
          ) {
            EmailHeaderAndActionsSection(
              uiState = uiState,
              email = email,
              onRetryLoad = onRetryLoad,
              onCopyOtp = onCopyOtp,
              onRequestOpenLink = onRequestOpenLink,
            )
          }
          Column(
            modifier = Modifier.weight(0.58f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(MidnightSpacing.compact),
          ) {
            EmailReaderPane(
              email = email,
              contentMode = uiState.contentMode,
              isDark = isDark,
              onSelectContentMode = onSelectContentMode,
              onCopyBody = onCopyBody,
              onRequestOpenRawUrl = onRequestOpenRawUrl,
            )
          }
        }
      } else {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .widthIn(max = MidnightDimensions.maxContentWidth)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(MidnightSpacing.component),
        ) {
          EmailHeaderAndActionsSection(
            uiState = uiState,
            email = email,
            onRetryLoad = onRetryLoad,
            onCopyOtp = onCopyOtp,
            onRequestOpenLink = onRequestOpenLink,
          )
          EmailReaderPane(
            email = email,
            contentMode = uiState.contentMode,
            isDark = isDark,
            onSelectContentMode = onSelectContentMode,
            onCopyBody = onCopyBody,
            onRequestOpenRawUrl = onRequestOpenRawUrl,
          )
          Spacer(modifier = Modifier.height(16.dp))
        }
      }
    }
  }

  uiState.pendingLinkConfirmation?.let { link ->
    UrlConfirmationDialog(
      link = link,
      onConfirmOpen = onConfirmOpenLink,
      onDismiss = onDismissLinkConfirmation,
    )
  }

  uiState.blockedLinkAlert?.let { blocked ->
    BlockedUrlDialog(
      link = blocked,
      onDismiss = onDismissBlockedAlert,
    )
  }

  if (uiState.showDeleteConfirmation) {
    AlertDialog(
      onDismissRequest = onDismissDeleteConfirmation,
      containerColor = colors.surface,
      titleContentColor = colors.primaryText,
      textContentColor = colors.secondaryText,
      shape = RoundedCornerShape(MidnightRadius.dialog),
      modifier = Modifier.testTag("detail_delete_confirm_dialog"),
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
        Text(
          text = stringResource(R.string.delete_message_confirm_body),
          style = MaterialTheme.typography.bodyMedium,
          color = colors.secondaryText,
        )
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
            Modifier.minimumInteractiveComponentSize().testTag("confirm_delete_detail_button"),
        ) {
          Text(stringResource(R.string.delete_confirm_action))
        }
      },
      dismissButton = {
        TextButton(
          onClick = onDismissDeleteConfirmation,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("cancel_delete_detail_button"),
        ) {
          Text(stringResource(R.string.cancel_action), color = colors.secondaryText)
        }
      },
    )
  }
}

@Composable
private fun EmailHeaderAndActionsSection(
  uiState: EmailDetailUiState,
  email: EmailMessage,
  onRetryLoad: () -> Unit,
  onCopyOtp: (String) -> Unit,
  onRequestOpenLink: (VerificationLink) -> Unit,
) {
  val colors = MaterialTheme.midnightColors

  if (uiState.loadError != null) {
    Surface(
      shape = RoundedCornerShape(MidnightRadius.input),
      color = colors.dangerContainer.copy(alpha = 0.55f),
      border = BorderStroke(MidnightDimensions.hairlineBorder, colors.danger.copy(alpha = 0.4f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = uiState.loadError,
          style = MaterialTheme.typography.bodySmall,
          color = colors.primaryText,
          modifier = Modifier.weight(1f),
        )
        TextButton(
          onClick = onRetryLoad,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_retry_button"),
        ) {
          Text(stringResource(R.string.retry_action), color = colors.signalBlue)
        }
      }
    }
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = email.subject,
      style = MaterialTheme.typography.headlineSmall,
      color = colors.primaryText,
      fontWeight = FontWeight.SemiBold,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "${stringResource(R.string.from_label)}: ${email.senderName} <${email.senderAddress}>",
        style = MaterialTheme.typography.bodySmall,
        color = colors.secondaryText,
        modifier = Modifier.weight(1f),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = TimeFormatter.formatDetailTimestamp(email.receivedAtMillis),
        style = MidnightMonoStyles.metadata,
        color = colors.secondaryText,
      )
    }
    if (uiState.recipientAddress.isNotBlank()) {
      Text(
        text = "${stringResource(R.string.to_label)}: ${uiState.recipientAddress}",
        style = MidnightMonoStyles.metadata,
        color = colors.secondaryText,
      )
    }
  }

  HorizontalDivider(thickness = MidnightDimensions.hairlineBorder, color = colors.divider)

  email.extractedOtp?.let { otp ->
    val (otpCopied, triggerOtpCopied) = rememberCopyFeedbackController()

    MidnightPanel(
      shape = RoundedCornerShape(MidnightRadius.card),
      containerColor = colors.signalBlueContainer.copy(alpha = 0.42f),
      borderColor = colors.signalBlue.copy(alpha = 0.45f),
      contentPadding = MidnightSpacing.cardPadding,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Password,
              contentDescription = null,
              tint = colors.signalBlue,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = stringResource(R.string.extracted_otp_title),
              style = MaterialTheme.typography.labelMedium,
              color = colors.onSignalBlueContainer,
            )
          }
          Spacer(modifier = Modifier.height(6.dp))
          SelectionContainer {
            Text(
              text = otp,
              style = MidnightMonoStyles.otpSpotlight,
              color = colors.primaryText,
              modifier = Modifier.testTag("detail_extracted_otp_text"),
            )
          }
        }
        Spacer(modifier = Modifier.width(12.dp))
        MidnightPrimaryButton(
          onClick = {
            onCopyOtp(otp)
            triggerOtpCopied()
          },
          modifier = Modifier.testTag("detail_copy_otp_button"),
        ) {
          AnimatedCopyIcon(
            isCopied = otpCopied,
            copyContentDescription = stringResource(R.string.copy_otp_button),
            defaultTint = Color.White,
            size = 17.dp,
          )
          Spacer(modifier = Modifier.width(6.dp))
          CopiedFeedbackText(
            isCopied = otpCopied,
            defaultLabel = stringResource(R.string.copy_otp_button),
            copiedLabel = "Copied",
          )
        }
      }
    }
  }

  if (email.verificationLinks.isNotEmpty()) {
    MidnightPanel(
      shape = RoundedCornerShape(MidnightRadius.card),
      contentPadding = 18.dp,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.Link,
          contentDescription = null,
          tint = colors.accentOrange,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = stringResource(R.string.verification_links_title),
          style = MaterialTheme.typography.titleSmall,
          color = colors.primaryText,
          fontWeight = FontWeight.SemiBold,
        )
      }

      email.verificationLinks.forEachIndexed { index, link ->
        if (index > 0) {
          HorizontalDivider(
            thickness = MidnightDimensions.hairlineBorder,
            color = colors.divider,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = link.label,
              style = MaterialTheme.typography.labelLarge,
              color = if (link.isSafeToOpen) colors.primaryText else colors.danger,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = if (link.isSafeToOpen) link.url else (link.rejectionReason ?: link.url),
              style = MidnightMonoStyles.metadata,
              color = colors.secondaryText,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          if (link.isSafeToOpen) {
            MidnightSecondaryButton(
              onClick = { onRequestOpenLink(link) },
              modifier = Modifier.testTag("open_verification_link_button_$index"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = colors.signalBlue,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(stringResource(R.string.open_verification_link))
            }
          } else {
            IconButton(
              onClick = { onRequestOpenLink(link) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                imageVector = Icons.Outlined.GppBad,
                contentDescription = stringResource(R.string.unsafe_link_blocked),
                tint = colors.danger,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EmailReaderPane(
  email: EmailMessage,
  contentMode: EmailContentMode,
  isDark: Boolean,
  onSelectContentMode: (EmailContentMode) -> Unit,
  onCopyBody: (String) -> Unit,
  onRequestOpenRawUrl: (String) -> Unit,
) {
  val colors = MaterialTheme.midnightColors
  val hasHtml = email.sanitizedHtmlBody.isNotBlank()
  val readablePlain = email.plainTextBody.ifBlank { email.intro }.trim()
  val (bodyCopied, triggerBodyCopied) = rememberCopyFeedbackController()

  val segmentedColors =
    SegmentedButtonDefaults.colors(
      activeContainerColor = colors.signalBlueContainer,
      activeContentColor = colors.onSignalBlueContainer,
      activeBorderColor = colors.signalBlue.copy(alpha = 0.45f),
      inactiveContainerColor = colors.surface,
      inactiveContentColor = colors.secondaryText,
      inactiveBorderColor = colors.divider,
      disabledInactiveContainerColor = colors.surface.copy(alpha = 0.5f),
      disabledInactiveContentColor = colors.secondaryText.copy(alpha = 0.45f),
      disabledInactiveBorderColor = colors.divider.copy(alpha = 0.5f),
    )

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
      SegmentedButton(
        selected = hasHtml && contentMode == EmailContentMode.SANITIZED_HTML,
        enabled = hasHtml,
        onClick = { onSelectContentMode(EmailContentMode.SANITIZED_HTML) },
        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        colors = segmentedColors,
        modifier = Modifier.testTag("view_mode_html"),
      ) {
        Text(stringResource(R.string.view_mode_html), maxLines = 1)
      }
      SegmentedButton(
        selected = !hasHtml || contentMode == EmailContentMode.PLAINTEXT,
        onClick = { onSelectContentMode(EmailContentMode.PLAINTEXT) },
        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        colors = segmentedColors,
        modifier = Modifier.testTag("view_mode_plain"),
      ) {
        Text(stringResource(R.string.view_mode_plain), maxLines = 1)
      }
    }

    if (readablePlain.isNotBlank()) {
      TextButton(
        onClick = {
          onCopyBody(readablePlain)
          triggerBodyCopied()
        },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("detail_copy_body_button"),
      ) {
        AnimatedCopyIcon(
          isCopied = bodyCopied,
          copyContentDescription = stringResource(R.string.detail_copy_body_action),
          size = 16.dp,
        )
        Spacer(modifier = Modifier.width(6.dp))
        CopiedFeedbackText(
          isCopied = bodyCopied,
          defaultLabel = stringResource(R.string.detail_copy_body_action),
          copiedLabel = "Copied",
        )
      }
    }
  }

  if (!hasHtml && readablePlain.isNotBlank()) {
    Text(
      text = stringResource(R.string.detail_plaintext_only_note),
      style = MaterialTheme.typography.labelSmall,
      color = colors.secondaryText,
      modifier = Modifier.testTag("detail_plaintext_only_note"),
    )
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(MidnightRadius.cardLarge),
    color = colors.surface,
    border = BorderStroke(MidnightDimensions.hairlineBorder, colors.divider),
  ) {
    when {
      contentMode == EmailContentMode.SANITIZED_HTML && hasHtml -> {
        SafeEmailWebView(
          sanitizedHtml = email.sanitizedHtmlBody,
          isDarkTheme = isDark,
          onLinkClicked = onRequestOpenRawUrl,
          modifier = Modifier.fillMaxWidth().padding(4.dp),
        )
      }
      readablePlain.isNotBlank() -> {
        SelectionContainer {
          Text(
            text = readablePlain,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
            color = colors.primaryText,
            modifier = Modifier.fillMaxWidth().padding(20.dp).testTag("detail_plaintext_body"),
          )
        }
      }
      else -> {
        EmptyStateView(
          icon = Icons.Outlined.Description,
          title = stringResource(R.string.detail_empty_body_title),
          subtitle = stringResource(R.string.detail_empty_body_subtitle),
          modifier = Modifier.testTag("detail_empty_body_state"),
        )
      }
    }
  }
}
