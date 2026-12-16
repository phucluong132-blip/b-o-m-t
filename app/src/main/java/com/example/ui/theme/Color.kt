package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Dark Frosted Obsidian Tokens
val ObsidianBg = Color(0xFF070B12)
val DeepSlateSurface = Color(0xFF0E1522)
val ElevatedNavySurface = Color(0xFF162033)
val SubtleBorderNavy = Color(0xFF23324D)

// Light Frosted Pearl Tokens
val PearlBg = Color(0xFFF3F6FB)
val FrostWhiteSurface = Color(0xFFFFFFFF)
val FrostMistSurface = Color(0xFFE9EFF8)
val SubtleBorderSlate = Color(0xFFD5E0EE)

// Shared Accent Palette (Dark + Light contrast-tuned)
val CyberEmerald = Color(0xFF00E5A3)
val CyberEmeraldLight = Color(0xFF059669)
val CyberEmeraldDim = Color(0xFF053D32)
val CyberEmeraldLightDim = Color(0xFFD1FAE5)

val ElectricCyan = Color(0xFF22D3EE)
val ElectricCyanLight = Color(0xFF0284C7)
val ElectricCyanDim = Color(0xFF0E2F44)
val ElectricCyanLightDim = Color(0xFFE0F2FE)

val CyberViolet = Color(0xFFA78BFA)
val CyberVioletLight = Color(0xFF7C3AED)

val CyberAmber = Color(0xFFFBBF24)
val CyberAmberLight = Color(0xFFD97706)
val CyberAmberDim = Color(0xFF3B2C0A)

val AlertCrimson = Color(0xFFFF4D6D)
val AlertCrimsonLight = Color(0xFFDC2626)
val AlertCrimsonDim = Color(0xFF42101F)
val AlertCrimsonLightDim = Color(0xFFFEE2E2)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

val LightTextPrimary = Color(0xFF0F172A)
val LightTextSecondary = Color(0xFF475569)

@Immutable
data class VeloExtendedColors(
    val isLight: Boolean,
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorder: Color,
    val glassInnerHighlight: Color,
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
    backgroundTop = Color(0xFF0A111D),
    backgroundBottom = ObsidianBg,
    glassSurface = Color(0xB8111B2B),
    glassSurfaceElevated = Color(0xD9172438),
    glassBorder = Color.White.copy(alpha = 0.11f),
    glassInnerHighlight = Color.White.copy(alpha = 0.06f),
    emerald = CyberEmerald,
    emeraldDim = CyberEmerald.copy(alpha = 0.16f),
    cyan = ElectricCyan,
    cyanDim = ElectricCyan.copy(alpha = 0.16f),
    amber = CyberAmber,
    amberDim = CyberAmber.copy(alpha = 0.16f),
    violet = CyberViolet,
    crimson = AlertCrimson,
    crimsonDim = AlertCrimson.copy(alpha = 0.16f),
    subtleDivider = Color.White.copy(alpha = 0.08f)
)

val VeloLightExtendedColors = VeloExtendedColors(
    isLight = true,
    backgroundTop = Color(0xFFEAF1FA),
    backgroundBottom = PearlBg,
    glassSurface = Color(0xD9FFFFFF),
    glassSurfaceElevated = Color(0xF5FFFFFF),
    glassBorder = Color(0xFF0F172A).copy(alpha = 0.09f),
    glassInnerHighlight = Color.White.copy(alpha = 0.85f),
    emerald = CyberEmeraldLight,
    emeraldDim = CyberEmeraldLight.copy(alpha = 0.12f),
    cyan = ElectricCyanLight,
    cyanDim = ElectricCyanLight.copy(alpha = 0.12f),
    amber = CyberAmberLight,
    amberDim = CyberAmberLight.copy(alpha = 0.12f),
    violet = CyberVioletLight,
    crimson = AlertCrimsonLight,
    crimsonDim = AlertCrimsonLight.copy(alpha = 0.12f),
    subtleDivider = Color(0xFF0F172A).copy(alpha = 0.08f)
)
