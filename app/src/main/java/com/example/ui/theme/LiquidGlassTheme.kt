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
    val CosmicBase = Color(0xFF071121)       // deep luminous midnight sapphire
    val CosmicMid = Color(0xFF040A16)
    val CosmicBlack = Color(0xFF02050E)

    val GlassBase = Color(0x4D13223A)        // ~30% alpha luminous frosted glass
    val GlassElevated = Color(0x66162844)    // ~40% alpha elevated bar/pill glass
    val GlassSheet = Color(0x940D1A2F)       // ~58% alpha modal sheet/dialog glass with inner bloom
    val GlassInput = Color(0x420A1527)       // subtle inset field glass
    val GlassScrim = Color(0x52020610)       // airy modal scrim keeping backdrop visibly alive
    val GlassHairline = Color(0x14FFFFFF)    // delicate 0.5dp inner divider (alpha ~0.08)

    val TextPrimary = Color(0xF5F1F5F9)      // #F1F5F9 @ 0.96 alpha
    val TextSecondary = Color(0xFFA8B8CA)    // #A8B8CA secondary values
    val TextMuted = Color(0xFF94A3B8)        // #94A3B8 muted section headers

    val WarningAmber = Color(0xFFFBBF24)
    val InfoCyan = Color(0xFF38BDF8)
    val ErrorCoral = Color(0xFFEF4444)

    val DnsPrimary = Color(0xFF10B981)
    val DnsSecondary = Color(0xFF06B6D4)
    val DnsGlow = Color(0xFF5EF2C2)

    val GamePrimary = Color(0xFFF59E0B)
    val GameSecondary = Color(0xFFF97316)
    val GameGlow = Color(0xFFFFD580)

    val WgPrimary = Color(0xFF38BDF8)
    val WgSecondary = Color(0xFF6366F1)
    val WgGlow = Color(0xFFA5B4FC)

    val OffPrimary = Color(0xFF5BA4CF)
    val OffSecondary = Color(0xFF3B6488)
    val OffGlow = Color(0xFF9ED0EE)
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
        deepTint = Color(0xFF2B0E16),
        onAccent = Color(0xFFFFF1F2)
    )
    status == VpnStatus.DISCONNECTED -> when (mode) {
        VpnMode.GAME_FOCUS -> GlassModePalette(
            primary = LiquidGlassColors.GamePrimary,
            secondary = LiquidGlassColors.GameSecondary,
            glow = LiquidGlassColors.GameGlow,
            deepTint = Color(0xFF1F160A),
            onAccent = Color(0xFFFFF8EC)
        )
        VpnMode.WIREGUARD -> GlassModePalette(
            primary = LiquidGlassColors.WgPrimary,
            secondary = LiquidGlassColors.WgSecondary,
            glow = LiquidGlassColors.WgGlow,
            deepTint = Color(0xFF0B182E),
            onAccent = Color(0xFFF0F9FF)
        )
        else -> GlassModePalette(
            primary = LiquidGlassColors.DnsPrimary,
            secondary = LiquidGlassColors.DnsSecondary,
            glow = LiquidGlassColors.DnsGlow,
            deepTint = Color(0xFF08201E),
            onAccent = Color(0xFFECFDF5)
        )
    }
    mode == VpnMode.GAME_FOCUS -> GlassModePalette(
        primary = LiquidGlassColors.GamePrimary,
        secondary = LiquidGlassColors.GameSecondary,
        glow = LiquidGlassColors.GameGlow,
        deepTint = Color(0xFF291707),
        onAccent = Color(0xFFFFF8EC)
    )
    mode == VpnMode.WIREGUARD -> GlassModePalette(
        primary = LiquidGlassColors.WgPrimary,
        secondary = LiquidGlassColors.WgSecondary,
        glow = LiquidGlassColors.WgGlow,
        deepTint = Color(0xFF0A1D38),
        onAccent = Color(0xFFF0F9FF)
    )
    else -> GlassModePalette(
        primary = LiquidGlassColors.DnsPrimary,
        secondary = LiquidGlassColors.DnsSecondary,
        glow = LiquidGlassColors.DnsGlow,
        deepTint = Color(0xFF062620),
        onAccent = Color(0xFFECFDF5)
    )
}

fun tabularTextStyle(base: TextStyle): TextStyle = base.copy(fontFeatureSettings = "tnum")
