package com.example.ui.components

import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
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
import com.example.data.preferences.LiquidEffectLevel
import com.example.data.preferences.VpnMode
import com.example.ui.theme.GlassModePalette
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.resolveGlassPalette
import com.example.vpn.VpnStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// UNIFIED REAL LIQUID GLASS ENGINE
//   • API 21–30: multi-stop optical gradient + diagonal specular meniscus
//   • API 31+:   platform RenderEffect.createBlurEffect on BACKGROUND layer ONLY
//   • API 33+:   AGSL RuntimeShader lens refraction + subtle chromatic dispersion
//                + Fresnel meniscus rim + internal caustic bounce (background only)
// Text and icons are ALWAYS rendered on a separate unblurred foreground layer.
// ─────────────────────────────────────────────────────────────────────────────

enum class GlassRenderTier {
    FALLBACK_GRADIENT,
    BLUR_EFFECT_API31,
    AGSL_REFRACTION_API33
}

fun resolveGlassRenderTier(sdkInt: Int = Build.VERSION.SDK_INT): GlassRenderTier = when {
    sdkInt >= Build.VERSION_CODES.TIRAMISU -> GlassRenderTier.AGSL_REFRACTION_API33
    sdkInt >= Build.VERSION_CODES.S -> GlassRenderTier.BLUR_EFFECT_API31
    else -> GlassRenderTier.FALLBACK_GRADIENT
}

val LocalGlassAccentColor = compositionLocalOf { LiquidGlassColors.DnsPrimary }
val LocalGlassSecondaryColor = compositionLocalOf { LiquidGlassColors.DnsSecondary }

private const val LIQUID_GLASS_REFRACTION_AGSL = """
    uniform float2 uSize;
    uniform float uRadius;
    uniform float4 uAccent;
    uniform float4 uSecondary;
    uniform float uStrength;
    uniform float uTopOnly;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = max(uSize * 0.5, float2(1.0));
        float2 p = fragCoord - halfSize;
        float r = min(uRadius, min(halfSize.x, halfSize.y));
        float d = sdRoundBox(p, halfSize, r);

        // Normalized position (0..1)
        float2 uv = fragCoord / max(uSize, float2(1.0));

        // Simulated curved meniscus edge normal and gentle optical refraction band
        float edgeBand = clamp(1.0 - (-d / max(min(uSize.x, uSize.y) * 0.24, 14.0)), 0.0, 1.0);
        edgeBand = edgeBand * edgeBand;

        // Subtle chromatic dispersion along curved lens edge (R/G/B slightly shifted by angle)
        float2 dir = p / max(length(p), 1.0);
        float topLeftLight = clamp(dot(normalize(-dir + float2(0.0001)), normalize(float2(0.72, 0.69))), 0.0, 1.0);
        float botRightLight = clamp(dot(normalize(dir + float2(0.0001)), normalize(float2(0.70, 0.71))), 0.0, 1.0);

        float dispR = edgeBand * topLeftLight * 0.14 * uStrength;
        float dispG = edgeBand * topLeftLight * 0.16 * uStrength;
        float dispB = edgeBand * (topLeftLight * 0.20 + botRightLight * 0.12) * uStrength;

        // Soft interior ambient caustic gradient (cool top sheen -> accent lower corner)
        float topSheen = pow(clamp(1.0 - uv.y * 1.45, 0.0, 1.0), 2.0) * 0.11 * uStrength;
        float diagCaustic = pow(clamp(uv.x * 0.55 + uv.y * 0.65, 0.0, 1.0), 2.2) * 0.16 * uStrength;
        float cornerGlow = pow(clamp((1.0 - uv.x) * 0.65 + (1.0 - uv.y) * 0.55, 0.0, 1.0), 2.4) * 0.09 * uStrength;

        // For bottom sheets, emphasize curved upper meniscus edge
        float sheetMask = mix(1.0, clamp(1.25 - uv.y * 1.1, 0.35, 1.0), uTopOnly);

        float3 rgb = float3(0.95, 0.98, 1.0) * topSheen
                   + float3(dispR, dispG, dispB) * sheetMask
                   + uAccent.rgb * (diagCaustic + edgeBand * botRightLight * 0.20 * uStrength)
                   + uSecondary.rgb * (cornerGlow + edgeBand * topLeftLight * 0.06 * uStrength);

        float alpha = clamp(
            (topSheen * 1.15)
            + (diagCaustic * 0.62)
            + (cornerGlow * 0.58)
            + (edgeBand * (0.20 * topLeftLight + 0.18 * botRightLight) * uStrength * sheetMask),
            0.0,
            0.52
        );

        // Clip smoothly outside the rounded contour
        float mask = 1.0 - smoothstep(-1.0, 1.0, d);
        return half4(rgb * alpha * mask, alpha * mask);
    }
"""

private const val LIQUID_GLASS_POST_BLUR_AGSL = """
    uniform shader uContent;
    uniform float2 uSize;
    uniform float uRadius;
    uniform float uRefractionPx;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = max(uSize * 0.5, float2(1.0));
        float2 p = fragCoord - halfSize;
        float r = min(uRadius, min(halfSize.x, halfSize.y));
        float d = sdRoundBox(p, halfSize, r);

        float band = clamp(1.0 - (-d / max(min(uSize.x, uSize.y) * 0.22, 16.0)), 0.0, 1.0);
        float bend = band * band * uRefractionPx;
        float2 dir = p / max(length(p), 1.0);

        // Chromatic dispersion sampling slightly shifted R/G/B near curved edge
        half4 cR = uContent.eval(fragCoord - dir * (bend * 1.18));
        half4 cG = uContent.eval(fragCoord - dir * bend);
        half4 cB = uContent.eval(fragCoord - dir * (bend * 0.80));
        return half4(cR.r, cG.g, cB.b, cG.a);
    }
"""

