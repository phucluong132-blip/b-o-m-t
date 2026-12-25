package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.VpnMode
import com.example.ui.screens.GameAndFiltersTab
import com.example.ui.screens.OnboardingDialog
import com.example.ui.screens.SettingsTab
import com.example.ui.screens.VpnHomeTab
import com.example.ui.theme.AegisGuardTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.modeAccentColor
import com.example.ui.viewmodel.AegisViewModel
import com.example.vpn.LdpNotificationHelper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

private data class NavTabItem(
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

private val MAIN_TABS = listOf(
    NavTabItem("VPN & Tốc độ", Icons.Outlined.Home, "nav_tab_home"),
    NavTabItem("Game & Lọc", Icons.Outlined.Shield, "nav_tab_filters"),
    NavTabItem("Cài đặt", Icons.Outlined.Settings, "nav_tab_settings")
)

class MainActivity : ComponentActivity() {

    private var pendingShortcutAction by mutableStateOf<String?>(null)
    private var openDnsLogSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashView -> splashView.remove() }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        handleIncomingIntent(intent)
        setContent {
            AegisGuardTheme(themeMode = AppThemeMode.DARK) {
                LdpMainShell(
                    pendingShortcutAction = pendingShortcutAction,
                    onConsumeShortcutAction = { pendingShortcutAction = null },
                    openDnsLogSignal = openDnsLogSignal
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as? AegisApplication)?.wireGuardTunnelManager?.isUiForeground = true
    }

    override fun onStop() {
        (application as? AegisApplication)?.wireGuardTunnelManager?.isUiForeground = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        (application as? AegisApplication)?.refreshSystemVpnState()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(LdpNotificationHelper.EXTRA_OPEN_DNS_LOG, false)) {
            openDnsLogSignal++
            intent.removeExtra(LdpNotificationHelper.EXTRA_OPEN_DNS_LOG)
        }
        intent.getStringExtra(LdpNotificationHelper.EXTRA_SHORTCUT_ACTION)?.let { action ->
            pendingShortcutAction = action
            intent.removeExtra(LdpNotificationHelper.EXTRA_SHORTCUT_ACTION)
        }
    }
}

