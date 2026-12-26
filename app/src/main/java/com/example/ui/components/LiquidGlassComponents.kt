package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.VpnMode
import com.example.ui.theme.GlassModePalette
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.resolveGlassPalette
import com.example.vpn.VpnStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ambient cosmic liquid backdrop inspired by Orbit_VPN_organic_v3.html.
 * Uses hardware blur ONLY on the background orb layer on Android 12+ (API 31+),
 * and soft multi-stop radial gradients on API 21–30. Text/controls are never blurred.
 */
@Composable
fun AmbientLiquidBackdrop(
    mode: VpnMode?,
    status: VpnStatus,
    isReducedMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = resolveGlassPalette(mode, status)
    val isConnected = status == VpnStatus.CONNECTED
    val isConnecting = status == VpnStatus.CONNECTING
    val targetOrbAlpha = when {
        isConnected -> 0.42f
        isConnecting -> 0.36f
        status == VpnStatus.ERROR -> 0.34f
        else -> 0.16f
    }

    val primaryColor by animateColorAsState(
        targetValue = palette.primary,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "ambientPrimary"
    )
    val secondaryColor by animateColorAsState(
        targetValue = palette.secondary,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "ambientSecondary"
    )
    val glowColor by animateColorAsState(
        targetValue = palette.glow,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "ambientGlow"
    )
    val orbAlpha by animateFloatAsState(
        targetValue = targetOrbAlpha,
        animationSpec = tween(500),
        label = "ambientAlpha"
    )

    val phase = if (!isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "ambientWave")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambientPhase"
        )
        p
    } else {
        0.7f
    }

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(54.dp)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        LiquidGlassColors.CosmicBase,
                        LiquidGlassColors.CosmicMid,
                        LiquidGlassColors.CosmicBlack
                    )
                )
            )
    ) {
        // Blurred radial orbs layer (background only!)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(blurModifier)
        ) {
            val w = size.width
            val h = size.height
            val driftX = sin(phase) * w * 0.05f
            val driftY = cos(phase) * h * 0.03f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = orbAlpha),
                        primaryColor.copy(alpha = orbAlpha * 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.50f + driftX, h * 0.28f + driftY),
                    radius = w * 0.72f
                ),
                center = Offset(w * 0.50f + driftX, h * 0.28f + driftY),
                radius = w * 0.72f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryColor.copy(alpha = orbAlpha * 0.75f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.16f - driftX * 0.7f, h * 0.76f - driftY * 0.6f),
                    radius = w * 0.58f
                ),
                center = Offset(w * 0.16f - driftX * 0.7f, h * 0.76f - driftY * 0.6f),
                radius = w * 0.58f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = orbAlpha * 0.38f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.88f + driftX * 0.5f, h * 0.62f + driftY),
                    radius = w * 0.48f
                ),
                center = Offset(w * 0.88f + driftX * 0.5f, h * 0.62f + driftY),
                radius = w * 0.48f
            )
        }

        // 3 subtle organic sine wave ribbons across lower canvas (like Orbit v3)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val waveOpacity = if (isConnected || isConnecting) 0.16f else 0.08f
            drawAmbientRibbon(
                yFraction = 0.82f,
                amplitude = 26.dp.toPx(),
                frequency = 1.65f,
                phase = phase,
                color = primaryColor.copy(alpha = waveOpacity)
            )
            drawAmbientRibbon(
                yFraction = 0.86f,
                amplitude = 20.dp.toPx(),
                frequency = 2.1f,
                phase = phase * 1.4f + 1.8f,
                color = secondaryColor.copy(alpha = waveOpacity * 0.85f)
            )
            drawAmbientRibbon(
                yFraction = 0.90f,
                amplitude = 14.dp.toPx(),
                frequency = 2.5f,
                phase = -phase * 0.9f + 3.4f,
                color = Color.White.copy(alpha = waveOpacity * 0.42f)
            )
        }

        content()
    }
}

private fun DrawScope.drawAmbientRibbon(
    yFraction: Float,
    amplitude: Float,
    frequency: Float,
    phase: Float,
    color: Color
) {
    val path = Path()
    val baseY = size.height * yFraction
    val step = 18f
    path.moveTo(0f, size.height)
    path.lineTo(0f, baseY + sin(phase) * amplitude)
    var x = step
    while (x <= size.width + step) {
        val ratio = (x / size.width).coerceIn(0f, 1f)
        val y = baseY + sin(ratio * 2f * PI.toFloat() * frequency + phase) * amplitude
        path.lineTo(x, y)
        x += step
    }
    path.lineTo(size.width, size.height)
    path.close()
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(color, Color.Transparent),
            startY = baseY - amplitude,
            endY = size.height
        )
    )
}

