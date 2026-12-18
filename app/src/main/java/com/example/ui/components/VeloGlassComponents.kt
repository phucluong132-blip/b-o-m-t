package com.example.ui.components

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.local.DailyBlockStatEntity
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import androidx.compose.foundation.gestures.detectTapGestures

object AppIconMemoryCache {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }
    fun put(key: String, bmp: ImageBitmap) = synchronized(cache) { cache.put(key, bmp) }
    fun clear() = synchronized(cache) { cache.evictAll() }
}

@Composable
fun AsyncAppIcon(
    packageName: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    cornerRadius: Dp = 10.dp,
    fallbackIcon: ImageVector = Icons.Filled.Apps,
    fallbackTint: Color = VeloTheme.colors.cyan
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = if (packageName.isBlank()) null else AppIconMemoryCache.get(packageName),
        key1 = packageName
    ) {
        if (packageName.isBlank()) {
            value = null
            return@produceState
        }
        AppIconMemoryCache.get(packageName)?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            loadAppIconBitmap(context, packageName)?.also {
                AppIconMemoryCache.put(packageName, it)
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = contentDescription,
            modifier = modifier
                .size(size)
                .clip(shape)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(fallbackTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = contentDescription,
                tint = fallbackTint,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

private fun loadAppIconBitmap(context: Context, packageName: String): ImageBitmap? {
    return runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        drawable.toBitmap(72, 72).asImageBitmap()
    }.getOrNull()
}

@Composable
fun VeloAmbientBackdrop(
    accentColor: Color,
    intensity: Float = 1f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = VeloTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(colors.backgroundTop, colors.backgroundBottom)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topGlowAlpha = (if (colors.isLight) 0.16f else 0.24f) * intensity.coerceIn(0.25f, 1.4f)
            val secondaryAlpha = (if (colors.isLight) 0.10f else 0.14f) * intensity.coerceIn(0.25f, 1.4f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = topGlowAlpha), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.14f),
                    radius = size.maxDimension * 0.58f
                ),
                radius = size.maxDimension * 0.58f,
                center = Offset(size.width * 0.5f, size.height * 0.14f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.cyan.copy(alpha = secondaryAlpha), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.62f),
                    radius = size.maxDimension * 0.42f
                ),
                radius = size.maxDimension * 0.42f,
                center = Offset(size.width * 0.88f, size.height * 0.62f)
            )
        }
        content()
    }
}

@Composable
fun VeloGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    borderColor: Color = VeloTheme.colors.glassBorder,
    borderWidth: Dp = 1.dp,
    elevated: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val veloColors = VeloTheme.colors
    val bgColor = if (elevated) veloColors.glassSurfaceElevated else veloColors.glassSurface
    val shadow = if (veloColors.isLight) 4.dp else 0.dp
    val clickableMod = if (onClick != null) {
        modifier
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        modifier
    }

    Surface(
        modifier = clickableMod,
        shape = shape,
        color = bgColor,
        border = BorderStroke(borderWidth, borderColor),
        shadowElevation = shadow,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            veloColors.glassInnerHighlight,
                            Color.Transparent
                        )
                    )
                ),
            content = content
        )
    }
}

