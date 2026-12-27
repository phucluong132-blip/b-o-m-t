package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LiquidGlassColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Unified clearance reserving floating tab bar height + comfortable bottom breath above rows. */
val FLOATING_TAB_BAR_CLEARANCE: Dp = 136.dp

/**
 * Floating Liquid Glass lens navigation bar with tap + fluid horizontal drag gestures,
 * velocity-aware spring snap, GPU stretch while dragging, color lerp, and boundary haptics.
 */
@Composable
fun LiquidGlassLensTabBar(
    items: List<FloatingNavItem>,
    selectedIndex: Int,
    accentColor: Color,
    hapticEnabled: Boolean = true,
    isReducedMotion: Boolean = false,
    externalPosition: Float? = null,
    externalPositionProvider: (() -> Float)? = null,
    onDragPosition: ((Float) -> Unit)? = null,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnDragPosition by rememberUpdatedState(onDragPosition)
    val latestHapticEnabled by rememberUpdatedState(hapticEnabled)
    val latestExternalProvider by rememberUpdatedState(externalPositionProvider)
    val effectiveReduced = isReducedMotion || !LocalLiquidMotionAllowed.current
    val latestReducedMotion by rememberUpdatedState(effectiveReduced)

    val animatedAccent by animateColorAsState(accentColor, tween(280), label = "lensNavAccent")
    val lensPosition = remember { Animatable(safeIndex.toFloat()) }
    val trailPosition = remember { Animatable(safeIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    val dragVelocityState = remember { mutableFloatStateOf(0f) }
    var lastHapticIndex by remember { mutableIntStateOf(safeIndex) }

    fun readCurrentPosition(): Float {
        val ext = latestExternalProvider?.invoke() ?: externalPosition
        return if (!isDragging && ext != null && ext.isFinite()) {
            ext.coerceIn(0f, items.lastIndex.toFloat())
        } else {
            lensPosition.value
        }
    }

    val focusIndex by remember(safeIndex, items.size) {
        derivedStateOf {
            readCurrentPosition().roundToInt().coerceIn(0, items.lastIndex)
        }
    }

    // Keep trailing metaball mass lagging elastically behind pager or tap position
    LaunchedEffect(safeIndex, isDragging, effectiveReduced, externalPosition) {
        if (!isDragging) {
            lastHapticIndex = safeIndex
            val target = if (externalPosition != null && externalPosition.isFinite()) {
                externalPosition.coerceIn(0f, items.lastIndex.toFloat())
            } else {
                safeIndex.toFloat()
            }
            if (effectiveReduced) {
                lensPosition.snapTo(target)
                trailPosition.snapTo(target)
            } else {
                launch {
                    lensPosition.animateTo(
                        targetValue = target,
                        animationSpec = LiquidPhysics.springSpec()
                    )
                }
                launch {
                    trailPosition.animateTo(
                        targetValue = target,
                        animationSpec = LiquidPhysics.trailSpringSpec()
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(30.dp),
                    ambientColor = animatedAccent.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(RoundedCornerShape(30.dp))
                .drawWithContent {
                    drawContent()
                    drawSpecularMeniscus(
                        cornerRadiusPx = 30.dp.toPx(),
                        accentColor = animatedAccent,
                        highlighted = true,
                        strokeWidthPx = 0.95.dp.toPx(),
                        topHighlightAlpha = 0.34f,
                        rimTopLeftAlpha = 0.44f,
                        rimMidAlpha = 0.06f,
                        rimBottomRightAlpha = 0.34f
                    )
                }
        ) {
            LiquidGlassBackgroundLayer(
                cornerRadius = 30.dp,
                accentColor = animatedAccent,
                fillColor = Color(0x6E0E1A2E),
                blurRadius = 22.dp,
                refractionStrength = 1.25f,
                enablePostBlurRefraction = true,
                modifier = Modifier.matchParentSize()
            )
            val innerWidthPx = with(density) { (maxWidth - 8.dp).toPx().coerceAtLeast(1f) }
            val itemWidthPx = if (items.isNotEmpty()) (innerWidthPx / items.size).coerceAtLeast(1f) else 1f
            val latestItemWidthPx by rememberUpdatedState(itemWidthPx)
            val lastIdx = items.lastIndex

            Box(modifier = Modifier.fillMaxSize().padding(4.dp)) {

            // Pointer overlay for fluid drag + tap anywhere on the bar
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(items.size) {
                        val tracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                tracker.resetTracking()
                                val w = latestItemWidthPx.coerceAtLeast(1f)
                                val target = ((offset.x / w) - 0.5f).coerceIn(0f, lastIdx.toFloat())
                                lastHapticIndex = target.roundToInt().coerceIn(0, lastIdx)
                                scope.launch { lensPosition.snapTo(target) }
                                latestOnDragPosition?.invoke(target)
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val w = latestItemWidthPx.coerceAtLeast(1f)
                                dragVelocityState.floatValue = tracker.calculateVelocity().x
                                val next = (lensPosition.value + dragAmount / w)
                                    .coerceIn(0f, lastIdx.toFloat())
                                val crossed = next.roundToInt().coerceIn(0, lastIdx)
                                if (crossed != lastHapticIndex) {
                                    lastHapticIndex = crossed
                                    if (latestHapticEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                scope.launch {
                                    lensPosition.snapTo(next)
                                    if (!latestReducedMotion) {
                                        trailPosition.animateTo(
                                            targetValue = next,
                                            animationSpec = LiquidPhysics.trailSpringSpec()
                                        )
                                    } else {
                                        trailPosition.snapTo(next)
                                    }
                                }
                                latestOnDragPosition?.invoke(next)
                            },
                            onDragEnd = {
                                val vx = tracker.calculateVelocity().x
                                dragVelocityState.floatValue = 0f
                                isDragging = false
                                val targetIdx = computeLensTargetIndex(
                                    position = lensPosition.value,
                                    velocityPx = vx,
                                    itemWidthPx = latestItemWidthPx,
                                    lastIndex = lastIdx
                                )
                                if (targetIdx != safeIndex && latestHapticEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                latestOnSelect(targetIdx)
                                scope.launch {
                                    if (latestReducedMotion) {
                                        lensPosition.snapTo(targetIdx.toFloat())
                                        trailPosition.snapTo(targetIdx.toFloat())
                                    } else {
                                        launch {
                                            lensPosition.animateTo(
                                                targetValue = targetIdx.toFloat(),
                                                animationSpec = LiquidPhysics.springSpec()
                                            )
                                        }
                                        launch {
                                            trailPosition.animateTo(
                                                targetValue = targetIdx.toFloat(),
                                                animationSpec = LiquidPhysics.trailSpringSpec()
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                dragVelocityState.floatValue = 0f
                                isDragging = false
                                scope.launch {
                                    lensPosition.animateTo(
                                        targetValue = safeIndex.toFloat(),
                                        animationSpec = LiquidPhysics.springSpec()
                                    )
                                    trailPosition.animateTo(
                                        targetValue = safeIndex.toFloat(),
                                        animationSpec = LiquidPhysics.trailSpringSpec()
                                    )
                                }
                            }
                        )
                    }
                    .pointerInput(items.size) {
                        detectTapGestures { offset ->
                            val w = latestItemWidthPx.coerceAtLeast(1f)
                            val tapped = computeLensTapIndex(offset.x, w, lastIdx)
                            if (tapped != safeIndex && latestHapticEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            latestOnSelect(tapped)
                        }
                    }
            ) {
                // Liquid droplet metaball sliding lens pill with Bezier sticky neck + parallax glint
                // Offset & velocity read STRICTLY inside graphicsLayer / Canvas -> zero recompose
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val v = if (effectiveReduced) 0f else dragVelocityState.floatValue
                            val (sx, sy) = computeDropletSquash(v, maxStretch = 0.18f)
                            scaleX = if (isDragging && !effectiveReduced) sx.coerceAtLeast(1.08f) else sx
                            scaleY = if (isDragging && !effectiveReduced) sy.coerceAtMost(0.95f) else sy
                        }
                ) {
                    val livePos = readCurrentPosition()
                    val trailPos = if (latestExternalProvider != null && !isDragging) {
                        livePos + (trailPosition.value - livePos) * 0.45f
                    } else {
                        trailPosition.value
                    }
                    val slotW = size.width / items.size
                    val leadX = (livePos + 0.5f) * slotW
                    val trailX = (trailPos + 0.5f) * slotW
                    val cy = size.height / 2f
                    val ry = size.height / 2f - 1.dp.toPx()
                    val rx = (slotW / 2f - 1.dp.toPx()).coerceAtLeast(ry)
                    val velNorm = (dragVelocityState.floatValue / 2200f).coerceIn(-1f, 1f)
                    drawLiquidDropletMetaball(
                        leadingCenter = Offset(leadX, cy),
                        trailingCenter = Offset(trailX, cy),
                        radiusY = ry,
                        radiusX = rx,
                        accentColor = animatedAccent,
                        isActive = isDragging || abs(livePos - trailPos) > 0.03f,
                        velocityNorm = velNorm
                    )
                }

                // Tab icons & labels (recompose ONLY when focused integer tab changes, never per frame)
                Row(modifier = Modifier.fillMaxSize()) {
                    items.forEachIndexed { index, item ->
                        val isFocused = index == focusIndex
                        val focus = if (isFocused) 1f else 0f
                        val iconTint = lerp(Color(0xFFCBD5E1), animatedAccent, focus)
                        val labelColor = lerp(Color(0xFFDCE4EE), Color.White, focus)
                        val isSelected = index == safeIndex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag(item.testTag)
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                    contentDescription = item.label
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
                                    tint = iconTint,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = item.label,
                                    color = labelColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (focus >= 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 12.sp
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/**
 * Compact draggable Liquid Glass segmented bar synchronized with LiquidGlassLensTabBar physics.
 * Visual height defaults to 38.dp while preserving accessible touch area.
 */
@Composable
fun DraggableGlassSegmentedBar(
    labels: List<String>,
    selectedIndex: Int,
    accentForIndex: (Int) -> Color,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
    hapticEnabled: Boolean = true,
    isReducedMotion: Boolean = false,
    externalPosition: Float? = null,
    externalPositionProvider: (() -> Float)? = null,
    onDragPosition: ((Float) -> Unit)? = null,
    showSlidingDropletAccent: Boolean = false,
    isEnergeticAccent: Boolean = false,
    testTags: List<String> = emptyList()
) {
    if (labels.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnDragPosition by rememberUpdatedState(onDragPosition)
    val latestHapticEnabled by rememberUpdatedState(hapticEnabled)
    val latestExternalProvider by rememberUpdatedState(externalPositionProvider)
    val effectiveReduced = isReducedMotion || !LocalLiquidMotionAllowed.current
    val latestReducedMotion by rememberUpdatedState(effectiveReduced)

    val activeAccent by animateColorAsState(accentForIndex(safeIndex), tween(240), label = "dragSegAccent")
    val lensPosition = remember { Animatable(safeIndex.toFloat()) }
    val trailPosition = remember { Animatable(safeIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    val dragVelocityState = remember { mutableFloatStateOf(0f) }
    var lastHapticIndex by remember { mutableIntStateOf(safeIndex) }

    fun readCurrentPosition(): Float {
        val ext = latestExternalProvider?.invoke() ?: externalPosition
        return if (!isDragging && ext != null && ext.isFinite()) {
            ext.coerceIn(0f, labels.lastIndex.toFloat())
        } else {
            lensPosition.value
        }
    }

    val focusIndex by remember(safeIndex, labels.size) {
        derivedStateOf {
            readCurrentPosition().roundToInt().coerceIn(0, labels.lastIndex)
        }
    }

    LaunchedEffect(safeIndex, isDragging, effectiveReduced, externalPosition) {
        if (!isDragging) {
            lastHapticIndex = safeIndex
            val target = if (externalPosition != null && externalPosition.isFinite()) {
                externalPosition.coerceIn(0f, labels.lastIndex.toFloat())
            } else {
                safeIndex.toFloat()
            }
            if (effectiveReduced) {
                lensPosition.snapTo(target)
                trailPosition.snapTo(target)
            } else {
                launch {
                    lensPosition.animateTo(
                        targetValue = target,
                        animationSpec = LiquidPhysics.springSpec()
                    )
                }
                launch {
                    trailPosition.animateTo(
                        targetValue = target,
                        animationSpec = LiquidPhysics.trailSpringSpec()
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .shadow(
                    elevation = 8.dp,
                    shape = CircleShape,
                    ambientColor = activeAccent.copy(alpha = 0.18f),
                    spotColor = Color.Black.copy(alpha = 0.42f)
                )
                .clip(CircleShape)
                .drawWithContent {
                    drawContent()
                    drawSpecularMeniscus(
                        cornerRadiusPx = size.height / 2f,
                        accentColor = activeAccent,
                        highlighted = false,
                        strokeWidthPx = 0.9.dp.toPx(),
                        topHighlightAlpha = 0.28f,
                        rimTopLeftAlpha = 0.40f,
                        rimMidAlpha = 0.05f,
                        rimBottomRightAlpha = 0.30f
                    )
                }
        ) {
            LiquidGlassBackgroundLayer(
                cornerRadius = 999.dp,
                accentColor = activeAccent,
                fillColor = Color(0x62112038),
                blurRadius = 18.dp,
                refractionStrength = 1.05f,
                enablePostBlurRefraction = false,
                modifier = Modifier.matchParentSize()
            )
            val innerWidthPx = with(density) { (maxWidth - 6.dp).toPx().coerceAtLeast(1f) }
            val segWidthPx = (innerWidthPx / labels.size).coerceAtLeast(1f)
            val latestSegWidthPx by rememberUpdatedState(segWidthPx)
            val lastIdx = labels.lastIndex

            Box(modifier = Modifier.fillMaxSize().padding(3.dp)) {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(labels.size) {
                        val tracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                tracker.resetTracking()
                                val w = latestSegWidthPx.coerceAtLeast(1f)
                                val target = ((offset.x / w) - 0.5f).coerceIn(0f, lastIdx.toFloat())
                                lastHapticIndex = target.roundToInt().coerceIn(0, lastIdx)
                                scope.launch { lensPosition.snapTo(target) }
                                latestOnDragPosition?.invoke(target)
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val w = latestSegWidthPx.coerceAtLeast(1f)
                                dragVelocityState.floatValue = tracker.calculateVelocity().x
                                val next = (lensPosition.value + dragAmount / w)
                                    .coerceIn(0f, lastIdx.toFloat())
                                val crossed = next.roundToInt().coerceIn(0, lastIdx)
                                if (crossed != lastHapticIndex) {
                                    lastHapticIndex = crossed
                                    if (latestHapticEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                scope.launch {
                                    lensPosition.snapTo(next)
                                    if (!latestReducedMotion) {
                                        trailPosition.animateTo(
                                            targetValue = next,
                                            animationSpec = LiquidPhysics.trailSpringSpec()
                                        )
                                    } else {
                                        trailPosition.snapTo(next)
                                    }
                                }
                                latestOnDragPosition?.invoke(next)
                            },
                            onDragEnd = {
                                val vx = tracker.calculateVelocity().x
                                dragVelocityState.floatValue = 0f
                                isDragging = false
                                val targetIdx = computeLensTargetIndex(
                                    position = lensPosition.value,
                                    velocityPx = vx,
                                    itemWidthPx = latestSegWidthPx,
                                    lastIndex = lastIdx
                                )
                                if (targetIdx != safeIndex && latestHapticEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                latestOnSelect(targetIdx)
                                scope.launch {
                                    if (latestReducedMotion) {
                                        lensPosition.snapTo(targetIdx.toFloat())
                                        trailPosition.snapTo(targetIdx.toFloat())
                                    } else {
                                        launch {
                                            lensPosition.animateTo(
                                                targetValue = targetIdx.toFloat(),
                                                animationSpec = LiquidPhysics.springSpec()
                                            )
                                        }
                                        launch {
                                            trailPosition.animateTo(
                                                targetValue = targetIdx.toFloat(),
                                                animationSpec = LiquidPhysics.trailSpringSpec()
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                dragVelocityState.floatValue = 0f
                                isDragging = false
                                scope.launch {
                                    lensPosition.animateTo(
                                        targetValue = safeIndex.toFloat(),
                                        animationSpec = LiquidPhysics.springSpec()
                                    )
                                    trailPosition.animateTo(
                                        targetValue = safeIndex.toFloat(),
                                        animationSpec = LiquidPhysics.trailSpringSpec()
                                    )
                                }
                            }
                        )
                    }
                    .pointerInput(labels.size) {
                        detectTapGestures { offset ->
                            val w = latestSegWidthPx.coerceAtLeast(1f)
                            val tapped = computeLensTapIndex(offset.x, w, lastIdx)
                            if (tapped != safeIndex && latestHapticEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            latestOnSelect(tapped)
                        }
                    }
            ) {
                // Liquid droplet metaball sliding lens indicator (read strictly inside graphicsLayer/Canvas)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val v = if (effectiveReduced) 0f else dragVelocityState.floatValue
                            val (sx, sy) = computeDropletSquash(v, maxStretch = 0.16f)
                            scaleX = if (isDragging && !effectiveReduced) sx.coerceAtLeast(1.06f) else sx
                            scaleY = if (isDragging && !effectiveReduced) sy.coerceAtMost(0.95f) else sy
                        }
                ) {
                    val livePos = readCurrentPosition()
                    val trailPos = if (latestExternalProvider != null && !isDragging) {
                        livePos + (trailPosition.value - livePos) * 0.45f
                    } else {
                        trailPosition.value
                    }
                    val slotW = size.width / labels.size
                    val leadX = (livePos + 0.5f) * slotW
                    val trailX = (trailPos + 0.5f) * slotW
                    val cy = size.height / 2f
                    val ry = size.height / 2f - 0.5.dp.toPx()
                    val rx = (slotW / 2f - 0.5.dp.toPx()).coerceAtLeast(ry)
                    val velNorm = (dragVelocityState.floatValue / 2400f).coerceIn(-1f, 1f)
                    drawLiquidDropletMetaball(
                        leadingCenter = Offset(leadX, cy),
                        trailingCenter = Offset(trailX, cy),
                        radiusY = ry,
                        radiusX = rx,
                        accentColor = activeAccent,
                        isActive = isDragging || abs(livePos - trailPos) > 0.03f,
                        velocityNorm = velNorm
                    )
                }

                if (showSlidingDropletAccent) {
                    SlidingDropletAccent(
                        accentColor = activeAccent,
                        isActive = true,
                        isEnergetic = isEnergeticAccent,
                        trackHeight = 2.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp)
                    )
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    labels.forEachIndexed { index, label ->
                        val isFocused = index == focusIndex
                        val focus = if (isFocused) 1f else 0f
                        val textColor = lerp(Color(0xFFDCE5F0), Color.White, focus)
                        val isSelected = index == safeIndex
                        val tag = testTags.getOrNull(index)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = textColor,
                                fontSize = 12.5.sp,
                                fontWeight = if (focus >= 0.5f) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

/**
 * iOS-style uppercase muted section header with an optional compact trailing action button.
 */
@Composable
fun GlassSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    trailingColor: Color = LiquidGlassColors.DnsPrimary,
    trailingTestTag: String? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            color = LiquidGlassColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailingText != null && onTrailingClick != null) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (trailingTestTag != null) Modifier.testTag(trailingTestTag) else Modifier)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = trailingColor),
                        onClick = onTrailingClick
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = trailingText,
                    color = trailingColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Seamless iOS Inset Grouped glass container. Place GlassMenuRow / GlassInsetDivider inside.
 */
@Composable
fun GlassInsetGroup(
    modifier: Modifier = Modifier,
    fillColor: Color = LiquidGlassColors.GlassBase,
    borderColor: Color = Color.Transparent,
    accentColor: Color = LocalGlassAccentColor.current,
    cornerRadius: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val effectiveAccent = if (borderColor != Color.Transparent) borderColor.copy(alpha = 0.92f) else accentColor
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = effectiveAccent.copy(alpha = 0.16f),
                spotColor = Color.Black.copy(alpha = 0.42f)
            )
            .clip(shape)
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = cornerRadius.toPx(),
                    accentColor = effectiveAccent,
                    highlighted = borderColor != Color.Transparent,
                    strokeWidthPx = 0.85.dp.toPx(),
                    topHighlightAlpha = 0.24f,
                    rimTopLeftAlpha = 0.38f,
                    rimMidAlpha = 0.04f,
                    rimBottomRightAlpha = if (borderColor != Color.Transparent) 0.42f else 0.22f
                )
            }
    ) {
        LiquidGlassBackgroundLayer(
            cornerRadius = cornerRadius,
            accentColor = effectiveAccent,
            fillColor = fillColor,
            blurRadius = 16.dp,
            refractionStrength = 0.95f,
            enablePostBlurRefraction = false,
            modifier = Modifier.matchParentSize()
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
fun GlassInsetDivider(indentStart: Dp = 55.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = indentStart),
        thickness = 0.5.dp,
        color = Color.White.copy(alpha = 0.08f)
    )
}

@Composable
fun GlassIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 29.dp
) {
    val cr = 9.dp
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cr))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.22f),
                        tint.copy(alpha = 0.14f)
                    )
                )
            )
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0f to Color.White.copy(alpha = 0.44f),
                            0.5f to tint.copy(alpha = 0.18f),
                            1f to tint.copy(alpha = 0.36f)
                        )
                    ),
                    cornerRadius = CornerRadius(cr.toPx()),
                    style = Stroke(0.6.dp.toPx())
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Clean iOS Settings inset grouped row (48–52.dp). Supports icon badge, title, optional subtitle,
 * muted right value, chevron, or custom trailing switch.
 */
@Composable
fun GlassMenuRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = LiquidGlassColors.DnsPrimary,
    titleColor: Color = LiquidGlassColors.TextPrimary,
    valueColor: Color = LiquidGlassColors.TextMuted,
    showChevron: Boolean = true,
    testTag: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val rowInteraction = remember { MutableInteractionSource() }
    val isPressed by rowInteraction.collectIsPressedAsState()
    val pressAlpha by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.05f else 0f,
        animationSpec = tween(110),
        label = "rowPressBg"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (subtitle.isNullOrBlank()) 48.dp else 54.dp)
            .background(Color.White.copy(alpha = pressAlpha))
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier
                        .liquidPressBounce(rowInteraction, pressedScale = LiquidPhysics.ROW_PRESS_SCALE)
                        .clickable(
                            interactionSource = rowInteraction,
                            indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                            onClick = onClick
                        )
                } else Modifier
            )
            .padding(horizontal = 14.dp, vertical = if (subtitle.isNullOrBlank()) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            GlassIconBadge(icon = icon, tint = iconTint)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = LiquidGlassColors.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else {
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    color = if (valueColor == LiquidGlassColors.TextMuted) LiquidGlassColors.TextSecondary else valueColor,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Normal,
                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showChevron) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.42f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * Compact iOS-style switch: sleek 44x26.dp visual pill inside an accessible 48.dp touch target.
 */
@Composable
fun GlassCompactSwitch(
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
 * Pure, NaN-safe index calculation for floating glass lens drag snap.
 */
internal fun computeLensTargetIndex(
    position: Float,
    velocityPx: Float,
    itemWidthPx: Float,
    lastIndex: Int
): Int {
    if (lastIndex <= 0) return 0
    val safePos = if (position.isFinite()) position else 0f
    if (!itemWidthPx.isFinite() || itemWidthPx <= 0f) {
        return safePos.roundToInt().coerceIn(0, lastIndex)
    }
    val safeVel = if (velocityPx.isFinite()) velocityPx else 0f
    val projected = safePos + (safeVel / itemWidthPx) * 0.14f
    if (!projected.isFinite()) return safePos.roundToInt().coerceIn(0, lastIndex)
    return projected.roundToInt().coerceIn(0, lastIndex)
}

/**
 * Pure, NaN-safe index calculation for floating glass lens tap selection.
 */
internal fun computeLensTapIndex(
    offsetX: Float,
    itemWidthPx: Float,
    lastIndex: Int
): Int {
    if (lastIndex <= 0 || !itemWidthPx.isFinite() || itemWidthPx <= 0f) return 0
    val safeX = if (offsetX.isFinite()) offsetX else 0f
    val raw = safeX / itemWidthPx
    if (!raw.isFinite()) return 0
    return raw.toInt().coerceIn(0, lastIndex)
}
