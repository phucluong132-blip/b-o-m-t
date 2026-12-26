package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestHapticEnabled by rememberUpdatedState(hapticEnabled)
    val latestReducedMotion by rememberUpdatedState(isReducedMotion)

    val animatedAccent by animateColorAsState(accentColor, tween(280), label = "lensNavAccent")
    val lensPosition = remember { Animatable(safeIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityPx by remember { mutableFloatStateOf(0f) }
    var lastHapticIndex by remember { mutableIntStateOf(safeIndex) }

    LaunchedEffect(safeIndex, isDragging, isReducedMotion) {
        if (!isDragging) {
            lastHapticIndex = safeIndex
            if (isReducedMotion) {
                lensPosition.snapTo(safeIndex.toFloat())
            } else {
                lensPosition.animateTo(
                    targetValue = safeIndex.toFloat(),
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                )
            }
        }
    }

    val stretchTarget = if (isDragging) {
        (1.07f + (abs(dragVelocityPx) / 6000f).coerceAtMost(0.05f))
    } else 1f
    val lensScaleX by animateFloatAsState(
        targetValue = if (isReducedMotion) 1f else stretchTarget,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "lensScaleX"
    )
    val lensScaleY by animateFloatAsState(
        targetValue = if (isDragging && !isReducedMotion) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "lensScaleY"
    )
    val rimAlpha by animateFloatAsState(
        targetValue = if (isDragging) 0.72f else 0.42f,
        animationSpec = tween(160),
        label = "lensRimAlpha"
    )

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
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xD80A1220))
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.02f))
                    )
                )
                .drawWithContent {
                    drawContent()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.34f),
                                Color.White.copy(alpha = 0.07f),
                                animatedAccent.copy(alpha = 0.34f)
                            )
                        ),
                        cornerRadius = CornerRadius(30.dp.toPx()),
                        style = Stroke(0.9.dp.toPx())
                    )
                }
                .padding(4.dp)
        ) {
            val innerWidthPx = with(density) { maxWidth.toPx() }
            val itemWidthPx = if (items.isNotEmpty()) (innerWidthPx / items.size).coerceAtLeast(1f) else 1f
            val latestItemWidthPx by rememberUpdatedState(itemWidthPx)
            val itemWidth = maxWidth / items.size
            val lastIdx = items.lastIndex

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
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val w = latestItemWidthPx.coerceAtLeast(1f)
                                dragVelocityPx = tracker.calculateVelocity().x
                                val next = (lensPosition.value + dragAmount / w)
                                    .coerceIn(0f, lastIdx.toFloat())
                                val crossed = next.roundToInt().coerceIn(0, lastIdx)
                                if (crossed != lastHapticIndex) {
                                    lastHapticIndex = crossed
                                    if (latestHapticEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                scope.launch { lensPosition.snapTo(next) }
                            },
                            onDragEnd = {
                                val vx = tracker.calculateVelocity().x
                                dragVelocityPx = 0f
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
                                    } else {
                                        lensPosition.animateTo(
                                            targetValue = targetIdx.toFloat(),
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                dragVelocityPx = 0f
                                isDragging = false
                                scope.launch {
                                    lensPosition.animateTo(
                                        targetValue = safeIndex.toFloat(),
                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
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
                // Sliding Liquid Glass Lens pill (GPU accelerated transform only, zero text blur)
                Box(
                    modifier = Modifier
                        .offset { IntOffset((lensPosition.value * itemWidthPx).roundToInt(), 0) }
                        .width(itemWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = lensScaleX
                            scaleY = lensScaleY
                        }
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    animatedAccent.copy(alpha = if (isDragging) 0.34f else 0.24f),
                                    animatedAccent.copy(alpha = if (isDragging) 0.18f else 0.11f)
                                )
                            )
                        )
                        .drawWithContent {
                            drawContent()
                            // Specular top sheen inside the lens
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = if (isDragging) 0.26f else 0.16f), Color.Transparent),
                                    startY = 0f,
                                    endY = size.height * 0.55f
                                ),
                                cornerRadius = CornerRadius(26.dp.toPx())
                            )
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = rimAlpha),
                                        animatedAccent.copy(alpha = if (isDragging) 0.85f else 0.58f)
                                    )
                                ),
                                cornerRadius = CornerRadius(26.dp.toPx()),
                                style = Stroke(if (isDragging) 1.2.dp.toPx() else 0.9.dp.toPx())
                            )
                        }
                )

                // Tab icons & labels with live distance-based color lerp
                Row(modifier = Modifier.fillMaxSize()) {
                    items.forEachIndexed { index, item ->
                        val distance = abs(lensPosition.value - index.toFloat()).coerceIn(0f, 1f)
                        val focus = 1f - distance
                        val iconTint = lerp(LiquidGlassColors.TextMuted, animatedAccent, focus)
                        val labelColor = lerp(LiquidGlassColors.TextMuted, LiquidGlassColors.TextPrimary, focus)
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
    testTags: List<String> = emptyList()
) {
    if (labels.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestHapticEnabled by rememberUpdatedState(hapticEnabled)
    val latestReducedMotion by rememberUpdatedState(isReducedMotion)

    val activeAccent by animateColorAsState(accentForIndex(safeIndex), tween(240), label = "dragSegAccent")
    val lensPosition = remember { Animatable(safeIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityPx by remember { mutableFloatStateOf(0f) }
    var lastHapticIndex by remember { mutableIntStateOf(safeIndex) }

    LaunchedEffect(safeIndex, isDragging, isReducedMotion) {
        if (!isDragging) {
            lastHapticIndex = safeIndex
            if (isReducedMotion) {
                lensPosition.snapTo(safeIndex.toFloat())
            } else {
                lensPosition.animateTo(
                    targetValue = safeIndex.toFloat(),
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                )
            }
        }
    }

    val stretchTarget = if (isDragging && !isReducedMotion) {
        (1.05f + (abs(dragVelocityPx) / 7000f).coerceAtMost(0.04f))
    } else 1f
    val lensScaleX by animateFloatAsState(
        targetValue = stretchTarget,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "segLensScaleX"
    )
    val lensScaleY by animateFloatAsState(
        targetValue = if (isDragging && !isReducedMotion) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "segLensScaleY"
    )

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
                .clip(CircleShape)
                .background(Color(0xB80A1220))
                .drawWithContent {
                    drawContent()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.06f),
                                activeAccent.copy(alpha = 0.28f)
                            )
                        ),
                        cornerRadius = CornerRadius(size.height / 2f),
                        style = Stroke(0.85.dp.toPx())
                    )
                }
                .padding(3.dp)
        ) {
            val innerWidthPx = with(density) { maxWidth.toPx() }
            val segWidthPx = (innerWidthPx / labels.size).coerceAtLeast(1f)
            val latestSegWidthPx by rememberUpdatedState(segWidthPx)
            val segWidth = maxWidth / labels.size
            val lastIdx = labels.lastIndex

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
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val w = latestSegWidthPx.coerceAtLeast(1f)
                                dragVelocityPx = tracker.calculateVelocity().x
                                val next = (lensPosition.value + dragAmount / w)
                                    .coerceIn(0f, lastIdx.toFloat())
                                val crossed = next.roundToInt().coerceIn(0, lastIdx)
                                if (crossed != lastHapticIndex) {
                                    lastHapticIndex = crossed
                                    if (latestHapticEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                scope.launch { lensPosition.snapTo(next) }
                            },
                            onDragEnd = {
                                val vx = tracker.calculateVelocity().x
                                dragVelocityPx = 0f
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
                                    } else {
                                        lensPosition.animateTo(
                                            targetValue = targetIdx.toFloat(),
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                dragVelocityPx = 0f
                                isDragging = false
                                scope.launch {
                                    lensPosition.animateTo(
                                        targetValue = safeIndex.toFloat(),
                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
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
                // Sliding lens indicator
                Box(
                    modifier = Modifier
                        .offset { IntOffset((lensPosition.value * segWidthPx).roundToInt(), 0) }
                        .width(segWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = lensScaleX
                            scaleY = lensScaleY
                        }
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    activeAccent.copy(alpha = if (isDragging) 0.36f else 0.26f),
                                    activeAccent.copy(alpha = if (isDragging) 0.20f else 0.13f)
                                )
                            )
                        )
                        .drawWithContent {
                            drawContent()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (isDragging) 0.68f else 0.38f),
                                        activeAccent.copy(alpha = if (isDragging) 0.85f else 0.60f)
                                    )
                                ),
                                cornerRadius = CornerRadius(size.height / 2f),
                                style = Stroke(0.9.dp.toPx())
                            )
                        }
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    labels.forEachIndexed { index, label ->
                        val distance = abs(lensPosition.value - index.toFloat()).coerceIn(0f, 1f)
                        val focus = 1f - distance
                        val textColor = lerp(LiquidGlassColors.TextMuted, LiquidGlassColors.TextPrimary, focus)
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
                                fontWeight = if (focus >= 0.5f) FontWeight.SemiBold else FontWeight.Medium,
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
            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            color = LiquidGlassColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.7.sp,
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
    fillColor: Color = Color(0xBC0B1220),
    borderColor: Color = Color.White.copy(alpha = 0.14f),
    cornerRadius: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fillColor)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)
                )
            )
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    color = borderColor,
                    cornerRadius = CornerRadius(cornerRadius.toPx()),
                    style = Stroke(0.8.dp.toPx())
                )
            },
        content = content
    )
}

