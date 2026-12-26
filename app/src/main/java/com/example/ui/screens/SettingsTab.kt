package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCollapsibleCard
import com.example.ui.components.GlassSegmentedPill
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.tabularTextStyle
import com.example.ui.viewmodel.MainUiState

@Composable
fun SettingsTab(
    state: MainUiState,
    onSelectDnsProtocol: (DnsProtocol) -> Unit,
    onSelectSecondaryDns: (DnsProvider?) -> Unit,
    onImportWgFile: () -> Unit,
    onSaveWgProfile: (String?, String, String, String) -> String?,
    onSelectWgProfile: (String) -> Unit,
    onDuplicateWgProfile: (String) -> Unit,
    onDeleteWgProfile: (String) -> Unit,
    onQuickProbeWg: (String) -> Unit,
    onToggleWgFilterDns: (Boolean) -> Unit,
    onToggleWgKeepAlive: (Boolean) -> Unit,
    onSelectWgMtu: (WgMtuMode) -> Unit,
    onOpenPrivateDnsSettings: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenOemAutoStart: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onToggleNotifLiveStats: (Boolean) -> Unit,
    onToggleNotifAlerts: (Boolean) -> Unit,
    onToggleNotifDangerous: (Boolean) -> Unit,
    onToggleStrictFailClosed: (Boolean) -> Unit,
    onToggleDnsLogEnabled: (Boolean) -> Unit,
    onSelectDnsLogCapacity: (Int) -> Unit,
    onExportDnsLogTxt: () -> Unit,
    onExportDnsLogCsv: () -> Unit,
    onDnsLogDialogOpenChanged: (Boolean) -> Unit,
    onClearDnsLog: () -> Unit,
    onQuickAllowDomain: (String) -> Unit,
    onQuickBlockDomain: (String) -> Unit,
    onCheckLeak: () -> Unit,
    onRaceDnsNow: () -> Unit,
    onMeasureNetwork: () -> Unit,
    onToggleBlockIpv6Leak: (Boolean) -> Unit,
    onRequestAddQsTile: () -> Unit,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onConfirmBackupImport: () -> Unit,
    onDismissBackupPreview: () -> Unit,
    onResetCustomRules: () -> Unit,
    onResetDnsProtocol: () -> Unit,
    onResetHistoryStats: () -> Unit,
    onClearDnsCacheOnly: () -> Unit,
    onClearBlocklistCacheOnly: () -> Unit,
    onRefreshHealth: () -> Unit,
    onExportDiagnosticReport: () -> Unit,
    onEmergencyStopAndClear: () -> Unit
) {
    val context = LocalContext.current
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var showWgEditor by remember { mutableStateOf(false) }
    var editingWgProfile by remember { mutableStateOf<WireGuardProfile?>(null) }
    var showDnsLogDialog by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var confirmResetAction by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    val apkSha256 = remember { AppHealthHelper.readInstalledApkSha256(context) }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 112.dp + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Text(
                    text = "Cài đặt",
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // 1. Giao thức DNS (DoH / DoT / UDP + DNS dự phòng)
            item(key = "dns_protocol") {
                GlassCard(cornerRadius = 22.dp, accentColor = LiquidGlassColors.DnsPrimary) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, tint = LiquidGlassColors.DnsPrimary, modifier = Modifier.size(20.dp))
                            Text("Giao thức DNS", color = LiquidGlassColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        GlassSegmentedPill(
                            labels = DnsProtocol.entries.map { it.shortLabel },
                            selectedIndex = DnsProtocol.entries.indexOf(state.prefs.dnsProtocol).coerceAtLeast(0),
                            accentForIndex = { LiquidGlassColors.DnsPrimary },
                            testTags = DnsProtocol.entries.map { "settings_proto_${it.name.lowercase()}" },
                            onSelect = { onSelectDnsProtocol(DnsProtocol.entries[it]) }
                        )
                        Text(
                            text = "DNS dự phòng (tự chuyển khi lỗi mạng):",
                            color = LiquidGlassColors.TextMuted,
                            fontSize = 13.sp
                        )
                        val backupChoices = listOf<DnsProvider?>(null, DnsProvider.CLOUDFLARE, DnsProvider.QUAD9, DnsProvider.GOOGLE)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            backupChoices.forEach { bp ->
                                val sel = state.prefs.secondaryDnsProvider == bp
                                val label = bp?.label?.substringBefore(' ') ?: "Tự động"
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clickable { onSelectSecondaryDns(bp) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (sel) LiquidGlassColors.DnsPrimary.copy(alpha = 0.22f) else Color(0x55060C16),
                                    border = BorderStroke(1.dp, if (sel) LiquidGlassColors.DnsPrimary else Color.White.copy(alpha = 0.14f))
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                        Text(
                                            text = label,
                                            color = if (sel) LiquidGlassColors.DnsGlow else LiquidGlassColors.TextSecondary,
                                            fontSize = 13.sp,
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

            // 2. Quản lý hồ sơ WireGuard
            item(key = "wg_profiles") {
                GlassCard(cornerRadius = 22.dp, accentColor = LiquidGlassColors.WgPrimary) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.VpnKey, contentDescription = null, tint = LiquidGlassColors.WgPrimary, modifier = Modifier.size(20.dp))
                            Text("Quản lý hồ sơ WireGuard", color = LiquidGlassColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        WireGuardProfilesList(
                            profilesState = state.wgProfiles,
                            activeFilterDnsIp = if (state.prefs.wgForceFilterDns) state.prefs.wgFilterDnsProvider.primaryIp else null,
                            isProbing = state.isProbingWg,
                            probeMessage = state.wgProbeMessage,
                            onSelectProfile = onSelectWgProfile,
                            onAddProfile = { editingWgProfile = null; showWgEditor = true },
                            onImportFile = onImportWgFile,
                            onEditProfile = { editingWgProfile = it; showWgEditor = true },
                            onDuplicateProfile = onDuplicateWgProfile,
                            onDeleteProfile = onDeleteWgProfile,
                            onQuickProbe = onQuickProbeWg
                        )
                        if (state.wgProfiles.profiles.isNotEmpty()) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            ToggleSettingRow(
                                title = "Giữ kết nối 4G (Keepalive 25s)",
                                subtitle = "Chống rớt hầm qua CGNAT",
                                checked = state.prefs.wgKeepAlive25s,
                                accentColor = LiquidGlassColors.WgPrimary,
                                testTag = "toggle_wg_keepalive_25s",
                                onCheckedChange = onToggleWgKeepAlive
                            )
                            ToggleSettingRow(
                                title = "Ép DNS lọc trong WireGuard",
                                subtitle = "Dùng ${state.prefs.wgFilterDnsProvider.label}",
                                checked = state.prefs.wgForceFilterDns,
                                accentColor = LiquidGlassColors.WgPrimary,
                                testTag = "toggle_wg_filter_dns",
                                onCheckedChange = onToggleWgFilterDns
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                WgMtuMode.entries.forEach { m ->
                                    val sel = state.prefs.wgMtuMode == m
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clickable { onSelectWgMtu(m) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (sel) LiquidGlassColors.WgPrimary.copy(alpha = 0.22f) else Color(0x55060C16),
                                        border = BorderStroke(1.dp, if (sel) LiquidGlassColors.WgPrimary else Color.White.copy(alpha = 0.14f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = m.labelVi,
                                                color = if (sel) LiquidGlassColors.WgGlow else LiquidGlassColors.TextSecondary,
                                                fontSize = 13.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Thông báo phiên (3 kênh gọn, Đầy đủ / Siêu gọn)
            item(key = "notifications") {
                GlassCard(cornerRadius = 22.dp, accentColor = LiquidGlassColors.DnsPrimary) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = LiquidGlassColors.DnsPrimary, modifier = Modifier.size(20.dp))
                            Text("Thông báo phiên", color = LiquidGlassColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (!state.hasNotifPermission) {
                            GlassActionButton(
                                text = "Cấp quyền thông báo VPN",
                                accentColor = LiquidGlassColors.WarningAmber,
                                onClick = onRequestNotifPermission,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        GlassSegmentedPill(
                            labels = listOf("Đầy đủ", "Siêu gọn"),
                            selectedIndex = if (state.prefs.notifShowLiveStats) 0 else 1,
                            accentForIndex = { LiquidGlassColors.DnsPrimary },
                            onSelect = { onToggleNotifLiveStats(it == 0) },
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        ToggleSettingRow(
                            title = "Cảnh báo sự cố & hẹn giờ",
                            subtitle = "Private DNS, Captive Portal, mất mạng",
                            checked = state.prefs.notifAlertsEnabled,
                            testTag = "toggle_notif_alerts",
                            onCheckedChange = onToggleNotifAlerts
                        )
                        ToggleSettingRow(
                            title = "Cảnh báo Lừa đảo / Cá cược",
                            subtitle = "Tối đa 1 lần/phút (không báo QC)",
                            checked = state.prefs.notifDangerousAlertsEnabled,
                            testTag = "toggle_notif_dangerous",
                            onCheckedChange = onToggleNotifDangerous
                        )
                        TextButton(onClick = onOpenNotificationSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Mở cài đặt thông báo hệ thống", color = LiquidGlassColors.DnsPrimary, fontSize = 13.sp)
                        }
                    }
                }
            }

            // 4. Miễn trừ pin OEM & Private DNS
            item(key = "battery_private_dns") {
                val pDnsLabel = when {
                    state.privateDns.isStrictMode -> "ĐANG ÉP (${state.privateDns.systemPrivateDnsHost}) — nên tắt"
                    state.privateDns.isAutoMode -> "Tự động (bình thường)"
                    else -> "Đã tắt (tốt)"
                }
                val pDnsColor = when {
                    state.privateDns.isStrictMode -> LiquidGlassColors.WarningAmber
                    state.privateDns.isAutoMode -> LiquidGlassColors.InfoCyan
                    else -> LiquidGlassColors.DnsPrimary
                }
                GlassCard(cornerRadius = 22.dp, accentColor = LiquidGlassColors.GamePrimary) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.BatterySaver, contentDescription = null, tint = LiquidGlassColors.GamePrimary, modifier = Modifier.size(20.dp))
                            Text("Miễn trừ pin OEM & Private DNS", color = LiquidGlassColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = "Private DNS: $pDnsLabel",
                            color = pDnsColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Tối ưu pin: ${state.batteryStatusLabel}",
                            color = LiquidGlassColors.TextSecondary,
                            fontSize = 13.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            GlassActionButton(
                                text = "Private DNS",
                                accentColor = if (state.privateDns.isStrictMode) LiquidGlassColors.WarningAmber else LiquidGlassColors.DnsPrimary,
                                onClick = onOpenPrivateDnsSettings,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_private_dns"
                            )
                            GlassActionButton(
                                text = "Miễn trừ pin",
                                accentColor = LiquidGlassColors.GamePrimary,
                                onClick = onOpenBatteryOptimization,
                                modifier = Modifier.weight(1f),
                                testTag = "settings_battery_opt"
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            GlassActionButton(text = "Tự khởi chạy", onClick = onOpenOemAutoStart, modifier = Modifier.weight(1f))
                            GlassActionButton(text = "Không làm phiền", onClick = onOpenDndSettings, modifier = Modifier.weight(1f))
                        }
                        TextButton(onClick = onRequestAddQsTile, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Thêm nút bật nhanh vào thanh kéo xuống", color = LiquidGlassColors.DnsPrimary, fontSize = 13.sp)
                        }
                    }
                }
            }

            // 5. CLOSED-BY-DEFAULT ACCORDION: Tùy chọn nâng cao
            item(key = "acc_advanced_all") {
                GlassCollapsibleCard(
                    title = "Tùy chọn nâng cao",
                    subtitle = "Nhật ký RAM, Kiểm tra rò rỉ / Đua DNS, Sao lưu JSON, Giới thiệu & SHA-256",
                    expanded = advancedExpanded,
                    accentColor = LiquidGlassColors.InfoCyan,
                    testTag = "settings_acc_advanced",
                    onToggle = {
                        advancedExpanded = !advancedExpanded
                        if (advancedExpanded) onRefreshHealth()
                    }
                ) {
                    // Nhật ký DNS trên RAM (mặc định TẮT)
                    ToggleSettingRow(
                        title = "Nhật ký DNS trên RAM",
                        subtitle = "Mặc định TẮT · Tự xóa khi tắt VPN",
                        checked = state.prefs.dnsLogEnabled,
                        accentColor = LiquidGlassColors.InfoCyan,
                        testTag = "settings_toggle_dns_log",
                        onCheckedChange = onToggleDnsLogEnabled
                    )
                    GlassActionButton(
                        text = "Mở Nhật ký DNS (${state.dnsLogEntries.size})",
                        icon = Icons.Rounded.Dns,
                        accentColor = LiquidGlassColors.InfoCyan,
                        onClick = { showDnsLogDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "btn_open_dns_log"
                    )

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    // Kiểm tra rò rỉ / Đua DNS / Đo mạng
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GlassActionButton(
                            text = if (state.isCheckingLeak) "Đang kiểm..." else "Kiểm tra rò DNS",
                            accentColor = LiquidGlassColors.InfoCyan,
                            isLoading = state.isCheckingLeak,
                            onClick = onCheckLeak,
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionButton(
                            text = if (state.runtime.isRacingDns) "Đang đua..." else "Đua DNS",
                            icon = Icons.Rounded.Speed,
                            accentColor = LiquidGlassColors.DnsPrimary,
                            isLoading = state.runtime.isRacingDns,
                            onClick = onRaceDnsNow,
                            modifier = Modifier.weight(1f),
                            testTag = "btn_race_dns"
                        )
                    }
                    state.runtime.lastDnsRaceSummary?.let {
                        Text(it, color = LiquidGlassColors.TextSecondary, fontSize = 13.sp)
                    }
                    state.dnsLeakResult?.let { leak ->
                        Text(
                            text = leak.summaryVi,
                            color = if (leak.ipv6LeakDetected) LiquidGlassColors.WarningAmber else LiquidGlassColors.DnsPrimary,
                            fontSize = 13.sp
                        )
                    }
                    GlassActionButton(
                        text = if (state.runtime.isMeasuringNetwork) "Đang đo mạng..." else "Đo mạng đa tầng",
                        isLoading = state.runtime.isMeasuringNetwork,
                        onClick = onMeasureNetwork,
                        modifier = Modifier.fillMaxWidth()
                    )
                    state.runtime.networkQuality?.let { nq ->
                        if (nq.verdictVi.isNotBlank()) {
                            Text(
                                text = "${nq.verdictVi} (${nq.avgLatencyMs ?: "--"} ms · loss ${nq.packetLossPercent}%)",
                                style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)),
                                color = LiquidGlassColors.TextSecondary
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    ToggleSettingRow(
                        title = "Chống rò rỉ DNS IPv6 (AAAA)",
                        subtitle = "Trả NODATA cho AAAA tránh treo mạng IPv4",
                        checked = state.prefs.blockIpv6DnsLeak,
                        testTag = "toggle_block_ipv6_leak",
                        onCheckedChange = onToggleBlockIpv6Leak
                    )
                    ToggleSettingRow(
                        title = "Fail-Closed nghiêm ngặt",
                        subtitle = "Không hạ về UDP/53 khi DoH/DoT lỗi",
                        checked = state.prefs.strictFailClosed,
                        testTag = "toggle_fail_closed",
                        onCheckedChange = onToggleStrictFailClosed
                    )

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    // Sao lưu JSON & Khẩn cấp: Ngắt VPN
                    Text("Sao lưu JSON & Khẩn cấp", color = LiquidGlassColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GlassActionButton(text = "Xóa cache DNS", onClick = onClearDnsCacheOnly, modifier = Modifier.weight(1f))
                        GlassActionButton(text = "Xóa Blocklist", onClick = onClearBlocklistCacheOnly, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GlassActionButton(
                            text = "Đặt lại quy tắc",
                            accentColor = LiquidGlassColors.ErrorCoral,
                            onClick = { confirmResetAction = Triple("Xóa quy tắc riêng?", "Xóa toàn bộ Cho phép / Luôn chặn.", onResetCustomRules) },
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionButton(
                            text = "Đặt lại DNS",
                            accentColor = LiquidGlassColors.ErrorCoral,
                            onClick = { confirmResetAction = Triple("Đặt lại DNS?", "Khôi phục DNS và giao thức mặc định.", onResetDnsProtocol) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    GlassActionButton(
                        text = "Ngắt VPN khẩn cấp & xóa cache",
                        accentColor = LiquidGlassColors.ErrorCoral,
                        onClick = onEmergencyStopAndClear,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "btn_emergency_stop"
                    )

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    // Giới thiệu & SHA-256 chữ ký APK
                    Text("Giới thiệu & Chữ ký APK", color = LiquidGlassColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "LDP VPN v${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE}) · WireGuard ${AppHealthHelper.WIREGUARD_LIB_VERSION}",
                        color = LiquidGlassColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    state.appHealth?.let { h ->
                        Text(
                            text = "Dữ liệu: ${AppHealthHelper.formatBytes(h.filesDirBytes)} · Cache: ${AppHealthHelper.formatBytes(h.cacheDirBytes)} · Blocklist: ${AppHealthHelper.formatBytes(h.blocklistDiskBytes)}",
                            style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)),
                            color = LiquidGlassColors.TextMuted
                        )
                    }
                    GlassCard(
                        cornerRadius = 14.dp,
                        fillColor = Color(0x66060C16),
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Text("SHA-256 chữ ký APK:", color = LiquidGlassColors.TextMuted, fontSize = 13.sp)
                        Text(
                            text = apkSha256,
                            style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)),
                            color = LiquidGlassColors.TextSecondary,
                            lineHeight = 18.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GlassActionButton(text = "Xuất báo cáo .txt", onClick = onExportDiagnosticReport, modifier = Modifier.weight(1f))
                        GlassActionButton(text = "Giấy phép OSS", accentColor = LiquidGlassColors.DnsPrimary, onClick = { showLicenses = true }, modifier = Modifier.weight(1f))
                    }
                    TextButton(
                        onClick = { confirmResetAction = Triple("Xóa lịch sử?", "Xóa lịch sử chẩn đoán & thống kê đã lưu.", onResetHistoryStats) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Xóa lịch sử chẩn đoán", color = LiquidGlassColors.TextMuted, fontSize = 13.sp)
                    }
                }
            }
        }
    }

    if (showDnsLogDialog) {
        DnsLogDialog(
            enabled = state.prefs.dnsLogEnabled,
            capacity = state.prefs.dnsLogCapacity,
            entries = state.dnsLogEntries,
            topBlocked = state.dnsTopBlocked,
            topQueried = state.dnsTopQueried,
            onDialogOpenChanged = onDnsLogDialogOpenChanged,
            onToggleEnabled = onToggleDnsLogEnabled,
            onSelectCapacity = onSelectDnsLogCapacity,
            onExportTxt = onExportDnsLogTxt,
            onExportCsv = onExportDnsLogCsv,
            onClear = onClearDnsLog,
            onQuickAllow = onQuickAllowDomain,
            onQuickBlock = onQuickBlockDomain,
            onDismiss = { showDnsLogDialog = false }
        )
    }

    if (showWgEditor) {
        WireGuardProfileEditorDialog(
            existing = editingWgProfile,
            onDismiss = { showWgEditor = false; editingWgProfile = null },
            onSave = { name, region, cfg -> onSaveWgProfile(editingWgProfile?.id, name, region, cfg) }
        )
    }

    confirmResetAction?.let { (title, message, action) ->
        AlertDialog(
            onDismissRequest = { confirmResetAction = null },
            containerColor = Color(0xF00E1626),
            title = { Text(title, color = LiquidGlassColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text(message, color = LiquidGlassColors.TextSecondary, fontSize = 14.sp) },
            confirmButton = {
                GlassActionButton(
                    text = "Xác nhận",
                    filled = true,
                    accentColor = LiquidGlassColors.ErrorCoral,
                    onClick = { action(); confirmResetAction = null }
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmResetAction = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Hủy", color = LiquidGlassColors.TextSecondary, fontSize = 14.sp)
                }
            }
        )
    }

    state.backupPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onDismissBackupPreview,
            containerColor = Color(0xF00E1626),
            title = { Text("Khôi phục sao lưu JSON?", color = LiquidGlassColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "Schema v${preview.payload.schemaVersion}\n• ${preview.payload.customWhitelist.size} cho phép / ${preview.payload.customBlacklist.size} luôn chặn\n• ${preview.payload.focusSchedules.size} khung giờ tập trung",
                    color = LiquidGlassColors.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                GlassActionButton(
                    text = "Khôi phục",
                    filled = true,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    onClick = onConfirmBackupImport
                )
            },
            dismissButton = {
                TextButton(onClick = onDismissBackupPreview, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Hủy", color = LiquidGlassColors.TextSecondary, fontSize = 14.sp)
                }
            }
        )
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            containerColor = Color(0xF00E1626),
            title = { Text("Giấy phép mã nguồn mở", color = LiquidGlassColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "• WireGuard Android Tunnel (Apache 2.0)\n• OkHttp (Apache 2.0)\n• Kotlin Coroutines & AndroidX (Apache 2.0)\n• Jetpack Compose Material 3 (Apache 2.0)",
                    color = LiquidGlassColors.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Đóng", color = LiquidGlassColors.DnsPrimary, fontSize = 14.sp)
                }
            }
        )
    }
}