@RequiresApi(Build.VERSION_CODES.S)
private fun createBackdropBlurRenderEffect(radiusPx: Float): PlatformRenderEffect? {
    if (radiusPx <= 0.5f) return null
    return runCatching {
        PlatformRenderEffect.createBlurEffect(
            radiusPx,
            radiusPx,
            Shader.TileMode.CLAMP
        )
    }.getOrNull()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createRefractionBlurChainEffect(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    blurRadiusPx: Float,
    refractionPx: Float
): PlatformRenderEffect? {
    if (widthPx < 4f || heightPx < 4f) return null
    return runCatching {
        val blur = createBackdropBlurRenderEffect(blurRadiusPx)
        val shader = RuntimeShader(LIQUID_GLASS_POST_BLUR_AGSL).apply {
            setFloatUniform("uSize", widthPx, heightPx)
            setFloatUniform("uRadius", cornerRadiusPx.coerceAtLeast(1f))
            setFloatUniform("uRefractionPx", refractionPx.coerceIn(0f, 12f))
        }
        val refract = PlatformRenderEffect.createRuntimeShaderEffect(shader, "uContent")
        if (blur != null) PlatformRenderEffect.createChainEffect(refract, blur) else refract
    }.getOrNull()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildOpticalOverlayShader(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    accent: Color,
    secondary: Color,
    strength: Float,
    topOnly: Boolean
): RuntimeShader? {
    if (widthPx < 2f || heightPx < 2f) return null
    return runCatching {
        RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL).apply {
            setFloatUniform("uSize", widthPx, heightPx)
            setFloatUniform("uRadius", cornerRadiusPx.coerceAtLeast(1f))
            setFloatUniform("uAccent", accent.red, accent.green, accent.blue, accent.alpha)
            setFloatUniform("uSecondary", secondary.red, secondary.green, secondary.blue, secondary.alpha)
            setFloatUniform("uStrength", strength.coerceIn(0.2f, 1.8f))
            setFloatUniform("uTopOnly", if (topOnly) 1f else 0f)
        }
    }.getOrNull()
}

private class CachedRefractionEffect {
    var lastW = -1f
    var lastH = -1f
    var lastRadius = -1f
    var lastBlur = -1f
    var lastRefraction = -1f
    var effect: androidx.compose.ui.graphics.RenderEffect? = null
}

private class CachedBlurEffect {
    var lastPx = -1f
    var effect: androidx.compose.ui.graphics.RenderEffect? = null
}

/**
 * Applies real API 31+ RenderEffect blur ONLY on the calling background node (never wrap text).
 */
@Composable
fun Modifier.liquidGlassBackdropBlur(
    blurRadius: Dp,
    enabled: Boolean = true
): Modifier = if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    val radius = blurRadius
    val cache = remember { CachedBlurEffect() }
    this.graphicsLayer {
        val px = radius.toPx()
        if (kotlin.math.abs(px - cache.lastPx) > 0.5f) {
            cache.lastPx = px
            cache.effect = createBackdropBlurRenderEffect(px)?.asComposeRenderEffect()
        }
        renderEffect = cache.effect
        clip = false
    }
} else {
    this
}

/**
 * Draws a physical specular meniscus rim (diagonal 0.85dp–1.05dp stroke) plus an ultra-thin
 * curved top inner highlight arc. Replaces flat uniform 4-sided white borders everywhere.
 */
fun DrawScope.drawSpecularMeniscus(
    cornerRadiusPx: Float,
    accentColor: Color,
    highlighted: Boolean = false,
    strokeWidthPx: Float = if (highlighted) 1.1.dp.toPx() else 0.85.dp.toPx(),
    topOnly: Boolean = false,
    topHighlightAlpha: Float = if (highlighted) 0.34f else 0.24f,
    rimTopLeftAlpha: Float = if (highlighted) 0.48f else 0.38f,
    rimMidAlpha: Float = if (highlighted) 0.08f else 0.04f,
    rimBottomRightAlpha: Float = if (highlighted) 0.40f else 0.22f
) {
    val safeW = size.width
    val safeH = size.height
    if (safeW <= 2f || safeH <= 2f) return
    val inset = strokeWidthPx * 0.5f
    val cr = cornerRadiusPx.coerceIn(0f, minOf(safeW, safeH) * 0.5f)
    val rectSize = Size((safeW - strokeWidthPx).coerceAtLeast(0f), (safeH - strokeWidthPx).coerceAtLeast(0f))

    // Ultra-thin curved top inner highlight arc (gives real convex meniscus tension)
    val innerInset = strokeWidthPx + 0.6.dp.toPx()
    val innerCr = (cr - innerInset).coerceAtLeast(0f)
    if (safeW > innerInset * 2f && safeH > innerInset * 2f) {
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = topHighlightAlpha),
                    Color.White.copy(alpha = topHighlightAlpha * 0.18f),
                    Color.Transparent
                ),
                startY = innerInset,
                endY = (innerInset + 18.dp.toPx()).coerceAtMost(safeH * 0.55f)
            ),
            topLeft = Offset(innerInset, innerInset),
            size = Size(safeW - innerInset * 2f, safeH - innerInset * 2f),
            cornerRadius = CornerRadius(innerCr),
            style = Stroke(width = 0.75.dp.toPx())
        )
    }

    // Diagonal specular meniscus rim: bright top-left -> crystal-clear mid -> mode tint bottom-right
    val rimBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to Color.White.copy(alpha = rimTopLeftAlpha),
            0.46f to Color.White.copy(alpha = rimMidAlpha),
            1.0f to accentColor.copy(alpha = rimBottomRightAlpha)
        ),
        start = Offset(0f, 0f),
        end = Offset(safeW, safeH)
    )

    if (topOnly) {
        val topPath = Path().apply {
            moveTo(inset, safeH.coerceAtMost(cr + 4.dp.toPx()))
            lineTo(inset, cr)
            arcTo(
                rect = Rect(inset, inset, inset + cr * 2f, inset + cr * 2f),
                startAngleDegrees = 180f,
                sweepAngleDegrees = 90f,
                forceMoveTo = false
            )
            lineTo(safeW - cr, inset)
            arcTo(
                rect = Rect(safeW - inset - cr * 2f, inset, safeW - inset, inset + cr * 2f),
                startAngleDegrees = 270f,
                sweepAngleDegrees = 90f,
                forceMoveTo = false
            )
            lineTo(safeW - inset, safeH.coerceAtMost(cr + 4.dp.toPx()))
        }
        drawPath(
            path = topPath,
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = rimTopLeftAlpha),
                    0.48f to Color.White.copy(alpha = rimMidAlpha + 0.14f),
                    1.0f to accentColor.copy(alpha = rimBottomRightAlpha + 0.14f)
                )
            ),
            style = Stroke(width = strokeWidthPx)
        )
    } else {
        drawRoundRect(
            brush = rimBrush,
            topLeft = Offset(inset, inset),
            size = rectSize,
            cornerRadius = CornerRadius(cr),
            style = Stroke(width = strokeWidthPx)
        )
    }
}

