package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.example.data.preferences.VpnMode
import com.example.vpn.VpnStatus

/**
 * Pure Jetpack Compose Liquid Glass palette inspired by Orbit organic UI.
 * Tuned for high contrast and zero external blur library dependencies on API 21–36+.
 */
object LiquidGlassColors {
    val CosmicBase = Color(0xFF04070D)
    val CosmicMid = Color(0xFF020408)
    val CosmicBlack = Color(0xFF000000)

    val GlassBase = Color(0xA60B1220)        // ~65% alpha deep glass
    val GlassElevated = Color(0xC20F172A)    // ~76% alpha elevated sheet/bar glass
    val GlassInput = Color(0x88070D18)       // subtle inset field glass
    val GlassScrim = Color(0x8002050A)       // gentle modal scrim keeping backdrop legible

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF94A3B8)

    val WarningAmber = Color(0xFFFBBF24)
    val InfoCyan = Color(0xFF38BDF8)
    val ErrorCoral = Color(0xFFEF4444)

    val DnsPrimary = Color(0xFF10B981)
    val DnsSecondary = Color(0xFF06B6D4)
    val DnsGlow = Color(0xFF4DFFB5)

    val GamePrimary = Color(0xFFF59E0B)
    val GameSecondary = Color(0xFFF97316)
    val GameGlow = Color(0xFFFFD27A)

    val WgPrimary = Color(0xFF38BDF8)
    val WgSecondary = Color(0xFF6366F1)
    val WgGlow = Color(0xFF8FA2FF)

    val OffPrimary = Color(0xFF64748B)
    val OffSecondary = Color(0xFF334155)
    val OffGlow = Color(0xFF94A3B8)
}

@Immutable
data class GlassModePalette(
    val primary: Color,
    val secondary: Color,
    val glow: Color,
    val deepTint: Color,
    val onAccent: Color
)

fun resolveGlassPalette(
    mode: VpnMode?,
    status: VpnStatus = VpnStatus.DISCONNECTED
): GlassModePalette = when {
    status == VpnStatus.ERROR -> GlassModePalette(
        primary = LiquidGlassColors.ErrorCoral,
        secondary = Color(0xFFFB7185),
        glow = Color(0xFFFCA5A5),
        deepTint = Color(0xFF280B10),
        onAccent = Color(0xFF1F0407)
    )
    status == VpnStatus.DISCONNECTED -> when (mode) {
        VpnMode.GAME_FOCUS -> GlassModePalette(
            primary = LiquidGlassColors.GamePrimary,
            secondary = LiquidGlassColors.GameSecondary,
            glow = LiquidGlassColors.GameGlow,
            deepTint = Color(0xFF181106),
            onAccent = Color(0xFF1C1002)
        )
        VpnMode.WIREGUARD -> GlassModePalette(
            primary = LiquidGlassColors.WgPrimary,
            secondary = LiquidGlassColors.WgSecondary,
            glow = LiquidGlassColors.WgGlow,
            deepTint = Color(0xFF0A1424),
            onAccent = Color(0xFF02111D)
        )
        else -> GlassModePalette(
            primary = LiquidGlassColors.DnsPrimary,
            secondary = LiquidGlassColors.DnsSecondary,
            glow = LiquidGlassColors.DnsGlow,
            deepTint = Color(0xFF061A16),
            onAccent = Color(0xFF00140D)
        )
    }
    mode == VpnMode.GAME_FOCUS -> GlassModePalette(
        primary = LiquidGlassColors.GamePrimary,
        secondary = LiquidGlassColors.GameSecondary,
        glow = LiquidGlassColors.GameGlow,
        deepTint = Color(0xFF241504),
        onAccent = Color(0xFF1C1002)
    )
    mode == VpnMode.WIREGUARD -> GlassModePalette(
        primary = LiquidGlassColors.WgPrimary,
        secondary = LiquidGlassColors.WgSecondary,
        glow = LiquidGlassColors.WgGlow,
        deepTint = Color(0xFF081A30),
        onAccent = Color(0xFF02111D)
    )
    else -> GlassModePalette(
        primary = LiquidGlassColors.DnsPrimary,
        secondary = LiquidGlassColors.DnsSecondary,
        glow = LiquidGlassColors.DnsGlow,
        deepTint = Color(0xFF04221B),
        onAccent = Color(0xFF00140D)
    )
}

fun tabularTextStyle(base: TextStyle): TextStyle = base.copy(fontFeatureSettings = "tnum")