@Composable
private fun LdpMainShell(
    pendingShortcutAction: String?,
    onConsumeShortcutAction: () -> Unit,
    openDnsLogSignal: Int,
    vm: AegisViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by vm.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var pendingExportRulesAllowlist by remember { mutableStateOf(true) }
    var onboardingDismissedInMemory by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val vpnPrepareLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) vm.toggleVpn()
        else vm.notifyMessage("Đã hủy cấp quyền VPN — giữ nguyên mạng gốc.")
    }

    val notifPermissionOnConnectLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        vm.refreshSystemChecks()
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare != null) vpnPrepareLauncher.launch(prepare) else vm.toggleVpn()
    }

    val notifPermissionOnlyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.refreshSystemChecks()
        vm.notifyMessage(if (granted) "Đã cấp quyền thông báo." else "Từ chối thông báo — VPN vẫn hoạt động bình thường.")
    }

    val wgFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
                }.orEmpty()
                val displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "WireGuard.conf" } ?: "WireGuard.conf"
                vm.importWgFromFile(displayName, text)
            }.onFailure { vm.notifyMessage("Không thể đọc tệp .conf đã chọn.") }
        }
    }

    val whitelistPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
                }.orEmpty()
                vm.importDomainsIntoList(text, isWhitelist = true)
            }
        }
    }

    val blacklistPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
                }.orEmpty()
                vm.importDomainsIntoList(text, isWhitelist = false)
            }
        }
    }

    fun writeUriText(uri: android.net.Uri?, content: String, okMsg: String, errMsg: String) {
        if (uri == null) return
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                OutputStreamWriter(out, StandardCharsets.UTF_8).use { it.write(content) }
            }
            vm.notifyMessage(okMsg)
        }.onFailure { vm.notifyMessage(errMsg) }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        writeUriText(uri, vm.exportBackupJson(), "Đã xuất sao lưu JSON v2 (không chứa khóa bí mật hay PIN).", "Không thể xuất tệp sao lưu JSON.")
    }

    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
                }.orEmpty()
                vm.previewBackupImport(text)
            }.onFailure { vm.notifyMessage("Không thể đọc tệp sao lưu JSON.") }
        }
    }

    val exportCustomRulesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        writeUriText(uri, vm.exportCustomRulesText(pendingExportRulesAllowlist), "Đã xuất danh sách quy tắc tên miền (.txt).", "Không thể xuất tệp quy tắc.")
    }

    val exportDnsLogTxtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        writeUriText(uri, vm.exportDnsLog(csv = false), "Đã xuất nhật ký DNS phiên hiện tại (.txt).", "Không thể xuất nhật ký DNS.")
    }

    val exportDnsLogCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        writeUriText(uri, vm.exportDnsLog(csv = true), "Đã xuất nhật ký DNS phiên hiện tại (.csv).", "Không thể xuất nhật ký DNS.")
    }

    val exportDiagReportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        writeUriText(uri, vm.buildAnonymousDiagnosticReport(), "Đã xuất báo cáo chẩn đoán ẩn danh (.txt).", "Không thể xuất báo cáo chẩn đoán.")
    }

    LaunchedEffect(Unit) { vm.refreshSystemVpnState() }
    LaunchedEffect(openDnsLogSignal) { if (openDnsLogSignal > 0) selectedTab = 0 }

    LaunchedEffect(pendingShortcutAction) {
        val action = pendingShortcutAction ?: return@LaunchedEffect
        onConsumeShortcutAction()
        selectedTab = 0
        when (action) {
            LdpNotificationHelper.SHORTCUT_START_DNS -> {
                val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
                if (prepare != null) vpnPrepareLauncher.launch(prepare) else vm.startModeFromShortcut(VpnMode.DNS_FILTER)
            }
            LdpNotificationHelper.SHORTCUT_START_GAME_FOCUS -> {
                val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
                if (prepare != null) vpnPrepareLauncher.launch(prepare)
                else if (state.prefs.vpnBypassApps.isEmpty()) {
                    selectedTab = 1
                    vm.notifyMessage("Hãy chọn ít nhất 1 game/ứng dụng bỏ qua trước khi bật Tập trung Game.")
                } else vm.startModeFromShortcut(VpnMode.GAME_FOCUS)
            }
            LdpNotificationHelper.SHORTCUT_MEASURE_NETWORK -> vm.measureNetworkNow()
        }
    }

    LaunchedEffect(state.messageBanner) {
        val msg = state.messageBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearBanner()
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 2) vm.refreshSystemChecks()
        else if (selectedTab == 0) vm.refreshSystemVpnState()
    }

    fun onTogglePowerClick() {
        if (state.runtime.isActive) { vm.toggleVpn(); return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted) { notifPermissionOnConnectLauncher.launch(Manifest.permission.POST_NOTIFICATIONS); return }
        }
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare != null) vpnPrepareLauncher.launch(prepare) else vm.toggleVpn()
    }

    val navAccent = modeAccentColor(state.runtime.activeMode ?: state.prefs.vpnMode, isDark = true)

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = Color(0xFF0A0D12), tonalElevation = 0.dp) {
                        MAIN_TABS.forEachIndexed { index, item ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = navAccent, selectedTextColor = navAccent,
                                    indicatorColor = navAccent.copy(alpha = 0.14f),
                                    unselectedIconColor = TextSecondary, unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = Color(0xFF0A0D12)) {
                        MAIN_TABS.forEachIndexed { index, item ->
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = navAccent, selectedTextColor = navAccent,
                                    indicatorColor = navAccent.copy(alpha = 0.14f),
                                    unselectedIconColor = TextSecondary, unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> VpnHomeTab(
                        state = state,
                        openDnsLogSignal = openDnsLogSignal,
                        onTogglePower = ::onTogglePowerClick,
                        onEmergencyStop = vm::emergencyStopVpn,
                        onOpenSystemVpnSettings = vm::openSystemVpnSettings,
                        onOpenPrivateDnsSettings = vm::openPrivateDnsSettings,
                        onOpenVpnSettingsDirect = vm::openVpnSettingsDirect,
                        onSelectMode = vm::selectMode,
                        onApplyQuickPreset = vm::applyQuickPreset,
                        onPauseDns = vm::pauseDns,
                        onResumeDns = vm::resumeDnsNow,
                        onSelectDnsProvider = vm::selectDnsProvider,
                        onSelectSecondaryDns = vm::selectSecondaryDnsProvider,
                        onSelectCustomDns = vm::selectCustomDns,
                        onSaveCustomDns = vm::saveCustomDnsEntry,
                        onDeleteCustomDns = vm::deleteCustomDnsEntry,
                        onToggleDnsRace = vm::setDnsRaceEnabled,
                        onRaceDnsNow = vm::raceDnsNow,
                        onSelectDnsProtocol = vm::setDnsProtocol,
                        onToggleBlockIpv6Leak = vm::setBlockIpv6DnsLeak,
                        onMeasureNetwork = vm::measureNetworkNow,
                        onCancelDiagnostics = vm::cancelDiagnostics,
                        onTraceDomain = vm::traceDomain,
                        onCheckLeak = vm::checkDnsLeakNow,
                        onStartLivePing = vm::startLivePing,
                        onStopLivePing = vm::stopLivePing,
                        onRefreshDailyStats = vm::refreshDailyStats,
                        onToggleDnsLogEnabled = vm::setDnsLogEnabled,
                        onSelectDnsLogCapacity = vm::setDnsLogCapacity,
                        onExportDnsLogTxt = { exportDnsLogTxtLauncher.launch("ldp-dns-log.txt") },
                        onExportDnsLogCsv = { exportDnsLogCsvLauncher.launch("ldp-dns-log.csv") },
                        onDnsLogDialogOpenChanged = vm::setDnsLogDialogOpen,
                        onClearDnsLog = vm::clearDnsLog,
                        onQuickAllowDomain = { vm.addCustomAllowRule(it) },
                        onQuickBlockDomain = { vm.addCustomBlockRule(it) },
                        onSelectGameFocusDuration = vm::setGameFocusDuration,
                        onImportWgFile = { wgFilePicker.launch(arrayOf("*/*")) },
                        onSaveWgProfile = vm::saveWgProfile,
                        onSelectWgProfile = vm::selectWgProfile,
                        onDuplicateWgProfile = vm::duplicateWgProfile,
                        onDeleteWgProfile = vm::deleteWgProfile,
                        onQuickProbeWg = vm::quickProbeWgProfile,
                        onReconnectWg = vm::reconnectWireGuard,
                        onToggleWgFilterDns = vm::setWgForceFilterDns,
                        onSelectWgFilterDns = vm::setWgFilterDnsProvider,
                        onToggleWgKeepAlive = vm::setWgKeepAlive25s,
                        onSelectWgMtu = vm::setWgMtuMode,
                        onDismissCaptiveHint = {
                            (context.applicationContext as? AegisApplication)?.vpnStateHolder?.setCaptivePortalDetected(false)
                        }
                    )
                    1 -> GameAndFiltersTab(
                        state = state,
                        onApplyHighSecurity = vm::applyHighSecurityPreset,
                        onVerifyPin = vm::verifyPin,
                        onToggleAds = vm::setBlockAds,
                        onToggleGambling = vm::setBlockGambling,
                        onToggleAdult = vm::setBlockAdult,
                        onTogglePiracy = vm::setBlockPiracy,
                        onTogglePhishing = vm::setBlockPhishing,
                        onToggleSafeSearch = vm::setSafeSearchEnabled,
                        onToggleAntiRebinding = vm::setAntiRebindingEnabled,
                        onAddAllowRule = vm::addCustomAllowRule,
                        onRemoveAllowRule = vm::removeCustomAllowRule,
                        onAddBlockRule = vm::addCustomBlockRule,
                        onRemoveBlockRule = vm::removeCustomBlockRule,
                        onClearCustomRuleError = vm::clearCustomRuleError,
                        onApplyBulkPaste = vm::applyBulkPasteRules,
                        onExportCustomRulesTxt = { allow ->
                            pendingExportRulesAllowlist = allow
                            exportCustomRulesLauncher.launch(if (allow) "ldp-allowlist.txt" else "ldp-blocklist.txt")
                        },
                        onImportWhitelistTxt = { whitelistPicker.launch(arrayOf("text/plain", "*/*")) },
                        onImportBlacklistTxt = { blacklistPicker.launch(arrayOf("text/plain", "*/*")) },
                        onAddBlocklistSource = vm::addBlocklistSource,
                        onToggleBlocklistSource = vm::toggleBlocklistSource,
                        onRemoveBlocklistSource = vm::removeBlocklistSource,
                        onUpdateBlocklistsNow = vm::updateBlocklistsNow,
                        onClearBlocklistCache = vm::clearBlocklistCache,
                        onSaveFocusSchedule = vm::saveFocusSchedule,
                        onToggleFocusSchedule = vm::toggleFocusSchedule,
                        onDeleteFocusSchedule = vm::deleteFocusSchedule,
                        onToggleBypassApp = vm::toggleVpnBypassApp,
                        onClearBypassApps = vm::clearVpnBypassApps,
                        onCheckSplitApp = vm::checkSplitTunnelApp,
                        onCheckSplitTarget = vm::checkSplitTunnelTarget,
                        onClearSplitVerdict = vm::clearSplitTunnelVerdict,
                        onUpsertGameProfile = vm::upsertGameProfile,
                        onRemoveGameProfile = vm::removeGameProfile,
                        onLaunchGame = vm::launchGameWithProfile
                    )
                    else -> SettingsTab(
                        state = state,
                        onOpenPrivateDnsSettings = vm::openPrivateDnsSettings,
                        onOpenDndSettings = vm::openDndSettings,
                        onOpenBatteryOptimization = vm::openBatteryOptimization,
                        onOpenOemAutoStart = vm::openOemAutoStart,
                        onRequestNotifPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionOnlyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onOpenNotificationSettings = vm::openNotificationSettings,
                        onToggleNotifLiveStats = vm::setNotifShowLiveStats,
                        onToggleNotifAlerts = vm::setNotifAlertsEnabled,
                        onToggleNotifDangerous = vm::setNotifDangerousAlertsEnabled,
                        onToggleStrictFailClosed = vm::setStrictFailClosed,
                        onToggleNetworkProfileOverride = vm::setNetworkProfileOverrideEnabled,
                        onSetWifiDnsProfile = vm::setWifiDnsProfile,
                        onSetCellularDnsProfile = vm::setCellularDnsProfile,
                        onSetupPin = vm::setupPin,
                        onDisablePin = vm::disablePin,
                        onRequestAddQsTile = { vm.requestAddQsTile(context) },
                        onExportBackupJson = { exportBackupLauncher.launch("ldp-vpn-backup-v2.json") },
                        onImportBackupJson = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        onConfirmBackupImport = vm::confirmBackupImport,
                        onDismissBackupPreview = vm::dismissBackupPreview,
                        onResetCustomRules = vm::resetCustomRulesOnly,
                        onResetDnsProtocol = vm::resetDnsAndProtocolOnly,
                        onResetPresetSchedules = vm::resetPresetAndSchedulesOnly,
                        onResetHistoryStats = vm::resetHistoryAndStatsOnly,
                        onClearDnsCacheOnly = vm::clearDnsCacheOnly,
                        onClearBlocklistCacheOnly = vm::clearBlocklistCache,
                        onRefreshHealth = vm::refreshAppHealth,
                        onExportDiagnosticReport = { exportDiagReportLauncher.launch("ldp-vpn-diagnostic.txt") },
                        onEmergencyStopAndClear = vm::emergencyStopVpn
                    )
                }
            }
        }
    }

    if (!state.prefs.onboardingDone && !onboardingDismissedInMemory) {
        OnboardingDialog(
            onComplete = { preset ->
                onboardingDismissedInMemory = true
                vm.completeOnboarding(preset)
            }
        )
    }
}