/**
 * Reusable pure optical background layer (API 21–30 gradient, API 31+ RenderEffect blur,
 * API 33+ AGSL RuntimeShader lens refraction + chromatic dispersion).
 * NEVER place foreground text or icons inside this node.
 */
@Composable
fun LiquidGlassBackgroundLayer(
    cornerRadius: Dp,
    accentColor: Color,
    secondaryColor: Color = LocalGlassSecondaryColor.current,
    fillColor: Color = LiquidGlassColors.GlassBase,
    blurRadius: Dp = 18.dp,
    refractionStrength: Float = 1.0f,
    enablePostBlurRefraction: Boolean = false,
    topOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    val effectLevel = LocalLiquidEffectLevel.current
    val useOpticalBlur = effectLevel != LiquidEffectLevel.MINIMAL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useAgsl = effectLevel != LiquidEffectLevel.MINIMAL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val strengthScale = when (effectLevel) {
        LiquidEffectLevel.VIVID -> 1.25f
        LiquidEffectLevel.BALANCED -> 1.0f
        LiquidEffectLevel.MINIMAL -> 0.55f
    } * refractionStrength

    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }

    val refractionCache = remember { CachedRefractionEffect() }
    val bgEffectModifier = if (useAgsl && enablePostBlurRefraction) {
        val refractionPx = 3.2f * strengthScale
        Modifier.graphicsLayer {
            val w = size.width
            val h = size.height
            if (kotlin.math.abs(w - refractionCache.lastW) > 1f ||
                kotlin.math.abs(h - refractionCache.lastH) > 1f ||
                kotlin.math.abs(cornerPx - refractionCache.lastRadius) > 0.5f ||
                kotlin.math.abs(blurPx - refractionCache.lastBlur) > 0.5f ||
                kotlin.math.abs(refractionPx - refractionCache.lastRefraction) > 0.1f
            ) {
                refractionCache.lastW = w
                refractionCache.lastH = h
                refractionCache.lastRadius = cornerPx
                refractionCache.lastBlur = blurPx
                refractionCache.lastRefraction = refractionPx
                refractionCache.effect = createRefractionBlurChainEffect(
                    widthPx = w,
                    heightPx = h,
                    cornerRadiusPx = cornerPx,
                    blurRadiusPx = blurPx,
                    refractionPx = refractionPx
                )?.asComposeRenderEffect()
            }
            renderEffect = refractionCache.effect
        }
    } else if (useOpticalBlur) {
        Modifier.liquidGlassBackdropBlur(blurRadius, enabled = true)
    } else {
        Modifier
    }

    Box(modifier = modifier) {
        // Sub-layer A: blurred translucent tint + internal organic ambient bloom (blur ONLY here!)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(bgEffectModifier)
        ) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            // Base luminous frosted tint
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        fillColor.copy(alpha = (fillColor.alpha * 1.12f).coerceAtMost(0.88f)),
                        fillColor.copy(alpha = (fillColor.alpha * 0.88f).coerceAtLeast(0.14f))
                    )
                )
            )
            // Soft internal ambient bloom allowing color depth to breathe through the glass
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = (0.19f * strengthScale).coerceAtMost(0.32f)),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.84f, h * 0.90f),
                    radius = maxOf(w, h) * 0.72f
                ),
                center = Offset(w * 0.84f, h * 0.90f),
                radius = maxOf(w, h) * 0.72f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryColor.copy(alpha = (0.14f * strengthScale).coerceAtMost(0.24f)),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.14f, h * 0.08f),
                    radius = maxOf(w, h) * 0.62f
                ),
                center = Offset(w * 0.14f, h * 0.08f),
                radius = maxOf(w, h) * 0.62f
            )
        }

        // Sub-layer B: API 33+ cached AGSL RuntimeShader lens refraction + chromatic dispersion overlay,
        // or smooth diagonal Fresnel sheen fallback on API 21–32.
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val overlayBrush: Brush? = if (w > 1f && h > 1f) {
                        val agslBrush = if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            buildOpticalOverlayShader(
                                widthPx = w,
                                heightPx = h,
                                cornerRadiusPx = cornerPx,
                                accent = accentColor,
                                secondary = secondaryColor,
                                strength = strengthScale,
                                topOnly = topOnly
                            )?.let { ShaderBrush(it) }
                        } else {
                            null
                        }
                        agslBrush ?: Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = 0.14f * strengthScale.coerceAtMost(1.2f)),
                                0.42f to Color.White.copy(alpha = 0.02f),
                                1.0f to accentColor.copy(alpha = 0.09f * strengthScale.coerceAtMost(1.2f))
                            ),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    } else {
                        null
                    }
                    onDrawBehind {
                        if (overlayBrush != null) {
                            drawRect(brush = overlayBrush)
                        }
                    }
                }
        )
    }
}

