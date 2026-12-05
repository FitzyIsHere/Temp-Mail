package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemePreference {
  SYSTEM,
  LIGHT,
  DARK,
}

private val MidnightDarkColorScheme =
  darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = ElectricBlueContainerDark,
    onPrimaryContainer = OnElectricBlueContainerDark,
    secondary = MidnightSecondaryText,
    onSecondary = MidnightBlack,
    secondaryContainer = MidnightSurfaceMuted,
    onSecondaryContainer = MidnightPrimaryText,
    tertiary = SunsetOrange,
    onTertiary = MidnightBlack,
    tertiaryContainer = SunsetOrangeContainerDark,
    onTertiaryContainer = OnSunsetOrangeContainerDark,
    background = MidnightBlack,
    onBackground = MidnightPrimaryText,
    surface = MidnightSurface,
    onSurface = MidnightPrimaryText,
    surfaceVariant = MidnightSurfaceMuted,
    onSurfaceVariant = MidnightSecondaryText,
    outline = MidnightOutlineStrong,
    outlineVariant = MidnightDivider,
    error = MidnightDanger,
    onError = Color.White,
    errorContainer = MidnightDangerContainerDark,
    onErrorContainer = MidnightOnDangerContainerDark,
  )

private val MidnightLightColorScheme =
  lightColorScheme(
    primary = ElectricBlueLight,
    onPrimary = Color.White,
    primaryContainer = ElectricBlueContainerLight,
    onPrimaryContainer = OnElectricBlueContainerLight,
    secondary = LightSecondaryText,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceMuted,
    onSecondaryContainer = LightPrimaryText,
    tertiary = SunsetOrangeLight,
    onTertiary = Color.White,
    tertiaryContainer = SunsetOrangeContainerLight,
    onTertiaryContainer = OnSunsetOrangeContainerLight,
    background = MainBackgroundLight,
    onBackground = LightPrimaryText,
    surface = LightSurface,
    onSurface = LightPrimaryText,
    surfaceVariant = LightSurfaceMuted,
    onSurfaceVariant = LightSecondaryText,
    outline = LightOutlineStrong,
    outlineVariant = LightDivider,
    error = DangerLight,
    onError = Color.White,
    errorContainer = DangerContainerLight,
    onErrorContainer = OnDangerContainerLight,
  )

val TempMailShapes =
  Shapes(
    extraSmall = RoundedCornerShape(MidnightRadius.chip),
    small = RoundedCornerShape(MidnightRadius.chip),
    medium = RoundedCornerShape(MidnightRadius.input),
    large = RoundedCornerShape(MidnightRadius.card),
    extraLarge = RoundedCornerShape(MidnightRadius.cardLarge),
  )

val LocalMidnightColors = staticCompositionLocalOf { MidnightSignalDarkColors }
val LocalReducedMotion = staticCompositionLocalOf { false }

val MaterialTheme.midnightColors: MidnightExtendedColors
  @Composable
  @ReadOnlyComposable
  get() = LocalMidnightColors.current

val MaterialTheme.reducedMotion: Boolean
  @Composable
  @ReadOnlyComposable
  get() = LocalReducedMotion.current

@Composable
fun TempMailTheme(
  themePreference: ThemePreference = ThemePreference.SYSTEM,
  content: @Composable () -> Unit,
) {
  val darkTheme =
    when (themePreference) {
      ThemePreference.SYSTEM -> isSystemInDarkTheme()
      ThemePreference.LIGHT -> false
      ThemePreference.DARK -> true
    }

  val colorScheme = if (darkTheme) MidnightDarkColorScheme else MidnightLightColorScheme
  val extendedColors = if (darkTheme) MidnightSignalDarkColors else MidnightSignalLightColors
  val reducedMotion = rememberReducedMotion()

  CompositionLocalProvider(
    LocalMidnightColors provides extendedColors,
    LocalReducedMotion provides reducedMotion,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = TempMailTypography,
      shapes = TempMailShapes,
      content = content,
    )
  }
}
