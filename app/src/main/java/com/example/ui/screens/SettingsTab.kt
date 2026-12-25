package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.system.AppHealthHelper
import com.example.system.OemBatteryHelper
import com.example.system.PinLockManager
import com.example.ui.theme.AccentDns
import com.example.ui.theme.AccentError
import com.example.ui.theme.AccentGame
import com.example.ui.theme.AccentWireGuard
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MainUiState

private enum class PartialResetAction(val title: String, val message: String) {
    RULES("Xóa quy tắc tên miền riêng?", "Chỉ xóa toàn bộ Luôn cho phép và Luôn chặn. Giữ nguyên DNS, Game và WireGuard."),
    DNS("Đặt lại DNS & giao thức?", "Đưa DNS chính, DNS dự phòng, Fail-Closed và cấu hình Wi-Fi/4G về mặc định."),
    PRESET_SCHEDULES("Đặt lại Preset & khung giờ?", "Đặt lại preset Hàng ngày và xóa toàn bộ khung giờ tập trung."),
    HISTORY_STATS("Xóa lịch sử & thống kê?", "Xóa 10 lần đo chẩn đoán gần nhất và biểu đồ 7/30 ngày.")
}

@Composable
fun SettingsTab(
    state: MainUiState,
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
    onToggleNetworkProfileOverride: (Boolean) -> Unit,
    onSetWifiDnsProfile: (DnsProvider, DnsProtocol) -> Unit,
    onSetCellularDnsProfile: (DnsProvider, DnsProtocol) -> Unit,
    onSetupPin: (String) -> String?,
    onDisablePin: (String) -> PinLockManager.VerifyOutcome,
    onRequestAddQsTile: () -> Unit,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onConfirmBackupImport: () -> Unit,
    onDismissBackupPreview: () -> Unit,
    onResetCustomRules: () -> Unit,
    onResetDnsProtocol: () -> Unit,
    onResetPresetSchedules: () -> Unit,
    onResetHistoryStats: () -> Unit,
    onClearDnsCacheOnly: () -> Unit,
    onClearBlocklistCacheOnly: () -> Unit,
    onRefreshHealth: () -> Unit,
    onExportDiagnosticReport: () -> Unit,
    onEmergencyStopAndClear: () -> Unit
) {
    val oemGuide = remember { OemBatteryHelper.getGuide(isVi = true) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showPinDisableDialog by remember { mutableStateOf(false) }
    var pendingReset by remember { mutableStateOf<PartialResetAction?>(null) }
    var showOssLicenses by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Cài đặt",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }

            // Card 1: Giao thức, Fail-Closed & Wi-Fi / 4G tự động
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Dns, contentDescription = "Giao thức và ổn định mạng", tint = AccentDns, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Giao thức & Ổn định mạng", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = "DNS: ${state.prefs.dnsProvider.label} • ${state.prefs.dnsProtocol.shortLabel} • " +
                                (if (state.prefs.blockIpv6DnsLeak) "Chặn AAAA bật" else "Chặn AAAA tắt"),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        ToggleSettingRow(
                            title = "Fail-Closed nghiêm ngặt",
                            subtitle = "Khi chọn DoH/DoT, KHÔNG tự hạ xuống UDP/53 thường nếu lỗi (chỉ thử máy chủ dự phòng mã hóa)",
                            checked = state.prefs.strictFailClosed,
                            testTag = "toggle_strict_fail_closed",
                            onCheckedChange = onToggleStrictFailClosed
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow(
                            title = "Tách cấu hình DNS riêng Wi-Fi / 4G-5G",
                            subtitle = "Tự áp dụng máy chủ & giao thức phù hợp khi đổi mạng (không cần quyền Vị trí/SSID)",
                            checked = state.prefs.networkProfileOverrideEnabled,
                            testTag = "toggle_network_profile_override",
                            onCheckedChange = onToggleNetworkProfileOverride
                        )
                        if (state.prefs.networkProfileOverrideEnabled) {
                            NetworkOverrideSection(
                                title = "Wi-Fi",
                                provider = state.prefs.wifiDnsProvider,
                                protocol = state.prefs.wifiDnsProtocol,
                                onChange = onSetWifiDnsProfile
                            )
                            NetworkOverrideSection(
                                title = "Di động (4G/5G)",
                                provider = state.prefs.cellularDnsProvider,
                                protocol = state.prefs.cellularDnsProtocol,
                                onChange = onSetCellularDnsProfile
                            )
                        }
                        HorizontalDivider(color = SubtleBorderNavy)
                        val pdnsLabel = when {
                            !state.privateDns.isSupported -> "Private DNS hệ thống: Không hỗ trợ trên Android dưới 9"
                            state.privateDns.systemPrivateDnsActive ->
                                "Private DNS hệ thống: ĐANG BẬT (${state.privateDns.systemPrivateDnsHost.ifBlank { "Tự động" }})"
                            else -> "Private DNS hệ thống: Đang tắt (Tốt cho bộ lọc DNS)"
                        }
                        Text(
                            text = pdnsLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.privateDns.systemPrivateDnsActive) AccentGame else AccentDns
                        )
                        OutlinedButton(
                            onClick = onOpenPrivateDnsSettings,
                            border = BorderStroke(1.dp, if (state.privateDns.systemPrivateDnsActive) AccentGame.copy(alpha = 0.65f) else SubtleBorderNavy),
                            modifier = Modifier.height(48.dp).testTag("open_private_dns_button")
                        ) {
                            Icon(Icons.Outlined.SettingsEthernet, contentDescription = "Mở cài đặt mạng", tint = if (state.privateDns.systemPrivateDnsActive) AccentGame else TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mở cài đặt mạng / DNS", color = if (state.privateDns.systemPrivateDnsActive) AccentGame else TextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Card 2: Khóa PIN cục bộ bảo vệ cấu hình lọc
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Lock, contentDescription = "Khóa PIN bảo vệ", tint = if (state.isPinEnabled) AccentDns else TextSecondary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Khóa PIN bảo vệ cài đặt lọc", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = if (state.isPinEnabled) "Đang BẬT (SHA-256 + salt ngẫu nhiên). Cần nhập PIN khi sửa bộ lọc, quy tắc, Blocklist, SafeSearch, khung giờ hoặc tắt Family."
                            else "Đang TẮT. Có thể đặt PIN 4–6 số cục bộ để khóa trẻ em/người khác sửa bộ lọc.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showPinSetupDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentDns.copy(alpha = 0.16f), contentColor = AccentDns),
                                border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("setup_pin_button")
                            ) {
                                Text(if (state.isPinEnabled) "Đổi PIN" else "Đặt PIN", fontSize = 12.sp)
                            }
                            if (state.isPinEnabled) {
                                OutlinedButton(
                                    onClick = { showPinDisableDialog = true },
                                    border = BorderStroke(1.dp, AccentError.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("disable_pin_button")
                                ) {
                                    Text("Tắt PIN", color = Color(0xFFFCA5A5), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Card 3: Thông báo
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Notifications, contentDescription = "Thông báo", tint = AccentWireGuard, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Thông báo", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Text(
                                text = if (state.hasNotifPermission) "Quyền thông báo (Android 13+): Đã cấp"
                                else "Quyền thông báo (Android 13+): Chưa cấp (VPN vẫn chạy bình thường)",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.hasNotifPermission) AccentDns else AccentGame
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.hasNotifPermission) {
                                Button(
                                    onClick = onRequestNotifPermission,
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentDns.copy(alpha = 0.18f), contentColor = AccentDns),
                                    border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.65f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("grant_notif_permission_button")
                                ) { Text("Cấp quyền", fontSize = 12.sp, maxLines = 1) }
                            }
                            OutlinedButton(
                                onClick = onOpenNotificationSettings,
                                border = BorderStroke(1.dp, SubtleBorderNavy),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("open_notif_settings_button")
                            ) { Text("Kênh thông báo", color = TextPrimary, fontSize = 12.sp, maxLines = 1) }
                        }
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow("Hiện số liệu trực tiếp trên thông báo VPN", "Kênh im lặng, riêng tư trên màn khóa", state.prefs.notifShowLiveStats, "toggle_notif_live_stats", onToggleNotifLiveStats)
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow("Cảnh báo sự cố & hẹn giờ", "Private DNS, Captive Portal, mất kết nối >18s", state.prefs.notifAlertsEnabled, "toggle_notif_alerts", onToggleNotifAlerts)
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow("Cảnh báo gộp khi chặn Lừa đảo / Cá cược", "Mặc định tắt • Tối đa 1 lần/phút (không báo QC)", state.prefs.notifDangerousAlertsEnabled, "toggle_notif_dangerous", onToggleNotifDangerous)
                    }
                }
            }

            // Card 4: Lối tắt hệ thống
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Lối tắt hệ thống", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(
                            onClick = onRequestAddQsTile,
                            border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_qs_tile_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.AddToHomeScreen, contentDescription = "Thêm ô nhanh", tint = AccentDns, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Thêm ô vào thanh thông báo (Quick Tile)", color = AccentDns, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenDndSettings, border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.weight(1f).height(48.dp).testTag("open_dnd_button")) {
                                Icon(Icons.Outlined.DoNotDisturbOn, contentDescription = "Không làm phiền", tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Không làm phiền", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = onOpenPrivateDnsSettings, border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.weight(1f).height(48.dp).testTag("open_network_shortcut_button")) {
                                Icon(Icons.Outlined.SettingsEthernet, contentDescription = "Mạng / DNS", tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mạng / DNS", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Card 5: Sức khỏe ứng dụng & Báo cáo chẩn đoán ẩn danh
            item {
                val health = state.appHealth
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.HealthAndSafety, contentDescription = "Sức khỏe ứng dụng", tint = AccentDns, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sức khỏe ứng dụng", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton(onClick = onRefreshHealth, modifier = Modifier.height(48.dp)) {
                                Text("Làm mới", color = AccentDns, fontSize = 12.sp)
                            }
                        }
                        if (health != null) {
                            Text("RAM thực tế: JVM ${health.jvmUsedMb} MB • Native ${health.nativeHeapMb} MB", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            Text("Dung lượng: Dữ liệu ${AppHealthHelper.formatBytes(health.filesDirBytes)} • Cache ${AppHealthHelper.formatBytes(health.cacheDirBytes)} • Blocklist ${AppHealthHelper.formatBytes(health.blocklistDiskBytes)}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text("Cache DNS: ${health.dnsCacheEntries} mục • NetworkCallback: ${if (health.networkCallbackActive) "Hoạt động" else "Chờ"} • WireGuard ${health.wireGuardVersion}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onClearDnsCacheOnly, border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.weight(1f).height(48.dp).testTag("clear_dns_cache_only_button")) {
                                Text("Xóa cache DNS", color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = onClearBlocklistCacheOnly, border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.weight(1f).height(48.dp).testTag("clear_blocklist_cache_only_button")) {
                                Text("Xóa Blocklist", color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = onExportDiagnosticReport,
                            border = BorderStroke(1.dp, AccentWireGuard.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_diag_report_button")
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = "Xuất báo cáo chẩn đoán", tint = AccentWireGuard, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Xuất báo cáo chẩn đoán ẩn danh (.txt)", color = AccentWireGuard, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // Card 6: Pin, Sao lưu v2, Đặt lại từng phần & Thông tin
            item {
                val context = LocalContext.current
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.BatteryAlert, contentDescription = "Pin và chạy nền", tint = if (state.isIgnoringBattery) AccentDns else AccentGame, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pin, Sao lưu v2 & Đặt lại (${oemGuide.vendorName})", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(state.batteryStatusLabel.ifBlank { OemBatteryHelper.batteryStatusLabelVi(context) }, style = MaterialTheme.typography.bodySmall, color = if (state.isIgnoringBattery) AccentDns else AccentGame)
                        Text(oemGuide.batteryStep, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text(oemGuide.autoStartStep, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text(OemBatteryHelper.ALWAYS_ON_VPN_NOTE_VI, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenBatteryOptimization, border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.55f)), modifier = Modifier.weight(1f).height(48.dp).testTag("open_battery_button")) {
                                Text("Cài đặt pin", color = AccentDns, fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = onOpenOemAutoStart, border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.weight(1f).height(48.dp).testTag("open_autostart_button")) {
                                Text("Tự khởi chạy", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                            }
                        }

                        HorizontalDivider(color = SubtleBorderNavy)
                        Text("Sao lưu JSON v2 (tương thích v1 • KHÔNG chứa khóa bí mật hay PIN)", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onExportBackupJson, border = BorderStroke(1.dp, AccentWireGuard.copy(alpha = 0.6f)), modifier = Modifier.weight(1f).height(48.dp).testTag("export_backup_json_button")) {
                                Icon(Icons.Outlined.Upload, contentDescription = "Xuất JSON", tint = AccentWireGuard, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Xuất JSON", color = AccentWireGuard, fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = onImportBackupJson, border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.weight(1f).height(48.dp).testTag("import_backup_json_button")) {
                                Icon(Icons.Outlined.Download, contentDescription = "Nhập JSON", tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Nhập JSON", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                            }
                        }

                        HorizontalDivider(color = SubtleBorderNavy)
                        Text("Đặt lại từng phần (xác nhận 2 bước)", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { pendingReset = PartialResetAction.RULES }, border = BorderStroke(1.dp, AccentError.copy(alpha = 0.45f)), contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("reset_rules_button")) {
                                Text("Quy tắc", color = Color(0xFFFCA5A5), fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = { pendingReset = PartialResetAction.DNS }, border = BorderStroke(1.dp, AccentError.copy(alpha = 0.45f)), contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("reset_dns_button")) {
                                Text("DNS/Giao thức", color = Color(0xFFFCA5A5), fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { pendingReset = PartialResetAction.PRESET_SCHEDULES }, border = BorderStroke(1.dp, AccentError.copy(alpha = 0.45f)), contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("reset_preset_button")) {
                                Text("Preset & Lịch", color = Color(0xFFFCA5A5), fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = { pendingReset = PartialResetAction.HISTORY_STATS }, border = BorderStroke(1.dp, AccentError.copy(alpha = 0.45f)), contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("reset_history_button")) {
                                Text("Lịch sử/Thống kê", color = Color(0xFFFCA5A5), fontSize = 11.sp, maxLines = 1)
                            }
                        }

                        HorizontalDivider(color = SubtleBorderNavy)
                        Button(
                            onClick = onEmergencyStopAndClear,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentError.copy(alpha = 0.18f), contentColor = Color(0xFFFCA5A5)),
                            border = BorderStroke(1.dp, AccentError.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_emergency_stop_button")
                        ) {
                            Icon(Icons.Outlined.PowerSettingsNew, contentDescription = "Ngắt VPN khẩn cấp", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Khẩn cấp: Ngắt VPN & Xóa sạch cache", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        HorizontalDivider(color = SubtleBorderNavy)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.Info, contentDescription = "Thông tin phiên bản", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "LDP VPN ${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.testTag("app_version_text")
                                )
                            }
                            TextButton(onClick = { showOssLicenses = true }, modifier = Modifier.height(48.dp)) {
                                Text("Giấy phép OSS", color = AccentDns, fontSize = 11.sp)
                            }
                        }
                        state.appHealth?.apkCertSha256?.let { sha ->
                            Text("Chứng chỉ APK SHA-256: $sha", style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = "Không quảng cáo • Không tự cập nhật • Không ghi lịch sử tên miền xuống máy • Không dùng quyền CAMERA / QUERY_ALL_PACKAGES.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (showPinSetupDialog) {
        PinPromptDialog(
            title = if (state.isPinEnabled) "Đổi mã PIN bảo vệ" else "Đặt mã PIN bảo vệ",
            isSetupMode = true,
            onSetup = onSetupPin,
            onSuccess = { showPinSetupDialog = false },
            onDismiss = { showPinSetupDialog = false }
        )
    }

    if (showPinDisableDialog) {
        PinPromptDialog(
            title = "Nhập PIN hiện tại để tắt",
            onVerify = onDisablePin,
            onSuccess = { showPinDisableDialog = false },
            onDismiss = { showPinDisableDialog = false }
        )
    }

    pendingReset?.let { action ->
        ConfirmDestructiveDialog(
            title = action.title,
            message = action.message,
            confirmLabel = "Xác nhận xóa",
            onConfirm = {
                when (action) {
                    PartialResetAction.RULES -> onResetCustomRules()
                    PartialResetAction.DNS -> onResetDnsProtocol()
                    PartialResetAction.PRESET_SCHEDULES -> onResetPresetSchedules()
                    PartialResetAction.HISTORY_STATS -> onResetHistoryStats()
                }
            },
            onDismiss = { pendingReset = null }
        )
    }

    if (showOssLicenses) {
        AlertDialog(
            onDismissRequest = { showOssLicenses = false },
            containerColor = DeepSlateSurface,
            title = { Text("Giấy phép mã nguồn mở", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• WireGuard Android Tunnel (1.0.20250531) — Apache-2.0", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text("• OkHttp / Okio — Apache-2.0", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text("• AndroidX Jetpack Compose & DataStore — Apache-2.0", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text("• Kotlin Coroutines — Apache-2.0", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = { showOssLicenses = false }, modifier = Modifier.height(48.dp)) {
                    Text("Đóng", color = AccentDns)
                }
            }
        )
    }

    state.backupPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onDismissBackupPreview,
            containerColor = DeepSlateSurface,
            title = { Text("Xác nhận khôi phục sao lưu", color = TextPrimary) },
            text = { Text(preview.summaryVi, style = MaterialTheme.typography.bodySmall, color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = onConfirmBackupImport, modifier = Modifier.height(48.dp).testTag("confirm_backup_import_button")) {
                    Text("Khôi phục", color = AccentDns, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissBackupPreview, modifier = Modifier.height(48.dp)) {
                    Text("Hủy", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun NetworkOverrideSection(
    title: String,
    provider: DnsProvider,
    protocol: DnsProtocol,
    onChange: (DnsProvider, DnsProtocol) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$title: ${provider.label} • ${protocol.shortLabel}", style = MaterialTheme.typography.labelSmall, color = AccentDns)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(DnsProvider.ADGUARD_FAMILY, DnsProvider.CLOUDFLARE, DnsProvider.QUAD9, DnsProvider.ADGUARD).forEach { p ->
                val sel = p == provider
                Surface(
                    color = if (sel) AccentDns.copy(alpha = 0.16f) else ElevatedNavySurface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (sel) AccentDns else SubtleBorderNavy),
                    modifier = Modifier.height(48.dp).clickable { onChange(p, protocol) }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(p.label.substringBefore(' '), fontSize = 11.sp, color = if (sel) AccentDns else TextPrimary, maxLines = 1)
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DnsProtocol.entries.forEach { pr ->
                val sel = pr == protocol
                Surface(
                    color = if (sel) AccentWireGuard.copy(alpha = 0.16f) else ElevatedNavySurface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (sel) AccentWireGuard else SubtleBorderNavy),
                    modifier = Modifier.weight(1f).height(48.dp).clickable { onChange(provider, pr) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(pr.shortLabel, fontSize = 11.sp, color = if (sel) AccentWireGuard else TextSecondary, maxLines = 1)
                    }
                }
            }
        }
    }
}
