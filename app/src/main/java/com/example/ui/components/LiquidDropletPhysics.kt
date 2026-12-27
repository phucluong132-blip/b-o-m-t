package com.example.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.preferences.LiquidEffectLevel
import com.example.ui.theme.LiquidGlassColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val LocalLiquidEffectLevel = compositionLocalOf { LiquidEffectLevel.BALANCED }
val LocalLiquidMotionAllowed = compositionLocalOf { true }

/**
 * Single source of truth for all Liquid Glass motion, springs, and tactile droplet curves.
 */
object LiquidPhysics {
    const val DAMPING = 0.64f
    const val STIFFNESS = 350f
    const val TRAIL_STIFFNESS = 200f
    const val BUTTON_PRESS_SCALE = 0.96f
    const val ROW_PRESS_SCALE = 0.985f
    const val ORB_PRESS_SCALE = 0.94f
    const val ORB_RELEASE_PEAK_SCALE = 1.03f
    const val MODAL_ENTER_SCALE = 0.95f

    fun <T> springSpec(): SpringSpec<T> = spring(
        dampingRatio = DAMPING,
        stiffness = STIFFNESS
    )

    fun <T> trailSpringSpec(): SpringSpec<T> = spring(
        dampingRatio = 0.68f,
        stiffness = TRAIL_STIFFNESS
    )

    fun <T> pressSpringSpec(): SpringSpec<T> = spring(
        dampingRatio = 0.56f,
        stiffness = 460f
    )
}

/**
 * Gates all continuous GPU animations on:
 * 1. User not requesting reduced motion (ANIMATOR_DURATION_SCALE != 0)
 * 2. Liquid effect level != MINIMAL
 * 3. App lifecycle >= STARTED (pauses completely in background)
 * 4. Device screen interactive (PowerManager.isInteractive + SCREEN_OFF/SCREEN_ON receiver)
 */
@Composable
fun rememberLiquidMotionActive(
    isReducedMotion: Boolean,
    liquidLevel: LiquidEffectLevel
): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var isInteractive by remember(context) {
        mutableStateOf(checkScreenInteractive(context))
    }
    var animatorScaleZero by remember(context) {
        mutableStateOf(isAnimatorDurationScaleZero(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    isStarted = true
                    isInteractive = checkScreenInteractive(context)
                    animatorScaleZero = isAnimatorDurationScaleZero(context)
                }
                Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> {
                    isStarted = false
                }
                else -> Unit
            }
        }
        val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> isInteractive = false
                    Intent.ACTION_SCREEN_ON -> isInteractive = true
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching { context.registerReceiver(screenReceiver, filter) }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(screenReceiver) }
        }
    }

    return !isReducedMotion &&
        !animatorScaleZero &&
        liquidLevel != LiquidEffectLevel.MINIMAL &&
        isStarted &&
        isInteractive
}

private fun isAnimatorDurationScaleZero(context: Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f
    }.getOrDefault(false)
}

private fun checkScreenInteractive(context: Context): Boolean {
    return runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@runCatching true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            pm.isInteractive
        } else {
            @Suppress("DEPRECATION")
            pm.isScreenOn
        }
    }.getOrDefault(true)
}

/**
 * Pure, NaN-safe squash & stretch calculation for moving liquid droplets.
 * Fast horizontal travel elongates scaleX (1.0..1.0 + maxStretch) and slightly compresses scaleY.
 */
internal fun computeDropletSquash(
    velocityPx: Float,
    maxStretch: Float = 0.18f
): Pair<Float, Float> {
    if (!velocityPx.isFinite()) return 1f to 1f
    val clampedMax = maxStretch.coerceIn(0f, 0.28f)
    val speedNorm = (abs(velocityPx) / 2600f).coerceIn(0f, 1f)
    val scaleX = 1f + speedNorm * clampedMax
    val scaleY = 1f - speedNorm * (clampedMax * 0.48f).coerceAtMost(0.10f)
    return scaleX to scaleY
}

/**
 * Pure, NaN-safe metaball neck factor (0f at endpoints, peaking near 0.5f mid-transition).
 */
