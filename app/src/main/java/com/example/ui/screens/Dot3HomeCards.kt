package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.CustomDnsEntry
import com.example.data.preferences.DnsProvider
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChipPill
import com.example.ui.components.GlassCompactActionButton
import com.example.ui.theme.AccentDns
import com.example.ui.theme.AccentError
import com.example.ui.theme.AccentGame
import com.example.ui.theme.AccentWireGuard
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CaptivePortalBanner(onOpenBrowserHint: () -> Unit) {
    GlassCard(
        cornerRadius = 18.dp,
        accentColor = AccentGame,
        highlighted = true,
        fillColor = AccentGame.copy(alpha = 0.14f),
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("captive_portal_banner")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.WifiOff, contentDescription = "Captive Portal", tint = AccentGame, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Mạng Wi-Fi yêu cầu đăng nhập", color = AccentGame, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text("Hãy tắt tạm VPN hoặc mở trình duyệt để đăng nhập Wi-Fi quán/trường.", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = onOpenBrowserHint, modifier = Modifier.height(48.dp)) {
                Text("Đã hiểu", color = AccentGame, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun LockdownVpnBanner(onOpenVpnSettings: () -> Unit) {
    GlassCard(
        cornerRadius = 18.dp,
        accentColor = AccentError,
        highlighted = true,
        fillColor = AccentError.copy(alpha = 0.14f),
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("lockdown_vpn_banner")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = "Lockdown VPN", tint = AccentError, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Chế độ \"Chặn kết nối không qua VPN\" đang bật", color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text("Android có thể chặn cả ứng dụng nằm trong danh sách bỏ qua khi VPN tắt.", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
            }
            GlassCompactActionButton(
                text = "Mở",
                accentColor = AccentError,
                onClick = onOpenVpnSettings
            )
        }
    }
}

@Composable
fun FailClosedWarningBanner() {
    GlassCard(
        cornerRadius = 18.dp,
        accentColor = AccentError,
        highlighted = true,
        fillColor = AccentError.copy(alpha = 0.14f),
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("strict_fail_closed_banner")
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Security, contentDescription = "Fail-Closed", tint = AccentError, modifier = Modifier.size(20.dp))
            Text(
                text = "Fail-Closed đang chặn hạ cấp UDP/53 thường vì máy chủ DoH/DoT không phản hồi.",
                color = Color(0xFFFCA5A5),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
fun CustomAndBackupDnsSection(
    customEntries: List<CustomDnsEntry>,
    activeCustomDnsId: String?,
    secondaryProvider: DnsProvider?,
    onSelectCustomDns: (String?) -> Unit,
    onAddCustomDns: () -> Unit,
    onDeleteCustomDns: (String) -> Unit,
    onSelectSecondary: (DnsProvider?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(color = SubtleBorderNavy)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("DNS riêng (${customEntries.size})", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            TextButton(onClick = onAddCustomDns, modifier = Modifier.height(48.dp).testTag("add_custom_dns_button")) {
                Icon(Icons.Outlined.Add, contentDescription = "Thêm DNS riêng", tint = AccentDns, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Thêm", color = AccentDns, fontSize = 12.sp)
            }
        }
        if (customEntries.isNotEmpty()) {
            customEntries.forEach { entry ->
                val sel = entry.id == activeCustomDnsId
                GlassCard(
                    cornerRadius = 14.dp,
                    accentColor = AccentDns,
                    highlighted = sel,
                    contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onSelectCustomDns(if (sel) null else entry.id) }
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text(entry.label, color = if (sel) AccentDns else TextPrimary, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${entry.ipv4}${if (entry.dohUrl.isNotBlank()) " • DoH" else ""}${if (entry.dotHost.isNotBlank()) " • DoT" else ""}", color = TextSecondary, fontSize = 10.sp, maxLines = 1)
                        }
                        IconButton(onClick = { onDeleteCustomDns(entry.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa DNS riêng", tint = AccentError, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        Text("DNS dự phòng tự động (failover sau 2 lỗi):", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val choices: List<Pair<String, DnsProvider?>> = listOf("Tắt" to null) +
                DnsProvider.entries.map { it.label.substringBefore(' ') to it }
            choices.forEach { (lbl, prov) ->
                val sel = secondaryProvider == prov
                GlassChipPill(
                    label = lbl,
                    selected = sel,
                    accentColor = AccentWireGuard,
                    onClick = { onSelectSecondary(prov) },
                    minHeight = 36.dp
                )
            }
        }
    }
}

@Composable
fun ToolsTraceLeakAndLivePingCard(
    state: MainUiState,
    accent: Color,
    onOpenTraceDialog: () -> Unit,
    onCheckLeak: () -> Unit,
    onStartLivePing: (Int) -> Unit,
    onStopLivePing: () -> Unit
) {
    GlassCard(
        cornerRadius = 20.dp,
        accentColor = accent,
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Công cụ kiểm tra & Giám sát ping", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassCompactActionButton(
                    text = "Truy vết miền",
                    icon = Icons.Outlined.Policy,
                    accentColor = AccentDns,
                    onClick = onOpenTraceDialog,
                    modifier = Modifier.weight(1f),
                    testTag = "open_domain_trace_button"
                )
                GlassCompactActionButton(
                    text = "Rò DNS / IPv6",
                    icon = Icons.Outlined.NetworkCheck,
                    accentColor = AccentWireGuard,
                    enabled = !state.isCheckingLeak,
                    isLoading = state.isCheckingLeak,
                    onClick = onCheckLeak,
                    modifier = Modifier.weight(1f),
                    testTag = "check_dns_leak_button"
                )
            }

            state.dnsLeakResult?.let { leak ->
                GlassCard(
                    cornerRadius = 12.dp,
                    accentColor = if (leak.ipv6LeakDetected || !leak.dnsResponded) AccentGame else AccentDns,
                    highlighted = true,
                    contentPadding = PaddingValues(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(leak.probeEndpoint, color = TextMuted, fontSize = 10.sp)
                        Text(leak.summaryVi, color = TextPrimary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            HorizontalDivider(color = SubtleBorderNavy)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Outlined.ShowChart, contentDescription = "Biểu đồ ping", tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ping trực tiếp (1s/mẫu)", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                }
                if (state.isRunningLivePing) {
                    GlassCompactActionButton(
                        text = "Dừng",
                        filled = true,
                        accentColor = AccentError,
                        onClick = onStopLivePing
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassCompactActionButton(
                            text = "15s",
                            accentColor = accent,
                            onClick = { onStartLivePing(15) },
                            testTag = "live_ping_15s_button"
                        )
                        GlassCompactActionButton(
                            text = "30s",
                            accentColor = accent,
                            onClick = { onStartLivePing(30) },
                            testTag = "live_ping_30s_button"
                        )
                    }
                }
            }
            state.livePingResult?.let { live ->
                LivePingLineChart(result = live, accent = accent)
            }

            if (state.diagnosticHistory.isNotEmpty()) {
                HorizontalDivider(color = SubtleBorderNavy)
                Text("Lịch sử đo gần nhất (${state.diagnosticHistory.size}/10)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.US) }
                state.diagnosticHistory.take(4).forEach { h ->
                    val t = fmt.format(Date(h.measuredAtMs))
                    Text(
                        text = "$t • ${h.networkTypeLabel} • ${h.avgLatencyMs?.let { "${it}ms" } ?: "lỗi"} / Jit ${h.jitterMs ?: "-"} • Mất ${h.packetLossPercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun DailyStatsCard(
    state: MainUiState,
    onRefresh: () -> Unit
) {
    var rangeDays by remember { mutableIntStateOf(7) }
    var showWireGuard by remember { mutableStateOf(false) }
    val series = if (rangeDays == 30) state.dailyStats30 else state.dailyStats7
    val hasData = series.any { it.totalQueries > 0L || it.wgRxBytes > 0L || it.wgTxBytes > 0L }

    GlassCard(
        cornerRadius = 20.dp,
        accentColor = if (showWireGuard) AccentWireGuard else AccentDns,
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Thống kê 7/30 ngày (chỉ tổng số)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                TextButton(onClick = onRefresh, modifier = Modifier.height(48.dp)) {
                    Text("Cập nhật", color = AccentDns, fontSize = 11.sp)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChipPill(
                    label = "7 ngày",
                    selected = rangeDays == 7,
                    accentColor = AccentDns,
                    onClick = { rangeDays = 7 },
                    minHeight = 36.dp,
                    modifier = Modifier.weight(1f)
                )
                GlassChipPill(
                    label = "30 ngày",
                    selected = rangeDays == 30,
                    accentColor = AccentDns,
                    onClick = { rangeDays = 30 },
                    minHeight = 36.dp,
                    modifier = Modifier.weight(1f)
                )
                GlassChipPill(
                    label = if (showWireGuard) "WireGuard" else "DNS",
                    selected = showWireGuard,
                    accentColor = AccentWireGuard,
                    onClick = { showWireGuard = !showWireGuard },
                    minHeight = 36.dp,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!hasData) {
                Text(
                    text = "Chưa có dữ liệu thống kê tổng hợp. Bật DNS & Lọc hoặc WireGuard để bắt đầu ghi nhận (không lưu tên miền).",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            } else {
                DailyStatsBarChart(series = series, showWireGuard = showWireGuard)
            }
        }
    }
}
