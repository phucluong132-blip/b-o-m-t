package com.example.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import kotlinx.coroutines.delay
import java.util.Locale

private const val MAX_CHART_POINTS = 24

/**
 * Pure Compose Canvas live telemetry chart (Network Speed KB/s / Ping ms + RAM %).
 * Automatically pauses sampling when the app is backgrounded or the screen turns off.
 */
@Composable
fun LiveMetricsChartCard(
    rxSpeedBytesPerSec: Long,
    txSpeedBytesPerSec: Long,
    pingMs: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    val netHistory = remember { mutableStateListOf<Float>() }
    val ramHistory = remember { mutableStateListOf<Float>() }
    var latestRamPercent by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(lifecycleOwner, rxSpeedBytesPerSec, txSpeedBytesPerSec, pingMs) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            while (true) {
                val screenOn = runCatching { pm?.isInteractive ?: true }.getOrDefault(true)
                if (!screenOn) {
                    delay(5000L)
                    continue
                }
                val ramPct = runCatching {
                    am?.getMemoryInfo(memInfo)
                    if (memInfo.totalMem > 0L) {
                        ((memInfo.totalMem - memInfo.availMem).toFloat() / memInfo.totalMem.toFloat() * 100f)
                            .coerceIn(0f, 100f)
                    } else 0f
                }.getOrDefault(0f)
                latestRamPercent = ramPct

                val speedKb = ((rxSpeedBytesPerSec + txSpeedBytesPerSec) / 1024f).coerceAtLeast(0f)
                val netMetric = if (speedKb > 0.1f) speedKb else pingMs.coerceAtLeast(0).toFloat()

                if (netHistory.size >= MAX_CHART_POINTS) netHistory.removeAt(0)
                netHistory.add(netMetric)
                if (ramHistory.size >= MAX_CHART_POINTS) ramHistory.removeAt(0)
                ramHistory.add(ramPct)

                delay(2000L)
            }
        }
    }

    val totalSpeedBps = rxSpeedBytesPerSec + txSpeedBytesPerSec
    val netReadout = if (totalSpeedBps > 0L) {
        if (totalSpeedBps >= 1_048_576L) {
            String.format(Locale.US, "%.1f MB/s", totalSpeedBps / 1_048_576f)
        } else {
            String.format(Locale.US, "%.0f KB/s", totalSpeedBps / 1024f)
        }
    } else if (pingMs > 0) {
        "${pingMs}ms"
    } else {
        "--"
    }

    VeloGlassCard(
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.testTag("live_metrics_chart_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.liveChartTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricChipReadout(
                        label = if (totalSpeedBps > 0L) strings.liveChartSpeedLabel else strings.liveChartPingLabel,
                        value = netReadout,
                        color = veloColors.emerald
                    )
                    MetricChipReadout(
                        label = strings.liveChartRamLabel,
                        value = String.format(Locale.US, "%.0f%%", latestRamPercent),
                        color = veloColors.amber
                    )
                }
            }

            val netColor = veloColors.emerald
            val ramColor = veloColors.amber
            val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            ) {
                val w = size.width
                val h = size.height
                val pad = 6.dp.toPx()
                val usableH = (h - pad * 2f).coerceAtLeast(1f)

                // Horizontal guide lines
                drawLine(gridColor, Offset(0f, pad + usableH * 0.5f), Offset(w, pad + usableH * 0.5f), strokeWidth = 1f)

                // RAM % line (0..100 scale)
                if (ramHistory.size >= 2) {
                    val path = Path()
                    val stepX = w / (MAX_CHART_POINTS - 1).coerceAtLeast(1)
                    val offsetIdx = (MAX_CHART_POINTS - ramHistory.size).coerceAtLeast(0)
                    ramHistory.forEachIndexed { idx, value ->
                        val x = (offsetIdx + idx) * stepX
                        val y = pad + usableH * (1f - (value / 100f).coerceIn(0f, 1f))
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = ramColor,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                // Network Speed / Ping line (auto-scaled)
                if (netHistory.size >= 2) {
                    val maxVal = (netHistory.maxOrNull() ?: 1f).coerceAtLeast(10f)
                    val path = Path()
                    val stepX = w / (MAX_CHART_POINTS - 1).coerceAtLeast(1)
                    val offsetIdx = (MAX_CHART_POINTS - netHistory.size).coerceAtLeast(0)
                    netHistory.forEachIndexed { idx, value ->
                        val x = (offsetIdx + idx) * stepX
                        val y = pad + usableH * (1f - (value / maxVal).coerceIn(0f, 1f))
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = netColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChipReadout(
    label: String,
    value: String,
    color: Color
) {
    Text(
        text = "$label $value",
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold
        ),
        color = color
    )
}