internal fun computeMetaballNeckFactor(fraction: Float): Float {
    if (!fraction.isFinite()) return 0f
    val f = fraction.coerceIn(0f, 1f)
    return sin(f * PI).toFloat().coerceIn(0f, 1f)
}

/**
 * Draws a sleek liquid droplet metaball bridge between a trailing anchor mass and a leading mass,
 * complete with cubic Bézier sticky neck, glossy meniscus highlight, and parallax specular glint.
 */
fun DrawScope.drawLiquidDropletMetaball(
    leadingCenter: Offset,
    trailingCenter: Offset,
    radiusY: Float,
    radiusX: Float,
    accentColor: Color,
    isActive: Boolean,
    velocityNorm: Float = 0f
) {
    val safeRadiusY = radiusY.coerceAtLeast(1f)
    val safeRadiusX = radiusX.coerceAtLeast(safeRadiusY)
    val dx = leadingCenter.x - trailingCenter.x
    val dist = abs(dx)
    val maxStretch = safeRadiusX * 2.15f
    val bridgeAmount = (1f - (dist / (maxStretch * 1.45f))).coerceIn(0f, 1f)

    // Left / right centers sorted for clean Bezier neck construction
    val leftCx = if (trailingCenter.x <= leadingCenter.x) trailingCenter.x else leadingCenter.x
    val rightCx = if (trailingCenter.x <= leadingCenter.x) leadingCenter.x else trailingCenter.x
    val cy = leadingCenter.y

    val topY = cy - safeRadiusY
    val botY = cy + safeRadiusY
    val trailRadiusY = safeRadiusY * (0.76f + 0.24f * bridgeAmount)
    val trailTopY = cy - trailRadiusY
    val trailBotY = cy + trailRadiusY
    val waistHalf = safeRadiusY * (0.34f + 0.66f * bridgeAmount * bridgeAmount)

    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isActive) 0.16f else 0.10f),
            accentColor.copy(alpha = if (isActive) 0.28f else 0.18f),
            accentColor.copy(alpha = if (isActive) 0.16f else 0.10f)
        ),
        startY = topY,
        endY = botY
    )

    if (dist > 3f && dist < maxStretch * 1.6f) {
        val midX = (leftCx + rightCx) * 0.5f
        val leftR = if (trailingCenter.x <= leadingCenter.x) safeRadiusY * 0.72f else safeRadiusX * 0.88f
        val rightR = if (trailingCenter.x <= leadingCenter.x) safeRadiusX * 0.88f else safeRadiusY * 0.72f
        val lTop = if (trailingCenter.x <= leadingCenter.x) trailTopY else topY
        val lBot = if (trailingCenter.x <= leadingCenter.x) trailBotY else botY
        val rTop = if (trailingCenter.x <= leadingCenter.x) topY else trailTopY
        val rBot = if (trailingCenter.x <= leadingCenter.x) botY else trailBotY

        val neckPath = Path().apply {
            moveTo(leftCx, lTop)
            cubicTo(
                leftCx + (midX - leftCx) * 0.55f, lTop,
                midX - (midX - leftCx) * 0.25f, cy - waistHalf,
                midX, cy - waistHalf
            )
            cubicTo(
                midX + (rightCx - midX) * 0.25f, cy - waistHalf,
                rightCx - (rightCx - midX) * 0.55f, rTop,
                rightCx, rTop
            )
            lineTo(rightCx, rBot)
            cubicTo(
                rightCx - (rightCx - midX) * 0.55f, rBot,
                midX + (rightCx - midX) * 0.25f, cy + waistHalf,
                midX, cy + waistHalf
            )
            cubicTo(
                midX - (midX - leftCx) * 0.25f, cy + waistHalf,
                leftCx + (midX - leftCx) * 0.55f, lBot,
                leftCx, lBot
            )
            close()
        }
        drawPath(path = neckPath, brush = fillBrush)

        // Trailing droplet lobe
        val trailRX = if (leftR < rightR) leftR * 1.15f else rightR * 1.15f
        val trailRY = trailRadiusY
        drawOval(
            brush = fillBrush,
            topLeft = Offset(trailingCenter.x - trailRX, cy - trailRY),
            size = Size(trailRX * 2f, trailRY * 2f)
        )
    }

    // Main leading droplet pill
    drawRoundRect(
        brush = fillBrush,
        topLeft = Offset(leadingCenter.x - safeRadiusX, topY),
        size = Size(safeRadiusX * 2f, safeRadiusY * 2f),
        cornerRadius = CornerRadius(safeRadiusY, safeRadiusY)
    )

    // Top inner meniscus specular highlight inside the leading droplet
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isActive) 0.34f else 0.19f),
                Color.Transparent
            ),
            startY = topY + 1.dp.toPx(),
            endY = cy + safeRadiusY * 0.15f
        ),
        topLeft = Offset(leadingCenter.x - safeRadiusX + 2.dp.toPx(), topY + 1.dp.toPx()),
        size = Size((safeRadiusX * 2f - 4.dp.toPx()).coerceAtLeast(2f), safeRadiusY * 1.05f),
        cornerRadius = CornerRadius(safeRadiusY, safeRadiusY)
    )

    // Parallax specular glint dot lagging slightly opposite movement direction
    val glintOffsetX = (-velocityNorm.coerceIn(-1f, 1f)) * (safeRadiusX * 0.28f)
    val glintPos = Offset(
        x = leadingCenter.x - safeRadiusX * 0.36f + glintOffsetX,
        y = topY + safeRadiusY * 0.42f
    )
    drawCircle(
        color = Color.White.copy(alpha = if (isActive) 0.62f else 0.36f),
        radius = (safeRadiusY * 0.16f).coerceIn(2.dp.toPx(), 4.2.dp.toPx()),
        center = glintPos
    )

    // Diagonal specular rim + subtle inner shadow contour
    drawRoundRect(
        color = Color.Black.copy(alpha = if (isActive) 0.16f else 0.08f),
        topLeft = Offset(leadingCenter.x - safeRadiusX + 1.dp.toPx(), topY + 1.dp.toPx()),
        size = Size((safeRadiusX * 2f - 2.dp.toPx()).coerceAtLeast(2f), (safeRadiusY * 2f - 2.dp.toPx()).coerceAtLeast(2f)),
        cornerRadius = CornerRadius(safeRadiusY, safeRadiusY),
        style = Stroke(width = 0.7.dp.toPx())
    )
    drawRoundRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to Color.White.copy(alpha = if (isActive) 0.56f else 0.36f),
                0.48f to Color.White.copy(alpha = 0.10f),
                1f to accentColor.copy(alpha = if (isActive) 0.52f else 0.32f)
            ),
            start = Offset(leadingCenter.x - safeRadiusX, topY),
            end = Offset(leadingCenter.x + safeRadiusX, botY)
        ),
        topLeft = Offset(leadingCenter.x - safeRadiusX, topY),
        size = Size(safeRadiusX * 2f, safeRadiusY * 2f),
        cornerRadius = CornerRadius(safeRadiusY, safeRadiusY),
        style = Stroke(width = if (isActive) 0.9.dp.toPx() else 0.75.dp.toPx())
    )
}