@Composable
fun GlassInsetDivider(indentStart: Dp = 54.dp) {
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
    size: Dp = 28.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.18f))
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    color = tint.copy(alpha = 0.34f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (subtitle.isNullOrBlank()) 48.dp else 54.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = iconTint),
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
                    color = valueColor,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showChevron) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = LiquidGlassColors.TextMuted.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp)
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
    val haptic = LocalHapticFeedback.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.5.dp,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium),
        label = "compactSwitchThumb"
    )
    val trackFill by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.78f) else Color(0x6627354A),
        animationSpec = tween(180),
        label = "compactSwitchTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) accentColor else Color.White.copy(alpha = 0.20f),
        animationSpec = tween(180),
        label = "compactSwitchBorder"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Switch
                if (contentDescriptionText != null) contentDescription = contentDescriptionText
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 22.dp, color = accentColor)
            ) {
                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(26.dp)
                .clip(CircleShape)
                .background(trackFill)
                .drawWithContent {
                    drawContent()
                    drawRoundRect(
                        color = borderColor,
                        cornerRadius = CornerRadius(size.height / 2f),
                        style = Stroke(0.75.dp.toPx())
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.White, Color(0xFFE2E8F0)),
                            center = Offset(6f, 5f),
                            radius = 24f
                        )
                    )
            )
        }
    }
}

/**
 * Compact 38.dp visual quick-action button that still preserves a 48.dp minimum touch target.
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
    val bgColor = when {
        !enabled -> Color(0x441E293B)
        filled -> accentColor
        else -> Color(0xCC0D1727)
    }
    val contentColor = when {
        !enabled -> LiquidGlassColors.TextMuted
        filled -> Color(0xFF03120D)
        else -> LiquidGlassColors.TextPrimary
    }
    val borderBrush = if (filled) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f), accentColor))
    } else {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.24f), accentColor.copy(alpha = 0.30f)))
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(38.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    brush = borderBrush,
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(0.85.dp.toPx())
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
            .padding(horizontal = 10.dp),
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
                    tint = if (filled || !enabled) contentColor else accentColor,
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
                overflow = TextOverflow.Ellipsis
            )
        }
    }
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
