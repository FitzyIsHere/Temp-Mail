package com.example.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
object MidnightSpacing {
  val screenHorizontal: Dp = 24.dp
  val section: Dp = 32.dp
  val component: Dp = 16.dp
  val cardPadding: Dp = 20.dp
  val compact: Dp = 12.dp
  val tight: Dp = 8.dp
  val hairlineGap: Dp = 4.dp
}

@Immutable
object MidnightDimensions {
  val buttonHeight: Dp = 52.dp
  val inputHeight: Dp = 52.dp
  val bottomNavHeight: Dp = 76.dp
  val minTouchTarget: Dp = 48.dp
  val maxContentWidth: Dp = 860.dp
  val hairlineBorder: Dp = 1.dp
}

@Immutable
object MidnightRadius {
  val chip: Dp = 10.dp
  val input: Dp = 16.dp
  val card: Dp = 18.dp
  val cardLarge: Dp = 20.dp
  val dialog: Dp = 20.dp
}

@Immutable
object MidnightMotion {
  const val PRESS_DURATION_MS = 100
  const val ICON_FEEDBACK_MS = 130
  const val SMALL_TRANSITION_MS = 180
  const val DIALOG_DURATION_MS = 240
  const val SCREEN_TRANSITION_MS = 260

  val standardEasing: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

  fun <T> pressTween(reducedMotion: Boolean): TweenSpec<T> =
    tween(
      durationMillis = if (reducedMotion) 0 else PRESS_DURATION_MS,
      easing = FastOutSlowInEasing,
    )

  fun <T> iconFeedbackTween(reducedMotion: Boolean): TweenSpec<T> =
    tween(
      durationMillis = if (reducedMotion) 0 else ICON_FEEDBACK_MS,
      easing = standardEasing,
    )

  fun <T> smallTransitionTween(reducedMotion: Boolean): TweenSpec<T> =
    tween(
      durationMillis = if (reducedMotion) 0 else SMALL_TRANSITION_MS,
      easing = standardEasing,
    )

  fun <T> screenTransitionTween(reducedMotion: Boolean): TweenSpec<T> =
    tween(
      durationMillis = if (reducedMotion) 0 else SCREEN_TRANSITION_MS,
      easing = standardEasing,
    )
}

@Composable
fun rememberReducedMotion(): Boolean {
  val context = LocalContext.current
  return remember(context) {
    try {
      val scale =
        Settings.Global.getFloat(
          context.contentResolver,
          Settings.Global.ANIMATOR_DURATION_SCALE,
          1.0f,
        )
      scale <= 0f
    } catch (_: Exception) {
      false
    }
  }
}