/**
 * Core Liquid Glass container with diagonal sheen, 1dp specular rim, and top inner highlight.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    highlighted: Boolean = false,
    fillColor: Color = LiquidGlassColors.GlassBase,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = Brush.linearGradient(
        colors = if (highlighted) {
            listOf(
                Color.White.copy(alpha = 0.42f),
                accentColor.copy(alpha = 0.50f),
                accentColor.copy(alpha = 0.25f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.30f),
                Color.White.copy(alpha = 0.06f),
                accentColor.copy(alpha = 0.26f)
            )
        }
    )

    val sheenBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (highlighted) 0.14f else 0.10f),
            Color.White.copy(alpha = 0.02f),
            accentColor.copy(alpha = if (highlighted) 0.08f else 0.03f)
        )
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(fillColor)
            .background(sheenBrush)
            .drawWithContent {
                drawContent()
                val cr = cornerRadius.toPx()
                // 1px curved top inner highlight
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = 24.dp.toPx()
                    ),
                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = Size(
                        (size.width - 2.dp.toPx()).coerceAtLeast(0f),
                        (size.height - 2.dp.toPx()).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius((cr - 1.dp.toPx()).coerceAtLeast(0f)),
                    style = Stroke(width = 1.dp.toPx())
                )
                // 1dp diagonal specular rim
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                    size = Size(
                        (size.width - 1.dp.toPx()).coerceAtLeast(0f),
                        (size.height - 1.dp.toPx()).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius(cr),
                    style = Stroke(width = if (highlighted) 1.25.dp.toPx() else 1.dp.toPx())
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun GlassStatusPill(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    pulseDot: Boolean = false,
    isReducedMotion: Boolean = false
) {
    val dotScale = if (pulseDot && !isReducedMotion) {
        val t = rememberInfiniteTransition(label = "statusDot")
        val s by t.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotAlpha"
        )
        s
    } else {
        1f
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = LiquidGlassColors.GlassElevated,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.30f), dotColor.copy(alpha = 0.45f))
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size((8f * dotScale.coerceAtLeast(0.7f)).dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                color = LiquidGlassColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Animated horizontal segmented glass pill (sliding indicator with bouncy spring).
 */
@Composable
fun GlassSegmentedPill(
    labels: List<String>,
    selectedIndex: Int,
    accentForIndex: (Int) -> Color,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hapticEnabled: Boolean = true,
    testTags: List<String> = emptyList()
) {
    if (labels.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)
    val activeAccent by animateColorAsState(
        targetValue = accentForIndex(safeIndex),
        animationSpec = tween(280),
        label = "segAccent"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(LiquidGlassColors.GlassBase)
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    brush = Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f), activeAccent.copy(alpha = 0.30f))
                    ),
                    cornerRadius = CornerRadius(size.height / 2f),
                    style = Stroke(1.dp.toPx())
                )
            }
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / labels.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * safeIndex,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "segOffset"
        )

        // Sliding liquid glass capsule indicator
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            activeAccent.copy(alpha = 0.26f),
                            activeAccent.copy(alpha = 0.14f)
                        )
                    )
                )
                .drawWithContent {
                    drawContent()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.38f), activeAccent.copy(alpha = 0.65f))
                        ),
                        cornerRadius = CornerRadius(size.height / 2f),
                        style = Stroke(1.dp.toPx())
                    )
                }
        )

        Row(modifier = Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, label ->
                val isSelected = index == safeIndex
                val tag = testTags.getOrNull(index)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = activeAccent)
                        ) {
                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) LiquidGlassColors.TextPrimary else LiquidGlassColors.TextMuted,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Custom liquid pill switch with 48dp minimum touch target, specular rim, and bouncy thumb.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    hapticEnabled: Boolean = true,
    contentDescriptionText: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "glassSwitchThumb"
    )
    val trackFill by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.42f) else Color(0x661E293B),
        animationSpec = tween(220),
        label = "glassSwitchTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.22f),
        animationSpec = tween(220),
        label = "glassSwitchBorder"
    )

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .width(56.dp)
            .semantics {
                role = Role.Switch
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 26.dp, color = accentColor)
            ) {
                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(30.dp)
                .clip(CircleShape)
                .background(trackFill)
                .drawWithContent {
                    drawContent()
                    drawRoundRect(
                        color = borderColor,
                        cornerRadius = CornerRadius(size.height / 2f),
                        style = Stroke(1.dp.toPx())
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = if (checked) {
                                listOf(Color.White, accentColor.copy(alpha = 0.92f))
                            } else {
                                listOf(Color(0xFFF1F5F9), Color(0xFF94A3B8))
                            },
                            center = Offset(7f, 6f),
                            radius = 28f
                        )
                    )
            )
        }
    }
}

