package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Pure Black AMOLED Material 3 Tokens (Battery-saving, zero blur overhead)
val ObsidianBg = Color(0xFF000000)
val DeepSlateSurface = Color(0xFF121212)
val ElevatedNavySurface = Color(0xFF181818)
val SubtleBorderNavy = Color(0xFF262626)

// Light Neutral Material 3 Tokens
val PearlBg = Color(0xFFF6F7F9)
val FrostWhiteSurface = Color(0xFFFFFFFF)
val FrostMistSurface = Color(0xFFECEFF3)
val SubtleBorderSlate = Color(0xFFD8DEE6)

// Single Calm Primary Accent (Soft Teal)
val CyberEmerald = Color(0xFF2DD4BF)
val CyberEmeraldLight = Color(0xFF0D9488)
val CyberEmeraldDim = Color(0xFF0E2A27)
val CyberEmeraldLightDim = Color(0xFFCCFBF1)

// Secondary / Neutral Supporting Tokens (aligned to calm accent or muted neutral)
val ElectricCyan = Color(0xFF2DD4BF)
val ElectricCyanLight = Color(0xFF0D9488)
val ElectricCyanDim = Color(0xFF142123)
val ElectricCyanLightDim = Color(0xFFE6F4F1)

val CyberViolet = Color(0xFF9CA3AF)
val CyberVioletLight = Color(0xFF6B7280)

// Semantic Status Only (Warnings & Errors)
val CyberAmber = Color(0xFFEAB308)
val CyberAmberLight = Color(0xFFB45309)
val CyberAmberDim = Color(0xFF261E0D)

val AlertCrimson = Color(0xFFEF5350)
val AlertCrimsonLight = Color(0xFFDC2626)
val AlertCrimsonDim = Color(0xFF2A1414)
val AlertCrimsonLightDim = Color(0xFFFEE2E2)

val TextPrimary = Color(0xFFF5F5F7)
val TextSecondary = Color(0xFFA1A1AA)
val TextMuted = Color(0xFF71717A)

val LightTextPrimary = Color(0xFF111827)
val LightTextSecondary = Color(0xFF4B5563)

@Immutable
data class VeloExtendedColors(
    val isLight: Boolean,
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorder: Color,
    val glassInnerHighlight: Color,
    val floatingBarSurface: Color,
    val floatingBarBorder: Color,
    val emerald: Color,
    val emeraldDim: Color,
    val cyan: Color,
    val cyanDim: Color,
    val amber: Color,
    val amberDim: Color,
    val violet: Color,
    val crimson: Color,
    val crimsonDim: Color,
    val subtleDivider: Color
)

val VeloDarkExtendedColors = VeloExtendedColors(
    isLight = false,
    backgroundTop = ObsidianBg,
    backgroundBottom = ObsidianBg,
    glassSurface = DeepSlateSurface,
    glassSurfaceElevated = ElevatedNavySurface,
    glassBorder = Color.White.copy(alpha = 0.09f),
    glassInnerHighlight = Color.Transparent,
    floatingBarSurface = Color(0xFF0A0A0A),
    floatingBarBorder = Color.White.copy(alpha = 0.12f),
    emerald = CyberEmerald,
    emeraldDim = CyberEmerald.copy(alpha = 0.14f),
    cyan = TextSecondary,
    cyanDim = Color.White.copy(alpha = 0.06f),
    amber = CyberAmber,
    amberDim = CyberAmber.copy(alpha = 0.14f),
    violet = TextSecondary,
    crimson = AlertCrimson,
    crimsonDim = AlertCrimson.copy(alpha = 0.14f),
    subtleDivider = Color.White.copy(alpha = 0.08f)
)

val VeloLightExtendedColors = VeloExtendedColors(
    isLight = true,
    backgroundTop = PearlBg,
    backgroundBottom = PearlBg,
    glassSurface = FrostWhiteSurface,
    glassSurfaceElevated = FrostWhiteSurface,
    glassBorder = Color(0xFF111827).copy(alpha = 0.08f),
    glassInnerHighlight = Color.Transparent,
    floatingBarSurface = Color(0xF7FFFFFF),
    floatingBarBorder = Color(0xFF111827).copy(alpha = 0.09f),
    emerald = CyberEmeraldLight,
    emeraldDim = CyberEmeraldLight.copy(alpha = 0.12f),
    cyan = LightTextSecondary,
    cyanDim = Color(0xFF111827).copy(alpha = 0.05f),
    amber = CyberAmberLight,
    amberDim = CyberAmberLight.copy(alpha = 0.11f),
    violet = LightTextSecondary,
    crimson = AlertCrimsonLight,
    crimsonDim = AlertCrimsonLight.copy(alpha = 0.11f),
    subtleDivider = Color(0xFF111827).copy(alpha = 0.08f)
)