/**
 * Tactile glass bounce scale on press (0.96f -> 1.0f settle via unified LiquidPhysics spring).
 * Reads scale strictly inside graphicsLayer to avoid recomposition.
 */
fun Modifier.liquidPressBounce(
    interactionSource: InteractionSource,
    pressedScale: Float = LiquidPhysics.BUTTON_PRESS_SCALE
): Modifier = composed {
    val motionAllowed = LocalLiquidMotionAllowed.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (isPressed && motionAllowed) pressedScale else 1f,
        animationSpec = LiquidPhysics.pressSpringSpec(),
        label = "liquidPressScale"
    )
    this.graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Small mercury-like light droplet gliding smoothly along a horizontal track (mode bar, card rim, etc.).
 * Automatically pauses/dims when motion is disabled or in MINIMAL level.
 */
@Composable
fun SlidingDropletAccent(
    accentColor: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 3.dp,
    durationMs: Int = 3400,
    isEnergetic: Boolean = true
) {
    val motionAllowed = LocalLiquidMotionAllowed.current
    val level = LocalLiquidEffectLevel.current
    val animate = isActive && motionAllowed && level != LiquidEffectLevel.MINIMAL

    val progressState = if (animate) {
        val transition = rememberInfiniteTransition(label = "slidingDroplet")
        val dur = when {
            level == LiquidEffectLevel.VIVID && isEnergetic -> (durationMs * 0.72f).toInt()
            level == LiquidEffectLevel.VIVID -> durationMs
            isEnergetic -> durationMs
            else -> (durationMs * 1.65f).toInt()
        }
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = dur, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "slidingDropletPos"
        )
    } else {
        remember { mutableFloatStateOf(0.5f) }
    }
    val glowAlpha = when {
        !isActive -> 0.22f
        isEnergetic -> if (level == LiquidEffectLevel.VIVID) 0.88f else 0.76f
        level == LiquidEffectLevel.VIVID -> 0.56f
        else -> 0.36f
    }

    // Read animated state STRICTLY inside Canvas -> zero per-frame recomposition
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(trackHeight)
    ) {
        val h = size.height
        val r = h / 2f
        val beadW = (size.width * 0.18f).coerceIn(18.dp.toPx(), 54.dp.toPx())
        val startX = (size.width - beadW) * progressState.value

        drawRoundRect(
            color = Color.White.copy(alpha = 0.08f),
            cornerRadius = CornerRadius(r, r)
        )

        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    accentColor.copy(alpha = glowAlpha),
                    Color.White.copy(alpha = (glowAlpha * 1.08f).coerceAtMost(0.92f)),
                    accentColor.copy(alpha = glowAlpha),
                    Color.Transparent
                ),
                startX = startX,
                endX = startX + beadW
            ),
            topLeft = Offset(startX, 0f),
            size = Size(beadW, h),
            cornerRadius = CornerRadius(r, r)
        )
    }
}