/**
 * Hero organic Liquid Power Orb adapted directly from Orbit_VPN_organic_v3.html:
 * - Outer orbital ring + glowing orbiting dot
 * - Pulse ring when CONNECTED
 * - 2 opposite-rotating organic morphing blobs behind the sphere
 * - 2 layered animated liquid wave fills inside the clipped glass sphere
 * - Top specular reflection arc + droplet highlights + diagonal specular rim
 */
@Composable
fun LiquidPowerOrb(
    status: VpnStatus,
    palette: GlassModePalette,
    isReducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hapticEnabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val isConnected = status == VpnStatus.CONNECTED
    val isConnecting = status == VpnStatus.CONNECTING

    val primary by animateColorAsState(palette.primary, tween(450), label = "orbPrimary")
    val secondary by animateColorAsState(palette.secondary, tween(450), label = "orbSecondary")
    val glow by animateColorAsState(palette.glow, tween(450), label = "orbGlow")

    val liquidLevel by animateFloatAsState(
        targetValue = when {
            isConnected -> 0.72f
            isConnecting -> 0.50f
            status == VpnStatus.ERROR -> 0.30f
            else -> 0.16f
        },
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessVeryLow),
        label = "orbLiquidLevel"
    )

    val phase: Float
    val pulse: Float
    val orbitAngle: Float
    if (!isReducedMotion) {
        val inf = rememberInfiniteTransition(label = "orbMotion")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isConnecting) 2800 else 5800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbPhase"
        )
        val pu by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbPulse"
        )
        val oa by inf.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isConnecting) 2200 else 9500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbOrbit"
        )
        phase = p
        pulse = pu
        orbitAngle = oa
    } else {
        phase = 0.4f
        pulse = 0f
        orbitAngle = -0.6f
    }

    val cdText = when {
        isConnected -> "Ngắt kết nối LDP VPN"
        isConnecting -> "Đang kết nối LDP VPN"
        else -> "Bật LDP VPN"
    }

    Box(
        modifier = modifier
            .size(164.dp)
            .semantics {
                role = Role.Button
                contentDescription = cdText
            },
        contentAlignment = Alignment.Center
    ) {
        // Outer orbital ring, pulse ring, and 2 organic morphing blobs behind the sphere
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val sphereRadius = 58.dp.toPx()
            val orbitRadius = 74.dp.toPx()

            // Soft aura behind sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = if (isConnected) 0.42f else if (isConnecting) 0.34f else 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = 82.dp.toPx()
                ),
                center = center,
                radius = 82.dp.toPx()
            )

            // Expanding pulse ring when CONNECTED or CONNECTING
            if ((isConnected || isConnecting) && !isReducedMotion) {
                val pRadius = sphereRadius + pulse * 30.dp.toPx()
                drawCircle(
                    color = glow.copy(alpha = (1f - pulse) * 0.40f),
                    radius = pRadius,
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            // 2 opposite-rotating organic morphing blobs
            drawMorphBlob(
                center = center,
                baseRadius = sphereRadius + (if (isConnected) 11.dp.toPx() else 5.dp.toPx()),
                amplitude = if (isConnected || isConnecting) 5.dp.toPx() else 2.2.dp.toPx(),
                lobes = 5,
                phase = phase,
                color = primary.copy(alpha = if (isConnected) 0.24f else 0.11f)
            )
            drawMorphBlob(
                center = center,
                baseRadius = sphereRadius + (if (isConnected) 8.dp.toPx() else 3.dp.toPx()),
                amplitude = if (isConnected || isConnecting) 4.dp.toPx() else 1.8.dp.toPx(),
                lobes = 4,
                phase = -phase * 1.15f + 1.2f,
                color = secondary.copy(alpha = if (isConnected) 0.20f else 0.09f)
            )

            // Thin orbital ring
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = orbitRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Glowing orbiting dot on outer ring
            val dotPos = Offset(
                x = center.x + cos(orbitAngle) * orbitRadius,
                y = center.y + sin(orbitAngle) * orbitRadius
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = 0.9f), glow.copy(alpha = 0.18f), Color.Transparent),
                    center = dotPos,
                    radius = 12.dp.toPx()
                ),
                center = dotPos,
                radius = 12.dp.toPx()
            )
            drawCircle(
                color = Color.White,
                radius = 3.2.dp.toPx(),
                center = dotPos
            )
        }

        // Interactive Liquid Glass Sphere button
        Box(
            modifier = Modifier
                .size(116.dp)
                .clip(CircleShape)
                .testTag("vpn_power_button")
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = glow)
                ) {
                    if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f
                val circlePath = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                }

                // Glass base fill
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xD8111B2E),
                            Color(0xEC060B14)
                        ),
                        center = Offset(c.x - r * 0.25f, c.y - r * 0.30f),
                        radius = r * 1.45f
                    ),
                    radius = r,
                    center = c
                )

                // 2 animated liquid wave layers inside the clipped glass sphere
                clipPath(circlePath) {
                    val fillTop = size.height * (1f - liquidLevel)
                    drawInnerLiquidWave(
                        baseY = fillTop + 3.dp.toPx(),
                        amplitude = 5.dp.toPx(),
                        phase = -phase * 1.3f + 2.1f,
                        topColor = secondary.copy(alpha = 0.45f),
                        bottomColor = secondary.copy(alpha = 0.72f)
                    )
                    drawInnerLiquidWave(
                        baseY = fillTop,
                        amplitude = 6.5.dp.toPx(),
                        phase = phase * 1.6f,
                        topColor = glow.copy(alpha = 0.56f),
                        bottomColor = primary.copy(alpha = 0.78f)
                    )

                    // Top-left specular curved reflection highlight
                    drawOval(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.34f),
                                Color.Transparent
                            ),
                            startY = r * 0.08f,
                            endY = r * 0.76f
                        ),
                        topLeft = Offset(r * 0.30f, r * 0.12f),
                        size = Size(r * 1.36f, r * 0.66f)
                    )
                    // Subtle droplet glint dots
                    drawCircle(
                        color = Color.White.copy(alpha = 0.55f),
                        radius = 3.2.dp.toPx(),
                        center = Offset(r * 0.56f, r * 0.44f)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.28f),
                        radius = 1.8.dp.toPx(),
                        center = Offset(r * 0.46f, r * 0.56f)
                    )
                }

                // Specular diagonal glass rim
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.56f),
                            Color.White.copy(alpha = 0.10f),
                            primary.copy(alpha = if (isConnected) 0.85f else 0.48f)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    radius = r - 1.dp.toPx(),
                    center = c,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 2.8.dp,
                        color = Color.White
                    )
                } else {
                    Icon(
                        imageVector = if (isConnected) Icons.Rounded.VerifiedUser else Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = when {
                        isConnected -> "ĐANG BẬT"
                        isConnecting -> "ĐANG NỐI"
                        status == VpnStatus.ERROR -> "THỬ LẠI"
                        else -> "KẾT NỐI"
                    },
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp
                )
            }
        }
    }
}

