package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.data.preferences.VpnMode

// Pure Black AMOLED Material 3 Tokens (Battery-saving, zero blur overhead)
val ObsidianBg = Color(0xFF000000)
val DeepSlateSurface = Color(0xFF0E1116)
val ElevatedNavySurface = Color(0xFF151922)
val SubtleBorderNavy = Color(0xFF1F2633)

// Light Neutral Material 3 Tokens
val PearlBg = Color(0xFFF6F7F9)
val FrostWhiteSurface = Color(0xFFFFFFFF)
val FrostMistSurface = Color(0xFFECEFF3)
val SubtleBorderSlate = Color(0xFFD8DEE6)

// Dynamic Mode Accents (ĐỢT 2 AMOLED Design System)
val AccentDns = Color(0xFF10B981)
val AccentGame = Color(0xFFF59E0B)
val AccentWireGuard = Color(0xFF38BDF8)
val AccentError = Color(0xFFEF4444)

// Primary / Supporting Tokens
val CyberEmerald = AccentDns
val CyberEmeraldLight = Color(0xFF059669)
val CyberEmeraldDim = Color(0xFF0A281E)
val CyberEmeraldLightDim = Color(0xFFD1FAE5)

val ElectricCyan = AccentWireGuard
val ElectricCyanLight = Color(0xFF0284C7)
val ElectricCyanDim = Color(0xFF0B2230)
val ElectricCyanLightDim = Color(0xFFE0F2FE)

val CyberViolet = Color(0xFF94A3B8)
val CyberVioletLight = Color(0xFF64748B)

// Semantic Status
val CyberAmber = AccentGame
val CyberAmberLight = Color(0xFFD97706)
val CyberAmberDim = Color(0xFF281B08)

val AlertCrimson = AccentError
val AlertCrimsonLight = Color(0xFFDC2626)
val AlertCrimsonDim = Color(0xFF2A1215)
val AlertCrimsonLightDim = Color(0xFFFEE2E2)

val TextPrimary = Color(0xFFF4F6FA)
val TextSecondary = Color(0xFF9CA3AF)
val TextMuted = Color(0xFF6B7280)

val LightTextPrimary = Color(0xFF111827)
val LightTextSecondary = Color(0xFF4B5563)

fun modeAccentColor(mode: VpnMode?, isDark: Boolean = true): Color = when (mode) {
    VpnMode.DNS_FILTER -> if (isDark) AccentDns else CyberEmeraldLight
    VpnMode.GAME_FOCUS -> if (isDark) AccentGame else CyberAmberLight
    VpnMode.WIREGUARD -> if (isDark) AccentWireGuard else ElectricCyanLight
    null -> if (isDark) AccentDns else CyberEmeraldLight
}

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
    glassBorder = SubtleBorderNavy,
    glassInnerHighlight = Color.Transparent,
    floatingBarSurface = Color(0xFF0A0D12),
    floatingBarBorder = SubtleBorderNavy,
    emerald = AccentDns,
    emeraldDim = AccentDns.copy(alpha = 0.14f),
    cyan = AccentWireGuard,
    cyanDim = AccentWireGuard.copy(alpha = 0.14f),
    amber = AccentGame,
    amberDim = AccentGame.copy(alpha = 0.14f),
    violet = CyberViolet,
    crimson = AccentError,
    crimsonDim = AccentError.copy(alpha = 0.14f),
    subtleDivider = SubtleBorderNavy
)

val VeloLightExtendedColors = VeloExtendedColors(
    isLight = true,
    backgroundTop = PearlBg,
    backgroundBottom = PearlBg,
    glassSurface = FrostWhiteSurface,
    glassSurfaceElevated = FrostWhiteSurface,
    glassBorder = SubtleBorderSlate,
    glassInnerHighlight = Color.Transparent,
    floatingBarSurface = Color(0xF7FFFFFF),
    floatingBarBorder = SubtleBorderSlate,
    emerald = CyberEmeraldLight,
    emeraldDim = CyberEmeraldLight.copy(alpha = 0.12f),
    cyan = ElectricCyanLight,
    cyanDim = ElectricCyanLight.copy(alpha = 0.12f),
    amber = CyberAmberLight,
    amberDim = CyberAmberLight.copy(alpha = 0.11f),
    violet = CyberVioletLight,
    crimson = AlertCrimsonLight,
    crimsonDim = AlertCrimsonLight.copy(alpha = 0.11f),
    subtleDivider = SubtleBorderSlate
)