/**
 * Enhanced Liquid Glass surface with translucent dark vertical gradient, top meniscus highlight,
 * 1dp diagonal specular rim, and optional sheen sweep when sheenKey changes.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    highlighted: Boolean = false,
    fillColor: Color = LiquidGlassColors.GlassBase,
    sheenKey: Any? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val level = LocalLiquidEffectLevel.current
    val motionAllowed = LocalLiquidMotionAllowed.current
    val sheenProgress = remember { Animatable(-0.35f) }

    LaunchedEffect(sheenKey) {
        if (sheenKey != null && motionAllowed && level != LiquidEffectLevel.MINIMAL) {
            sheenProgress.snapTo(-0.35f)
            sheenProgress.animateTo(
                targetValue = 1.35f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
            )
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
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
                val sp = sheenProgress.value
                if (sp in -0.2f..1.2f) {
                    val sx = size.width * sp
                    val sw = size.width * 0.32f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            start = Offset(sx - sw, 0f),
                            end = Offset(sx + sw, size.height)
                        )
                    )
                }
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
            fillColor = if (level == LiquidEffectLevel.VIVID) {
                fillColor.copy(alpha = (fillColor.alpha * 0.85f).coerceIn(0.28f, 0.72f))
            } else {
                fillColor
            },
            blurRadius = 18.dp,
            refractionStrength = if (highlighted) 1.22f else 0.95f,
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

/**
 * Translucent refractive Liquid Glass modal dialog replacing flat AlertDialog boxes across the app.
 * API 31+ RenderEffect blur & API 33+ AGSL refraction behind razor-sharp foreground text.
 */