/**
 * Slim pinned translucent refractive header bar with scroll-reactive frosted backdrop & 0.5dp hairline.
 */
@Composable
fun GlassHeaderBar(
    modifier: Modifier = Modifier,
    accentColor: Color = LocalGlassAccentColor.current,
    isScrolled: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
    content: @Composable RowScope.() -> Unit
) {
    val secondary = LocalGlassSecondaryColor.current
    val scrollAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "headerScrollAlpha"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                if (scrollAlpha > 0.01f) {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.04f * scrollAlpha),
                                Color.White.copy(alpha = 0.14f * scrollAlpha),
                                accentColor.copy(alpha = 0.22f * scrollAlpha),
                                Color.White.copy(alpha = 0.04f * scrollAlpha)
                            )
                        ),
                        start = Offset(0f, size.height - 0.5.dp.toPx()),
                        end = Offset(size.width, size.height - 0.5.dp.toPx()),
                        strokeWidth = 0.5.dp.toPx()
                    )
                }
            }
    ) {
        LiquidGlassBackgroundLayer(
            cornerRadius = 0.dp,
            accentColor = accentColor.copy(alpha = (0.30f + 0.70f * scrollAlpha).coerceIn(0f, 1f)),
            secondaryColor = secondary,
            fillColor = Color(0xFF0A1424).copy(alpha = 0.08f + 0.54f * scrollAlpha),
            blurRadius = if (isScrolled) 20.dp else 10.dp,
            refractionStrength = 0.45f + 0.35f * scrollAlpha,
            enablePostBlurRefraction = false,
            modifier = Modifier.matchParentSize()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/**
 * Unified translucent refractive bottom-sheet panel (replaces flat dark ModalBottomSheet slabs).
 * Applies real API 31+ RenderEffect blur & API 33+ AGSL refraction behind sharp foreground content.
 */
@Composable
fun GlassSheetPanel(
    accentColor: Color = LocalGlassAccentColor.current,
    cornerRadius: Dp = 28.dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
    val secondary = LocalGlassSecondaryColor.current
    val motionAllowed = LocalLiquidMotionAllowed.current
    val entranceProgress = remember { Animatable(if (motionAllowed) 0f else 1f) }
    LaunchedEffect(motionAllowed) {
        if (motionAllowed && entranceProgress.value < 0.99f) {
            entranceProgress.animateTo(1f, animationSpec = LiquidPhysics.springSpec())
        } else if (!motionAllowed) {
            entranceProgress.snapTo(1f)
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = entranceProgress.value.coerceIn(0f, 1.08f)
                val s = 0.96f + 0.04f * p
                scaleX = s
                scaleY = s
                translationY = (1f - p.coerceAtMost(1f)) * 16.dp.toPx()
                alpha = 0.72f + 0.28f * p.coerceIn(0f, 1f)
            }
            .shadow(
                elevation = 22.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.35f),
                spotColor = Color.Black.copy(alpha = 0.65f)
            )
            .clip(shape)
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = cornerRadius.toPx(),
                    accentColor = accentColor,
                    highlighted = true,
                    strokeWidthPx = 1.05.dp.toPx(),
                    topOnly = true,
                    topHighlightAlpha = 0.34f,
                    rimTopLeftAlpha = 0.44f,
                    rimMidAlpha = 0.08f,
                    rimBottomRightAlpha = 0.28f
                )
            }
    ) {
        LiquidGlassBackgroundLayer(
            cornerRadius = cornerRadius,
            accentColor = accentColor,
            secondaryColor = secondary,
            fillColor = LiquidGlassColors.GlassSheet,
            blurRadius = 24.dp,
            refractionStrength = 1.18f,
            enablePostBlurRefraction = true,
            topOnly = true,
            modifier = Modifier.matchParentSize()
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            content = content
        )
    }
}

