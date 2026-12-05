package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// ============================================================================
// TempMail — Midnight Signal 60 / 30 / 10 Color Design Tokens
// ============================================================================

// 60% — Dominant Background (Midnight Black)
val MidnightBlack = Color(0xFF090B12)
val MainBackgroundDark = MidnightBlack

// 30% — Secondary Structure & Surfaces
val ElectricBlue = Color(0xFF287BFF)
val ElectricBlueContainerDark = Color(0xFF13294E)
val OnElectricBlueContainerDark = Color(0xFFD7E6FF)
val MidnightSurface = Color(0xFF111521)
val MidnightSurfaceMuted = Color(0xFF171D2B)

// 10% — Selective Accent (Highlights & Urgent Actions)
val SunsetOrange = Color(0xFFFF7849)
val SunsetOrangeContainerDark = Color(0xFF331D17)
val OnSunsetOrangeContainerDark = Color(0xFFFFD6C7)

// Supporting Semantic Tokens (Dark — Midnight Signal)
val MidnightPrimaryText = Color(0xFFF4F6FC)
val MidnightSecondaryText = Color(0xFF929BAD)
val MidnightDivider = Color(0xFF252D3D)
val MidnightOutlineStrong = Color(0xFF344057)
val MidnightSuccess = Color(0xFF36C98F)
val MidnightSuccessContainerDark = Color(0xFF102E24)
val MidnightDanger = Color(0xFFF05D68)
val MidnightDangerContainerDark = Color(0xFF38161C)
val MidnightOnDangerContainerDark = Color(0xFFFFD5D8)

// Light Theme Sibling Tokens (Preserves 60/30/10 Midnight Signal identity for Light Mode)
val MainBackgroundLight = Color(0xFFF6F8FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceMuted = Color(0xFFEEF2F9)
val LightPrimaryText = Color(0xFF0D1322)
val LightSecondaryText = Color(0xFF5A657B)
val LightDivider = Color(0xFFDCE3F0)
val LightOutlineStrong = Color(0xFFB9C4D8)

val ElectricBlueLight = Color(0xFF1E6DF2)
val ElectricBlueContainerLight = Color(0xFFE3EEFF)
val OnElectricBlueContainerLight = Color(0xFF0A2C66)

val SunsetOrangeLight = Color(0xFFE86132)
val SunsetOrangeContainerLight = Color(0xFFFFECE5)
val OnSunsetOrangeContainerLight = Color(0xFF5D1D07)

val SuccessLight = Color(0xFF169C68)
val SuccessContainerLight = Color(0xFFDCF7EC)
val DangerLight = Color(0xFFD63B49)
val DangerContainerLight = Color(0xFFFEE4E7)
val OnDangerContainerLight = Color(0xFF6B111A)

// Backwards-compatible aliases used by existing status checks if needed
val StatusActiveGreen = MidnightSuccess
val StatusActiveGreenContainerLight = SuccessContainerLight
val StatusActiveGreenContainerDark = MidnightSuccessContainerDark
val StatusWarningAmber = SunsetOrange
val StatusWarningAmberContainerLight = SunsetOrangeContainerLight
val StatusWarningAmberContainerDark = SunsetOrangeContainerDark

@Immutable
data class MidnightExtendedColors(
  val background: Color,
  val surface: Color,
  val surfaceMuted: Color,
  val signalBlue: Color,
  val signalBlueContainer: Color,
  val onSignalBlueContainer: Color,
  val accentOrange: Color,
  val accentOrangeContainer: Color,
  val onAccentOrangeContainer: Color,
  val primaryText: Color,
  val secondaryText: Color,
  val divider: Color,
  val success: Color,
  val successContainer: Color,
  val danger: Color,
  val dangerContainer: Color,
  val isDark: Boolean,
)

val MidnightSignalDarkColors =
  MidnightExtendedColors(
    background = MidnightBlack,
    surface = MidnightSurface,
    surfaceMuted = MidnightSurfaceMuted,
    signalBlue = ElectricBlue,
    signalBlueContainer = ElectricBlueContainerDark,
    onSignalBlueContainer = OnElectricBlueContainerDark,
    accentOrange = SunsetOrange,
    accentOrangeContainer = SunsetOrangeContainerDark,
    onAccentOrangeContainer = OnSunsetOrangeContainerDark,
    primaryText = MidnightPrimaryText,
    secondaryText = MidnightSecondaryText,
    divider = MidnightDivider,
    success = MidnightSuccess,
    successContainer = MidnightSuccessContainerDark,
    danger = MidnightDanger,
    dangerContainer = MidnightDangerContainerDark,
    isDark = true,
  )

val MidnightSignalLightColors =
  MidnightExtendedColors(
    background = MainBackgroundLight,
    surface = LightSurface,
    surfaceMuted = LightSurfaceMuted,
    signalBlue = ElectricBlueLight,
    signalBlueContainer = ElectricBlueContainerLight,
    onSignalBlueContainer = OnElectricBlueContainerLight,
    accentOrange = SunsetOrangeLight,
    accentOrangeContainer = SunsetOrangeContainerLight,
    onAccentOrangeContainer = OnSunsetOrangeContainerLight,
    primaryText = LightPrimaryText,
    secondaryText = LightSecondaryText,
    divider = LightDivider,
    success = SuccessLight,
    successContainer = SuccessContainerLight,
    danger = DangerLight,
    dangerContainer = DangerContainerLight,
    isDark = false,
  )
