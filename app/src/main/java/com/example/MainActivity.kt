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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.VpnMode
import com.example.ui.components.AmbientLiquidBackdrop
import com.example.ui.components.FloatingNavItem
import com.example.ui.components.LiquidGlassLensTabBar
import com.example.ui.components.LiquidPhysics
import com.example.ui.components.LocalGlassAccentColor
import com.example.ui.components.LocalGlassSecondaryColor
import com.example.ui.components.LocalLiquidEffectLevel
import com.example.ui.components.LocalLiquidMotionAllowed
import com.example.ui.components.rememberLiquidMotionActive
import com.example.ui.screens.FilterTabActions
import com.example.ui.screens.GameAndFiltersTab
import com.example.ui.screens.HomeTabActions
import com.example.ui.screens.OnboardingDialog
import com.example.ui.screens.SettingsTab
import com.example.ui.screens.SettingsTabActions
import com.example.ui.screens.VpnHomeTab
import com.example.ui.theme.AegisGuardTheme
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.resolveGlassPalette
import com.example.ui.viewmodel.AegisViewModel
import com.example.vpn.LdpNotificationHelper
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

private val MAIN_TABS = listOf(
    FloatingNavItem("Trang chủ", Icons.Rounded.Home, "nav_tab_home"),
    FloatingNavItem("Lọc & App", Icons.Rounded.Shield, "nav_tab_filters"),
    FloatingNavItem("Cài đặt", Icons.Rounded.Settings, "nav_tab_settings")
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
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { MAIN_TABS.size })
    val navScope = rememberCoroutineScope()
    val selectedTab = pagerState.currentPage
    fun navigateToTab(index: Int) {
        val target = index.coerceIn(0, MAIN_TABS.lastIndex)
        navScope.launch {
            if (state.isReducedMotion) pagerState.scrollToPage(target)
            else pagerState.animateScrollToPage(target, animationSpec = LiquidPhysics.springSpec())
        }
    }
    var openAppsSubTabSignal by rememberSaveable { mutableIntStateOf(0) }
    var pendingExportRulesAllowlist by rememberSaveable { mutableStateOf(true) }
    var pendingExportWgProfileId by rememberSaveable { mutableStateOf<String?>(null) }
    var onboardingDismissedInMemory by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.onResumeCheckPendingInstall()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

    fun readBoundedUtf8(uri: android.net.Uri, maxBytes: Int): String {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Không mở được tệp đã chọn.")
        stream.use { input ->
            val buf = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IllegalArgumentException("Tệp vượt quá giới hạn ${maxBytes / 1024} KB.")
                }
                out.write(buf, 0, n)
            }
            return out.toString(StandardCharsets.UTF_8.name())
        }
    }

    val wgFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = readBoundedUtf8(uri, maxBytes = 512 * 1024)
                val displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "WireGuard.conf" } ?: "WireGuard.conf"
                vm.importWgFromFile(displayName, text)
            }.onFailure { err -> vm.notifyMessage(err.message ?: "Không thể đọc tệp .conf đã chọn.") }
        }
    }

    val whitelistPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = readBoundedUtf8(uri, maxBytes = 2 * 1024 * 1024)
                vm.importDomainsIntoList(text, isWhitelist = true)
            }.onFailure { err -> vm.notifyMessage(err.message ?: "Không thể đọc tệp danh sách cho phép (.txt).") }
        }
    }

    val blacklistPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = readBoundedUtf8(uri, maxBytes = 2 * 1024 * 1024)
                vm.importDomainsIntoList(text, isWhitelist = false)
            }.onFailure { err -> vm.notifyMessage(err.message ?: "Không thể đọc tệp danh sách chặn (.txt).") }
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
                val text = readBoundedUtf8(uri, maxBytes = 2 * 1024 * 1024)
                vm.previewBackupImport(text)
            }.onFailure { err -> vm.notifyMessage(err.message ?: "Không thể đọc tệp sao lưu JSON.") }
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

    val exportWgConfigLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val profileId = pendingExportWgProfileId
        pendingExportWgProfileId = null
        if (uri != null && profileId != null) {
            val content = vm.getExportWgConfigText(profileId)
            if (content != null) {
                writeUriText(uri, content, "Đã xuất tệp WireGuard (.conf).", "Không thể xuất tệp WireGuard.")
            } else {
                vm.notifyMessage("Không tìm thấy hồ sơ WireGuard để xuất.")
            }
        }
    }

    LaunchedEffect(Unit) { vm.refreshSystemVpnState() }
    LaunchedEffect(openDnsLogSignal) { if (openDnsLogSignal > 0) navigateToTab(0) }
    LaunchedEffect(state.openBypassAppsSignal) {
        if (state.openBypassAppsSignal > 0) {
            navigateToTab(1)
            openAppsSubTabSignal++
        }
    }

    LaunchedEffect(pendingShortcutAction) {
        val action = pendingShortcutAction ?: return@LaunchedEffect
        onConsumeShortcutAction()
        navigateToTab(0)
        when (action) {
            LdpNotificationHelper.SHORTCUT_START_DNS -> {
                val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
                if (prepare != null) vpnPrepareLauncher.launch(prepare) else vm.startModeFromShortcut(VpnMode.DNS_FILTER)
            }
            LdpNotificationHelper.SHORTCUT_START_GAME_FOCUS -> {
                val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
                if (prepare != null) vpnPrepareLauncher.launch(prepare)
                else if (state.prefs.vpnBypassApps.isEmpty()) {
                    navigateToTab(1)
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
        if (vm.uiState.value.runtime.isActive) { vm.toggleVpn(); return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted) { notifPermissionOnConnectLauncher.launch(Manifest.permission.POST_NOTIFICATIONS); return }
        }
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare != null) vpnPrepareLauncher.launch(prepare) else vm.toggleVpn()
    }

    val homeActions = remember(vm, context) {
        HomeTabActions(
            onTogglePower = ::onTogglePowerClick,
            onEmergencyStop = vm::emergencyStopVpn,
            onOpenSystemVpnSettings = vm::openSystemVpnSettings,
            onOpenPrivateDnsSettings = vm::openPrivateDnsSettings,
            onOpenVpnSettingsDirect = vm::openVpnSettingsDirect,
            onSelectMode = vm::selectMode,
            onPauseDns = vm::pauseDns,
            onResumeDns = vm::resumeDnsNow,
            onExtendGameFocus30m = vm::extendGameFocus30m,
            onPauseGame5m = vm::pauseGameFocus5m,
            onResumeGameNow = vm::resumeGameFocusNow,
            onSelectDnsProvider = vm::selectDnsProvider,
            onSelectCustomDns = vm::selectCustomDns,
            onSaveCustomDns = vm::saveCustomDnsEntry,
            onDeleteCustomDns = vm::deleteCustomDnsEntry,
            onSelectDnsProtocol = vm::setDnsProtocol,
            onToggleDnsLogEnabled = vm::setDnsLogEnabled,
            onSelectDnsLogCapacity = vm::setDnsLogCapacity,
            onExportDnsLogTxt = { exportDnsLogTxtLauncher.launch("ldp-dns-log.txt") },
            onExportDnsLogCsv = { exportDnsLogCsvLauncher.launch("ldp-dns-log.csv") },
            onDnsLogDialogOpenChanged = vm::setDnsLogDialogOpen,
            onClearDnsLog = vm::clearDnsLog,
            onQuickAllowDomain = { vm.addCustomAllowRule(it) },
            onQuickBlockDomain = { vm.addCustomBlockRule(it) },
            onImportWgFile = { wgFilePicker.launch(arrayOf("*/*")) },
            onSaveWgProfile = vm::saveWgProfile,
            onSelectWgProfile = vm::selectWgProfile,
            onDuplicateWgProfile = vm::duplicateWgProfile,
            onRenameWgProfile = vm::renameWgProfile,
            onExportWgConfig = { profileId ->
                pendingExportWgProfileId = profileId
                val name = vm.uiState.value.wgProfiles.profiles.firstOrNull { it.id == profileId }?.name
                    ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    ?.ifBlank { "wireguard" } ?: "wireguard"
                exportWgConfigLauncher.launch("$name.conf")
            },
            onDeleteWgProfile = vm::deleteWgProfile,
            onQuickProbeWg = vm::quickProbeWgProfile,
            onReconnectWg = vm::reconnectWireGuard,
            onDismissCaptiveHint = {
                (context.applicationContext as? AegisApplication)?.vpnStateHolder?.setCaptivePortalDetected(false)
            },
            onRunSelfTest = vm::runDnsSelfTestNow,
            onClearSelfTest = vm::clearDnsSelfTest,
            onOpenBypassApps = {
                navigateToTab(1)
                openAppsSubTabSignal++
            }
        )
    }

    val filterActions = remember(vm) {
        FilterTabActions(
            onEnsureAppsLoaded = vm::ensureInstalledAppsLoaded,
            onToggleAds = vm::setBlockAds,
            onToggleGambling = vm::setBlockGambling,
            onToggleAdult = vm::setBlockAdult,
            onTogglePiracy = vm::setBlockPiracy,
            onTogglePhishing = vm::setBlockPhishing,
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
            onDownloadBigBlocklists = vm::downloadBigBlocklistsNow,
            onClearBlocklistCache = vm::clearBlocklistCache,
            onSelectGameFocusDuration = vm::setGameFocusDuration,
            onSetCustomGameFocusMinutes = vm::setCustomGameFocusMinutes,
            onToggleBypassApp = vm::toggleVpnBypassApp,
            onClearBypassApps = vm::clearVpnBypassApps,
            onUpsertGameProfile = vm::upsertGameProfile,
            onRemoveGameProfile = vm::removeGameProfile,
            onLaunchGame = vm::launchGameWithProfile,
            onRunSelfTest = vm::runDnsSelfTestNow,
            onClearSelfTest = vm::clearDnsSelfTest
        )
    }

    val settingsActions = remember(vm, context) {
        SettingsTabActions(
            onSelectDnsProtocol = vm::setDnsProtocol,
            onSelectDnsProvider = vm::selectDnsProvider,
            onSelectSecondaryDns = vm::selectSecondaryDnsProvider,
            onSelectCustomDns = vm::selectCustomDns,
            onSaveCustomDns = vm::saveCustomDnsEntry,
            onDeleteCustomDns = vm::deleteCustomDnsEntry,
            onToggleNetworkOverride = vm::setNetworkProfileOverrideEnabled,
            onToggleHaptic = vm::setHapticEnabled,
            onSelectLiquidEffectLevel = vm::setLiquidEffectLevel,
            onOpenBypassApps = {
                navigateToTab(1)
                openAppsSubTabSignal++
            },
            onImportWgFile = { wgFilePicker.launch(arrayOf("*/*")) },
            onSaveWgProfile = vm::saveWgProfile,
            onSelectWgProfile = vm::selectWgProfile,
            onBenchmarkFastestDns = vm::benchmarkAndSelectFastestDns,
            onDuplicateWgProfile = vm::duplicateWgProfile,
            onRenameWgProfile = vm::renameWgProfile,
            onExportWgConfig = { profileId ->
                pendingExportWgProfileId = profileId
                val name = vm.uiState.value.wgProfiles.profiles.firstOrNull { it.id == profileId }?.name
                    ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    ?.ifBlank { "wireguard" } ?: "wireguard"
                exportWgConfigLauncher.launch("$name.conf")
            },
            onDeleteWgProfile = vm::deleteWgProfile,
            onQuickProbeWg = vm::quickProbeWgProfile,
            onToggleWgFilterDns = vm::setWgForceFilterDns,
            onToggleWgKeepAlive = vm::setWgKeepAlive25s,
            onToggleWgAutoReconnect = vm::setWgAutoReconnectOnNetworkSwitch,
            onSelectWgMtu = vm::setWgMtuMode,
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
            onToggleDnsLogEnabled = vm::setDnsLogEnabled,
            onSelectDnsLogCapacity = vm::setDnsLogCapacity,
            onExportDnsLogTxt = { exportDnsLogTxtLauncher.launch("ldp-dns-log.txt") },
            onExportDnsLogCsv = { exportDnsLogCsvLauncher.launch("ldp-dns-log.csv") },
            onDnsLogDialogOpenChanged = vm::setDnsLogDialogOpen,
            onClearDnsLog = vm::clearDnsLog,
            onQuickAllowDomain = { vm.addCustomAllowRule(it) },
            onQuickBlockDomain = { vm.addCustomBlockRule(it) },
            onCheckLeak = vm::checkDnsLeakNow,
            onRaceDnsNow = vm::raceDnsNow,
            onMeasureNetwork = vm::measureNetworkNow,
            onToggleBlockIpv6Leak = vm::setBlockIpv6DnsLeak,
            onRequestAddQsTile = { vm.requestAddQsTile(context) },
            onExportBackupJson = { exportBackupLauncher.launch("ldp-vpn-backup-v2.json") },
            onImportBackupJson = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
            onConfirmBackupImport = vm::confirmBackupImport,
            onDismissBackupPreview = vm::dismissBackupPreview,
            onResetCustomRules = vm::resetCustomRulesOnly,
            onResetDnsProtocol = vm::resetDnsAndProtocolOnly,
            onResetHistoryStats = vm::resetHistoryAndStatsOnly,
            onClearDnsCacheOnly = vm::clearDnsCacheOnly,
            onClearBlocklistCacheOnly = vm::clearBlocklistCache,
            onRefreshHealth = vm::refreshAppHealth,
            onExportDiagnosticReport = { exportDiagReportLauncher.launch("ldp-vpn-diagnostic.txt") },
            onCheckForUpdates = { vm.checkForAppUpdates(silent = false) },
            onDownloadAndInstallUpdate = vm::downloadAndInstallUpdate,
            onCancelUpdateDownload = vm::cancelUpdateDownload,
            onRetryInstallApk = vm::retryInstallDownloadedApk,
            onOpenUnknownSourcesSettings = vm::openUnknownSourcesSettings,
            onToggleAutoCheckUpdate24h = vm::setAutoCheckUpdate24h,
            onEmergencyStopAndClear = vm::emergencyStopVpn
        )
    }

    val activeMode = state.runtime.activeMode ?: state.prefs.vpnMode
    val glassPalette = resolveGlassPalette(activeMode, state.runtime.status)
    val navAccent = glassPalette.primary
    val liquidMotionAllowed = rememberLiquidMotionActive(
        isReducedMotion = state.isReducedMotion,
        liquidLevel = state.prefs.liquidEffectLevel
    )

    CompositionLocalProvider(
        LocalLiquidEffectLevel provides state.prefs.liquidEffectLevel,
        LocalLiquidMotionAllowed provides liquidMotionAllowed,
        LocalGlassAccentColor provides glassPalette.primary,
        LocalGlassSecondaryColor provides glassPalette.secondary
    ) {
        AmbientLiquidBackdrop(
            mode = activeMode,
            status = state.runtime.status,
            isReducedMotion = !liquidMotionAllowed
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize().imePadding(),
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(bottom = if (useRail) 12.dp else 80.dp)
                        ) { data ->
                            Snackbar(
                                snackbarData = data,
                                containerColor = LiquidGlassColors.GlassSheet,
                                contentColor = LiquidGlassColors.TextPrimary,
                                actionColor = navAccent
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        Row(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                            if (useRail) {
                                NavigationRail(containerColor = Color(0x480E1B30)) {
                                    MAIN_TABS.forEachIndexed { index, item ->
                                        NavigationRailItem(
                                            selected = selectedTab == index,
                                            onClick = { navigateToTab(index) },
                                            icon = { Icon(item.icon, contentDescription = item.label) },
                                            label = { Text(item.label) },
                                            modifier = Modifier.testTag(item.testTag),
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = navAccent,
                                                selectedTextColor = LiquidGlassColors.TextPrimary,
                                                indicatorColor = navAccent.copy(alpha = 0.20f),
                                                unselectedIconColor = LiquidGlassColors.TextMuted,
                                                unselectedTextColor = LiquidGlassColors.TextMuted
                                            )
                                        )
                                    }
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                beyondViewportPageCount = 1,
                                userScrollEnabled = true,
                                modifier = Modifier.weight(1f)
                            ) { currentTab ->
                                when (currentTab) {
                                    0 -> VpnHomeTab(
                                        state = state,
                                        openDnsLogSignal = openDnsLogSignal,
                                        actions = homeActions
                                    )
                                    1 -> GameAndFiltersTab(
                                        state = state,
                                        openAppsSubTabSignal = openAppsSubTabSignal,
                                        actions = filterActions
                                    )
                                    else -> SettingsTab(
                                        state = state,
                                        actions = settingsActions
                                    )
                                }
                            }
                        }

                        if (!useRail) {
                            // 96dp bottom scroll fade scrim so scrolled rows melt cleanly behind the floating tab bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(96.dp)
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                LiquidGlassColors.CosmicBlack.copy(alpha = 0.52f),
                                                LiquidGlassColors.CosmicBlack.copy(alpha = 0.88f)
                                            )
                                        )
                                    )
                            )
                            LiquidGlassLensTabBar(
                                items = MAIN_TABS,
                                selectedIndex = selectedTab,
                                accentColor = navAccent,
                                hapticEnabled = state.prefs.hapticEnabled,
                                isReducedMotion = !liquidMotionAllowed,
                                externalPositionProvider = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                                onDragPosition = { pos ->
                                    navScope.launch {
                                        val page = pos.roundToInt().coerceIn(0, MAIN_TABS.lastIndex)
                                        val frac = (pos - page).coerceIn(-0.5f, 0.5f)
                                        pagerState.scrollToPage(page, frac)
                                    }
                                },
                                onSelect = { navigateToTab(it) },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    }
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