@Composable
fun LiquidGlassDialog(
    onDismissRequest: () -> Unit,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    scrollable: Boolean = false
) {
    val corner = 26.dp
    val shape = RoundedCornerShape(corner)
    val motionAllowed = LocalLiquidMotionAllowed.current
    val enterAnim = remember { Animatable(if (motionAllowed) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motionAllowed) {
            enterAnim.animateTo(1f, animationSpec = LiquidPhysics.springSpec())
        } else {
            enterAnim.snapTo(1f)
        }
    }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = properties
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
                .graphicsLayer {
                    val t = enterAnim.value.coerceIn(0f, 1.15f)
                    val s = LiquidPhysics.MODAL_ENTER_SCALE + (1f - LiquidPhysics.MODAL_ENTER_SCALE) * t
                    scaleX = s
                    scaleY = s
                    alpha = t.coerceIn(0f, 1f)
                    translationY = (1f - t) * 18.dp.toPx()
                }
                .shadow(
                    elevation = 24.dp,
                    shape = shape,
                    ambientColor = accentColor.copy(alpha = 0.36f),
                    spotColor = Color.Black.copy(alpha = 0.65f)
                )
                .clip(shape)
                .drawWithContent {
                    drawContent()
                    drawSpecularMeniscus(
                        cornerRadiusPx = corner.toPx(),
                        accentColor = accentColor,
                        highlighted = true,
                        strokeWidthPx = 1.05.dp.toPx(),
                        topHighlightAlpha = 0.34f,
                        rimTopLeftAlpha = 0.44f,
                        rimMidAlpha = 0.06f,
                        rimBottomRightAlpha = 0.36f
                    )
                }
        ) {
            LiquidGlassBackgroundLayer(
                cornerRadius = corner,
                accentColor = accentColor,
                fillColor = LiquidGlassColors.GlassSheet,
                blurRadius = 24.dp,
                refractionStrength = 1.25f,
                enablePostBlurRefraction = true,
                modifier = Modifier.matchParentSize()
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (title != null) {
                    ProvideTextStyle(
                        TextStyle(
                            color = LiquidGlassColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 24.sp
                        )
                    ) {
                        title()
                    }
                }
                if (text != null) {
                    val bodyMod = if (scrollable) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                    } else {
                        Modifier.fillMaxWidth()
                    }
                    Box(modifier = bodyMod) {
                        ProvideTextStyle(
                            TextStyle(
                                color = LiquidGlassColors.TextSecondary,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp
                            )
                        ) {
                            text()
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissButton != null) {
                        dismissButton()
                    }
                    confirmButton()
                }
            }
        }
    }
}

/**
 * Liquid droplet drag handle for ModalBottomSheet — stretches gently like mercury when dragged.
 */
@Composable
fun LiquidSheetDragHandle(
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    modifier: Modifier = Modifier
) {
    var isTouched by remember { mutableStateOf(false) }
    val widthDp by animateDpAsState(
        targetValue = if (isTouched) 56.dp else 36.dp,
        animationSpec = LiquidPhysics.springSpec(),
        label = "sheetHandleW"
    )
    val heightDp by animateDpAsState(
        targetValue = if (isTouched) 3.4.dp else 4.dp,
        animationSpec = LiquidPhysics.springSpec(),
        label = "sheetHandleH"
    )
    Box(
        modifier = modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isTouched = true
                        tryAwaitRelease()
                        isTouched = false
                    }
                )
            }
            .width(widthDp)
            .height(heightDp)
            .clip(CircleShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f),
                        accentColor.copy(alpha = 0.68f),
                        Color.White.copy(alpha = 0.34f)
                    )
                )
            )
    )
}

/**
 * Draggable Liquid Glass droplet switch (1-tap AND horizontal drag left <-> right).
 * Features a sticky cubic Bézier metaball neck crossing the center, velocity squash & stretch,
 * parallax specular glint, and boundary haptic tick.
 */