@Composable
fun DailyStatsCanvasChart(
    stats: List<DailyBlockStatEntity>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    chartHeight: Dp = 128.dp,
    modifier: Modifier = Modifier
) {
    val veloColors = VeloTheme.colors
    val items = stats.takeLast(7)
    val maxTotal = remember(items) {
        (items.maxOfOrNull { it.totalBlocked } ?: 0).coerceAtLeast(4)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(items.size) {
                    detectTapGestures { offset ->
                        if (items.isNotEmpty() && size.width > 0) {
                            val idx = ((offset.x / size.width.toFloat()) * items.size)
                                .toInt()
                                .coerceIn(0, items.lastIndex)
                            onSelectIndex(idx)
                        }
                    }
                }
        ) {
            if (items.isEmpty()) return@Canvas
            val count = items.size
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.48f).coerceIn(14.dp.toPx(), 32.dp.toPx())
            val baselineY = size.height - 6.dp.toPx()
            val usableHeight = (baselineY - 8.dp.toPx()).coerceAtLeast(24f)

            // Subtle horizontal guide lines
            val guideColor = veloColors.subtleDivider
            for (step in 1..2) {
                val y = baselineY - (usableHeight * (step / 2f))
                drawLine(
                    color = guideColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            items.forEachIndexed { idx, stat ->
                val xCenter = slotWidth * idx + slotWidth / 2f
                val left = xCenter - barWidth / 2f
                val isSelected = idx == selectedIndex

                // Track slot background
                drawRoundRect(
                    color = if (isSelected) {
                        veloColors.cyan.copy(alpha = 0.14f)
                    } else {
                        veloColors.subtleDivider.copy(alpha = 0.45f)
                    },
                    topLeft = Offset(left, 6.dp.toPx()),
                    size = Size(barWidth, baselineY - 6.dp.toPx()),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )

                val total = stat.totalBlocked
                if (total > 0) {
                    val adsH = (stat.adsBlocked.toFloat() / maxTotal) * usableHeight
                    val trkH = (stat.trackersBlocked.toFloat() / maxTotal) * usableHeight
                    val malH = (stat.malwareBlocked.toFloat() / maxTotal) * usableHeight

                    var cursorBottom = baselineY
                    if (stat.adsBlocked > 0) {
                        val h = adsH.coerceAtLeast(4.dp.toPx())
                        drawRoundRect(
                            color = veloColors.emerald,
                            topLeft = Offset(left, (cursorBottom - h).coerceAtLeast(6.dp.toPx())),
                            size = Size(barWidth, h),
                            cornerRadius = CornerRadius(barWidth / 3f, barWidth / 3f)
                        )
                        cursorBottom -= h
                    }
                    if (stat.trackersBlocked > 0) {
                        val h = trkH.coerceAtLeast(4.dp.toPx())
                        drawRoundRect(
                            color = veloColors.cyan,
                            topLeft = Offset(left, (cursorBottom - h).coerceAtLeast(6.dp.toPx())),
                            size = Size(barWidth, h),
                            cornerRadius = CornerRadius(barWidth / 3f, barWidth / 3f)
                        )
                        cursorBottom -= h
                    }
                    if (stat.malwareBlocked > 0) {
                        val h = malH.coerceAtLeast(4.dp.toPx())
                        drawRoundRect(
                            color = veloColors.amber,
                            topLeft = Offset(left, (cursorBottom - h).coerceAtLeast(6.dp.toPx())),
                            size = Size(barWidth, h),
                            cornerRadius = CornerRadius(barWidth / 3f, barWidth / 3f)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            items.forEachIndexed { idx, stat ->
                val isSelected = idx == selectedIndex
                Text(
                    text = formatDateKeyShort(stat.dateKey),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = if (isSelected) veloColors.cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSelectIndex(idx) }
                        .padding(vertical = 2.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun ChartLegendPill(
    color: Color,
    label: String,
    count: Int
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = "$label: $count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

fun formatDateKeyShort(dateKey: String): String {
    val parts = dateKey.split("-")
    return if (parts.size == 3) "${parts[2]}/${parts[1]}" else dateKey.takeLast(5)
}

@Composable
fun DailyStatsMiniCard(
    stats7Days: List<DailyBlockStatEntity>,
    onOpenHistorySheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var selectedIdx by remember(stats7Days.size) {
        mutableIntStateOf((stats7Days.size - 1).coerceAtLeast(0))
    }
    val safeSelectedIdx = selectedIdx.coerceIn(0, (stats7Days.size - 1).coerceAtLeast(0))
    val selectedStat = stats7Days.getOrNull(safeSelectedIdx)
    val selectedTotal = selectedStat?.totalBlocked ?: 0
    val sevenDayTotal = remember(stats7Days) {
        stats7Days.sumOf { it.totalBlocked }
    }

    VeloGlassCard(
        modifier = modifier,
        onClick = onOpenHistorySheet
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.dailyStatsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val dateLabel = selectedStat?.let { formatDateKeyShort(it.dateKey) } ?: "--"
                    val isToday = safeSelectedIdx == stats7Days.lastIndex && stats7Days.isNotEmpty()
                    Text(
                        text = if (isToday) {
                            "${strings.dailyStatsTodayLabel}: $selectedTotal • ${strings.dailyStats7DayTotalLabel}: $sevenDayTotal"
                        } else {
                            "$dateLabel: $selectedTotal • ${strings.dailyStats7DayTotalLabel}: $sevenDayTotal"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = veloColors.cyanDim
                ) {
                    Text(
                        text = strings.dailyStatsViewHistoryButton,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = veloColors.cyan,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }

            DailyStatsCanvasChart(
                stats = stats7Days,
                selectedIndex = safeSelectedIdx,
                onSelectIndex = { selectedIdx = it },
                chartHeight = 96.dp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ChartLegendPill(
                    color = veloColors.emerald,
                    label = strings.dailyStatsAdsLegend,
                    count = selectedStat?.adsBlocked ?: 0
                )
                ChartLegendPill(
                    color = veloColors.cyan,
                    label = strings.dailyStatsTrackersLegend,
                    count = selectedStat?.trackersBlocked ?: 0
                )
                ChartLegendPill(
                    color = veloColors.amber,
                    label = strings.dailyStatsMalwareLegend,
                    count = selectedStat?.malwareBlocked ?: 0
                )
            }
        }
    }
}
