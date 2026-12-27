package com.example.ui.viewmodel

import android.Manifest
import android.app.Application
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AegisApplication
import com.example.BuildConfig
import com.example.R
import com.example.data.backup.BackupImportPreview
import com.example.data.backup.LdpBackupManager
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.CustomDnsEntry
import com.example.data.preferences.CustomDnsStore
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.DnsServerTarget
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.QuickPreset
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.example.data.preferences.WireGuardProfilesState
import com.example.system.AppHealthHelper
import com.example.system.AppHealthSnapshot
import com.example.system.DiagnosticReportBuilder
import com.example.system.OemBatteryHelper
import com.example.system.PinLockManager
import com.example.system.PrivateDnsAuditHelper
import com.example.system.PrivateDnsStatusSnapshot
import com.example.system.AppUpdater
import com.example.system.UpdateCheckResult
import com.example.system.UpdateDownloadState
import com.example.system.UpdateReleaseInfo
import com.example.vpn.AegisVpnService
import com.example.vpn.BulkPasteReport
import com.example.vpn.DailyStatEntry
import com.example.vpn.DiagnosticHistoryEntry
import com.example.vpn.DnsLeakAndTraceHelper
import com.example.vpn.DnsLeakCheckResult
import com.example.vpn.DnsLogEntry
import com.example.vpn.DnsSelfTestRunner
import com.example.vpn.DomainCount
import com.example.vpn.DomainFilterEngine
import com.example.vpn.DomainTraceResult
import com.example.vpn.DynamicBlocklistSnapshot
import com.example.vpn.FastDnsProbe
import com.example.vpn.SelfTestReport
import com.example.vpn.FocusSchedule
import com.example.vpn.LdpNotificationHelper
import com.example.vpn.NetworkDiagnostics
import com.example.vpn.SplitTunnelChecker
import com.example.vpn.SplitTunnelVerdict
import com.example.vpn.SystemVpnStateHelper
import com.example.vpn.VeloQuickSettingsTileService
import com.example.vpn.VpnNetworkMonitor
import com.example.vpn.VpnRuntimeState
import com.example.vpn.WireGuardConfigParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppFilterChip(val labelVi: String) {
    ALL("Tất cả"),
    BYPASSED("Đã bỏ qua"),
    GAME("Game"),
    SYSTEM("Hệ thống")
}

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val isProtectedSystem: Boolean = false,
    val isGame: Boolean = false
)

data class FilterListCounts(
    val adsCount: Int = 0,
    val gamblingCount: Int = 0,
    val adultCount: Int = 0,
    val piracyCount: Int = 0,
    val phishingCount: Int = 0
)

data class MainUiState(
    val prefs: AppPreferences = AppPreferences(),
    val wgProfiles: WireGuardProfilesState = WireGuardProfilesState(),
    val runtime: VpnRuntimeState = VpnRuntimeState(),
    val filterCounts: FilterListCounts = FilterListCounts(),
    val installedApps: List<InstalledAppItem> = emptyList(),
    val protectedPackages: Set<String> = emptySet(),
    val isLoadingApps: Boolean = false,
    val showSystemApps: Boolean = false,
    val privateDns: PrivateDnsStatusSnapshot = PrivateDnsStatusSnapshot(),
    val isIgnoringBattery: Boolean = true,
    val batteryStatusLabel: String = "",
    val hasNotifPermission: Boolean = true,
    val dnsLogEntries: List<DnsLogEntry> = emptyList(),
    val dnsTopBlocked: List<DomainCount> = emptyList(),
    val dnsTopQueried: List<DomainCount> = emptyList(),
    val customDnsEntries: List<CustomDnsEntry> = emptyList(),
    val blocklistSnapshot: DynamicBlocklistSnapshot = DynamicBlocklistSnapshot(),
    val isUpdatingBlocklists: Boolean = false,
    val focusSchedules: List<FocusSchedule> = emptyList(),
    val activeFocusNames: List<String> = emptyList(),
    val dailyStats7: List<DailyStatEntry> = emptyList(),
    val dailyStats30: List<DailyStatEntry> = emptyList(),
    val diagnosticHistory: List<DiagnosticHistoryEntry> = emptyList(),
    val isRunningLivePing: Boolean = false,
    val livePingResult: NetworkDiagnostics.LivePingResult? = null,
    val isTracingDomain: Boolean = false,
    val domainTraceResult: DomainTraceResult? = null,
    val isCheckingLeak: Boolean = false,
    val dnsLeakResult: DnsLeakCheckResult? = null,
    val isProbingWg: Boolean = false,
    val wgProbeMessage: String? = null,
    val splitTunnelVerdict: SplitTunnelVerdict? = null,
    val isPinEnabled: Boolean = false,
    val pinLockoutRemainingSec: Int = 0,
    val appHealth: AppHealthSnapshot? = null,
    val isReducedMotion: Boolean = false,
    val customRuleError: String? = null,
    val lastBulkPasteSummary: String? = null,
    val backupPreview: BackupImportPreview? = null,
    val isRunningSelfTest: Boolean = false,
    val dnsSelfTestResult: SelfTestReport? = null,
    val openBypassAppsSignal: Int = 0,
    val openWgEditorSignal: Int = 0,
    val isCheckingUpdate: Boolean = false,
    val updateCheckResult: UpdateCheckResult? = null,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val needsInstallPermission: Boolean = false,
    val cachedUpdateAvailable: UpdateReleaseInfo? = null,
    val autoCheckUpdate24h: Boolean = false,
    val lastUpdateCheckMs: Long = 0L,
    val protocolBenchmarkMs: Map<DnsProvider, Int?> = emptyMap(),
    val isBenchmarkingDnsProtocol: Boolean = false,
    val messageBanner: String? = null
)

class AegisViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AegisApplication
    private val prefsRepo = app.preferencesRepository
    private val wgStore = app.wireGuardProfileStore

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var dnsLogPollingJob: Job? = null
    private var diagnosticsJob: Job? = null
    private var livePingJob: Job? = null
    private var updateDownloadJob: Job? = null
    @Volatile
    private var pendingInstallAfterPermission: Boolean = false
    @Volatile
    private var hasLoadedApps: Boolean = false

    init {
        viewModelScope.launch {
            prefsRepo.preferencesFlow.collectLatest { prefs ->
                _uiState.update { it.copy(prefs = prefs) }
            }
        }
        viewModelScope.launch {
            wgStore.state.collectLatest { profiles ->
                _uiState.update { it.copy(wgProfiles = profiles) }
            }
        }
        viewModelScope.launch {
            app.vpnStateHolder.state.collectLatest { runtime ->
                _uiState.update { it.copy(runtime = runtime) }
            }
        }
        // Async background initialization after Frame 1
        viewModelScope.launch {
            app.domainFilterEngine.loadAssetsIfNeeded(app)
            _uiState.update {
                it.copy(
                    filterCounts = FilterListCounts(
                        adsCount = app.domainFilterEngine.adsCount,
                        gamblingCount = app.domainFilterEngine.gamblingCount,
                        adultCount = app.domainFilterEngine.adultCount,
                        piracyCount = app.domainFilterEngine.piracyCount,
                        phishingCount = app.domainFilterEngine.phishingCount
                    )
                )
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            refreshDot3Stores()
            if (app.appUpdater.shouldRunAutoCheckNow()) {
                checkForAppUpdates(silent = true)
            }
        }
        viewModelScope.launch(Dispatchers.IO) { refreshSystemChecks() }
    }

    private fun refreshDot3Stores() {
        val customDns = app.customDnsStore.loadAll()
        val blSnap = app.dynamicBlocklistManager.getSnapshot()
        val schedules = app.focusScheduleStore.loadAll()
        val activeFocus = app.focusScheduleStore.evaluateNow().activeScheduleNames
        val history = app.diagnosticHistoryStore.loadAll()
        val stats7 = app.dailyStatsStore.getSeries(7)
        val stats30 = app.dailyStatsStore.getSeries(30)
        val pinOn = app.pinLockManager.isPinEnabled()
        val pinLockSec = app.pinLockManager.getLockoutRemainingSec()
        val reducedMotion = AppHealthHelper.isReducedMotionEnabled(app)
        val autoUpdate = app.appUpdater.isAutoCheck24hEnabled()
        val lastCheckMs = app.appUpdater.getLastCheckedMs()
        val cachedUpdate = app.appUpdater.getCachedUpdateIfNewer(
            currentVersionCode = BuildConfig.VERSION_CODE,
            currentVersionName = BuildConfig.VERSION_NAME
        )
        _uiState.update {
            it.copy(
                customDnsEntries = customDns,
                blocklistSnapshot = blSnap,
                focusSchedules = schedules,
                activeFocusNames = activeFocus,
                diagnosticHistory = history,
                dailyStats7 = stats7,
                dailyStats30 = stats30,
                isPinEnabled = pinOn,
                pinLockoutRemainingSec = pinLockSec,
                isReducedMotion = reducedMotion,
                autoCheckUpdate24h = autoUpdate,
                lastUpdateCheckMs = lastCheckMs,
                cachedUpdateAvailable = cachedUpdate,
                updateCheckResult = it.updateCheckResult
                    ?: cachedUpdate?.let { rel -> UpdateCheckResult.UpdateAvailable(rel) }
            )
        }
    }

    fun refreshDailyStats() {
        _uiState.update {
            it.copy(
                dailyStats7 = app.dailyStatsStore.getSeries(7),
                dailyStats30 = app.dailyStatsStore.getSeries(30)
            )
        }
    }

    fun clearDailyStats() {
        app.dailyStatsStore.clear()
        refreshDailyStats()
        setBanner("Đã xóa thống kê lưu lượng 7/30 ngày.")
    }

    fun refreshAppHealth() {
        viewModelScope.launch(Dispatchers.IO) {
            val blSnap = app.dynamicBlocklistManager.getSnapshot()
            val runtime = app.vpnStateHolder.state.value
            val snap = AppHealthHelper.captureSnapshot(
                context = app,
                blocklistDiskBytes = blSnap.totalDiskBytes,
                dnsCacheEntries = runtime.dnsCacheSize,
                networkCallbackActive = runtime.networkCallbackActive
            )
            _uiState.update { it.copy(appHealth = snap, blocklistSnapshot = blSnap) }
        }
    }

    fun setUiForeground(foreground: Boolean) {
        app.wireGuardTunnelManager.isUiForeground = foreground
    }

    fun refreshSystemVpnState() {
        app.refreshSystemVpnState()
        _uiState.update {
            it.copy(
                activeFocusNames = app.focusScheduleStore.evaluateNow().activeScheduleNames,
                isReducedMotion = AppHealthHelper.isReducedMotionEnabled(app)
            )
        }
    }

    fun refreshSystemChecks() {
        viewModelScope.launch(Dispatchers.IO) {
            val pdns = PrivateDnsAuditHelper.evaluateStatus(app)
            val ignoringBattery = OemBatteryHelper.isIgnoringBatteryOptimizations(app)
            val batteryLabel = OemBatteryHelper.batteryStatusLabelVi(app)
            val protectedPkgs = AegisVpnService.collectProtectedSystemPackages(app)
            val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    app,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            app.refreshSystemVpnState()
            app.vpnStateHolder.setPrivateDnsConflict(
                active = pdns.isSupported && pdns.systemPrivateDnsActive,
                host = pdns.systemPrivateDnsHost
            )
            _uiState.update {
                it.copy(
                    privateDns = pdns,
                    isIgnoringBattery = ignoringBattery,
                    batteryStatusLabel = batteryLabel,
                    protectedPackages = protectedPkgs,
                    hasNotifPermission = notifGranted,
                    isPinEnabled = app.pinLockManager.isPinEnabled(),
                    pinLockoutRemainingSec = app.pinLockManager.getLockoutRemainingSec(),
                    isReducedMotion = AppHealthHelper.isReducedMotionEnabled(app)
                )
            }
            refreshAppHealth()
        }
    }

    fun toggleShowSystemApps() {
        _uiState.update { it.copy(showSystemApps = !it.showSystemApps) }
    }

    fun ensureInstalledAppsLoaded() {
        if (hasLoadedApps || _uiState.value.isLoadingApps) return
        loadInstalledApps()
    }

    fun loadInstalledApps() {
        if (_uiState.value.isLoadingApps) return
        _uiState.update { it.copy(isLoadingApps = true) }
        viewModelScope.launch {
            val (protectedPkgs, apps) = withContext(Dispatchers.IO) {
                val protected = AegisVpnService.collectProtectedSystemPackages(app)
                val pm = app.packageManager
                val list = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstalledApplications(0)
                    }
                }.getOrDefault(emptyList())

                val items = list.asSequence()
                    .filter { it.packageName != app.packageName }
                    .map { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }
                            .getOrDefault(info.packageName)
                        val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                            pm.getLaunchIntentForPackage(info.packageName) == null
                        val isGame = isSystemDetectedGame(info)
                        InstalledAppItem(
                            packageName = info.packageName,
                            label = label,
                            isSystemApp = isSys,
                            isProtectedSystem = protected.contains(info.packageName),
                            isGame = isGame
                        )
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
                protected to items
            }
            hasLoadedApps = true
            _uiState.update {
                it.copy(
                    protectedPackages = protectedPkgs,
                    installedApps = apps,
                    isLoadingApps = false
                )
            }
        }
    }

    fun toggleVpn() {
        viewModelScope.launch {
            if (_uiState.value.runtime.isActive) {
                app.stopAllVpn()
            } else {
                val mode = _uiState.value.prefs.vpnMode
                if (mode == VpnMode.GAME_FOCUS && _uiState.value.prefs.vpnBypassApps.isEmpty()) {
                    _uiState.update { it.copy(openBypassAppsSignal = it.openBypassAppsSignal + 1) }
                    setBanner("Chưa chọn game/app nào được bỏ qua. Hãy tích chọn ít nhất 1 ứng dụng rồi bật Tập trung Game.")
                    return@launch
                }
                if (mode == VpnMode.WIREGUARD && _uiState.value.wgProfiles.activeProfile?.configText.isNullOrBlank() && _uiState.value.prefs.wireGuardConfigText.isBlank()) {
                    setBanner("Chưa có cấu hình WireGuard (.conf). Hãy nhập file .conf hoặc dán cấu hình trước.")
                    return@launch
                }
                app.startPreferredVpnMode()
            }
        }
    }

    fun startModeFromShortcut(mode: VpnMode) {
        viewModelScope.launch {
            app.startPreferredVpnMode(overrideMode = mode)
        }
    }

    fun runDnsSelfTestNow() {
        if (_uiState.value.isRunningSelfTest) return
        _uiState.update { it.copy(isRunningSelfTest = true, dnsSelfTestResult = null) }
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                app.domainFilterEngine.loadAssetsIfNeeded(app)
                val prefs = _uiState.value.prefs
                app.domainFilterEngine.updateRules(
                    blockAds = prefs.blockAdsTrackers,
                    blockGambling = prefs.blockGambling,
                    blockAdult = prefs.blockAdultNsfw,
                    blockPiracy = prefs.blockPiracySpam,
                    blockPhishing = prefs.blockPhishingMalware,
                    whitelist = prefs.customWhitelist,
                    blacklist = prefs.customBlacklist
                )
                val focus = app.focusScheduleStore.evaluateNow()
                DnsSelfTestRunner.run(
                    engine = app.domainFilterEngine,
                    receivedDnsPackets = app.vpnStateHolder.state.value.receivedDnsPackets,
                    extraCategories = focus.extraCategories,
                    extraBlockedDomains = focus.extraBlockedDomains
                )
            }
            _uiState.update { it.copy(isRunningSelfTest = false, dnsSelfTestResult = report) }
        }
    }

    fun clearDnsSelfTest() {
        _uiState.update { it.copy(dnsSelfTestResult = null) }
    }

    fun requestOpenBypassApps() {
        _uiState.update { it.copy(openBypassAppsSignal = it.openBypassAppsSignal + 1) }
    }

    fun emergencyStopVpn() {
        viewModelScope.launch {
            app.emergencyStopVpn()
            val stillStuck = SystemVpnStateHelper.isSystemVpnActive(app)
            setBanner(
                if (stillStuck) {
                    "Vẫn phát hiện VPN hệ thống khác đang bật. Hãy mở Cài đặt VPN hệ thống để ngắt."
                } else {
                    "Đã ngắt khẩn cấp VPN và xóa sạch cache DNS."
                }
            )
        }
    }

    fun clearDnsCacheOnly() {
        AegisVpnService.clearCache(app)
        app.vpnStateHolder.setHealthTelemetry(0, _uiState.value.runtime.networkCallbackActive)
        refreshAppHealth()
        setBanner("Đã xóa bộ nhớ đệm DNS (RAM).")
    }

    fun pauseDns(minutes: Int) {
        AegisVpnService.pauseDns(app, minutes)
        setBanner("Đang tạm dừng bộ lọc DNS trong $minutes phút.")
    }

    fun resumeDnsNow() {
        AegisVpnService.resumeDns(app)
        setBanner("Đã bật lại bộ lọc DNS.")
    }

    fun extendGameFocus30m() {
        AegisVpnService.extendGameFocus30m(app)
        setBanner("Đã cộng thêm 30 phút Tập trung Game.")
    }

    fun pauseGameFocus5m() {
        AegisVpnService.pauseGameFocus5m(app)
        setBanner("Tạm nghỉ Tập trung Game 5 phút — tự khóa lại khi hết giờ.")
    }

    fun resumeGameFocusNow() {
        AegisVpnService.resumeGameFocusNow(app)
        setBanner("Đã khóa lại mạng nền cho Tập trung Game.")
    }

    fun reconnectWireGuard() {
        viewModelScope.launch {
            app.reconnectWireGuard()
            setBanner("Đang kết nối lại WireGuard...")
        }
    }

    fun applyHighSecurityPreset() {
        viewModelScope.launch {
            app.applyHighSecurityPreset()
            setBanner("Đã bật Bảo mật cao: AdGuard Family + DoH + đủ 5 nhóm lọc + SafeSearch + chống Rebinding.")
        }
    }

    fun applyQuickPreset(preset: QuickPreset) {
        viewModelScope.launch {
            prefsRepo.applyPreset(preset)
            if (_uiState.value.runtime.isActive && _uiState.value.runtime.activeMode == VpnMode.DNS_FILTER) {
                AegisVpnService.clearCache(app)
            }
            setBanner("Đã áp dụng cấu hình nhanh: ${preset.labelVi} (${preset.subtitleVi}).")
        }
    }

    fun completeOnboarding(preset: QuickPreset?) {
        viewModelScope.launch {
            if (preset != null) {
                prefsRepo.applyPreset(preset)
            }
            prefsRepo.setOnboardingDone(true)
            if (preset != null) {
                setBanner("Sẵn sàng với cấu hình ${preset.labelVi}.")
            }
        }
    }

    fun openSystemVpnSettings() = SystemVpnStateHelper.openSystemVpnSettings(app)
    fun openDndSettings() = SystemVpnStateHelper.openDndSettings(app)
    fun openNotificationSettings() = LdpNotificationHelper.openAppNotificationSettings(app)
    fun openPrivateDnsSettings() = PrivateDnsAuditHelper.openNetworkSettings(app)
    fun openVpnSettingsDirect() = PrivateDnsAuditHelper.openVpnSettings(app)
    fun openBatteryOptimization() = OemBatteryHelper.openBatteryOptimizationSettings(app)
    fun openOemAutoStart() = OemBatteryHelper.openOemAutoStartSettings(app)

    fun requestAddQsTile(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm != null) {
                val component = ComponentName(context, VeloQuickSettingsTileService::class.java)
                val icon = Icon.createWithResource(context, R.drawable.ic_shield_notification)
                runCatching {
                    sbm.requestAddTileService(
                        component,
                        context.getString(R.string.quick_tile_label),
                        icon,
                        ContextCompat.getMainExecutor(context)
                    ) { result ->
                        when (result) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                setBanner("Đã thêm ô LDP VPN vào thanh cài đặt nhanh.")
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                setBanner("Ô LDP VPN đã có sẵn trên thanh cài đặt nhanh.")
                            else ->
                                setBanner("Bạn có thể tự kéo ô LDP VPN từ bảng chỉnh sửa Cài đặt nhanh.")
                        }
                    }
                }.onFailure {
                    setBanner("Không thể mở hộp thoại thêm ô — hãy kéo thủ công từ Cài đặt nhanh.")
                }
                return
            }
        }
        setBanner("Trên Android dưới 13, hãy vuốt thanh thông báo → Sửa → kéo ô LDP VPN lên.")
    }

    fun selectMode(mode: VpnMode) {
        viewModelScope.launch {
            if (mode == VpnMode.GAME_FOCUS && _uiState.value.prefs.vpnBypassApps.isEmpty()) {
                prefsRepo.setVpnMode(mode)
                _uiState.update { it.copy(openBypassAppsSignal = it.openBypassAppsSignal + 1) }
                setBanner("Chưa có ứng dụng bỏ qua — đã mở mục Ứng dụng để bạn tích chọn game.")
                return@launch
            }
            prefsRepo.setVpnMode(mode)
            if (_uiState.value.runtime.isActive) {
                app.startPreferredVpnMode(overrideMode = mode)
            }
        }
    }

    fun selectDnsProvider(provider: DnsProvider) {
        viewModelScope.launch {
            prefsRepo.setDnsProvider(provider)
            if (_uiState.value.runtime.isActive) AegisVpnService.clearCache(app)
        }
    }

    fun selectSecondaryDnsProvider(provider: DnsProvider?) {
        viewModelScope.launch {
            prefsRepo.setSecondaryDnsProvider(provider)
            setBanner(
                if (provider != null) "Đã chọn DNS dự phòng: ${provider.label}."
                else "Đã tắt DNS dự phòng."
            )
        }
    }

    fun selectCustomDns(id: String?) {
        viewModelScope.launch {
            prefsRepo.setActiveCustomDnsId(id)
            if (_uiState.value.runtime.isActive) AegisVpnService.clearCache(app)
            if (id != null) {
                val entry = _uiState.value.customDnsEntries.firstOrNull { it.id == id }
                setBanner("Đang dùng DNS riêng: ${entry?.label ?: id}.")
            }
        }
    }

    fun saveCustomDnsEntry(
        existingId: String?,
        label: String,
        ipv4: String,
        dohUrl: String,
        dotHost: String
    ): String? {
        val validated = CustomDnsStore.validate(label, ipv4, dohUrl, dotHost, existingId)
        if (validated.isFailure) {
            return validated.exceptionOrNull()?.message ?: "Thông tin DNS không hợp lệ."
        }
        val entry = validated.getOrThrow()
        val res = app.customDnsStore.upsert(entry)
        if (res.isFailure) {
            return res.exceptionOrNull()?.message ?: "Không thể lưu DNS riêng."
        }
        val updated = res.getOrThrow()
        val saved = updated.firstOrNull { it.id == entry.id }
        _uiState.update { it.copy(customDnsEntries = updated) }
        if (saved != null && existingId == null) {
            viewModelScope.launch { prefsRepo.setActiveCustomDnsId(saved.id) }
        }
        setBanner("Đã lưu DNS riêng: ${label.trim()}.")
        return null
    }

    fun deleteCustomDnsEntry(id: String) {
        val next = app.customDnsStore.delete(id)
        _uiState.update { it.copy(customDnsEntries = next) }
        if (_uiState.value.prefs.activeCustomDnsId == id) {
            viewModelScope.launch { prefsRepo.setActiveCustomDnsId(null) }
        }
        setBanner("Đã xóa DNS riêng.")
    }

    fun setDnsRaceEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDnsRaceEnabled(enabled) }
    }

    fun setDnsProtocol(protocol: DnsProtocol) {
        viewModelScope.launch {
            prefsRepo.setDnsProtocol(protocol)
            if (_uiState.value.runtime.isActive && _uiState.value.runtime.activeMode == VpnMode.DNS_FILTER) {
                AegisVpnService.clearCache(app)
            }
        }
    }

    fun setStrictFailClosed(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setStrictFailClosed(enabled)
            setBanner(
                if (enabled) "Đã bật Fail-Closed: không hạ cấp về UDP/53 khi DoH/DoT lỗi."
                else "Đã tắt Fail-Closed: cho phép dự phòng UDP/53 khi cần."
            )
        }
    }

    fun setNetworkProfileOverrideEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setNetworkProfileOverrideEnabled(enabled) }
    }

    fun setWifiDnsProfile(provider: DnsProvider, protocol: DnsProtocol) {
        viewModelScope.launch { prefsRepo.setWifiDnsProfile(provider, protocol) }
    }

    fun setCellularDnsProfile(provider: DnsProvider, protocol: DnsProtocol) {
        viewModelScope.launch { prefsRepo.setCellularDnsProfile(provider, protocol) }
    }

    fun setSafeSearchEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSafeSearchEnabled(enabled)
            AegisVpnService.clearCache(app)
        }
    }

    fun setAntiRebindingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAntiRebindingEnabled(enabled)
            AegisVpnService.clearCache(app)
        }
    }

    fun setDnsLogEnabled(enabled: Boolean) {
        app.dnsQueryLogBuffer.enabled = enabled
        if (!enabled) {
            app.dnsQueryLogBuffer.clear()
            _uiState.update {
                it.copy(dnsLogEntries = emptyList(), dnsTopBlocked = emptyList(), dnsTopQueried = emptyList())
            }
        }
        viewModelScope.launch { prefsRepo.setDnsLogEnabled(enabled) }
    }

    fun setDnsLogCapacity(capacity: Int) {
        val norm = com.example.vpn.DnsQueryLogBuffer.normalizeCapacity(capacity)
        app.dnsQueryLogBuffer.setMaxEntries(norm)
        refreshDnsLogSnapshot()
        viewModelScope.launch { prefsRepo.setDnsLogCapacity(norm) }
    }

    fun exportDnsLog(csv: Boolean): String = app.dnsQueryLogBuffer.formatExport(csv)

    fun exportCustomRulesText(isAllowlist: Boolean): String {
        val rules = if (isAllowlist) _uiState.value.prefs.customWhitelist else _uiState.value.prefs.customBlacklist
        val header = if (isAllowlist) "# LDP VPN — Luôn cho phép" else "# LDP VPN — Luôn chặn"
        return buildString {
            appendLine(header)
            for (d in rules.sorted()) appendLine(d)
        }
    }

    private fun refreshDnsLogSnapshot() {
        _uiState.update {
            it.copy(
                dnsLogEntries = app.dnsQueryLogBuffer.snapshot(),
                dnsTopBlocked = app.dnsQueryLogBuffer.topBlocked(10),
                dnsTopQueried = app.dnsQueryLogBuffer.topQueried(10)
            )
        }
    }

    fun setDnsLogDialogOpen(open: Boolean) {
        dnsLogPollingJob?.cancel()
        dnsLogPollingJob = null
        if (!open) return
        refreshDnsLogSnapshot()
        var lastVersion = app.dnsQueryLogBuffer.version
        dnsLogPollingJob = viewModelScope.launch {
            while (isActive) {
                delay(350L)
                val v = app.dnsQueryLogBuffer.version
                if (v != lastVersion) {
                    lastVersion = v
                    refreshDnsLogSnapshot()
                }
            }
        }
    }

    fun clearDnsLog() {
        app.dnsQueryLogBuffer.clear()
        _uiState.update {
            it.copy(dnsLogEntries = emptyList(), dnsTopBlocked = emptyList(), dnsTopQueried = emptyList())
        }
        setBanner("Đã xóa nhật ký DNS khỏi RAM.")
    }

    // Dynamic Blocklists (HTTPS manual update, max 100 MB)
    fun addBlocklistSource(name: String, url: String): String? {
        val res = app.dynamicBlocklistManager.addSource(name, url)
        if (res.isFailure) return res.exceptionOrNull()?.message ?: "Nguồn không hợp lệ."
        _uiState.update { it.copy(blocklistSnapshot = app.dynamicBlocklistManager.getSnapshot()) }
        setBanner("Đã thêm nguồn Blocklist HTTPS. Nhấn 'Cập nhật ngay' để tải về.")
        return null
    }

    fun toggleBlocklistSource(id: String, enabled: Boolean) {
        app.dynamicBlocklistManager.toggleSource(id, enabled)
        _uiState.update { it.copy(blocklistSnapshot = app.dynamicBlocklistManager.getSnapshot()) }
    }

    fun removeBlocklistSource(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.dynamicBlocklistManager.removeSource(id)
            val snap = app.dynamicBlocklistManager.getSnapshot()
            _uiState.update { it.copy(blocklistSnapshot = snap) }
            AegisVpnService.clearCache(app)
            setBanner("Đã xóa nguồn Blocklist.")
        }
    }

    fun updateBlocklistsNow() {
        if (_uiState.value.isUpdatingBlocklists) return
        _uiState.update { it.copy(isUpdatingBlocklists = true) }
        viewModelScope.launch {
            val res = app.dynamicBlocklistManager.updateAllEnabled()
            val snap = app.dynamicBlocklistManager.getSnapshot()
            _uiState.update { it.copy(isUpdatingBlocklists = false, blocklistSnapshot = snap) }
            if (res.isSuccess) {
                AegisVpnService.clearCache(app)
                val statusSummary = snap.buildStatusSummaryVi()
                setBanner("Blocklist: ${snap.totalDomains} tên miền · $statusSummary.")
            } else {
                setBanner(res.exceptionOrNull()?.message ?: "Cập nhật thất bại — giữ nguyên cache cũ.")
            }
            refreshAppHealth()
        }
    }

    fun downloadBigBlocklistsNow() {
        if (_uiState.value.isUpdatingBlocklists) return
        _uiState.update { it.copy(isUpdatingBlocklists = true) }
        viewModelScope.launch {
            val res = app.dynamicBlocklistManager.enableDefaultsAndUpdateAll()
            val snap = app.dynamicBlocklistManager.getSnapshot()
            _uiState.update { it.copy(isUpdatingBlocklists = false, blocklistSnapshot = snap) }
            if (res.isSuccess) {
                AegisVpnService.clearCache(app)
                val statusSummary = snap.buildStatusSummaryVi()
                setBanner("Đã nạp ${snap.totalDomains} tên miền · $statusSummary.")
            } else {
                setBanner(res.exceptionOrNull()?.message ?: "Tải danh sách thất bại — kiểm tra mạng và thử lại.")
            }
            refreshAppHealth()
        }
    }

    fun clearBlocklistCache() {
        viewModelScope.launch(Dispatchers.IO) {
            app.dynamicBlocklistManager.clearCache()
            val snap = app.dynamicBlocklistManager.getSnapshot()
            _uiState.update { it.copy(blocklistSnapshot = snap) }
            AegisVpnService.clearCache(app)
            refreshAppHealth()
            setBanner("Đã xóa cache Blocklist động.")
        }
    }

    // 1-tap Domain Trace & Leak Check
    private fun currentDnsTarget(): DnsServerTarget {
        val prefs = _uiState.value.prefs
        val custom = prefs.activeCustomDnsId?.let { id ->
            _uiState.value.customDnsEntries.firstOrNull { it.id == id }
        }
        return custom?.toTarget() ?: DnsServerTarget.fromProvider(prefs.dnsProvider)
    }

    fun traceDomain(rawDomain: String) {
        if (_uiState.value.isTracingDomain) return
        _uiState.update { it.copy(isTracingDomain = true, domainTraceResult = null) }
        viewModelScope.launch {
            val prefs = _uiState.value.prefs
            val res = DnsLeakAndTraceHelper.traceDomain(
                rawDomain = rawDomain,
                filterEngine = app.domainFilterEngine,
                safeSearchEnabled = prefs.safeSearchEnabled,
                antiRebindingEnabled = prefs.antiRebindingEnabled,
                target = currentDnsTarget(),
                protocol = prefs.dnsProtocol
            )
            _uiState.update { it.copy(isTracingDomain = false, domainTraceResult = res) }
        }
    }

    fun clearDomainTrace() {
        _uiState.update { it.copy(domainTraceResult = null) }
    }

    fun checkDnsLeakNow() {
        if (_uiState.value.isCheckingLeak) return
        _uiState.update { it.copy(isCheckingLeak = true, dnsLeakResult = null) }
        viewModelScope.launch {
            val prefs = _uiState.value.prefs
            val res = DnsLeakAndTraceHelper.checkDnsAndIpv6Leak(
                target = currentDnsTarget(),
                protocol = prefs.dnsProtocol,
                blockIpv6DnsLeak = prefs.blockIpv6DnsLeak
            )
            _uiState.update { it.copy(isCheckingLeak = false, dnsLeakResult = res) }
        }
    }

    fun setBlockIpv6DnsLeak(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockIpv6DnsLeak(enabled) }
    }

    fun setBlockAds(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBlockAdsTrackers(enabled)
            AegisVpnService.clearCache(app)
        }
    }

    fun setBlockGambling(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBlockGambling(enabled)
            AegisVpnService.clearCache(app)
        }
    }

    fun setBlockAdult(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBlockAdultNsfw(enabled)
            AegisVpnService.clearCache(app)
        }
    }

    fun setBlockPiracy(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBlockPiracySpam(enabled)
            AegisVpnService.clearCache(app)
        }
    }

    fun setBlockPhishing(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBlockPhishingMalware(enabled)
            AegisVpnService.clearCache(app)
        }
    }

    fun setNotifShowLiveStats(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setNotifShowLiveStats(enabled) }
    }

    fun setNotifAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setNotifAlertsEnabled(enabled) }
    }

    fun setNotifDangerousAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setNotifDangerousAlertsEnabled(enabled) }
    }

    fun setHapticEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setHapticEnabled(enabled) }
    }

    fun setLiquidEffectLevel(level: com.example.data.preferences.LiquidEffectLevel) {
        viewModelScope.launch { prefsRepo.setLiquidEffectLevel(level) }
    }

    fun clearCustomRuleError() {
        _uiState.update { it.copy(customRuleError = null) }
    }

    fun addCustomAllowRule(raw: String): Boolean {
        val result = DomainFilterEngine.validateDomainStrict(raw)
        if (result.isFailure) {
            _uiState.update { it.copy(customRuleError = result.exceptionOrNull()?.message) }
            return false
        }
        val domain = result.getOrThrow()
        _uiState.update { it.copy(customRuleError = null) }
        viewModelScope.launch {
            prefsRepo.addCustomAllowRule(domain, removeFromBlocklist = true)
            AegisVpnService.clearCache(app)
            setBanner("Đã thêm '$domain' vào Luôn cho phép.")
        }
        return true
    }

    fun removeCustomAllowRule(domain: String) {
        viewModelScope.launch {
            prefsRepo.removeCustomAllowRule(domain)
            AegisVpnService.clearCache(app)
        }
    }

    fun addCustomBlockRule(raw: String): Boolean {
        val result = DomainFilterEngine.validateDomainStrict(raw)
        if (result.isFailure) {
            _uiState.update { it.copy(customRuleError = result.exceptionOrNull()?.message) }
            return false
        }
        val domain = result.getOrThrow()
        _uiState.update { it.copy(customRuleError = null) }
        viewModelScope.launch {
            prefsRepo.addCustomBlockRule(domain, removeFromAllowlist = true)
            AegisVpnService.clearCache(app)
            setBanner("Đã thêm '$domain' vào Luôn chặn.")
        }
        return true
    }

    fun removeCustomBlockRule(domain: String) {
        viewModelScope.launch {
            prefsRepo.removeCustomBlockRule(domain)
            AegisVpnService.clearCache(app)
        }
    }

    fun applyBulkPasteRules(raw: String, isAllowlist: Boolean): BulkPasteReport {
        val report = DomainFilterEngine.parseBulkPasteReport(raw)
        viewModelScope.launch {
            if (isAllowlist) prefsRepo.addBulkCustomAllowRules(report.validDomains)
            else prefsRepo.addBulkCustomBlockRules(report.validDomains)
            AegisVpnService.clearCache(app)
            val summary = "Dán hàng loạt: ${report.validDomains.size} hợp lệ • ${report.skippedBlankOrComment} bỏ qua (#/trống) • ${report.invalidCount} dòng lỗi."
            _uiState.update { it.copy(lastBulkPasteSummary = summary) }
            setBanner(summary)
        }
        return report
    }

    fun saveWhitelistText(raw: String) {
        viewModelScope.launch {
            val report = DomainFilterEngine.parseBulkPasteReport(raw)
            prefsRepo.setCustomWhitelist(report.validDomains)
            AegisVpnService.clearCache(app)
            setBanner("Lưu ${report.validDomains.size} hợp lệ • ${report.skippedBlankOrComment} bỏ qua • ${report.invalidCount} lỗi.")
        }
    }

    fun saveBlacklistText(raw: String) {
        viewModelScope.launch {
            val report = DomainFilterEngine.parseBulkPasteReport(raw)
            prefsRepo.setCustomBlacklist(report.validDomains)
            AegisVpnService.clearCache(app)
            setBanner("Lưu ${report.validDomains.size} hợp lệ • ${report.skippedBlankOrComment} bỏ qua • ${report.invalidCount} lỗi.")
        }
    }

    fun importDomainsIntoList(raw: String, isWhitelist: Boolean) {
        viewModelScope.launch {
            val report = DomainFilterEngine.parseBulkPasteReport(raw)
            if (report.validDomains.isEmpty()) {
                setBanner("Tệp không chứa tên miền hợp lệ (${report.invalidCount} dòng lỗi).")
                return@launch
            }
            val current = _uiState.value.prefs
            val merged = if (isWhitelist) current.customWhitelist + report.validDomains else current.customBlacklist + report.validDomains
            if (isWhitelist) prefsRepo.setCustomWhitelist(merged) else prefsRepo.setCustomBlacklist(merged)
            AegisVpnService.clearCache(app)
            setBanner("Đã nhập ${report.validDomains.size} hợp lệ • ${report.skippedBlankOrComment} bỏ qua • ${report.invalidCount} lỗi.")
        }
    }

    // Focus Schedules (max 3)
    fun saveFocusSchedule(schedule: FocusSchedule): String? {
        val res = app.focusScheduleStore.upsert(schedule)
        if (res.isFailure) return res.exceptionOrNull()?.message ?: "Không thể lưu lịch."
        _uiState.update {
            it.copy(
                focusSchedules = res.getOrThrow(),
                activeFocusNames = app.focusScheduleStore.evaluateNow().activeScheduleNames
            )
        }
        AegisVpnService.clearCache(app)
        setBanner("Đã lưu khung giờ tập trung: ${schedule.name}.")
        return null
    }

    fun toggleFocusSchedule(id: String, enabled: Boolean) {
        val target = _uiState.value.focusSchedules.firstOrNull { it.id == id } ?: return
        saveFocusSchedule(target.copy(enabled = enabled))
    }

    fun deleteFocusSchedule(id: String) {
        val next = app.focusScheduleStore.delete(id)
        _uiState.update {
            it.copy(
                focusSchedules = next,
                activeFocusNames = app.focusScheduleStore.evaluateNow().activeScheduleNames
            )
        }
        AegisVpnService.clearCache(app)
        setBanner("Đã xóa khung giờ tập trung.")
    }

    // Split-Tunnel Checker
    fun checkSplitTunnelApp(item: InstalledAppItem) {
        val verdict = SplitTunnelChecker.checkApp(
            packageName = item.packageName,
            appLabel = item.label,
            ownPackageName = app.packageName,
            bypassedApps = _uiState.value.prefs.vpnBypassApps,
            activeMode = _uiState.value.runtime.activeMode ?: _uiState.value.prefs.vpnMode
        )
        _uiState.update { it.copy(splitTunnelVerdict = verdict) }
    }

    fun checkSplitTunnelTarget(rawTarget: String) {
        val activeWg = _uiState.value.wgProfiles.activeProfile
        val allowedIps = activeWg?.let { WireGuardConfigParser.extractSafeSummary(it.configText)?.allowedIps }
            ?: WireGuardConfigParser.ALLOWED_IPS_ALL
        val verdict = SplitTunnelChecker.checkIpOrDomain(rawTarget, allowedIps)
        _uiState.update { it.copy(splitTunnelVerdict = verdict) }
    }

    fun clearSplitTunnelVerdict() {
        _uiState.update { it.copy(splitTunnelVerdict = null) }
    }

    // Game Profiles & Bypass
    fun setGameFocusDuration(duration: GameFocusDuration) {
        viewModelScope.launch { prefsRepo.setGameFocusDuration(duration) }
    }

    fun setCustomGameFocusMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(5, 360)
        viewModelScope.launch {
            prefsRepo.setCustomGameFocusMinutes(clamped)
            prefsRepo.setGameFocusDuration(GameFocusDuration.CUSTOM)
        }
    }

    fun toggleVpnBypassApp(pkg: String) {
        viewModelScope.launch { prefsRepo.toggleVpnBypassApp(pkg) }
    }

    fun clearVpnBypassApps() {
        viewModelScope.launch {
            prefsRepo.clearVpnBypassApps()
            setBanner("Đã bỏ chọn toàn bộ ứng dụng được bỏ qua.")
        }
    }

    fun upsertGameProfile(
        item: InstalledAppItem,
        launchMode: GameLaunchMode,
        wgProfileId: String? = null,
        defaultDuration: GameFocusDuration = GameFocusDuration.MIN_60
    ) {
        viewModelScope.launch {
            prefsRepo.upsertGameProfile(
                GameProfile(
                    packageName = item.packageName,
                    label = item.label,
                    launchMode = launchMode,
                    wgProfileId = if (launchMode == GameLaunchMode.WIREGUARD) wgProfileId else null,
                    defaultDuration = defaultDuration
                )
            )
            setBanner("Đã lưu hồ sơ ${item.label} (${launchMode.shortLabel}).")
        }
    }

    fun removeGameProfile(packageName: String) {
        viewModelScope.launch { prefsRepo.removeGameProfile(packageName) }
    }

    fun launchGameWithProfile(profile: GameProfile) {
        viewModelScope.launch {
            val error = app.prepareAndLaunchGame(profile)
            if (error != null) {
                setBanner(error)
                return@launch
            }
            val launchIntent = runCatching {
                app.packageManager.getLaunchIntentForPackage(profile.packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }.getOrNull()
            if (launchIntent != null && runCatching { app.startActivity(launchIntent) }.isSuccess) {
                setBanner("Đang mở ${profile.label} (${profile.launchMode.shortLabel})...")
            } else {
                setBanner("Không thể mở ${profile.label} trên thiết bị.")
            }
        }
    }

    // WireGuard profiles & Quick Probe
    fun saveWgProfile(
        existingId: String?,
        name: String,
        regionTag: String,
        rawConfig: String
    ): String? {
        val parsed = WireGuardConfigParser.parse(rawConfig, name.ifBlank { "WireGuard.conf" })
        if (parsed.isFailure) {
            return parsed.exceptionOrNull()?.message ?: "Cấu hình WireGuard không hợp lệ."
        }
        val cleanName = name.trim().ifBlank { parsed.getOrThrow().endpoint }
        if (existingId != null) {
            wgStore.updateProfile(existingId, cleanName, regionTag, parsed.getOrThrow().rawConfig)
            setBanner("Đã cập nhật hồ sơ WireGuard: $cleanName.")
        } else {
            wgStore.addProfile(cleanName, regionTag, parsed.getOrThrow().rawConfig)
            setBanner("Đã thêm hồ sơ WireGuard: $cleanName.")
        }
        return null
    }

    fun importWgFromFile(fileName: String, rawConfig: String) {
        val err = saveWgProfile(existingId = null, name = fileName, regionTag = "", rawConfig = rawConfig)
        if (err != null) setBanner(err)
    }

    fun selectWgProfile(profileId: String) {
        if (wgStore.setActiveProfile(profileId)) {
            val chosen = wgStore.getSnapshot().profiles.firstOrNull { it.id == profileId }
            _uiState.update { it.copy(wgProbeMessage = null) }
            setBanner("Đã chọn hồ sơ WireGuard: ${chosen?.name ?: ""}")
            if (_uiState.value.runtime.activeMode == VpnMode.WIREGUARD && _uiState.value.runtime.isActive) {
                viewModelScope.launch { app.reconnectWireGuard() }
            }
        }
    }

    fun duplicateWgProfile(profileId: String) {
        val copy = wgStore.duplicateProfile(profileId)
        if (copy != null) setBanner("Đã nhân bản hồ sơ: ${copy.name}")
    }

    fun renameWgProfile(profileId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            setBanner("Tên hồ sơ không được để trống.")
            return
        }
        if (wgStore.renameProfile(profileId, trimmed)) {
            setBanner("Đã đổi tên hồ sơ WireGuard thành: $trimmed.")
        }
    }

    /** Returns raw .conf text solely for user-initiated SAF export. Never log the return value. */
    fun getExportWgConfigText(profileId: String): String? =
        wgStore.getSnapshot().profiles.firstOrNull { it.id == profileId }?.configText

    fun deleteWgProfile(profileId: String) {
        val wasActiveRunning = _uiState.value.runtime.isActive &&
            _uiState.value.runtime.activeMode == VpnMode.WIREGUARD &&
            _uiState.value.runtime.wgProfileId == profileId
        if (wgStore.deleteProfile(profileId)) {
            if (wasActiveRunning) {
                viewModelScope.launch { app.stopAllVpn() }
            }
            setBanner("Đã xóa hồ sơ WireGuard.")
        }
    }

    fun quickProbeWgProfile(rawConfig: String) {
        if (_uiState.value.isProbingWg) return
        _uiState.update { it.copy(isProbingWg = true, wgProbeMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = WireGuardConfigParser.quickProbe(rawConfig)
            _uiState.update { it.copy(isProbingWg = false, wgProbeMessage = res.messageVi) }
        }
    }

    fun clearWgProbeMessage() {
        _uiState.update { it.copy(wgProbeMessage = null) }
    }

    fun setWgForceFilterDns(enabled: Boolean) { viewModelScope.launch { prefsRepo.setWgForceFilterDns(enabled) } }
    fun setWgFilterDnsProvider(provider: DnsProvider) { viewModelScope.launch { prefsRepo.setWgFilterDnsProvider(provider) } }
    fun setWgKeepAlive25s(enabled: Boolean) { viewModelScope.launch { prefsRepo.setWgKeepAlive25s(enabled) } }
    fun setWgMtuMode(mode: WgMtuMode) { viewModelScope.launch { prefsRepo.setWgMtuMode(mode) } }
    fun setWgAutoReconnectOnNetworkSwitch(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setWgAutoReconnectOnNetworkSwitch(enabled) }
    }

    fun checkForAppUpdates(silent: Boolean = false) {
        if (_uiState.value.isCheckingUpdate) return
        _uiState.update { it.copy(isCheckingUpdate = true) }
        viewModelScope.launch {
            val result = app.appUpdater.checkForUpdates(
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME,
                silentOnError = silent
            )
            val lastMs = app.appUpdater.getLastCheckedMs()
            _uiState.update { current ->
                current.copy(
                    isCheckingUpdate = false,
                    lastUpdateCheckMs = lastMs,
                    cachedUpdateAvailable = when (result) {
                        is UpdateCheckResult.UpdateAvailable -> result.release
                        is UpdateCheckResult.UpToDate -> null
                        is UpdateCheckResult.Error -> current.cachedUpdateAvailable
                    },
                    updateCheckResult = if (silent && result is UpdateCheckResult.Error) {
                        current.updateCheckResult
                    } else {
                        result
                    }
                )
            }
            if (!silent) {
                when (result) {
                    is UpdateCheckResult.UpdateAvailable ->
                        setBanner("Có bản cập nhật mới: v${result.release.versionName}" + if (result.release.versionCode > 0) " (b${result.release.versionCode})" else "")
                    is UpdateCheckResult.UpToDate ->
                        setBanner("Bạn đang dùng bản mới nhất (${result.latestVersionLabel}).")
                    is UpdateCheckResult.Error ->
                        setBanner(result.messageVi)
                }
            }
        }
    }

    fun setAutoCheckUpdate24h(enabled: Boolean) {
        app.appUpdater.setAutoCheck24hEnabled(enabled)
        _uiState.update { it.copy(autoCheckUpdate24h = enabled) }
    }

    fun downloadAndInstallUpdate(release: UpdateReleaseInfo) {
        if (updateDownloadJob?.isActive == true) return
        _uiState.update {
            it.copy(
                needsInstallPermission = false,
                updateDownloadState = UpdateDownloadState.Downloading(0L, release.apkSizeBytes, 0L, 0f)
            )
        }
        updateDownloadJob = viewModelScope.launch {
            val finalState = app.appUpdater.downloadAndVerifyApk(app, release) { progressState ->
                _uiState.update { it.copy(updateDownloadState = progressState) }
            }
            if (finalState is UpdateDownloadState.ReadyToInstall && finalState.signatureMatches) {
                triggerInstallOrAskPermission(finalState)
            }
        }
    }

    fun cancelUpdateDownload() {
        app.appUpdater.cancelActiveDownload()
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        pendingInstallAfterPermission = false
        _uiState.update {
            it.copy(
                updateDownloadState = UpdateDownloadState.Idle,
                needsInstallPermission = false
            )
        }
    }

    fun retryInstallDownloadedApk() {
        val ready = _uiState.value.updateDownloadState as? UpdateDownloadState.ReadyToInstall ?: return
        triggerInstallOrAskPermission(ready)
    }

    fun openUnknownSourcesSettings() {
        pendingInstallAfterPermission = true
        val opened = AppUpdater.openUnknownAppSourcesSettings(app)
        if (!opened) {
            pendingInstallAfterPermission = false
            setBanner("Không thể mở cài đặt quyền cài đặt ứng dụng không rõ nguồn gốc.")
        }
    }

    fun onResumeCheckPendingInstall() {
        if (!pendingInstallAfterPermission) return
        if (AppUpdater.canInstallPackages(app)) {
            pendingInstallAfterPermission = false
            val ready = _uiState.value.updateDownloadState as? UpdateDownloadState.ReadyToInstall
            _uiState.update { it.copy(needsInstallPermission = false) }
            if (ready != null && ready.apkFile.exists()) {
                val ok = AppUpdater.launchApkInstaller(app, ready.apkFile)
                if (!ok) {
                    setBanner("Không mở được trình cài đặt hệ thống. Nhấn Cài đặt ngay để thử lại.")
                }
            }
        }
    }

    private fun triggerInstallOrAskPermission(ready: UpdateDownloadState.ReadyToInstall) {
        if (!AppUpdater.canInstallPackages(app)) {
            pendingInstallAfterPermission = true
            _uiState.update { it.copy(needsInstallPermission = true) }
            return
        }
        pendingInstallAfterPermission = false
        _uiState.update { it.copy(needsInstallPermission = false) }
        val ok = AppUpdater.launchApkInstaller(app, ready.apkFile)
        if (!ok) {
            setBanner("Không mở được trình cài đặt hệ thống. Nhấn Cài đặt ngay để thử lại.")
        }
    }

    // PIN Lock (local SHA-256 + 16B salt, 30s lockout after 5 fails)
    fun setupPin(rawPin: String): String? {
        val res = app.pinLockManager.setPin(rawPin)
        if (res.isFailure) return res.exceptionOrNull()?.message ?: "Mã PIN không hợp lệ."
        _uiState.update { it.copy(isPinEnabled = true, pinLockoutRemainingSec = 0) }
        setBanner("Đã bật khóa PIN cục bộ bảo vệ cấu hình lọc.")
        return null
    }

    fun verifyPin(rawPin: String): PinLockManager.VerifyOutcome {
        val outcome = app.pinLockManager.verifyPin(rawPin)
        _uiState.update {
            it.copy(pinLockoutRemainingSec = app.pinLockManager.getLockoutRemainingSec())
        }
        return outcome
    }

    fun disablePin(currentPin: String): PinLockManager.VerifyOutcome {
        val outcome = verifyPin(currentPin)
        if (outcome is PinLockManager.VerifyOutcome.Success) {
            app.pinLockManager.clearPin()
            _uiState.update { it.copy(isPinEnabled = false, pinLockoutRemainingSec = 0) }
            setBanner("Đã tắt khóa PIN bảo vệ.")
        }
        return outcome
    }

    // Backup v2 (excludes PrivateKey, PresharedKey, PIN hash)
    fun exportBackupJson(): String {
        return LdpBackupManager.exportToJson(
            prefs = _uiState.value.prefs,
            wgProfiles = _uiState.value.wgProfiles.profiles,
            customDnsEntries = app.customDnsStore.loadAll(),
            blocklistSources = app.dynamicBlocklistManager.loadSources(),
            focusSchedules = app.focusScheduleStore.loadAll()
        )
    }

    fun previewBackupImport(rawJson: String) {
        val parsed = LdpBackupManager.parseAndPreview(rawJson)
        if (parsed.isSuccess) {
            _uiState.update { it.copy(backupPreview = parsed.getOrThrow()) }
        } else {
            setBanner(parsed.exceptionOrNull()?.message ?: "Tệp sao lưu JSON không hợp lệ.")
        }
    }

    fun confirmBackupImport() {
        val preview = _uiState.value.backupPreview ?: return
        _uiState.update { it.copy(backupPreview = null) }
        viewModelScope.launch {
            val payload = preview.payload
            prefsRepo.applyBackup(payload) { pkg -> isPackageInstalled(pkg) }
            if (payload.customDnsEntries.isNotEmpty()) {
                app.customDnsStore.saveAll(payload.customDnsEntries)
            }
            if (payload.blocklistSources.isNotEmpty()) {
                app.dynamicBlocklistManager.saveSources(payload.blocklistSources)
            }
            if (payload.focusSchedules.isNotEmpty()) {
                app.focusScheduleStore.saveAll(payload.focusSchedules)
            }
            AegisVpnService.clearCache(app)
            refreshDot3Stores()
            setBanner("Đã khôi phục cấu hình v${payload.schemaVersion} (bỏ qua ứng dụng chưa cài).")
        }
    }

    fun dismissBackupPreview() {
        _uiState.update { it.copy(backupPreview = null) }
    }

    // Partial Resets (never wipe unrelated data)
    fun resetCustomRulesOnly() {
        viewModelScope.launch {
            prefsRepo.resetCustomRulesOnly()
            AegisVpnService.clearCache(app)
            setBanner("Đã xóa toàn bộ quy tắc tên miền riêng (giữ nguyên DNS, Game & WireGuard).")
        }
    }

    fun resetDnsAndProtocolOnly() {
        viewModelScope.launch {
            prefsRepo.resetDnsAndProtocolOnly()
            AegisVpnService.clearCache(app)
            setBanner("Đã đặt lại DNS, giao thức & Wi-Fi/4G về mặc định.")
        }
    }

    fun resetPresetAndSchedulesOnly() {
        viewModelScope.launch {
            prefsRepo.resetPresetDefaultsOnly()
            app.focusScheduleStore.clear()
            refreshDot3Stores()
            AegisVpnService.clearCache(app)
            setBanner("Đã đặt lại cấu hình preset & xóa khung giờ tập trung.")
        }
    }

    fun resetHistoryAndStatsOnly() {
        app.diagnosticHistoryStore.clear()
        app.dailyStatsStore.clear()
        _uiState.update {
            it.copy(diagnosticHistory = emptyList(), dailyStats7 = emptyList(), dailyStats30 = emptyList(), livePingResult = null)
        }
        setBanner("Đã xóa lịch sử chẩn đoán & thống kê 7/30 ngày.")
    }

    // Anonymous Diagnostic Report (.txt)
    fun buildAnonymousDiagnosticReport(): String {
        val activeWg = _uiState.value.wgProfiles.activeProfile
        val wgMtu = activeWg?.let { WireGuardConfigParser.extractSafeSummary(it.configText)?.mtu }
        val blBytes = app.dynamicBlocklistManager.getSnapshot().totalDiskBytes
        return DiagnosticReportBuilder.buildReport(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            prefs = _uiState.value.prefs,
            runtime = _uiState.value.runtime,
            blocklistDiskBytes = blBytes,
            techEvents = app.vpnStateHolder.getRecentTechEvents(),
            wgMtu = wgMtu
        )
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        val pm = app.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(pkg, 0)
        }
        true
    } catch (_: Throwable) {
        false
    }

    // DNS Race, Diagnostics & Live Ping Monitor
    fun raceDnsNow() {
        if (_uiState.value.runtime.isRacingDns) return
        app.vpnStateHolder.setRacingDns(true)
        viewModelScope.launch {
            val networkKind = withContext(Dispatchers.IO) {
                VpnNetworkMonitor(app) {}.detectCurrentKind()
            }
            val outcome = FastDnsProbe.raceAllProviders(networkKind = networkKind)
            val detail = outcome.latencyByProviderMs.entries.joinToString(" • ") { (provider, ms) ->
                val shortName = provider.label.substringBefore(' ')
                if (ms != null) "$shortName ${ms}ms" else "$shortName lỗi"
            }
            val winner = outcome.winner
            if (winner != null) {
                prefsRepo.setDnsProvider(winner)
                app.vpnStateHolder.setDnsRaceResult(
                    "Nhanh nhất (${networkKind.labelVi}): ${winner.label} — $detail"
                )
                setBanner("Đã chọn DNS nhanh nhất: ${winner.label} (${outcome.latencyByProviderMs[winner]} ms).")
            } else {
                app.vpnStateHolder.setDnsRaceResult("Không máy chủ DNS nào phản hồi (${networkKind.labelVi}).")
                setBanner("Không thể đua DNS — kiểm tra kết nối mạng.")
            }
        }
    }

    fun benchmarkAndSelectFastestDns() {
        if (_uiState.value.isBenchmarkingDnsProtocol) return
        val protocol = _uiState.value.prefs.dnsProtocol
        _uiState.update { it.copy(isBenchmarkingDnsProtocol = true) }
        viewModelScope.launch {
            val networkKind = withContext(Dispatchers.IO) {
                VpnNetworkMonitor(app) {}.detectCurrentKind()
            }
            val outcome = FastDnsProbe.benchmarkProvidersForProtocol(
                protocol = protocol,
                networkKind = networkKind
            )
            val detail = outcome.latencyByProviderMs.entries.joinToString(" • ") { (provider, ms) ->
                val shortName = provider.label.substringBefore(' ')
                if (ms != null) "$shortName ${ms}ms" else "$shortName lỗi"
            }
            val winner = outcome.winner
            _uiState.update {
                it.copy(
                    isBenchmarkingDnsProtocol = false,
                    protocolBenchmarkMs = outcome.latencyByProviderMs
                )
            }
            if (winner != null) {
                prefsRepo.setActiveCustomDnsId(null)
                prefsRepo.setDnsProvider(winner)
                if (_uiState.value.runtime.isActive) AegisVpnService.clearCache(app)
                app.vpnStateHolder.setDnsRaceResult(
                    "Nhanh nhất (${protocol.shortLabel} · ${networkKind.labelVi}): ${winner.label} — $detail"
                )
                setBanner("Đã chọn ${winner.label} (${protocol.shortLabel} · ${outcome.latencyByProviderMs[winner]} ms).")
            } else {
                setBanner("Không đo được máy chủ ${protocol.shortLabel} nào — kiểm tra mạng và thử lại.")
            }
        }
    }

    fun measureNetworkNow() {
        if (_uiState.value.runtime.isMeasuringNetwork) return
        val provider = _uiState.value.prefs.dnsProvider
        app.vpnStateHolder.setMeasuringNetwork(true)
        diagnosticsJob?.cancel()
        diagnosticsJob = viewModelScope.launch {
            try {
                val report = NetworkDiagnostics.runFullDiagnostics(
                    context = app,
                    provider = provider
                )
                app.vpnStateHolder.setDiagnosticReport(report)
                val updatedHistory = app.diagnosticHistoryStore.append(report)
                _uiState.update { it.copy(diagnosticHistory = updatedHistory) }
            } catch (_: CancellationException) {
                app.vpnStateHolder.setMeasuringNetwork(false)
            }
        }
    }

    fun cancelDiagnostics() {
        diagnosticsJob?.cancel()
        diagnosticsJob = null
        app.vpnStateHolder.setMeasuringNetwork(false)
    }

    fun startLivePing(durationSec: Int) {
        livePingJob?.cancel()
        val targetIp = currentDnsTarget().primaryIp
        _uiState.update {
            it.copy(
                isRunningLivePing = true,
                livePingResult = NetworkDiagnostics.LivePingResult(targetIp, durationSec, emptyList(), null, null, 0, 0)
            )
        }
        livePingJob = viewModelScope.launch {
            try {
                val finalResult = NetworkDiagnostics.runLivePingMonitor(
                    targetDnsIp = targetIp,
                    durationSec = durationSec,
                    onTick = { snap ->
                        _uiState.update { it.copy(livePingResult = snap) }
                    }
                )
                _uiState.update { it.copy(isRunningLivePing = false, livePingResult = finalResult) }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isRunningLivePing = false) }
            }
        }
    }

    fun stopLivePing() {
        livePingJob?.cancel()
        livePingJob = null
        _uiState.update { it.copy(isRunningLivePing = false) }
    }

    fun notifyMessage(msg: String) = setBanner(msg)
    fun clearBanner() { _uiState.update { it.copy(messageBanner = null) } }
    private fun setBanner(msg: String) { _uiState.update { it.copy(messageBanner = msg) } }

    override fun onCleared() {
        dnsLogPollingJob?.cancel()
        diagnosticsJob?.cancel()
        livePingJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun isSystemDetectedGame(info: ApplicationInfo): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                info.category == ApplicationInfo.CATEGORY_GAME
            } else {
                @Suppress("DEPRECATION")
                (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            }
        }

        fun filterAndSortApps(
            apps: List<InstalledAppItem>,
            bypassedSet: Set<String>,
            filterChip: AppFilterChip,
            query: String
        ): List<InstalledAppItem> {
            val q = query.trim().lowercase()
            return apps
                .filter { item ->
                    when (filterChip) {
                        AppFilterChip.ALL -> !item.isSystemApp || bypassedSet.contains(item.packageName)
                        AppFilterChip.BYPASSED -> bypassedSet.contains(item.packageName)
                        AppFilterChip.GAME -> item.isGame
                        AppFilterChip.SYSTEM -> item.isSystemApp
                    }
                }
                .filter { item ->
                    q.isEmpty() || item.label.lowercase().contains(q) || item.packageName.lowercase().contains(q)
                }
                .sortedWith(
                    compareByDescending<InstalledAppItem> { bypassedSet.contains(it.packageName) }
                        .thenBy { it.label.lowercase() }
                )
        }
    }
}
