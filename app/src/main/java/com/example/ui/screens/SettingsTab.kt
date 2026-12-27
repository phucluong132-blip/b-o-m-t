package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.preferences.WireGuardProfile
import com.example.system.AppHealthHelper
import com.example.system.UpdateCheckResult
import com.example.ui.components.FLOATING_TAB_BAR_CLEARANCE
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCompactSwitch
import com.example.ui.components.GlassHeaderBar
import com.example.ui.components.GlassInsetDivider
import com.example.ui.components.GlassInsetGroup
import com.example.ui.components.GlassMenuRow
import com.example.ui.components.GlassSectionHeader
import com.example.ui.components.LiquidGlassDialog
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.viewmodel.MainUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SettingsSheetType {
    DNS_PROTOCOL,
    WIREGUARD,
    NOTIFICATIONS,
    BATTERY_OEM,
    PRIVATE_DNS,
    NETWORK_TOOLS,
    BACKUP_RESET,
    APP_HEALTH,
    APP_UPDATE,
    ABOUT_APK
}

@Composable
fun SettingsTab(
    state: MainUiState,
    actions: SettingsTabActions
) {
    val context = LocalContext.current
    var activeSheet by remember { mutableStateOf<SettingsSheetType?>(null) }
    var showWgEditor by remember { mutableStateOf(false) }
    var editingWgProfile by remember { mutableStateOf<WireGuardProfile?>(null) }
    var showDnsLogDialog by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var confirmResetAction by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var showEmergencyConfirm by remember { mutableStateOf(false) }
    var apkSha256 by remember { mutableStateOf("Đang đọc...") }
    LaunchedEffect(Unit) {
        apkSha256 = withContext(Dispatchers.IO) { AppHealthHelper.readInstalledApkSha256(context) }
    }

    val activeDnsShort = remember(state.prefs.activeCustomDnsId, state.prefs.dnsProvider, state.customDnsEntries) {
        state.prefs.activeCustomDnsId?.let { id ->
            state.customDnsEntries.firstOrNull { it.id == id }?.label
        } ?: state.prefs.dnsProvider.label.substringBefore(' ')
    }
    val privateDnsShort = when {
        state.privateDns.isStrictMode -> "Strict"
        state.privateDns.isAutoMode -> "Tự động"
        else -> "Tắt"
    }
    val privateDnsColor = when {
        state.privateDns.isStrictMode -> LiquidGlassColors.WarningAmber
        state.privateDns.isAutoMode -> LiquidGlassColors.InfoCyan
        else -> LiquidGlassColors.DnsPrimary
    }
    val batteryShort = if (state.batteryStatusLabel.contains("miễn", ignoreCase = true) ||
        state.batteryStatusLabel.contains("đạt", ignoreCase = true) ||
        state.batteryStatusLabel.contains("không bị", ignoreCase = true)
    ) "Đạt" else "Cần kiểm tra"

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8 }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            GlassHeaderBar(
                isScrolled = isScrolled,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp)
            ) {
                Text(
                    text = "Cài đặt",
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = FLOATING_TAB_BAR_CLEARANCE + navBarBottom
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {

            // Group 1: KẾT NỐI & CHẾ ĐỘ
            item(key = "group_connection") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GlassSectionHeader("Kết nối & chế độ")
                    GlassInsetGroup {
                        GlassMenuRow(
                            title = "DNS & Giao thức",
                            value = "${state.prefs.dnsProtocol.shortLabel} · $activeDnsShort",
                            icon = Icons.Rounded.Dns,
                            iconTint = LiquidGlassColors.DnsPrimary,
                            testTag = "settings_menu_dns",
                            onClick = { activeSheet = SettingsSheetType.DNS_PROTOCOL }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Cấu hình WireGuard",
                            value = "${state.wgProfiles.profiles.size} hồ sơ",
                            icon = Icons.Rounded.VpnKey,
                            iconTint = LiquidGlassColors.WgPrimary,
                            testTag = "settings_menu_wg",
                            onClick = { activeSheet = SettingsSheetType.WIREGUARD }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Tập trung Game",
                            value = "${state.prefs.vpnBypassApps.size} app bỏ qua",
                            icon = Icons.Rounded.SportsEsports,
                            iconTint = LiquidGlassColors.GamePrimary,
                            testTag = "settings_menu_game",
                            onClick = actions.onOpenBypassApps
                        )
                    }
                }
            }

            // Group 2: THÔNG BÁO & CẢM GIÁC
            item(key = "group_notifications") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GlassSectionHeader("Thông báo & cảm giác")
                    GlassInsetGroup {
                        GlassMenuRow(
                            title = "Thông báo & Kênh cảnh báo",
                            value = if (state.prefs.notifShowLiveStats) "Đầy đủ" else "Siêu gọn",
                            icon = Icons.Rounded.Notifications,
                            iconTint = LiquidGlassColors.DnsPrimary,
                            testTag = "settings_menu_notifications",
                            onClick = { activeSheet = SettingsSheetType.NOTIFICATIONS }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Phản hồi rung (Haptic)",
                            icon = Icons.Rounded.Vibration,
                            iconTint = LiquidGlassColors.InfoCyan,
                            showChevron = false,
                            testTag = "settings_toggle_haptic",
                            onClick = { actions.onToggleHaptic(!state.prefs.hapticEnabled) },
                            trailing = {
                                GlassCompactSwitch(
                                    checked = state.prefs.hapticEnabled,
                                    accentColor = LiquidGlassColors.DnsPrimary,
                                    hapticEnabled = true,
                                    contentDescriptionText = "Phản hồi rung",
                                    onCheckedChange = actions.onToggleHaptic
                                )
                            }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Hiệu ứng lỏng",
                            value = state.prefs.liquidEffectLevel.shortLabel,
                            icon = Icons.Rounded.ToggleOn,
                            iconTint = LiquidGlassColors.InfoCyan,
                            testTag = "settings_menu_liquid_effect",
                            onClick = { activeSheet = SettingsSheetType.NOTIFICATIONS }
                        )
                    }
                }
            }

            // Group 3: HỆ THỐNG & ỔN ĐỊNH
            item(key = "group_system") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GlassSectionHeader("Hệ thống & ổn định")
                    GlassInsetGroup {
                        GlassMenuRow(
                            title = "Pin & Chạy nền (OEM)",
                            value = batteryShort,
                            valueColor = if (batteryShort == "Đạt") LiquidGlassColors.DnsPrimary else LiquidGlassColors.WarningAmber,
                            icon = Icons.Rounded.BatterySaver,
                            iconTint = LiquidGlassColors.GamePrimary,
                            testTag = "settings_menu_battery",
                            onClick = { activeSheet = SettingsSheetType.BATTERY_OEM }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Private DNS & Mạng",
                            value = privateDnsShort,
                            valueColor = privateDnsColor,
                            icon = Icons.Rounded.Security,
                            iconTint = privateDnsColor,
                            testTag = "settings_menu_private_dns",
                            onClick = { activeSheet = SettingsSheetType.PRIVATE_DNS }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Ô cài đặt nhanh (Tile)",
                            icon = Icons.Rounded.ToggleOn,
                            iconTint = LiquidGlassColors.InfoCyan,
                            testTag = "settings_menu_qs_tile",
                            onClick = actions.onRequestAddQsTile
                        )
                    }
                }
            }

            // Group 4: CÔNG CỤ & DỮ LIỆU
            item(key = "group_tools") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GlassSectionHeader("Công cụ & dữ liệu")
                    GlassInsetGroup {
                        val logStatus = if (!state.prefs.dnsLogEnabled) "Đang tắt" else "${state.dnsLogEntries.size} dòng"
                        GlassMenuRow(
                            title = "Nhật ký DNS (RAM)",
                            value = logStatus,
                            icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                            iconTint = LiquidGlassColors.InfoCyan,
                            testTag = "btn_open_dns_log",
                            onClick = { showDnsLogDialog = true }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Đua DNS & Kiểm tra rò rỉ",
                            icon = Icons.Rounded.Speed,
                            iconTint = LiquidGlassColors.DnsPrimary,
                            testTag = "settings_menu_tools",
                            onClick = { activeSheet = SettingsSheetType.NETWORK_TOOLS }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Sao lưu & Khôi phục JSON",
                            icon = Icons.Rounded.Save,
                            iconTint = LiquidGlassColors.DnsGlow,
                            testTag = "settings_menu_backup",
                            onClick = { activeSheet = SettingsSheetType.BACKUP_RESET }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Sức khỏe app & Báo cáo lỗi",
                            icon = Icons.Rounded.HealthAndSafety,
                            iconTint = LiquidGlassColors.GamePrimary,
                            testTag = "settings_menu_health",
                            onClick = {
                                actions.onRefreshHealth()
                                activeSheet = SettingsSheetType.APP_HEALTH
                            }
                        )
                        GlassInsetDivider()
                        val hasUpdateAvailable = state.cachedUpdateAvailable != null ||
                            state.updateCheckResult is UpdateCheckResult.UpdateAvailable
                        GlassMenuRow(
                            title = "Kiểm tra cập nhật",
                            value = if (hasUpdateAvailable) "Có bản mới" else "v${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE})",
                            valueColor = if (hasUpdateAvailable) LiquidGlassColors.DnsPrimary else LiquidGlassColors.TextSecondary,
                            icon = Icons.Rounded.SystemUpdate,
                            iconTint = if (hasUpdateAvailable) LiquidGlassColors.DnsPrimary else LiquidGlassColors.InfoCyan,
                            testTag = "settings_menu_update",
                            trailing = if (hasUpdateAvailable) {
                                {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(LiquidGlassColors.DnsPrimary, CircleShape)
                                        )
                                        Text(
                                            text = "Có bản mới",
                                            color = LiquidGlassColors.DnsPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            } else null,
                            onClick = { activeSheet = SettingsSheetType.APP_UPDATE }
                        )
                        GlassInsetDivider()
                        GlassMenuRow(
                            title = "Giới thiệu & Chữ ký APK",
                            value = "v${BuildConfig.VERSION_NAME}",
                            icon = Icons.Rounded.Info,
                            iconTint = LiquidGlassColors.TextSecondary,
                            testTag = "settings_menu_about",
                            onClick = { activeSheet = SettingsSheetType.ABOUT_APK }
                        )
                    }
                }
            }

            // Separate refined ruby-tinted liquid glass emergency stop card (2-step confirmation)
            item(key = "emergency_stop_row") {
                GlassInsetGroup(
                    fillColor = LiquidGlassColors.ErrorCoral.copy(alpha = 0.11f),
                    borderColor = LiquidGlassColors.ErrorCoral.copy(alpha = 0.36f),
                    accentColor = LiquidGlassColors.ErrorCoral
                ) {
                    GlassMenuRow(
                        title = "Ngắt khẩn cấp & Xóa cache",
                        icon = Icons.Rounded.Emergency,
                        iconTint = LiquidGlassColors.ErrorCoral,
                        titleColor = Color(0xFFFFC1C1),
                        showChevron = false,
                        testTag = "btn_emergency_stop",
                        onClick = { showEmergencyConfirm = true }
                    )
                }
            }
        }
        }
    }

    // Modal Bottom Sheets
    when (activeSheet) {
        SettingsSheetType.DNS_PROTOCOL -> DnsSettingsSheet(
            state = state,
            onSelectDnsProtocol = actions.onSelectDnsProtocol,
            onSelectDnsProvider = actions.onSelectDnsProvider,
            onSelectSecondaryDns = actions.onSelectSecondaryDns,
            onSelectCustomDns = actions.onSelectCustomDns,
            onSaveCustomDns = actions.onSaveCustomDns,
            onDeleteCustomDns = actions.onDeleteCustomDns,
            onBenchmarkFastestDns = actions.onBenchmarkFastestDns,
            onToggleStrictFailClosed = actions.onToggleStrictFailClosed,
            onToggleBlockIpv6Leak = actions.onToggleBlockIpv6Leak,
            onToggleNetworkOverride = actions.onToggleNetworkOverride,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.WIREGUARD -> WireGuardSettingsSheet(
            state = state,
            onImportWgFile = actions.onImportWgFile,
            onSelectWgProfile = actions.onSelectWgProfile,
            onAddProfile = { editingWgProfile = null; showWgEditor = true },
            onEditProfile = { editingWgProfile = it; showWgEditor = true },
            onDuplicateWgProfile = actions.onDuplicateWgProfile,
            onRenameWgProfile = actions.onRenameWgProfile,
            onExportWgConfig = actions.onExportWgConfig,
            onDeleteWgProfile = actions.onDeleteWgProfile,
            onQuickProbeWg = actions.onQuickProbeWg,
            onToggleWgFilterDns = actions.onToggleWgFilterDns,
            onToggleWgKeepAlive = actions.onToggleWgKeepAlive,
            onToggleWgAutoReconnect = actions.onToggleWgAutoReconnect,
            onSelectWgMtu = actions.onSelectWgMtu,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.NOTIFICATIONS -> NotificationsSettingsSheet(
            state = state,
            onRequestNotifPermission = actions.onRequestNotifPermission,
            onOpenNotificationSettings = actions.onOpenNotificationSettings,
            onToggleNotifLiveStats = actions.onToggleNotifLiveStats,
            onToggleNotifAlerts = actions.onToggleNotifAlerts,
            onToggleNotifDangerous = actions.onToggleNotifDangerous,
            onSelectLiquidEffectLevel = actions.onSelectLiquidEffectLevel,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.BATTERY_OEM -> BatteryOemSheet(
            batteryStatusLabel = state.batteryStatusLabel,
            onOpenBatteryOptimization = actions.onOpenBatteryOptimization,
            onOpenOemAutoStart = actions.onOpenOemAutoStart,
            onOpenDndSettings = actions.onOpenDndSettings,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.PRIVATE_DNS -> PrivateDnsSettingsSheet(
            state = state,
            onOpenPrivateDnsSettings = actions.onOpenPrivateDnsSettings,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.NETWORK_TOOLS -> NetworkToolsSheet(
            state = state,
            onCheckLeak = actions.onCheckLeak,
            onRaceDnsNow = actions.onRaceDnsNow,
            onBenchmarkFastestDns = actions.onBenchmarkFastestDns,
            onMeasureNetwork = actions.onMeasureNetwork,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.BACKUP_RESET -> BackupAndResetSheet(
            onExportBackupJson = actions.onExportBackupJson,
            onImportBackupJson = actions.onImportBackupJson,
            onClearDnsCacheOnly = actions.onClearDnsCacheOnly,
            onClearBlocklistCacheOnly = actions.onClearBlocklistCacheOnly,
            onRequestConfirmReset = { t, m, act -> confirmResetAction = Triple(t, m, act) },
            onResetCustomRules = actions.onResetCustomRules,
            onResetDnsProtocol = actions.onResetDnsProtocol,
            onResetHistoryStats = actions.onResetHistoryStats,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.APP_HEALTH -> AppHealthSheet(
            state = state,
            onExportDiagnosticReport = actions.onExportDiagnosticReport,
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.APP_UPDATE -> AppUpdateSheet(
            isChecking = state.isCheckingUpdate,
            result = state.updateCheckResult,
            downloadState = state.updateDownloadState,
            needsInstallPermission = state.needsInstallPermission,
            lastCheckedMs = state.lastUpdateCheckMs,
            autoCheck24h = state.autoCheckUpdate24h,
            hapticEnabled = state.prefs.hapticEnabled,
            onCheckNow = actions.onCheckForUpdates,
            onDownloadAndInstall = actions.onDownloadAndInstallUpdate,
            onCancelDownload = actions.onCancelUpdateDownload,
            onRetryInstall = actions.onRetryInstallApk,
            onOpenUnknownSources = actions.onOpenUnknownSourcesSettings,
            onOpenBackupJson = { activeSheet = SettingsSheetType.BACKUP_RESET },
            onToggleAutoCheck24h = actions.onToggleAutoCheckUpdate24h,
            onOpenAboutSignatures = { activeSheet = SettingsSheetType.ABOUT_APK },
            onDismiss = { activeSheet = null }
        )
        SettingsSheetType.ABOUT_APK -> AboutApkSheet(
            apkSha256 = apkSha256,
            onOpenLicenses = { showLicenses = true },
            onDismiss = { activeSheet = null }
        )
        null -> Unit
    }

    if (showDnsLogDialog) {
        DnsLogDialog(
            enabled = state.prefs.dnsLogEnabled,
            capacity = state.prefs.dnsLogCapacity,
            entries = state.dnsLogEntries,
            topBlocked = state.dnsTopBlocked,
            topQueried = state.dnsTopQueried,
            onDialogOpenChanged = actions.onDnsLogDialogOpenChanged,
            onToggleEnabled = actions.onToggleDnsLogEnabled,
            onSelectCapacity = actions.onSelectDnsLogCapacity,
            onExportTxt = actions.onExportDnsLogTxt,
            onExportCsv = actions.onExportDnsLogCsv,
            onClear = actions.onClearDnsLog,
            onQuickAllow = actions.onQuickAllowDomain,
            onQuickBlock = actions.onQuickBlockDomain,
            onDismiss = { showDnsLogDialog = false }
        )
    }

    if (showWgEditor) {
        WireGuardProfileEditorDialog(
            existing = editingWgProfile,
            onDismiss = { showWgEditor = false; editingWgProfile = null },
            onSave = { name, region, cfg -> actions.onSaveWgProfile(editingWgProfile?.id, name, region, cfg) }
        )
    }

    if (showEmergencyConfirm) {
        LiquidGlassDialog(
            onDismissRequest = { showEmergencyConfirm = false },
            accentColor = LiquidGlassColors.ErrorCoral,
            title = { Text("Ngắt khẩn cấp & Xóa cache?", color = LiquidGlassColors.ErrorCoral, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Thao tác này sẽ ngắt ngay mọi đường hầm VPN (DNS / Game / WireGuard), hủy hẹn giờ và xóa bộ nhớ đệm DNS trên RAM.",
                    color = LiquidGlassColors.TextSecondary,
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                GlassActionButton(
                    text = "Ngắt ngay",
                    filled = true,
                    accentColor = LiquidGlassColors.ErrorCoral,
                    onClick = {
                        showEmergencyConfirm = false
                        actions.onEmergencyStopAndClear()
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showEmergencyConfirm = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Hủy", color = LiquidGlassColors.TextSecondary, fontSize = 14.sp)
                }
            }
        )
    }

    confirmResetAction?.let { (title, message, action) ->
        LiquidGlassDialog(
            onDismissRequest = { confirmResetAction = null },
            accentColor = LiquidGlassColors.ErrorCoral,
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
        LiquidGlassDialog(
            onDismissRequest = actions.onDismissBackupPreview,
            accentColor = LiquidGlassColors.DnsPrimary,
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
                    onClick = actions.onConfirmBackupImport
                )
            },
            dismissButton = {
                TextButton(onClick = actions.onDismissBackupPreview, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Hủy", color = LiquidGlassColors.TextSecondary, fontSize = 14.sp)
                }
            }
        )
    }

    if (showLicenses) {
        LiquidGlassDialog(
            onDismissRequest = { showLicenses = false },
            accentColor = LiquidGlassColors.DnsPrimary,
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
