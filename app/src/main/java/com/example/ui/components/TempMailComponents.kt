package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ConnectionState
import com.example.ui.theme.MidnightDimensions
import com.example.ui.theme.MidnightMonoStyles
import com.example.ui.theme.MidnightMotion
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.MidnightSpacing
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.midnightColors
import com.example.ui.theme.reducedMotion
import com.example.ui.util.TimeFormatter

@Composable
fun ProviderStatusBanner(
  connectionState: ConnectionState,
  errorMessage: String? = null,
  onRetry: (() -> Unit)? = null,
  compact: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors
  val reducedMotion = MaterialTheme.reducedMotion

  val (dotColor, bgColor, borderColor, title) =
    when (connectionState) {
      ConnectionState.CONNECTING ->
        Quad(
          colors.signalBlue,
          colors.surface,
          colors.signalBlue.copy(alpha = 0.35f),
          stringResource(R.string.status_connecting),
        )
      ConnectionState.CONNECTED ->
        Quad(
          colors.success,
          colors.surface,
          colors.divider,
          stringResource(R.string.status_connected),
        )
      ConnectionState.OFFLINE ->
        Quad(
          colors.danger,
          colors.dangerContainer.copy(alpha = 0.45f),
          colors.danger.copy(alpha = 0.4f),
          stringResource(R.string.status_offline),
        )
      ConnectionState.AUTH_EXPIRED ->
        Quad(
          colors.danger,
          colors.dangerContainer.copy(alpha = 0.45f),
          colors.danger.copy(alpha = 0.4f),
          stringResource(R.string.status_auth_expired),
        )
      ConnectionState.PROVIDER_UNAVAILABLE ->
        Quad(
          colors.danger,
          colors.dangerContainer.copy(alpha = 0.45f),
          colors.danger.copy(alpha = 0.4f),
          stringResource(R.string.status_provider_unavailable),
        )
      ConnectionState.RATE_LIMITED ->
        Quad(
          colors.accentOrange,
          colors.accentOrangeContainer.copy(alpha = 0.45f),
          colors.accentOrange.copy(alpha = 0.45f),
          stringResource(R.string.status_rate_limited),
        )
      ConnectionState.LOCAL_MOCK ->
        Quad(
          colors.signalBlue,
          colors.signalBlueContainer.copy(alpha = 0.45f),
          colors.signalBlue.copy(alpha = 0.35f),
          stringResource(R.string.status_local_mock),
        )
    }

  val animatedBg by
    animateColorAsState(
      targetValue = bgColor,
      animationSpec = MidnightMotion.smallTransitionTween(reducedMotion),
      label = "status_banner_bg",
    )
  val animatedBorder by
    animateColorAsState(
      targetValue = borderColor,
      animationSpec = MidnightMotion.smallTransitionTween(reducedMotion),
      label = "status_banner_border",
    )

  val showRetry =
    onRetry != null &&
      connectionState in
        setOf(
          ConnectionState.OFFLINE,
          ConnectionState.AUTH_EXPIRED,
          ConnectionState.PROVIDER_UNAVAILABLE,
          ConnectionState.RATE_LIMITED,
        )

  Surface(
    modifier = modifier.fillMaxWidth().testTag("provider_status_banner"),
    color = animatedBg,
    shape = RoundedCornerShape(MidnightRadius.input),
    border = BorderStroke(MidnightDimensions.hairlineBorder, animatedBorder),
  ) {
    Row(
      modifier =
        Modifier.padding(
          horizontal = MidnightSpacing.component,
          vertical = if (compact) 8.dp else 10.dp,
        ),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (connectionState == ConnectionState.CONNECTING) {
        CircularProgressIndicator(
          modifier = Modifier.size(14.dp),
          strokeWidth = 2.dp,
          color = dotColor,
        )
      } else {
        Box(
          modifier =
            Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(dotColor),
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelMedium,
          color = colors.primaryText,
          fontWeight = FontWeight.SemiBold,
        )
        if (!compact && !errorMessage.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryText,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
          )
        }
      }

      if (showRetry) {
        TextButton(
          onClick = onRetry,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("provider_retry_button"),
        ) {
          Text(
            text = stringResource(R.string.retry_action),
            style = MaterialTheme.typography.labelLarge,
            color = if (connectionState == ConnectionState.RATE_LIMITED) colors.accentOrange else colors.signalBlue,
          )
        }
      }
    }
  }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun MockBadgePill(modifier: Modifier = Modifier) {
  val colors = MaterialTheme.midnightColors
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(MidnightRadius.chip),
    color = colors.surfaceMuted,
    border = BorderStroke(MidnightDimensions.hairlineBorder, colors.divider),
  ) {
    Text(
      text = stringResource(R.string.mock_badge),
      style = MaterialTheme.typography.labelSmall,
      color = colors.secondaryText,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

@Composable
fun MailboxStatusPill(
  isExpired: Boolean,
  remainingMillis: Long,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors
  val isWarning = !isExpired && remainingMillis <= 5L * 60L * 1000L

  val (bgColor, dotColor, label) =
    when {
      isExpired ->
        Triple(
          colors.dangerContainer.copy(alpha = 0.65f),
          colors.danger,
          stringResource(R.string.status_expired),
        )
      isWarning ->
        Triple(
          colors.accentOrangeContainer.copy(alpha = 0.65f),
          colors.accentOrange,
          stringResource(R.string.status_active),
        )
      else ->
        Triple(
          colors.successContainer.copy(alpha = 0.65f),
          colors.success,
          stringResource(R.string.status_active),
        )
    }

  Surface(
    modifier = modifier,
    shape = CircleShape,
    color = bgColor,
    border = BorderStroke(MidnightDimensions.hairlineBorder, dotColor.copy(alpha = 0.25f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(dotColor),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = dotColor,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

@Composable
fun ExpirationCountdownBar(
  remainingMillis: Long,
  progressFraction: Float,
  isExpired: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors
  val reducedMotion = MaterialTheme.reducedMotion
  val targetColor =
    when {
      isExpired -> colors.danger
      remainingMillis <= 5L * 60L * 1000L -> colors.accentOrange
      else -> colors.signalBlue
    }
  val tintColor by
    animateColorAsState(
      targetValue = targetColor,
      animationSpec = MidnightMotion.smallTransitionTween(reducedMotion),
      label = "countdown_tint",
    )
  val animatedProgress by
    animateFloatAsState(
      targetValue = if (isExpired) 0f else progressFraction.coerceIn(0f, 1f),
      animationSpec = MidnightMotion.smallTransitionTween(reducedMotion),
      label = "countdown_progress",
    )

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text =
          if (isExpired) {
            stringResource(R.string.mailbox_expired_label)
          } else {
            stringResource(R.string.expires_in_label)
          },
        style = MaterialTheme.typography.labelMedium,
        color = if (isExpired) colors.danger else colors.secondaryText,
      )
      Text(
        text = TimeFormatter.formatCountdown(remainingMillis),
        style = MidnightMonoStyles.countdown,
        color = tintColor,
        modifier = Modifier.testTag("countdown_timer_text"),
      )
    }
    Spacer(modifier = Modifier.height(10.dp))
    LinearProgressIndicator(
      progress = { animatedProgress },
      modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
      color = tintColor,
      trackColor = colors.surfaceMuted,
      strokeCap = StrokeCap.Round,
    )
  }
}

@Composable
fun ThemeToggleButton(
  themePreference: ThemePreference,
  onCycleTheme: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors
  val icon =
    when (themePreference) {
      ThemePreference.SYSTEM -> Icons.Outlined.BrightnessAuto
      ThemePreference.LIGHT -> Icons.Outlined.LightMode
      ThemePreference.DARK -> Icons.Outlined.DarkMode
    }
  IconButton(
    onClick = onCycleTheme,
    modifier = modifier.minimumInteractiveComponentSize().testTag("theme_toggle_button"),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = stringResource(R.string.toggle_theme_cd),
      tint = colors.secondaryText,
    )
  }
}

@Composable
fun EmptyStateView(
  icon: ImageVector,
  title: String,
  subtitle: String,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
  actionTestTag: String? = null,
  useAccentAction: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.midnightColors

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = MidnightSpacing.screenHorizontal, vertical = 40.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Surface(
      shape = CircleShape,
      color = colors.surface,
      border = BorderStroke(MidnightDimensions.hairlineBorder, colors.divider),
      modifier = Modifier.size(64.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = colors.signalBlue,
          modifier = Modifier.size(28.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(MidnightSpacing.component))
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      color = colors.primaryText,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(MidnightSpacing.tight))
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodyMedium,
      color = colors.secondaryText,
      textAlign = TextAlign.Center,
    )
    if (actionLabel != null) {
      Spacer(modifier = Modifier.height(MidnightSpacing.screenHorizontal))
      MidnightPrimaryButton(
        onClick = { onAction?.invoke() },
        enabled = onAction != null,
        useAccentHighlight = useAccentAction,
        modifier =
          Modifier
            .heightIn(min = MidnightDimensions.buttonHeight)
            .then(if (actionTestTag != null) Modifier.testTag(actionTestTag) else Modifier),
      ) {
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = actionLabel)
        Spacer(modifier = Modifier.width(4.dp))
      }
    }
  }
}