/**
 * Ambient cosmic liquid backdrop with 4 drifting organic droplets & 3 subtle wave ribbons.
 * Uses RenderEffect blur ONLY on the orb canvas (API 31+), never on foreground text.
 * Disconnected mode remains visibly alive with calm slate-blue/cyan atmospheric depth.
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
    val motionAllowed = LocalLiquidMotionAllowed.current && !isReducedMotion
    val effectLevel = LocalLiquidEffectLevel.current
    val isConnected = status == VpnStatus.CONNECTED
    val isConnecting = status == VpnStatus.CONNECTING

    val targetOrbAlpha = when {
        status == VpnStatus.ERROR -> 0.42f
        isConnected -> if (effectLevel == LiquidEffectLevel.VIVID) 0.52f else 0.42f
        isConnecting -> 0.40f
        else -> if (effectLevel == LiquidEffectLevel.MINIMAL) 0.20f else 0.28f
    }

    val targetPrimary = when (status) {
        VpnStatus.DISCONNECTED -> LiquidGlassColors.OffPrimary
        else -> palette.primary
    }
    val targetSecondary = when (status) {
        VpnStatus.DISCONNECTED -> palette.primary.copy(alpha = 0.52f)
        else -> palette.secondary
    }
    val targetTertiary = when (status) {
        VpnStatus.DISCONNECTED -> LiquidGlassColors.OffSecondary
        else -> palette.glow
    }

    val primaryColor by animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "ambientPrimary"
    )
    val secondaryColor by animateColorAsState(
        targetValue = targetSecondary,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "ambientSecondary"
    )
    val glowColor by animateColorAsState(
        targetValue = targetTertiary,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "ambientGlow"
    )
    val orbAlphaState: State<Float> = animateFloatAsState(
        targetValue = targetOrbAlpha,
        animationSpec = tween(500),
        label = "ambientAlpha"
    )

    val shouldAnimate = motionAllowed && effectLevel != LiquidEffectLevel.MINIMAL
    val cycleMs = when {
        isConnecting -> 9000
        isConnected && effectLevel == LiquidEffectLevel.VIVID -> 12500
        isConnected -> 16000
        effectLevel == LiquidEffectLevel.VIVID -> 18000
        else -> 28000
    }
    val restingPhase = remember { mutableStateOf(0.7f) }
    val phaseState: State<Float> = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "ambientWave")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = cycleMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambientPhase"
        )
    } else {
        restingPhase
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
        // 4 luminous organic droplets with real API 31+ RenderEffect blur ONLY on this background layer
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropBlur(
                    blurRadius = if (effectLevel == LiquidEffectLevel.VIVID) 32.dp else 22.dp,
                    enabled = effectLevel != LiquidEffectLevel.MINIMAL
                )
        ) {
            val w = size.width
            val h = size.height
            val phase = phaseState.value
            val orbAlpha = orbAlphaState.value
            val driftX = sin(phase) * w * 0.06f
            val driftY = cos(phase) * h * 0.035f
            val driftX2 = cos(phase * 0.8f + 1.1f) * w * 0.05f
            val driftY2 = sin(phase * 1.1f + 0.6f) * h * 0.03f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = orbAlpha),
                        primaryColor.copy(alpha = orbAlpha * 0.36f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.50f + driftX, h * 0.25f + driftY),
                    radius = w * 0.78f
                ),
                center = Offset(w * 0.50f + driftX, h * 0.25f + driftY),
                radius = w * 0.78f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryColor.copy(alpha = orbAlpha * 0.82f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.14f - driftX * 0.7f, h * 0.72f - driftY * 0.6f),
                    radius = w * 0.64f
                ),
                center = Offset(w * 0.14f - driftX * 0.7f, h * 0.72f - driftY * 0.6f),
                radius = w * 0.64f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = orbAlpha * 0.52f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.88f + driftX * 0.5f, h * 0.58f + driftY),
                    radius = w * 0.54f
                ),
                center = Offset(w * 0.88f + driftX * 0.5f, h * 0.58f + driftY),
                radius = w * 0.54f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryColor.copy(alpha = orbAlpha * 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.84f + driftX2, h * 0.16f + driftY2),
                    radius = w * 0.44f
                ),
                center = Offset(w * 0.84f + driftX2, h * 0.16f + driftY2),
                radius = w * 0.44f
            )
        }

        // 3 subtle organic sine wave ribbons across lower canvas (reads phaseState inside Canvas!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val phase = phaseState.value
            val waveOpacity = when {
                effectLevel == LiquidEffectLevel.MINIMAL -> 0.08f
                isConnected || isConnecting -> if (effectLevel == LiquidEffectLevel.VIVID) 0.24f else 0.18f
                else -> 0.12f
            }
            drawAmbientRibbon(
                yFraction = 0.80f,
                amplitude = 26.dp.toPx(),
                frequency = 1.65f,
                phase = phase,
                color = primaryColor.copy(alpha = waveOpacity)
            )
            drawAmbientRibbon(
                yFraction = 0.85f,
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
                color = Color.White.copy(alpha = waveOpacity * 0.40f)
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
 * Core Liquid Glass container powered by LiquidGlassBackgroundLayer (API 31+ blur & API 33+ AGSL)
 * with diagonal specular meniscus rim and top inner highlight. Never blurs content text/icons.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentColor: Color = LocalGlassAccentColor.current,
    highlighted: Boolean = false,
    fillColor: Color = LiquidGlassColors.GlassBase,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val secondary = LocalGlassSecondaryColor.current
    Box(
        modifier = modifier
            .shadow(
                elevation = if (highlighted) 12.dp else 6.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = if (highlighted) 0.28f else 0.12f),
                spotColor = Color.Black.copy(alpha = 0.45f)
            )
            .clip(shape)
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = cornerRadius.toPx(),
                    accentColor = accentColor,
                    highlighted = highlighted
                )
            }
    ) {
        LiquidGlassBackgroundLayer(
            cornerRadius = cornerRadius,
            accentColor = accentColor,
            secondaryColor = secondary,
            fillColor = if (highlighted) fillColor.copy(alpha = (fillColor.alpha + 0.08f).coerceAtMost(0.75f)) else fillColor,
            blurRadius = 16.dp,
            refractionStrength = if (highlighted) 1.2f else 0.92f,
            enablePostBlurRefraction = highlighted,
            modifier = Modifier.matchParentSize()
        )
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
    val restingDotScale = remember { mutableStateOf(1f) }
    val dotScaleState: State<Float> = if (pulseDot && !isReducedMotion) {
        val t = rememberInfiniteTransition(label = "statusDot")
        t.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotScale"
        )
    } else {
        restingDotScale
    }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = size.height / 2f,
                    accentColor = dotColor,
                    highlighted = false,
                    strokeWidthPx = 0.85.dp.toPx(),
                    rimTopLeftAlpha = 0.36f,
                    rimMidAlpha = 0.06f,
                    rimBottomRightAlpha = 0.38f
                )
            }
    ) {
        LiquidGlassBackgroundLayer(
            cornerRadius = 999.dp,
            accentColor = dotColor,
            secondaryColor = dotColor.copy(alpha = 0.55f),
            fillColor = LiquidGlassColors.GlassElevated,
            blurRadius = 12.dp,
            refractionStrength = 0.85f,
            modifier = Modifier.matchParentSize()
        )
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.5.dp)
                    .graphicsLayer {
                        val s = dotScaleState.value.coerceAtLeast(0.7f)
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                color = LiquidGlassColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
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
            .height(48.dp)
            .clip(CircleShape)
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = size.height / 2f,
                    accentColor = activeAccent,
                    strokeWidthPx = 0.85.dp.toPx()
                )
            }
            .padding(4.dp)
    ) {
        LiquidGlassBackgroundLayer(
            cornerRadius = 999.dp,
            accentColor = activeAccent,
            fillColor = LiquidGlassColors.GlassBase,
            blurRadius = 14.dp,
            refractionStrength = 0.9f,
            modifier = Modifier.matchParentSize()
        )
        val segmentWidth = maxWidth / labels.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * safeIndex,
            animationSpec = LiquidPhysics.springSpec(),
            label = "segOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            activeAccent.copy(alpha = 0.34f),
                            activeAccent.copy(alpha = 0.16f)
                        )
                    )
                )
                .drawWithContent {
                    drawContent()
                    drawSpecularMeniscus(
                        cornerRadiusPx = size.height / 2f,
                        accentColor = activeAccent,
                        highlighted = true,
                        strokeWidthPx = 0.9.dp.toPx()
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
                        color = if (isSelected) LiquidGlassColors.TextPrimary else LiquidGlassColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    hapticEnabled: Boolean = true,
    contentDescriptionText: String? = null
) {
    LiquidGlassSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        accentColor = accentColor,
        hapticEnabled = hapticEnabled,
        contentDescriptionText = contentDescriptionText
    )
}

/**
 * Hero organic Liquid Power Orb with optical lens refraction ring (API 33+ AGSL + API 31+ blur
 * behind crisp icon & label), luminous translucent body, morphing blobs, and inner waves.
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

    val liquidLevelState: State<Float> = animateFloatAsState(
        targetValue = when {
            isConnected -> 0.72f
            isConnecting -> 0.50f
            status == VpnStatus.ERROR -> 0.30f
            else -> 0.24f
        },
        animationSpec = LiquidPhysics.springSpec(),
        label = "orbLiquidLevel"
    )

    val motionAllowed = LocalLiquidMotionAllowed.current && !isReducedMotion
    val effectLevel = LocalLiquidEffectLevel.current
    val shouldAnimateOrb = motionAllowed && effectLevel != LiquidEffectLevel.MINIMAL
    val isActiveState = isConnected || isConnecting
    val restingPhase = remember { mutableStateOf(0.4f) }
    val restingPulse = remember { mutableStateOf(0f) }
    val restingOrbit = remember { mutableStateOf(-0.6f) }

    val phaseState: State<Float>
    val pulseState: State<Float>
    val orbitAngleState: State<Float>
    if (shouldAnimateOrb) {
        val inf = rememberInfiniteTransition(label = "orbMotion")
        val phaseMs = when {
            isConnecting -> 2800
            isConnected && effectLevel == LiquidEffectLevel.VIVID -> 4600
            isConnected -> 5800
            effectLevel == LiquidEffectLevel.VIVID -> 8200
            else -> 11000
        }
        val orbitMs = when {
            isConnecting -> 2200
            isConnected && effectLevel == LiquidEffectLevel.VIVID -> 7500
            isConnected -> 9500
            effectLevel == LiquidEffectLevel.VIVID -> 13000
            else -> 18000
        }
        phaseState = inf.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = phaseMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbPhase"
        )
        pulseState = if (isActiveState) {
            inf.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "orbPulse"
            )
        } else {
            restingPulse
        }
        orbitAngleState = inf.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = orbitMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbOrbit"
        )
    } else {
        phaseState = restingPhase
        pulseState = restingPulse
        orbitAngleState = restingOrbit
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
        // Blurred optical aura & organic morphing blobs behind sphere (API 31+ blur only on aura)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropBlur(12.dp, enabled = effectLevel != LiquidEffectLevel.MINIMAL)
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val sphereRadius = 58.dp.toPx()
            val phase = phaseState.value

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = if (isConnected) 0.46f else if (isConnecting) 0.36f else 0.24f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = 84.dp.toPx()
                ),
                center = center,
                radius = 84.dp.toPx()
            )

            drawMorphBlob(
                center = center,
                baseRadius = sphereRadius + (if (isConnected) 11.dp.toPx() else 6.5.dp.toPx()),
                amplitude = if (isConnected || isConnecting) 5.dp.toPx() else 3.2.dp.toPx(),
                lobes = 5,
                phase = phase,
                color = primary.copy(alpha = if (isConnected) 0.28f else 0.18f)
            )
            drawMorphBlob(
                center = center,
                baseRadius = sphereRadius + (if (isConnected) 8.dp.toPx() else 4.5.dp.toPx()),
                amplitude = if (isConnected || isConnecting) 4.dp.toPx() else 2.5.dp.toPx(),
                lobes = 4,
                phase = -phase * 1.15f + 1.2f,
                color = secondary.copy(alpha = if (isConnected) 0.24f else 0.14f)
            )
        }

        // Crisp outer orbital ring, pulse ring, and orbiting glint dot
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val sphereRadius = 58.dp.toPx()
            val orbitRadius = 74.dp.toPx()
            val pulse = pulseState.value
            val orbitAngle = orbitAngleState.value

            if (isActiveState && motionAllowed && effectLevel != LiquidEffectLevel.MINIMAL) {
                val pRadius = sphereRadius + pulse * 30.dp.toPx()
                drawCircle(
                    color = glow.copy(alpha = (1f - pulse) * 0.44f),
                    radius = pRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            drawCircle(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0f to Color.White.copy(alpha = 0.28f),
                        0.5f to Color.White.copy(alpha = 0.06f),
                        1f to primary.copy(alpha = 0.30f)
                    )
                ),
                radius = orbitRadius,
                center = center,
                style = Stroke(width = 0.9.dp.toPx())
            )

            val dotPos = Offset(
                x = center.x + cos(orbitAngle) * orbitRadius,
                y = center.y + sin(orbitAngle) * orbitRadius
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = 0.92f), glow.copy(alpha = 0.20f), Color.Transparent),
                    center = dotPos,
                    radius = 12.dp.toPx()
                ),
                center = dotPos,
                radius = 12.dp.toPx()
            )
            drawCircle(color = Color.White, radius = 3.2.dp.toPx(), center = dotPos)
        }

        // Interactive refractive Liquid Glass Sphere button with elastic 0.94 -> 1.03 -> 1.0 bounce
        val orbInteraction = remember { MutableInteractionSource() }
        val isOrbPressed by orbInteraction.collectIsPressedAsState()
        val orbPressAnim = remember { Animatable(1f) }
        var wasOrbPressed by remember { mutableStateOf(false) }
        LaunchedEffect(isOrbPressed, motionAllowed) {
            if (!motionAllowed) {
                orbPressAnim.snapTo(1f)
                wasOrbPressed = isOrbPressed
                return@LaunchedEffect
            }
            if (isOrbPressed) {
                wasOrbPressed = true
                orbPressAnim.animateTo(
                    targetValue = LiquidPhysics.ORB_PRESS_SCALE,
                    animationSpec = LiquidPhysics.pressSpringSpec()
                )
            } else if (wasOrbPressed) {
                wasOrbPressed = false
                orbPressAnim.animateTo(
                    targetValue = LiquidPhysics.ORB_RELEASE_PEAK_SCALE,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f)
                )
                orbPressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = LiquidPhysics.springSpec()
                )
            }
        }
        Box(
            modifier = Modifier
                .size(116.dp)
                .shadow(
                    elevation = if (isConnected) 18.dp else 10.dp,
                    shape = CircleShape,
                    ambientColor = primary.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .graphicsLayer {
                    val s = orbPressAnim.value
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .testTag("vpn_power_button")
                .clickable(
                    interactionSource = orbInteraction,
                    indication = ripple(color = glow)
                ) {
                    if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            // Optical glass refraction & inner wave (AGSL shader cached once via drawWithCache!)
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = size.minDimension / 2f
                        val circlePath = Path().apply {
                            addOval(Rect(0f, 0f, size.width, size.height))
                        }
                        val crystalBaseBrush = Brush.radialGradient(
                            colors = listOf(Color(0x881A2C48), Color(0xAE0B1628)),
                            center = Offset(c.x - r * 0.28f, c.y - r * 0.30f),
                            radius = r * 1.48f
                        )
                        val agslBrush = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            effectLevel != LiquidEffectLevel.MINIMAL
                        ) {
                            buildOpticalOverlayShader(
                                widthPx = size.width,
                                heightPx = size.height,
                                cornerRadiusPx = r,
                                accent = primary,
                                secondary = secondary,
                                strength = 1.45f,
                                topOnly = false
                            )?.let { ShaderBrush(it) }
                        } else {
                            null
                        }
                        val topHighlightBrush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.40f), Color.Transparent),
                            startY = r * 0.08f,
                            endY = r * 0.78f
                        )
                        val rimBrush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = 0.58f),
                                0.46f to Color.White.copy(alpha = 0.08f),
                                1.0f to primary.copy(alpha = if (isConnected) 0.85f else 0.52f)
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                        onDrawBehind {
                            val phase = phaseState.value
                            val liquidLevel = liquidLevelState.value
                            val waveAmp = if (isActiveState) 6.5.dp.toPx() else 3.8.dp.toPx()

                            drawCircle(brush = crystalBaseBrush, radius = r, center = c)

                            clipPath(circlePath) {
                                val fillTop = size.height * (1f - liquidLevel)
                                drawInnerLiquidWave(
                                    baseY = fillTop + 3.dp.toPx(),
                                    amplitude = waveAmp * 0.78f,
                                    phase = -phase * 1.3f + 2.1f,
                                    topColor = secondary.copy(alpha = 0.44f),
                                    bottomColor = secondary.copy(alpha = 0.72f)
                                )
                                drawInnerLiquidWave(
                                    baseY = fillTop,
                                    amplitude = waveAmp,
                                    phase = phase * 1.6f,
                                    topColor = glow.copy(alpha = 0.56f),
                                    bottomColor = primary.copy(alpha = 0.78f)
                                )
                                if (agslBrush != null) {
                                    drawCircle(brush = agslBrush, radius = r, center = c)
                                }
                                drawOval(
                                    brush = topHighlightBrush,
                                    topLeft = Offset(r * 0.28f, r * 0.11f),
                                    size = Size(r * 1.38f, r * 0.66f)
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.60f),
                                    radius = 3.2.dp.toPx(),
                                    center = Offset(r * 0.56f, r * 0.43f)
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.30f),
                                    radius = 1.8.dp.toPx(),
                                    center = Offset(r * 0.45f, r * 0.55f)
                                )
                            }

                            drawCircle(
                                brush = rimBrush,
                                radius = r - 0.8.dp.toPx(),
                                center = c,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
            )

            // Sharp unblurred foreground icon + label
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
                        else -> "BẬT"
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

@Composable
fun FloatingGlassNavBar(
    items: List<FloatingNavItem>,
    selectedIndex: Int,
    accentColor: Color,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassLensTabBar(
        items = items,
        selectedIndex = selectedIndex,
        accentColor = accentColor,
        onSelect = onSelect,
        modifier = modifier
    )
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
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Tinted Liquid Glass Pill button (replaces flat solid opaque green/red buttons everywhere).
 * When filled = true, uses a luminous translucent tinted glass capsule with diagonal meniscus rim.
 */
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
    val shape = RoundedCornerShape(999.dp)
    val contentColor = when {
        !enabled -> LiquidGlassColors.TextMuted
        filled -> Color.White
        else -> LiquidGlassColors.TextPrimary
    }
    val fillBrush = when {
        !enabled -> Brush.verticalGradient(listOf(Color(0x301E293B), Color(0x200F172A)))
        filled -> Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.42f),
                accentColor.copy(alpha = 0.24f),
                accentColor.copy(alpha = 0.32f)
            )
        )
        else -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.12f),
                LiquidGlassColors.GlassBase
            )
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .liquidPressBounce(
                interactionSource = interactionSource,
                pressedScale = LiquidPhysics.BUTTON_PRESS_SCALE
            )
            .shadow(
                elevation = if (filled && enabled) 10.dp else 0.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.35f),
                spotColor = accentColor.copy(alpha = 0.25f)
            )
            .clip(shape)
            .background(fillBrush)
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = size.height / 2f,
                    accentColor = if (enabled) accentColor else LiquidGlassColors.OffPrimary,
                    highlighted = filled && enabled,
                    strokeWidthPx = if (filled && enabled) 1.05.dp.toPx() else 0.85.dp.toPx(),
                    topHighlightAlpha = if (filled && enabled) 0.38f else 0.20f,
                    rimTopLeftAlpha = if (filled && enabled) 0.54f else 0.30f,
                    rimMidAlpha = 0.08f,
                    rimBottomRightAlpha = if (filled && enabled) 0.58f else 0.26f
                )
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics { role = Role.Button }
            .clickable(
                enabled = enabled && !isLoading,
                interactionSource = interactionSource,
                indication = ripple(color = if (filled) Color.White else accentColor),
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
                    tint = if (!enabled) contentColor else if (filled) Color.White else accentColor,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact 38.dp Tinted Liquid Glass Pill button preserving a 48.dp minimum touch target.
 */
@Composable
fun GlassCompactActionButton(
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
    val shape = RoundedCornerShape(999.dp)
    val contentColor = when {
        !enabled -> LiquidGlassColors.TextMuted
        filled -> Color.White
        else -> LiquidGlassColors.TextPrimary
    }
    val fillBrush = when {
        !enabled -> Brush.verticalGradient(listOf(Color(0x2E1E293B), Color(0x1E0F172A)))
        filled -> Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.42f),
                accentColor.copy(alpha = 0.22f),
                accentColor.copy(alpha = 0.30f)
            )
        )
        else -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.11f),
                LiquidGlassColors.GlassBase
            )
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(38.dp)
            .liquidPressBounce(
                interactionSource = interactionSource,
                pressedScale = LiquidPhysics.BUTTON_PRESS_SCALE
            )
            .shadow(
                elevation = if (filled && enabled) 8.dp else 0.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.32f),
                spotColor = Color.Black.copy(alpha = 0.25f)
            )
            .clip(shape)
            .background(fillBrush)
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = size.height / 2f,
                    accentColor = if (enabled) accentColor else LiquidGlassColors.OffPrimary,
                    highlighted = filled && enabled,
                    strokeWidthPx = if (filled && enabled) 1.0.dp.toPx() else 0.8.dp.toPx(),
                    topHighlightAlpha = if (filled && enabled) 0.36f else 0.18f,
                    rimTopLeftAlpha = if (filled && enabled) 0.52f else 0.30f,
                    rimMidAlpha = 0.06f,
                    rimBottomRightAlpha = if (filled && enabled) 0.56f else 0.24f
                )
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics { role = Role.Button }
            .clickable(
                enabled = enabled && !isLoading,
                interactionSource = interactionSource,
                indication = ripple(color = if (filled) Color.White else accentColor),
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.8.dp,
                    color = contentColor
                )
                Spacer(Modifier.width(5.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (!enabled) contentColor else if (filled) Color.White else accentColor,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Small refractive Liquid Glass pill chip used for filter toggles, days, DNS backup options, etc.
 */
@Composable
fun GlassChipPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 42.dp,
    testTag: String? = null
) {
    val shape = CircleShape
    val rimAccent = if (selected) accentColor else LocalGlassAccentColor.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = minHeight)
            .liquidPressBounce(
                interactionSource = interactionSource,
                pressedScale = LiquidPhysics.BUTTON_PRESS_SCALE
            )
            .clip(shape)
            .background(
                if (selected) {
                    Brush.linearGradient(
                        listOf(accentColor.copy(alpha = 0.36f), accentColor.copy(alpha = 0.18f))
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.08f), LiquidGlassColors.GlassBase)
                    )
                }
            )
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = size.height / 2f,
                    accentColor = rimAccent,
                    highlighted = selected,
                    strokeWidthPx = 0.85.dp.toPx()
                )
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accentColor),
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else LiquidGlassColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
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
                HorizontalDivider(thickness = 0.5.dp, color = LiquidGlassColors.GlassHairline)
                content()
            }
        }
    }
}