@Composable
fun LiquidGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    hapticEnabled: Boolean = true,
    contentDescriptionText: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reducedMotion = !LocalLiquidMotionAllowed.current
    val latestChecked by rememberUpdatedState(checked)
    val latestOnChange by rememberUpdatedState(onCheckedChange)
    val latestHaptic by rememberUpdatedState(hapticEnabled)

    val progress = remember { Animatable(if (checked) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }
    val dragVelocityState = remember { mutableFloatStateOf(0f) }
    var crossedMidState by remember { mutableStateOf(checked) }

    LaunchedEffect(checked, isDragging, reducedMotion) {
        if (!isDragging) {
            crossedMidState = checked
            val target = if (checked) 1f else 0f
            if (reducedMotion) {
                progress.snapTo(target)
            } else {
                progress.animateTo(
                    targetValue = target,
                    animationSpec = LiquidPhysics.springSpec()
                )
            }
        }
    }

    val trackW = 46.dp
    val trackH = 27.dp

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Switch
                stateDescription = if (checked) "Bật" else "Tắt"
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    if (latestHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnChange(!latestChecked)
                }
            }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        crossedMidState = progress.value >= 0.5f
                        tracker.resetTracking()
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        dragVelocityState.floatValue = tracker.calculateVelocity().x
                        val travelPx = (size.width - size.height).coerceAtLeast(1).toFloat()
                        val next = (progress.value + dragAmount / travelPx).coerceIn(0f, 1f)
                        val mid = next >= 0.5f
                        if (mid != crossedMidState) {
                            crossedMidState = mid
                            if (latestHaptic) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        scope.launch { progress.snapTo(next) }
                    },
                    onDragEnd = {
                        val vx = tracker.calculateVelocity().x
                        dragVelocityState.floatValue = 0f
                        isDragging = false
                        val targetChecked = when {
                            vx > 480f -> true
                            vx < -480f -> false
                            else -> progress.value >= 0.5f
                        }
                        if (targetChecked != latestChecked) {
                            latestOnChange(targetChecked)
                        } else {
                            scope.launch {
                                progress.animateTo(
                                    targetValue = if (targetChecked) 1f else 0f,
                                    animationSpec = LiquidPhysics.springSpec()
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        dragVelocityState.floatValue = 0f
                        isDragging = false
                        scope.launch {
                            progress.animateTo(
                                targetValue = if (latestChecked) 1f else 0f,
                                animationSpec = LiquidPhysics.springSpec()
                            )
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Read progress & drag velocity STRICTLY inside graphicsLayer / Canvas -> zero recompose per frame!
        Canvas(
            modifier = Modifier
                .width(trackW)
                .height(trackH)
                .graphicsLayer {
                    val v = if (reducedMotion) 0f else dragVelocityState.floatValue
                    val (sx, sy) = computeDropletSquash(v, maxStretch = 0.16f)
                    scaleX = if (isDragging && !reducedMotion) sx.coerceAtLeast(1.06f) else sx
                    scaleY = if (isDragging && !reducedMotion) sy.coerceAtMost(0.95f) else sy
                }
        ) {
            val h = size.height
            val w = size.width
            val cr = h / 2f
            val pad = 2.dp.toPx()
            val thumbR = (h - pad * 2f) / 2f // ~23dp visual thumb diameter inside 27dp track
            val minCx = pad + thumbR
            val maxCx = w - pad - thumbR
            val p = progress.value.coerceIn(0f, 1f)
            val cx = minCx + (maxCx - minCx) * p
            val cy = h / 2f

            val trackFill = lerp(Color(0x521E293B), accentColor.copy(alpha = 0.54f), p)
            val borderColor = lerp(Color.White.copy(alpha = 0.22f), accentColor.copy(alpha = 0.72f), p)

            // Track background (translucent glass)
            drawRoundRect(
                color = trackFill,
                cornerRadius = CornerRadius(cr, cr)
            )
            // Subtle inner meniscus highlight on track
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                    startY = 0f,
                    endY = h * 0.50f
                ),
                cornerRadius = CornerRadius(cr, cr)
            )
            // Crisp 0.6dp rim
            drawRoundRect(
                color = borderColor,
                cornerRadius = CornerRadius(cr, cr),
                style = Stroke(0.6.dp.toPx())
            )

            // Sticky metaball neck during mid-transition
            val neck = computeMetaballNeckFactor(p)
            if (neck > 0.08f) {
                val anchorCx = if (p >= 0.5f) minCx + (cx - minCx) * 0.35f else maxCx - (maxCx - cx) * 0.35f
                val leftX = if (anchorCx <= cx) anchorCx else cx
                val rightX = if (anchorCx <= cx) cx else anchorCx
                val midX = (leftX + rightX) * 0.5f
                val neckHalf = thumbR * (0.28f + 0.38f * neck)
                val neckPath = Path().apply {
                    moveTo(leftX, cy - thumbR * 0.70f)
                    cubicTo(midX, cy - neckHalf, midX, cy - neckHalf, rightX, cy - thumbR * 0.70f)
                    lineTo(rightX, cy + thumbR * 0.70f)
                    cubicTo(midX, cy + neckHalf, midX, cy + neckHalf, leftX, cy + thumbR * 0.70f)
                    close()
                }
                drawPath(
                    path = neckPath,
                    color = Color.White.copy(alpha = 0.28f + 0.22f * neck)
                )
            }

            // Main glossy droplet thumb with soft drop shadow & curved top sheen
            val stretchW = thumbR * (1f + neck * 0.20f)
            drawOval(
                color = Color.Black.copy(alpha = 0.26f),
                topLeft = Offset(cx - stretchW, cy - thumbR + 1.2.dp.toPx()),
                size = Size(stretchW * 2f, thumbR * 2f)
            )
            drawOval(
                brush = Brush.radialGradient(
                    colors = if (p >= 0.5f) {
                        listOf(Color.White, Color(0xFFE8EEF5))
                    } else {
                        listOf(Color(0xFFF8FAFC), Color(0xFFB8C4D4))
                    },
                    center = Offset(cx - thumbR * 0.26f, cy - thumbR * 0.28f),
                    radius = thumbR * 1.45f
                ),
                topLeft = Offset(cx - stretchW, cy - thumbR),
                size = Size(stretchW * 2f, thumbR * 2f)
            )
            // Curved top specular highlight arc
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.72f), Color.Transparent),
                    startY = cy - thumbR * 0.88f,
                    endY = cy - thumbR * 0.10f
                ),
                topLeft = Offset(cx - stretchW * 0.62f, cy - thumbR * 0.86f),
                size = Size(stretchW * 1.24f, thumbR * 0.72f)
            )
            // Specular glint on thumb (parallax opposite drag velocity)
            val velNorm = (dragVelocityState.floatValue / 1800f).coerceIn(-1f, 1f)
            drawCircle(
                color = Color.White.copy(alpha = 0.94f),
                radius = 1.9.dp.toPx(),
                center = Offset(cx - thumbR * 0.26f - velNorm * 1.8.dp.toPx(), cy - thumbR * 0.30f)
            )
        }
    }
}

