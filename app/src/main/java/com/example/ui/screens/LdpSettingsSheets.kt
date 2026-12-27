package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.WgMtuMode
import com.example.data.preferences.WireGuardProfile
import com.example.system.AppHealthHelper
import com.example.ui.components.DraggableGlassSegmentedBar
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChipPill
import com.example.ui.components.GlassCompactActionButton
import com.example.ui.components.GlassInsetDivider
import com.example.ui.components.GlassInsetGroup
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.tabularTextStyle
import com.example.ui.viewmodel.MainUiState

@Composable
internal fun DnsSettingsSheet(
    state: MainUiState,
    onSelectDnsProtocol: (DnsProtocol) -> Unit,
    onSelectDnsProvider: (DnsProvider) -> Unit,
    onSelectSecondaryDns: (DnsProvider?) -> Unit,
    onSelectCustomDns: (String?) -> Unit,
    onSaveCustomDns: (String?, String, String, String, String) -> String?,
    onDeleteCustomDns: (String) -> Unit,
    onBenchmarkFastestDns: () -> Unit,
    onToggleStrictFailClosed: (Boolean) -> Unit,
    onToggleBlockIpv6Leak: (Boolean) -> Unit,
    onToggleNetworkOverride: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var showCustomDnsDialog by remember { mutableStateOf(false) }

    GlassModalSheet(
        title = "DNS & Giao thức",
        subtitle = "${state.prefs.dnsProtocol.shortLabel} · ${state.prefs.dnsProvider.label}",
        accentColor = LiquidGlassColors.DnsPrimary,
        onDismiss = onDismiss
    ) {
        DraggableGlassSegmentedBar(
            labels = DnsProtocol.entries.map { it.shortLabel },
            selectedIndex = DnsProtocol.entries.indexOf(state.prefs.dnsProtocol).coerceAtLeast(0),
            accentForIndex = { LiquidGlassColors.DnsPrimary },
            height = 38.dp,
            hapticEnabled = state.prefs.hapticEnabled,
            isReducedMotion = state.isReducedMotion,
            testTags = DnsProtocol.entries.map { "settings_proto_${it.name.lowercase()}" },
            onSelect = { onSelectDnsProtocol(DnsProtocol.entries[it]) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Máy chủ DNS chính", color = LiquidGlassColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            GlassCompactActionButton(
                text = if (state.isBenchmarkingDnsProtocol) "Đang đo..." else "Chọn nhanh nhất",
                icon = Icons.Rounded.Speed,
                accentColor = LiquidGlassColors.DnsPrimary,
                isLoading = state.isBenchmarkingDnsProtocol,
                onClick = onBenchmarkFastestDns,
                testTag = "btn_select_fastest_dns"
            )
        }
        GlassInsetGroup(cornerRadius = 16.dp) {
            DnsProvider.entries.forEachIndexed { idx, provider ->
                if (idx > 0) GlassInsetDivider(indentStart = 14.dp)
                val selected = state.prefs.activeCustomDnsId == null && state.prefs.dnsProvider == provider
                val rttMs = state.protocolBenchmarkMs[provider]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clickable { onSelectDnsProvider(provider) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                        Text(provider.label, color = LiquidGlassColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("${provider.primaryIp} · ${provider.noteVi}", color = LiquidGlassColors.TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.protocolBenchmarkMs.containsKey(provider)) {
                            Text(
                                text = rttMs?.let { "${it}ms" } ?: "Lỗi",
                                style = tabularTextStyle(MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)),
                                color = if (rttMs != null) LiquidGlassColors.DnsPrimary else LiquidGlassColors.ErrorCoral
                            )
                        }
                        if (selected) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Đang chọn", tint = LiquidGlassColors.DnsPrimary)
                        }
                    }
                }
            }
        }

        Text("DNS dự phòng (tự chuyển khi lỗi mạng)", color = LiquidGlassColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        val backupChoices = listOf<DnsProvider?>(null, DnsProvider.CLOUDFLARE, DnsProvider.QUAD9, DnsProvider.GOOGLE)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            backupChoices.forEach { bp ->
                val sel = state.prefs.secondaryDnsProvider == bp
                val label = bp?.label?.substringBefore(' ') ?: "Tự động"
                GlassChipPill(
                    label = label,
                    selected = sel,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    onClick = { onSelectSecondaryDns(bp) },
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (state.customDnsEntries.isNotEmpty()) {
            Text("DNS riêng đã lưu", color = LiquidGlassColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            GlassInsetGroup(cornerRadius = 16.dp) {
                state.customDnsEntries.forEachIndexed { idx, entry ->
                    if (idx > 0) GlassInsetDivider(indentStart = 14.dp)
                    val selected = state.prefs.activeCustomDnsId == entry.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clickable { onSelectCustomDns(entry.id) }
                            .padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                            Text(entry.label, color = LiquidGlassColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            Text(entry.ipv4, color = LiquidGlassColors.TextMuted, fontSize = 11.5.sp)
                        }
                        if (selected) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Đang chọn", tint = LiquidGlassColors.InfoCyan)
                        }
                        TextButton(onClick = { onDeleteCustomDns(entry.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Xóa", color = LiquidGlassColors.ErrorCoral, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        GlassCompactActionButton(
            text = "Thêm máy chủ DNS riêng",
            icon = Icons.Rounded.Add,
            accentColor = LiquidGlassColors.DnsPrimary,
            onClick = { showCustomDnsDialog = true },
            modifier = Modifier.fillMaxWidth()
        )

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        ToggleSettingRow(
            title = "Fail-Closed nghiêm ngặt",
            subtitle = "Không hạ về UDP/53 khi DoH/DoT lỗi",
            checked = state.prefs.strictFailClosed,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_fail_closed",
            onCheckedChange = onToggleStrictFailClosed
        )
        ToggleSettingRow(
            title = "Chống rò rỉ DNS IPv6 (AAAA)",
            subtitle = "Trả NODATA cho AAAA tránh treo mạng IPv4",
            checked = state.prefs.blockIpv6DnsLeak,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_block_ipv6_leak",
            onCheckedChange = onToggleBlockIpv6Leak
        )
        ToggleSettingRow(
            title = "Tách cấu hình Wi-Fi / 4G",
            subtitle = "Wi-Fi: ${state.prefs.wifiDnsProvider.label.substringBefore(' ')} · 4G: ${state.prefs.cellularDnsProvider.label.substringBefore(' ')}",
            checked = state.prefs.networkProfileOverrideEnabled,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_wifi_4g_override",
            onCheckedChange = onToggleNetworkOverride
        )
    }

    if (showCustomDnsDialog) {
        CustomDnsEditorDialog(
            existing = null,
            onSave = { name, ipv4, doh, dot -> onSaveCustomDns(null, name, ipv4, doh, dot) },
            onDismiss = { showCustomDnsDialog = false }
        )
    }
}

@Composable
internal fun WireGuardSettingsSheet(
    state: MainUiState,
    onImportWgFile: () -> Unit,
    onSelectWgProfile: (String) -> Unit,
    onAddProfile: () -> Unit,
    onEditProfile: (WireGuardProfile) -> Unit,
    onDuplicateWgProfile: (String) -> Unit,
    onRenameWgProfile: (String, String) -> Unit,
    onExportWgConfig: (String) -> Unit,
    onDeleteWgProfile: (String) -> Unit,
    onQuickProbeWg: (String) -> Unit,
    onToggleWgFilterDns: (Boolean) -> Unit,
    onToggleWgKeepAlive: (Boolean) -> Unit,
    onToggleWgAutoReconnect: (Boolean) -> Unit,
    onSelectWgMtu: (WgMtuMode) -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Cấu hình WireGuard",
        subtitle = "${state.wgProfiles.profiles.size} hồ sơ đã nhập",
        accentColor = LiquidGlassColors.WgPrimary,
        onDismiss = onDismiss
    ) {
        WireGuardProfilesList(
            profilesState = state.wgProfiles,
            activeFilterDnsIp = if (state.prefs.wgForceFilterDns) state.prefs.wgFilterDnsProvider.primaryIp else null,
            isProbing = state.isProbingWg,
            probeMessage = state.wgProbeMessage,
            onSelectProfile = onSelectWgProfile,
            onAddProfile = onAddProfile,
            onImportFile = onImportWgFile,
            onEditProfile = onEditProfile,
            onDuplicateProfile = onDuplicateWgProfile,
            onRenameProfile = onRenameWgProfile,
            onExportProfile = onExportWgConfig,
            onDeleteProfile = onDeleteWgProfile,
            onQuickProbe = onQuickProbeWg
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        ToggleSettingRow(
            title = "Giữ kết nối 4G (Keepalive 25s)",
            subtitle = "Chống rớt hầm qua CGNAT",
            checked = state.prefs.wgKeepAlive25s,
            accentColor = LiquidGlassColors.WgPrimary,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_wg_keepalive_25s",
            onCheckedChange = onToggleWgKeepAlive
        )
        ToggleSettingRow(
            title = "Tự kết nối lại khi đổi mạng",
            subtitle = "Phân giải lại DDNS khi chuyển Wi-Fi ↔ 4G/5G",
            checked = state.prefs.wgAutoReconnectOnNetworkSwitch,
            accentColor = LiquidGlassColors.WgPrimary,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_wg_auto_reconnect",
            onCheckedChange = onToggleWgAutoReconnect
        )
        ToggleSettingRow(
            title = "Ép DNS lọc trong WireGuard",
            subtitle = "Dùng ${state.prefs.wgFilterDnsProvider.label}",
            checked = state.prefs.wgForceFilterDns,
            accentColor = LiquidGlassColors.WgPrimary,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_wg_filter_dns",
            onCheckedChange = onToggleWgFilterDns
        )
        Text("Chế độ MTU", color = LiquidGlassColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            WgMtuMode.entries.forEach { m ->
                val sel = state.prefs.wgMtuMode == m
                GlassChipPill(
                    label = m.labelVi,
                    selected = sel,
                    accentColor = LiquidGlassColors.WgPrimary,
                    onClick = { onSelectWgMtu(m) },
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun NotificationsSettingsSheet(
    state: MainUiState,
    onRequestNotifPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onToggleNotifLiveStats: (Boolean) -> Unit,
    onToggleNotifAlerts: (Boolean) -> Unit,
    onToggleNotifDangerous: (Boolean) -> Unit,
    onSelectLiquidEffectLevel: (com.example.data.preferences.LiquidEffectLevel) -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Thông báo & Kênh cảnh báo",
        subtitle = if (state.prefs.notifShowLiveStats) "Hiển thị đầy đủ" else "Siêu gọn",
        onDismiss = onDismiss
    ) {
        if (!state.hasNotifPermission) {
            GlassActionButton(
                text = "Cấp quyền thông báo VPN (Android 13+)",
                accentColor = LiquidGlassColors.WarningAmber,
                onClick = onRequestNotifPermission,
                modifier = Modifier.fillMaxWidth()
            )
        }
        DraggableGlassSegmentedBar(
            labels = listOf("Đầy đủ", "Siêu gọn"),
            selectedIndex = if (state.prefs.notifShowLiveStats) 0 else 1,
            accentForIndex = { LiquidGlassColors.DnsPrimary },
            height = 38.dp,
            hapticEnabled = state.prefs.hapticEnabled,
            isReducedMotion = state.isReducedMotion,
            onSelect = { onToggleNotifLiveStats(it == 0) }
        )
        ToggleSettingRow(
            title = "Cảnh báo sự cố & hẹn giờ",
            subtitle = "Private DNS, Captive Portal, mất mạng",
            checked = state.prefs.notifAlertsEnabled,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_notif_alerts",
            onCheckedChange = onToggleNotifAlerts
        )
        ToggleSettingRow(
            title = "Cảnh báo Lừa đảo / Cá cược",
            subtitle = "Tối đa 1 lần/phút (không báo QC)",
            checked = state.prefs.notifDangerousAlertsEnabled,
            hapticEnabled = state.prefs.hapticEnabled,
            testTag = "toggle_notif_dangerous",
            onCheckedChange = onToggleNotifDangerous
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Độ sống động hiệu ứng lỏng — ${state.prefs.liquidEffectLevel.labelVi}",
                color = LiquidGlassColors.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
            val levels = remember { com.example.data.preferences.LiquidEffectLevel.entries }
            val levelLabels = remember { levels.map { it.shortLabel } }
            com.example.ui.components.LiquidGlassSlider(
                valueIndex = levels.indexOf(state.prefs.liquidEffectLevel).coerceAtLeast(0),
                stepLabels = levelLabels,
                onValueIndexChange = { idx ->
                    levels.getOrNull(idx)?.let(onSelectLiquidEffectLevel)
                },
                accentColor = LiquidGlassColors.InfoCyan,
                hapticEnabled = state.prefs.hapticEnabled,
                testTagPrefix = "liquid_effect_slider"
            )
        }
        GlassCompactActionButton(
            text = "Mở cài đặt thông báo hệ thống",
            onClick = onOpenNotificationSettings,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun BatteryOemSheet(
    batteryStatusLabel: String,
    onOpenBatteryOptimization: () -> Unit,
    onOpenOemAutoStart: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Pin & Chạy nền (OEM)",
        subtitle = batteryStatusLabel,
        accentColor = LiquidGlassColors.GamePrimary,
        onDismiss = onDismiss
    ) {
        Text(
            text = "Tình trạng hiện tại: $batteryStatusLabel. Miễn trừ tối ưu pin giúp Android không tự ngắt VPN khi khóa màn hình.",
            color = LiquidGlassColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        GlassActionButton(
            text = "Miễn trừ tối ưu pin",
            accentColor = LiquidGlassColors.GamePrimary,
            filled = true,
            onClick = onOpenBatteryOptimization,
            modifier = Modifier.fillMaxWidth(),
            testTag = "settings_battery_opt"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassCompactActionButton(text = "Tự khởi chạy", onClick = onOpenOemAutoStart, modifier = Modifier.weight(1f))
            GlassCompactActionButton(text = "Không làm phiền", onClick = onOpenDndSettings, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun PrivateDnsSettingsSheet(
    state: MainUiState,
    onOpenPrivateDnsSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val label = when {
        state.privateDns.isStrictMode -> "ĐANG ÉP (${state.privateDns.systemPrivateDnsHost}) — nên tắt"
        state.privateDns.isAutoMode -> "Tự động (bình thường)"
        else -> "Đã tắt (tối ưu cho lọc DNS)"
    }
    val tint = when {
        state.privateDns.isStrictMode -> LiquidGlassColors.WarningAmber
        state.privateDns.isAutoMode -> LiquidGlassColors.InfoCyan
        else -> LiquidGlassColors.DnsPrimary
    }
    GlassModalSheet(
        title = "Private DNS & Mạng",
        subtitle = label,
        accentColor = tint,
        onDismiss = onDismiss
    ) {
        GlassCard(cornerRadius = 16.dp, accentColor = tint, fillColor = tint.copy(alpha = 0.12f)) {
            Text(text = label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Nếu Android bật Private DNS dạng Strict, truy vấn sẽ đi thẳng ra ngoài và bỏ qua bộ lọc 5 nhóm của LDP VPN.",
                color = LiquidGlassColors.TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }
        GlassActionButton(
            text = "Mở cài đặt Private DNS",
            accentColor = tint,
            filled = state.privateDns.isStrictMode,
            onClick = onOpenPrivateDnsSettings,
            modifier = Modifier.fillMaxWidth(),
            testTag = "settings_private_dns"
        )
    }
}

@Composable
internal fun NetworkToolsSheet(
    state: MainUiState,
    onCheckLeak: () -> Unit,
    onRaceDnsNow: () -> Unit,
    onBenchmarkFastestDns: () -> Unit,
    onMeasureNetwork: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Đua DNS & Kiểm tra rò rỉ",
        subtitle = "Đo độ trễ thực tế & phát hiện rò rỉ IPv6",
        accentColor = LiquidGlassColors.InfoCyan,
        onDismiss = onDismiss
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassActionButton(
                text = if (state.isCheckingLeak) "Đang kiểm..." else "Kiểm tra rò DNS",
                accentColor = LiquidGlassColors.InfoCyan,
                isLoading = state.isCheckingLeak,
                onClick = onCheckLeak,
                modifier = Modifier.weight(1f)
            )
            GlassActionButton(
                text = if (state.isBenchmarkingDnsProtocol) "Đang đo..." else "Chọn nhanh nhất",
                icon = Icons.Rounded.Speed,
                accentColor = LiquidGlassColors.DnsPrimary,
                isLoading = state.isBenchmarkingDnsProtocol,
                onClick = onBenchmarkFastestDns,
                modifier = Modifier.weight(1f),
                testTag = "btn_race_dns"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassActionButton(
                text = if (state.runtime.isRacingDns) "Đang đua..." else "Đua UDP nhanh",
                isLoading = state.runtime.isRacingDns,
                onClick = onRaceDnsNow,
                modifier = Modifier.weight(1f)
            )
            GlassActionButton(
                text = if (state.runtime.isMeasuringNetwork) "Đang đo..." else "Đo mạng đa tầng",
                isLoading = state.runtime.isMeasuringNetwork,
                onClick = onMeasureNetwork,
                modifier = Modifier.weight(1f)
            )
        }
        state.runtime.lastDnsRaceSummary?.let {
            Text("Đua DNS: $it", color = LiquidGlassColors.TextSecondary, fontSize = 13.sp)
        }
        state.dnsLeakResult?.let { leak ->
            Text(
                text = leak.summaryVi,
                color = if (leak.ipv6LeakDetected) LiquidGlassColors.WarningAmber else LiquidGlassColors.DnsPrimary,
                fontSize = 13.sp
            )
        }
        state.runtime.networkQuality?.let { nq ->
            if (nq.verdictVi.isNotBlank()) {
                Text(
                    text = "${nq.verdictVi} (${nq.avgLatencyMs ?: "--"} ms · loss ${nq.packetLossPercent}%)",
                    style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)),
                    color = LiquidGlassColors.TextSecondary
                )
            }
        }
    }
}

@Composable
internal fun BackupAndResetSheet(
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onClearDnsCacheOnly: () -> Unit,
    onClearBlocklistCacheOnly: () -> Unit,
    onRequestConfirmReset: (String, String, () -> Unit) -> Unit,
    onResetCustomRules: () -> Unit,
    onResetDnsProtocol: () -> Unit,
    onResetHistoryStats: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Sao lưu & Khôi phục JSON",
        subtitle = "Không bao gồm khóa bí mật WireGuard hay PIN",
        onDismiss = onDismiss
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassActionButton(
                text = "Xuất JSON",
                filled = true,
                accentColor = LiquidGlassColors.DnsPrimary,
                onClick = onExportBackupJson,
                modifier = Modifier.weight(1f)
            )
            GlassActionButton(
                text = "Nhập JSON",
                onClick = onImportBackupJson,
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassCompactActionButton(text = "Xóa cache DNS", onClick = onClearDnsCacheOnly, modifier = Modifier.weight(1f))
            GlassCompactActionButton(text = "Xóa Blocklist", onClick = onClearBlocklistCacheOnly, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassCompactActionButton(
                text = "Đặt lại quy tắc",
                accentColor = LiquidGlassColors.ErrorCoral,
                onClick = { onRequestConfirmReset("Xóa quy tắc riêng?", "Xóa toàn bộ Cho phép / Luôn chặn.", onResetCustomRules) },
                modifier = Modifier.weight(1f)
            )
            GlassCompactActionButton(
                text = "Đặt lại DNS",
                accentColor = LiquidGlassColors.ErrorCoral,
                onClick = { onRequestConfirmReset("Đặt lại DNS?", "Khôi phục DNS và giao thức mặc định.", onResetDnsProtocol) },
                modifier = Modifier.weight(1f)
            )
        }
        TextButton(
            onClick = { onRequestConfirmReset("Xóa lịch sử?", "Xóa lịch sử chẩn đoán & thống kê đã lưu.", onResetHistoryStats) },
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text("Xóa lịch sử chẩn đoán", color = LiquidGlassColors.TextMuted, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun AppHealthSheet(
    state: MainUiState,
    onExportDiagnosticReport: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Sức khỏe app & Báo cáo lỗi",
        subtitle = "Dữ liệu cục bộ & báo cáo ẩn danh",
        accentColor = LiquidGlassColors.InfoCyan,
        onDismiss = onDismiss
    ) {
        val h = state.appHealth
        GlassInsetGroup(cornerRadius = 16.dp) {
            HealthRow("Dữ liệu ứng dụng", h?.let { AppHealthHelper.formatBytes(it.filesDirBytes) } ?: "--")
            GlassInsetDivider(indentStart = 14.dp)
            HealthRow("Bộ nhớ cache", h?.let { AppHealthHelper.formatBytes(it.cacheDirBytes) } ?: "--")
            GlassInsetDivider(indentStart = 14.dp)
            HealthRow("Blocklist động", h?.let { AppHealthHelper.formatBytes(it.blocklistDiskBytes) } ?: "--")
            GlassInsetDivider(indentStart = 14.dp)
            HealthRow("DNS RAM cache", "${state.runtime.dnsCacheSize} mục")
        }
        GlassActionButton(
            text = "Xuất báo cáo chẩn đoán (.txt)",
            filled = true,
            accentColor = LiquidGlassColors.InfoCyan,
            onClick = onExportDiagnosticReport,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun HealthRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = LiquidGlassColors.TextSecondary, fontSize = 13.5.sp)
        Text(
            value,
            style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)),
            color = LiquidGlassColors.TextPrimary
        )
    }
}

@Composable
internal fun AboutApkSheet(
    apkSha256: String,
    onOpenLicenses: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Giới thiệu & Chữ ký APK",
        subtitle = "LDP VPN v${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE})",
        onDismiss = onDismiss
    ) {
        Text(
            text = "WireGuard Tunnel ${AppHealthHelper.WIREGUARD_LIB_VERSION} · Min SDK 21 · Kiến trúc 1 lõi 3 chế độ.",
            color = LiquidGlassColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        GlassCard(cornerRadius = 14.dp, accentColor = LiquidGlassColors.DnsPrimary, contentPadding = PaddingValues(12.dp)) {
            Text("SHA-256 chữ ký APK:", color = LiquidGlassColors.TextMuted, fontSize = 12.sp)
            Text(
                text = apkSha256,
                style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp)),
                color = LiquidGlassColors.TextSecondary,
                lineHeight = 17.sp
            )
        }
        GlassCompactActionButton(
            text = "Giấy phép mã nguồn mở (OSS)",
            accentColor = LiquidGlassColors.DnsPrimary,
            onClick = onOpenLicenses,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
