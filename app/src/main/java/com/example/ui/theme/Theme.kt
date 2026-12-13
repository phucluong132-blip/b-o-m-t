package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorTokenOutlineVariant = androidx.compose.ui.graphics.Color(0xFF1B273E)

private val AegisDarkColorScheme = darkColorScheme(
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
    outlineVariant = ColorTokenOutlineVariant,
    error = AlertCrimson,
    onError = TextPrimary,
    errorContainer = AlertCrimsonDim,
    onErrorContainer = AlertCrimson
)

val AegisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AegisGuardTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AegisDarkColorScheme,
        typography = AegisTypography,
        shapes = AegisShapes,
        content = content
    )
}
