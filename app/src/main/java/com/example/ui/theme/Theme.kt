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

private val DarkOutlineVariant = Color(0xFF1F2633)
private val LightOutlineVariant = Color(0xFFE5E7EB)

private val VeloDarkColorScheme = darkColorScheme(
    primary = CyberEmerald,
    onPrimary = Color(0xFF00140D),
    primaryContainer = CyberEmeraldDim,
    onPrimaryContainer = CyberEmerald,
    secondary = TextSecondary,
    onSecondary = ObsidianBg,
    secondaryContainer = ElevatedNavySurface,
    onSecondaryContainer = TextPrimary,
    tertiary = TextSecondary,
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
    onError = Color.White,
    errorContainer = AlertCrimsonDim,
    onErrorContainer = AlertCrimson
)

private val VeloLightColorScheme = lightColorScheme(
    primary = CyberEmeraldLight,
    onPrimary = Color.White,
    primaryContainer = CyberEmeraldLightDim,
    onPrimaryContainer = CyberEmeraldLight,
    secondary = LightTextSecondary,
    onSecondary = Color.White,
    secondaryContainer = FrostMistSurface,
    onSecondaryContainer = LightTextPrimary,
    tertiary = LightTextSecondary,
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
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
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
