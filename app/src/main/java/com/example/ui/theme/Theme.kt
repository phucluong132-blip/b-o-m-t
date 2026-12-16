package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppThemeMode

private val DarkOutlineVariant = Color(0xFF1B273E)
private val LightOutlineVariant = Color(0xFFE2E8F0)

private val VeloDarkColorScheme = darkColorScheme(
    primary = CyberEmerald,
    onPrimary = ObsidianBg,
    primaryContainer = CyberEmeraldDim,
    onPrimaryContainer = CyberEmerald,
    secondary = ElectricCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = ElectricCyanDim,
    onSecondaryContainer = ElectricCyan,
    tertiary = CyberViolet,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = DeepSlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedNavySurface,
    onSurfaceVariant = TextSecondary,
    outline = SubtleBorderNavy,
    outlineVariant = DarkOutlineVariant,
    error = AlertCrimson,
    onError = TextPrimary,
    errorContainer = AlertCrimsonDim,
    onErrorContainer = AlertCrimson
)

private val VeloLightColorScheme = lightColorScheme(
    primary = CyberEmeraldLight,
    onPrimary = Color.White,
    primaryContainer = CyberEmeraldLightDim,
    onPrimaryContainer = CyberEmeraldLight,
    secondary = ElectricCyanLight,
    onSecondary = Color.White,
    secondaryContainer = ElectricCyanLightDim,
    onSecondaryContainer = ElectricCyanLight,
    tertiary = CyberVioletLight,
    onTertiary = Color.White,
    background = PearlBg,
    onBackground = LightTextPrimary,
    surface = FrostWhiteSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = FrostMistSurface,
    onSurfaceVariant = LightTextSecondary,
    outline = SubtleBorderSlate,
    outlineVariant = LightOutlineVariant,
    error = AlertCrimsonLight,
    onError = Color.White,
    errorContainer = AlertCrimsonLightDim,
    onErrorContainer = AlertCrimsonLight
)

val AegisShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

val LocalVeloColors = staticCompositionLocalOf { VeloDarkExtendedColors }

object VeloTheme {
    val colors: VeloExtendedColors
        @Composable get() = LocalVeloColors.current
}

@Composable
fun isVeloDarkTheme(themeMode: AppThemeMode): Boolean = when (themeMode) {
    AppThemeMode.DARK -> true
    AppThemeMode.LIGHT -> false
    AppThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun AegisGuardTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = isVeloDarkTheme(themeMode)
    val colorScheme = if (darkTheme) VeloDarkColorScheme else VeloLightColorScheme
    val extended = if (darkTheme) VeloDarkExtendedColors else VeloLightExtendedColors

    CompositionLocalProvider(LocalVeloColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AegisTypography,
            shapes = AegisShapes,
            content = content
        )
    }
}