private fun DrawScope.drawMorphBlob(
    center: Offset,
    baseRadius: Float,
    amplitude: Float,
    lobes: Int,
    phase: Float,
    color: Color
) {
    val steps = 48
    val path = Path()
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * 2f * PI.toFloat()
        val r = baseRadius +
            sin(theta * lobes + phase) * amplitude +
            cos(theta * (lobes - 2) - phase * 0.7f) * (amplitude * 0.45f)
        val x = center.x + cos(theta) * r
        val y = center.y + sin(theta) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color)
}

private fun DrawScope.drawInnerLiquidWave(
    baseY: Float,
    amplitude: Float,
    phase: Float,
    topColor: Color,
    bottomColor: Color
) {
    val path = Path()
    path.moveTo(0f, size.height)
    var x = 0f
    while (x <= size.width + 10f) {
        val ratio = x / size.width
        val y = baseY + sin(ratio * 2f * PI.toFloat() * 1.35f + phase) * amplitude
        path.lineTo(x, y)
        x += 10f
    }
    path.lineTo(size.width, size.height)
    path.close()
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(topColor, bottomColor),
            startY = baseY - amplitude,
            endY = size.height
        )
    )
}

data class FloatingNavItem(
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Floating Liquid Glass capsule navigation bar with sliding spring pill indicator
 * and proper navigationBarsPadding().
 */
@Composable
fun FloatingGlassNavBar(
    items: List<FloatingNavItem>,
    selectedIndex: Int,
    accentColor: Color,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val animatedAccent by animateColorAsState(accentColor, tween(300), label = "navAccent")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(LiquidGlassColors.GlassElevated)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.12f), Color.Transparent)
                    )
                )
                .drawWithContent {
                    drawContent()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.34f),
                                Color.White.copy(alpha = 0.08f),
                                animatedAccent.copy(alpha = 0.36f)
                            )
                        ),
                        cornerRadius = CornerRadius(32.dp.toPx()),
                        style = Stroke(1.dp.toPx())
                    )
                }
                .padding(5.dp)
        ) {
            val itemWidth = maxWidth / items.size
            val offsetDp by animateDpAsState(
                targetValue = itemWidth * safeIndex,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
                label = "navPillOffset"
            )

            Box(
                modifier = Modifier
                    .offset(x = offsetDp)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(27.dp))
                    .background(animatedAccent.copy(alpha = 0.22f))
                    .drawWithContent {
                        drawContent()
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.36f), animatedAccent.copy(alpha = 0.58f))
                            ),
                            cornerRadius = CornerRadius(27.dp.toPx()),
                            style = Stroke(1.dp.toPx())
                        )
                    }
            )

            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == safeIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(27.dp))
                            .testTag(item.testTag)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = animatedAccent)
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = if (isSelected) animatedAccent else LiquidGlassColors.TextMuted,
                                modifier = Modifier.size(21.dp)
                            )
                            Text(
                                text = item.label,
                                color = if (isSelected) LiquidGlassColors.TextPrimary else LiquidGlassColors.TextMuted,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

enum class BannerTone {
    ERROR,
    WARNING,
    INFO
}

@Composable
fun GlassWarningBanner(
    message: String,
    tone: BannerTone,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = when (tone) {
        BannerTone.ERROR -> LiquidGlassColors.ErrorCoral
        BannerTone.WARNING -> LiquidGlassColors.WarningAmber
        BannerTone.INFO -> LiquidGlassColors.InfoCyan
    }
    val icon = when (tone) {
        BannerTone.ERROR -> Icons.Rounded.ErrorOutline
        BannerTone.WARNING -> Icons.Rounded.WarningAmber
        BannerTone.INFO -> Icons.Rounded.Info
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_warning_banner"),
        cornerRadius = 18.dp,
        accentColor = accent,
        highlighted = tone != BannerTone.INFO,
        fillColor = accent.copy(alpha = 0.14f),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                color = LiquidGlassColors.TextPrimary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = actionLabel,
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun GlassActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    filled: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    isLoading: Boolean = false,
    testTag: String? = null
) {
    val bgColor = when {
        !enabled -> Color(0x441E293B)
        filled -> accentColor
        else -> LiquidGlassColors.GlassElevated
    }
    val contentColor = when {
        !enabled -> LiquidGlassColors.TextMuted
        filled -> Color(0xFF03120D)
        else -> LiquidGlassColors.TextPrimary
    }
    val borderBrush = if (filled) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f), accentColor))
    } else {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f), accentColor.copy(alpha = 0.36f)))
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    brush = borderBrush,
                    cornerRadius = CornerRadius(16.dp.toPx()),
                    style = Stroke(1.dp.toPx())
                )
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics { role = Role.Button }
            .clickable(
                enabled = enabled && !isLoading,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = if (filled) Color.White else accentColor),
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = contentColor
                )
                Spacer(Modifier.width(7.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (filled || !enabled) contentColor else accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun GlassCollapsibleCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    testTag: String,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassCard(
        cornerRadius = 22.dp,
        accentColor = accentColor,
        contentPadding = PaddingValues(0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(testTag),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = title,
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = LiquidGlassColors.TextMuted,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Thu gọn" else "Mở rộng",
                tint = LiquidGlassColors.TextSecondary
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                content()
            }
        }
    }
}