/**
 * Draggable Liquid Glass slider with glossy filled track, discrete step dots, haptic ticks,
 * elastic droplet thumb, and 48dp accessible touch height.
 */
@Composable
fun LiquidGlassSlider(
    valueIndex: Int,
    stepLabels: List<String>,
    onValueIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    hapticEnabled: Boolean = true,
    showLabels: Boolean = true,
    testTagPrefix: String? = null
) {
    if (stepLabels.size < 2) return
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reducedMotion = !LocalLiquidMotionAllowed.current
    val lastIdx = stepLabels.lastIndex
    val safeIndex = valueIndex.coerceIn(0, lastIdx)
    val latestOnChange by rememberUpdatedState(onValueIndexChange)
    val latestHaptic by rememberUpdatedState(hapticEnabled)

    val norm = remember { Animatable(safeIndex.toFloat() / lastIdx.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var lastHapticStep by remember { mutableIntStateOf(safeIndex) }
    val dragVelocityState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(safeIndex, isDragging, reducedMotion, lastIdx) {
        if (!isDragging) {
            lastHapticStep = safeIndex
            val target = safeIndex.toFloat() / lastIdx.toFloat()
            if (reducedMotion) {
                norm.snapTo(target)
            } else {
                norm.animateTo(
                    targetValue = target,
                    animationSpec = LiquidPhysics.springSpec()
                )
            }
        }
    }

    val thumbScaleState = animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1.24f else 1f,
        animationSpec = LiquidPhysics.pressSpringSpec(),
        label = "sliderThumbScale"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = safeIndex.toFloat(),
                        range = 0f..lastIdx.toFloat(),
                        steps = (stepLabels.size - 2).coerceAtLeast(0)
                    )
                    stateDescription = stepLabels.getOrNull(safeIndex).orEmpty()
                }
                .pointerInput(lastIdx) {
                    detectTapGestures { offset ->
                        val pad = 16.dp.toPx()
                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                        val f = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                        val step = (f * lastIdx).roundToInt().coerceIn(0, lastIdx)
                        if (step != lastHapticStep && latestHaptic) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        lastHapticStep = step
                        latestOnChange(step)
                    }
                }
                .pointerInput(lastIdx) {
                    val tracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            tracker.resetTracking()
                            val pad = 16.dp.toPx()
                            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                            val f = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                            val step = (f * lastIdx).roundToInt().coerceIn(0, lastIdx)
                            lastHapticStep = step
                            scope.launch { norm.snapTo(f) }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            dragVelocityState.floatValue = tracker.calculateVelocity().x
                            val pad = 16.dp.toPx()
                            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                            val next = (norm.value + dragAmount / usable).coerceIn(0f, 1f)
                            val step = (next * lastIdx).roundToInt().coerceIn(0, lastIdx)
                            if (step != lastHapticStep) {
                                lastHapticStep = step
                                if (latestHaptic) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                latestOnChange(step)
                            }
                            scope.launch { norm.snapTo(next) }
                        },
                        onDragEnd = {
                            dragVelocityState.floatValue = 0f
                            isDragging = false
                            val step = (norm.value * lastIdx).roundToInt().coerceIn(0, lastIdx)
                            latestOnChange(step)
                            scope.launch {
                                norm.animateTo(
                                    targetValue = step.toFloat() / lastIdx.toFloat(),
                                    animationSpec = LiquidPhysics.springSpec()
                                )
                            }
                        },
                        onDragCancel = {
                            dragVelocityState.floatValue = 0f
                            isDragging = false
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 16.dp.toPx()
                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                val cy = size.height / 2f
                val trackH = 10.dp.toPx()
                val r = trackH / 2f
                val p = norm.value.coerceIn(0f, 1f)
                val thumbX = pad + usable * p

                // Unfilled translucent glass track
                drawRoundRect(
                    color = Color(0x6E18253A),
                    topLeft = Offset(pad, cy - r),
                    size = Size(usable, trackH),
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(pad, cy - r),
                    size = Size(usable, trackH),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(0.8.dp.toPx())
                )

                // Filled glowing liquid bar
                if (p > 0.01f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.68f), accentColor),
                            startX = pad,
                            endX = thumbX
                        ),
                        topLeft = Offset(pad, cy - r),
                        size = Size((usable * p).coerceAtLeast(trackH), trackH),
                        cornerRadius = CornerRadius(r, r)
                    )
                }

                // Step beads
                for (i in 0..lastIdx) {
                    val sx = pad + usable * (i.toFloat() / lastIdx.toFloat())
                    val active = i <= safeIndex
                    drawCircle(
                        color = if (active) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.25f),
                        radius = 2.4.dp.toPx(),
                        center = Offset(sx, cy)
                    )
                }

                // Elastic liquid droplet thumb (computed on draw thread — zero recompose)
                val (squashX, squashY) = if (reducedMotion) {
                    1f to 1f
                } else {
                    computeDropletSquash(dragVelocityState.floatValue, maxStretch = 0.20f)
                }
                val baseR = 11.dp.toPx() * thumbScaleState.value
                val rx = baseR * squashX
                val ry = baseR * squashY
                // Soft aura glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = if (isDragging) 0.56f else 0.30f), Color.Transparent),
                        center = Offset(thumbX, cy),
                        radius = baseR * 2.0f
                    ),
                    center = Offset(thumbX, cy),
                    radius = baseR * 2.0f
                )
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, Color(0xFFE2E8F0)),
                        center = Offset(thumbX - rx * 0.28f, cy - ry * 0.28f),
                        radius = baseR * 1.45f
                    ),
                    topLeft = Offset(thumbX - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f)
                )
                drawOval(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.White.copy(alpha = 0.88f), accentColor),
                        start = Offset(thumbX - rx, cy - ry),
                        end = Offset(thumbX + rx, cy + ry)
                    ),
                    topLeft = Offset(thumbX - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(1.3.dp.toPx())
                )
            }
        }

        if (showLabels) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                stepLabels.forEachIndexed { idx, label ->
                    val selected = idx == safeIndex
                    Text(
                        text = label,
                        color = if (selected) accentColor else LiquidGlassColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (latestHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnChange(idx)
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
