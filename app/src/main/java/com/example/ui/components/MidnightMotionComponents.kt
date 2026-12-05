package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MidnightDimensions
import com.example.ui.theme.MidnightMotion
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.MidnightSpacing
import com.example.ui.theme.midnightColors
import com.example.ui.theme.reducedMotion
import kotlinx.coroutines.delay

@Composable
fun rememberPressScale(
  interactionSource: MutableInteractionSource,
  enabled: Boolean = true,
): Float {
  val isPressed by interactionSource.collectIsPressedAsState()
  val reducedMotion = MaterialTheme.reducedMotion
  val scale by
    animateFloatAsState(
      targetValue = if (enabled && isPressed && !reducedMotion) 0.97f else 1f,
      animationSpec = MidnightMotion.pressTween(reducedMotion),
      label = "press_scale",
    )
  return scale
}

@Composable
fun Modifier.midnightPressScale(
  interactionSource: MutableInteractionSource,
  enabled: Boolean = true,
): Modifier {
  val scale = rememberPressScale(interactionSource = interactionSource, enabled = enabled)
  return this.graphicsLayer {
    scaleX = scale
    scaleY = scale
  }
}

@Composable
fun MidnightPanel(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(MidnightRadius.cardLarge),
  containerColor: Color = MaterialTheme.midnightColors.surface,
  borderColor: Color = MaterialTheme.midnightColors.divider,
  contentPadding: Dp = MidnightSpacing.cardPadding,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = shape,
    color = containerColor,
    border = BorderStroke(MidnightDimensions.hairlineBorder, borderColor),
  ) {
    Column(
      modifier = Modifier.padding(contentPadding),
      verticalArrangement = Arrangement.spacedBy(MidnightSpacing.component),
      content = content,
    )
  }
}

@Composable
fun MidnightPrimaryButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  isLoading: Boolean = false,
  useAccentHighlight: Boolean = false,
  content: @Composable RowScope.() -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val colors = MaterialTheme.midnightColors
  val containerColor = if (useAccentHighlight) colors.accentOrange else colors.signalBlue
  val contentColor = if (useAccentHighlight) MaterialTheme.colorScheme.onTertiary else Color.White

  Button(
    onClick = onClick,
    enabled = enabled && !isLoading,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(MidnightRadius.input),
    colors =
      ButtonDefaults.buttonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = colors.surfaceMuted,
        disabledContentColor = colors.secondaryText.copy(alpha = 0.6f),
      ),
    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    modifier =
      modifier
        .heightIn(min = MidnightDimensions.buttonHeight)
        .minimumInteractiveComponentSize()
        .midnightPressScale(interactionSource, enabled = enabled && !isLoading),
  ) {
    if (isLoading) {
      CircularProgressIndicator(
        modifier = Modifier.size(18.dp),
        strokeWidth = 2.dp,
        color = contentColor,
      )
      Spacer(modifier = Modifier.width(8.dp))
    }
    content()
  }
}

@Composable
fun MidnightSecondaryButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  isLoading: Boolean = false,
  content: @Composable RowScope.() -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val colors = MaterialTheme.midnightColors

  OutlinedButton(
    onClick = onClick,
    enabled = enabled && !isLoading,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(MidnightRadius.input),
    border =
      BorderStroke(
        MidnightDimensions.hairlineBorder,
        if (enabled) colors.divider else colors.divider.copy(alpha = 0.5f),
      ),
    colors =
      ButtonDefaults.outlinedButtonColors(
        containerColor = colors.surfaceMuted,
        contentColor = colors.primaryText,
        disabledContainerColor = colors.surfaceMuted.copy(alpha = 0.5f),
        disabledContentColor = colors.secondaryText.copy(alpha = 0.5f),
      ),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    modifier =
      modifier
        .heightIn(min = MidnightDimensions.buttonHeight)
        .minimumInteractiveComponentSize()
        .midnightPressScale(interactionSource, enabled = enabled && !isLoading),
  ) {
    if (isLoading) {
      CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = colors.signalBlue,
      )
      Spacer(modifier = Modifier.width(8.dp))
    }
    content()
  }
}

@Composable
fun rememberCopyFeedbackController(): Pair<Boolean, () -> Unit> {
  var triggerCount by remember { mutableIntStateOf(0) }
  var isCopied by remember { mutableStateOf(false) }

  LaunchedEffect(triggerCount) {
    if (triggerCount > 0) {
      isCopied = true
      delay(1_600L)
      isCopied = false
    }
  }

  return isCopied to { triggerCount += 1 }
}

@Composable
fun AnimatedCopyIcon(
  isCopied: Boolean,
  copyContentDescription: String,
  modifier: Modifier = Modifier,
  defaultTint: Color = MaterialTheme.midnightColors.signalBlue,
  size: Dp = 18.dp,
) {
  val reducedMotion = MaterialTheme.reducedMotion
  val colors = MaterialTheme.midnightColors
  val iconTint by
    animateColorAsState(
      targetValue = if (isCopied) colors.success else defaultTint,
      animationSpec = MidnightMotion.iconFeedbackTween(reducedMotion),
      label = "copy_icon_tint",
    )

  AnimatedContent(
    targetState = isCopied,
    transitionSpec = {
      (fadeIn(MidnightMotion.iconFeedbackTween(reducedMotion)) +
        scaleIn(
          initialScale = if (reducedMotion) 1f else 0.8f,
          animationSpec = MidnightMotion.iconFeedbackTween(reducedMotion),
        )) togetherWith fadeOut(MidnightMotion.iconFeedbackTween(reducedMotion))
    },
    label = "copy_icon_state",
    modifier = modifier,
  ) { copied ->
    Icon(
      imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
      contentDescription = copyContentDescription,
      tint = iconTint,
      modifier = Modifier.size(size),
    )
  }
}

@Composable
fun CopiedFeedbackText(
  isCopied: Boolean,
  defaultLabel: String,
  copiedLabel: String,
) {
  val reducedMotion = MaterialTheme.reducedMotion
  AnimatedContent(
    targetState = isCopied,
    transitionSpec = {
      fadeIn(MidnightMotion.iconFeedbackTween(reducedMotion)) togetherWith
        fadeOut(MidnightMotion.iconFeedbackTween(reducedMotion))
    },
    label = "copy_label_state",
  ) { copied ->
    Text(
      text = if (copied) copiedLabel else defaultLabel,
      maxLines = 1,
    )
  }
}
