package com.example.ui.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AegisApplication
import com.example.BuildConfig
import android.graphics.drawable.Drawable
import com.example.data.local.DailyBlockStatEntity
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.PerGameProfile
import com.example.data.preferences.PublicWifiProtectionMode
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.InstalledAppItem
import com.example.data.repository.SecurityDataRepository
import com.example.game.DeviceTelemetryReader
import com.example.game.DeviceTelemetrySnapshot
import com.example.game.GameBoostExecutionResult
import com.example.game.GameBoosterSystemController
import com.example.game.GameHudOverlayService
import com.example.game.GameNetworkVpnService
import com.example.game.GameSystemTelemetry
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateStatus
import com.example.update.ReleaseCheckResult
import com.example.update.ReleaseHistoryResult
import com.example.update.RollbackStatus
import com.example.update.UpdateDownloadProgress
import com.example.update.UpdateDownloadStartResult
import com.example.vpn.AegisVpnService
import com.example.vpn.AppAttributionHelper
import com.example.vpn.DomainFilterEngine
import com.example.vpn.GamingLatencyMeasurement
import com.example.vpn.Ikev2AuthType
import com.example.vpn.Ikev2ConfigCodec
import com.example.vpn.Ikev2ConnectOutcome
import com.example.vpn.NetworkAuditReport
import com.example.vpn.OpenVpnConfigParser
import com.example.vpn.PreGameNetworkCheckResult
import com.example.vpn.PublicIpInfo
import com.example.vpn.QuickDnsLatencyResult
import com.example.vpn.TunnelSpeedResult
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnRuntimeState
import com.example.vpn.WireGuardConfigParser
import com.example.vpn.WireGuardTunnelManager
import com.wireguard.android.backend.GoBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ShieldToggleFeedback {
    data object AutoStartShieldNeeded : ShieldToggleFeedback
    data object GameBoosterConflict : ShieldToggleFeedback
}

data class AppTrackerInsight(
    val packageName: String,
    val appLabel: String,
    val blockedCount: Int,
    val uniqueDomains: List<String>,
    val icon: Drawable?
)

sealed interface VpnImportOutcome {
    data class Imported(val protocol: VpnProtocol) : VpnImportOutcome
    data class NeedsOpenVpnCredentials(val rawText: String, val fileName: String) : VpnImportOutcome
    data class Failed(val reason: String) : VpnImportOutcome
}

class AegisViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AegisApplication
    private val repository = app.repository
    private val stateHolder = app.vpnStateHolder
    private val auditEngine = app.networkAuditEngine
    private val wgManager = app.wireGuardTunnelManager
    private val openVpnManager = app.openVpnTunnelManager
    private val ikev2Manager = app.ikev2TunnelManager
    private val updateManager = app.appUpdateManager
    val gameBoosterSystemController: GameBoosterSystemController = app.gameBoosterSystemController
    private val deviceTelemetryReader = DeviceTelemetryReader(app)

    val vpnState: StateFlow<VpnRuntimeState> = stateHolder.state

    val preferences: StateFlow<UserSecurityPreferences> = repository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSecurityPreferences())

    val shouldShowOnboarding: StateFlow<Boolean> = repository.preferencesFlow
        .map { !it.hasCompletedOnboarding }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val serverProfiles: StateFlow<List<VpnServerProfile>> = repository.serverProfilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filterRules: StateFlow<List<FilterRuleEntity>> = repository.filterRulesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val threatLogs: StateFlow<List<ThreatLogEntity>> = repository.threatLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalBlockedEver: StateFlow<Int> = repository.blockedCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalSavedBytesLifetime: StateFlow<Long> = repository.savedBytesLifetimeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val dailyStats7Days: StateFlow<List<DailyBlockStatEntity>> = repository.dailyStats7DaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _publicIpInfo = MutableStateFlow(PublicIpInfo(""))
    val publicIpInfo: StateFlow<PublicIpInfo> = _publicIpInfo.asStateFlow()

    val publicIp: StateFlow<String> = _publicIpInfo
        .map { it.ip }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private val _isFetchingIp = MutableStateFlow(false)
    val isFetchingIp: StateFlow<Boolean> = _isFetchingIp.asStateFlow()

    private val _isIgnoringBatteryOptimizations = MutableStateFlow(checkIgnoringBatteryOptimizations())
    val isIgnoringBatteryOptimizations: StateFlow<Boolean> = _isIgnoringBatteryOptimizations.asStateFlow()

    private val _appSearchQuery = MutableStateFlow("")
    val appSearchQuery: StateFlow<String> = _appSearchQuery.asStateFlow()

    private val _allApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())

    private val _permissionAuditEntries = MutableStateFlow<List<com.example.system.SensitiveAppEntry>>(emptyList())
    val permissionAuditEntries: StateFlow<List<com.example.system.SensitiveAppEntry>> =
        _permissionAuditEntries.asStateFlow()

    private val _hasScannedPermissions = MutableStateFlow(false)
    val hasScannedPermissions: StateFlow<Boolean> = _hasScannedPermissions.asStateFlow()

    private val _isScanningPermissions = MutableStateFlow(false)
    val isScanningPermissions: StateFlow<Boolean> = _isScanningPermissions.asStateFlow()

    private val _sideloadAuditEntries = MutableStateFlow<List<com.example.system.SideloadAppEntry>>(emptyList())
    val sideloadAuditEntries: StateFlow<List<com.example.system.SideloadAppEntry>> =
        _sideloadAuditEntries.asStateFlow()

    private val _hasScannedSideload = MutableStateFlow(false)
    val hasScannedSideload: StateFlow<Boolean> = _hasScannedSideload.asStateFlow()

    private val _isScanningSideload = MutableStateFlow(false)
    val isScanningSideload: StateFlow<Boolean> = _isScanningSideload.asStateFlow()

    val securityLogEntries: StateFlow<List<com.example.system.SecurityLogEntry>> =
        com.example.system.SecurityLogStore.entriesFlow

    val topTrackingApps: StateFlow<List<AppTrackerInsight>> = combine(
        threatLogs,
        _allApps
    ) { logs, apps ->
        val appByPkg = apps.associateBy { it.packageName }
        logs.filter { it.actionTaken == "BLOCKED" && it.appPackageName.isNotBlank() }
            .groupBy { it.appPackageName }
            .map { (pkg, entries) ->
                val matchedApp = appByPkg[pkg]
                AppTrackerInsight(
                    packageName = pkg,
                    appLabel = matchedApp?.appName
                        ?: entries.firstOrNull { it.appLabel.isNotBlank() }?.appLabel
                        ?: pkg,
                    blockedCount = entries.size,
                    uniqueDomains = entries.map { it.domain }.distinct().take(12),
                    icon = null
                )
            }
            .sortedByDescending { it.blockedCount }
            .take(8)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val gamePickerApps: StateFlow<List<InstalledAppItem>> = _allApps
        .map { apps ->
            apps.sortedWith(
                compareByDescending<InstalledAppItem> { it.isGame }
                    .thenBy { it.appName.lowercase() }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedGameApp: StateFlow<InstalledAppItem?> = combine(
        gamePickerApps,
        preferences
    ) { apps, prefs ->
        val savedPkg = prefs.gameBoosterPackage
        apps.firstOrNull { it.packageName == savedPkg }
            ?: apps.firstOrNull { it.isGame }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _gamingLatency = MutableStateFlow<GamingLatencyMeasurement?>(null)
    val gamingLatency: StateFlow<GamingLatencyMeasurement?> = _gamingLatency.asStateFlow()

    private val _isMeasuringGamingLatency = MutableStateFlow(false)
    val isMeasuringGamingLatency: StateFlow<Boolean> = _isMeasuringGamingLatency.asStateFlow()

    private val _isActivatingGameBooster = MutableStateFlow(false)
    val isActivatingGameBooster: StateFlow<Boolean> = _isActivatingGameBooster.asStateFlow()

    private val _preGameCheckResult = MutableStateFlow<PreGameNetworkCheckResult?>(null)
    val preGameCheckResult: StateFlow<PreGameNetworkCheckResult?> = _preGameCheckResult.asStateFlow()

    private val _isRunningPreGameCheck = MutableStateFlow(false)
    val isRunningPreGameCheck: StateFlow<Boolean> = _isRunningPreGameCheck.asStateFlow()

    private val _systemTelemetry = MutableStateFlow(GameSystemTelemetry())
    val systemTelemetry: StateFlow<GameSystemTelemetry> = _systemTelemetry.asStateFlow()

    private val _deviceTelemetry = MutableStateFlow(DeviceTelemetrySnapshot())
    val deviceTelemetry: StateFlow<DeviceTelemetrySnapshot> = _deviceTelemetry.asStateFlow()

    private val _livePingMs = MutableStateFlow(Int.MIN_VALUE)
    val livePingMs: StateFlow<Int> = _livePingMs.asStateFlow()

    private val _lastBoostExecution = MutableStateFlow<GameBoostExecutionResult?>(null)
    val lastBoostExecution: StateFlow<GameBoostExecutionResult?> = _lastBoostExecution.asStateFlow()

    private val _pendingLaunchGamePackage = MutableStateFlow<String?>(null)
    val pendingLaunchGamePackage: StateFlow<String?> = _pendingLaunchGamePackage.asStateFlow()

    val allInstalledAppsForGameAdd: StateFlow<List<InstalledAppItem>> = _allApps
        .map { apps -> apps.sortedBy { it.appName.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredApps: StateFlow<List<InstalledAppItem>> = combine(
        _allApps,
        repository.splitAppsFlow,
        _appSearchQuery,
        vpnState
    ) { apps, splitEntities, query, state ->
        val selectedSet = splitEntities.filter { it.isBypassed }.map { it.packageName }.toSet()
        val q = query.trim().lowercase()
        apps.map {
            it.copy(
                isSelectedForSplit = selectedSet.contains(it.packageName),
                blockedTrackerCount = state.sessionAppTrackerCounts[it.packageName] ?: 0
            )
        }
            .filter {
                q.isEmpty() || it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
            .sortedWith(
                compareByDescending<InstalledAppItem> { it.blockedTrackerCount > 0 }
                    .thenByDescending { it.blockedTrackerCount }
                    .thenBy { it.appName.lowercase() }
            )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedSplitCount: StateFlow<Int> = repository.splitAppsFlow
        .combine(_allApps) { splitEntities, _ ->
            splitEntities.count { it.isBypassed }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _auditReport = MutableStateFlow<NetworkAuditReport?>(null)
    val auditReport: StateFlow<NetworkAuditReport?> = _auditReport.asStateFlow()

    private val _isAuditing = MutableStateFlow(false)
    val isAuditing: StateFlow<Boolean> = _isAuditing.asStateFlow()

    private val _quickDnsCheckResult = MutableStateFlow<QuickDnsLatencyResult?>(null)
    val quickDnsCheckResult: StateFlow<QuickDnsLatencyResult?> = _quickDnsCheckResult.asStateFlow()

    private val _shieldToggleFeedback = MutableSharedFlow<ShieldToggleFeedback>(extraBufferCapacity = 4)
    val shieldToggleFeedback: SharedFlow<ShieldToggleFeedback> = _shieldToggleFeedback.asSharedFlow()

    private val _isCheckingQuickDns = MutableStateFlow(false)
    val isCheckingQuickDns: StateFlow<Boolean> = _isCheckingQuickDns.asStateFlow()

    private val _tunnelSpeedResult = MutableStateFlow<TunnelSpeedResult?>(null)
    val tunnelSpeedResult: StateFlow<TunnelSpeedResult?> = _tunnelSpeedResult.asStateFlow()

    private val _isRunningSpeedTest = MutableStateFlow(false)
    val isRunningSpeedTest: StateFlow<Boolean> = _isRunningSpeedTest.asStateFlow()

    private val _dnsProviderLatencies = MutableStateFlow<Map<DnsProvider, Int>>(emptyMap())
    val dnsProviderLatencies: StateFlow<Map<DnsProvider, Int>> = _dnsProviderLatencies.asStateFlow()

    private val _isPingingDnsProviders = MutableStateFlow(false)
    val isPingingDnsProviders: StateFlow<Boolean> = _isPingingDnsProviders.asStateFlow()

    private val _isPingingServers = MutableStateFlow(false)
    val isPingingServers: StateFlow<Boolean> = _isPingingServers.asStateFlow()

    private val _isMeasuringFastestDns = MutableStateFlow(false)
    val isMeasuringFastestDns: StateFlow<Boolean> = _isMeasuringFastestDns.asStateFlow()

    val hotspotProxyState: StateFlow<com.example.vpn.HotspotProxyState> =
        com.example.vpn.HotspotProxyServer.state

    private val _rotationCountdownSeconds = MutableStateFlow(5 * 60)
    val rotationCountdownSeconds: StateFlow<Int> = _rotationCountdownSeconds.asStateFlow()

    val nextRotationServer: StateFlow<VpnServerProfile?> = combine(
        serverProfiles,
        vpnState
    ) { profiles, _ ->
        val selectedId = profiles.firstOrNull { it.isSelected }?.id
        pickNextRemoteProfile(profiles, selectedId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _appUpdateStatus = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.Idle)
    val appUpdateStatus: StateFlow<AppUpdateStatus> = _appUpdateStatus.asStateFlow()

    private val _rollbackStatus = MutableStateFlow<RollbackStatus>(RollbackStatus.Hidden)
    val rollbackStatus: StateFlow<RollbackStatus> = _rollbackStatus.asStateFlow()

    private val _pendingIkev2ConsentIntent = MutableStateFlow<Intent?>(null)
    val pendingIkev2ConsentIntent: StateFlow<Intent?> = _pendingIkev2ConsentIntent.asStateFlow()

    private var pendingIkev2Profile: VpnServerProfile? = null
    private var pendingIkev2IsRotation: Boolean = false

    private val _pendingOpenVpnAuthProfile = MutableStateFlow<VpnServerProfile?>(null)
    val pendingOpenVpnAuthProfile: StateFlow<VpnServerProfile?> = _pendingOpenVpnAuthProfile.asStateFlow()

    private val vpnControlMutex = app.vpnControlMutex
    private val updateMutex = Mutex()
    private var rollbackJob: Job? = null
    private var updateDownloadPollJob: Job? = null
    private var cachedRollbackReleases: List<AppReleaseInfo> = emptyList()
    private var lastKnownUpdateRelease: AppReleaseInfo? = null
    private var ipRefreshJob: Job? = null
    private var isGameBoosterScreenVisible: Boolean = false
    private var isAboutScreenVisible: Boolean = false
    private var telemetryLoopJob: Job? = null
    private var aboutTelemetryLoopJob: Job? = null
    private var pingLoopJob: Job? = null
    private var pingNetworkChangeJob: Job? = null

    private val isAnyRemoteTunnelRunning: Boolean
        get() = wgManager.isTunnelRunning || openVpnManager.isTunnelRunning || ikev2Manager.isTunnelRunning

    init {
        com.example.system.SecurityLogStore.ensureLoaded(app)
        viewModelScope.launch {
            runCatching { repository.ensureSeeded() }
            refreshPublicIp()
            loadInstalledApps()
            refreshBatteryOptimizationStatus()
            runCatching { app.evaluatePublicWifiWatchdog() }
            val restoredActiveDownload = restoreActiveUpdateDownloadIfAny()
            if (!restoredActiveDownload) {
                checkForAppUpdateInternal(isAutoCheck = true)
            }
        }
        startRotationTicker()
        viewModelScope.launch {
            stateHolder.state
                .map { it.connectionState }
                .distinctUntilChanged()
                .collect { connState ->
                    if (connState == com.example.vpn.VpnConnectionState.CONNECTED) {
                        restartVpnAutoOffTimer(preferences.value.vpnAutoOffMinutes)
                    } else {
                        vpnAutoOffJob?.cancel()
                        vpnAutoOffJob = null
                        stateHolder.setVpnAutoOffRemaining(0)
                    }
                }
        }
    }

    @Volatile
    private var isAppInForeground: Boolean = true

    fun setAppForeground(foreground: Boolean) {
        if (isAppInForeground == foreground) return
        isAppInForeground = foreground
        if (foreground) {
            if (isGameBoosterScreenVisible) syncTelemetryLoops(true)
            if (isAboutScreenVisible) startAboutTelemetryLoopIfNeeded()
        } else {
            syncTelemetryLoops(false)
            aboutTelemetryLoopJob?.cancel()
            aboutTelemetryLoopJob = null
        }
    }

    fun setGameBoosterScreenVisible(visible: Boolean) {
        if (isGameBoosterScreenVisible == visible) return
        isGameBoosterScreenVisible = visible
        syncTelemetryLoops(visible && isAppInForeground)
    }

    private fun syncTelemetryLoops(shouldRun: Boolean) {
        if (shouldRun) {
            gameBoosterSystemController.registerBatteryReceiver("viewmodel")
            refreshSystemTelemetry()
            if (telemetryLoopJob?.isActive != true) {
                telemetryLoopJob = viewModelScope.launch {
                    while (isActive) {
                        delay(2000L)
                        refreshSystemTelemetry()
                    }
                }
            }
            if (pingLoopJob?.isActive != true) {
                pingLoopJob = viewModelScope.launch {
                    while (isActive) {
                        val ms = runCatching { auditEngine.measureRealNetworkLatencyMs() }.getOrDefault(-1)
                        _livePingMs.value = ms
                        if (ms <= 0) {
                            _gamingLatency.value = null
                        }
                        delay(3000L)
                    }
                }
            }
            if (pingNetworkChangeJob?.isActive != true) {
                pingNetworkChangeJob = viewModelScope.launch {
                    app.networkChangeSignal.collect {
                        val ms = runCatching { auditEngine.measureRealNetworkLatencyMs() }.getOrDefault(-1)
                        _livePingMs.value = ms
                        if (ms <= 0) {
                            _gamingLatency.value = null
                        }
                    }
                }
            }
        } else {
            telemetryLoopJob?.cancel()
            telemetryLoopJob = null
            pingLoopJob?.cancel()
            pingLoopJob = null
            pingNetworkChangeJob?.cancel()
            pingNetworkChangeJob = null
            gameBoosterSystemController.unregisterBatteryReceiver("viewmodel")
        }
    }

    fun refreshSystemTelemetry() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val telemetry = runCatching { gameBoosterSystemController.readSystemTelemetry() }.getOrNull()
            if (telemetry != null) {
                _systemTelemetry.value = telemetry
            }
        }
    }

    fun syncGameBoosterPermissionsOnResume() {
        viewModelScope.launch {
            val prefs = preferences.value
            if (!gameBoosterSystemController.hasOverlayPermission()) {
                if (GameHudOverlayService.isRunning) {
                    GameHudOverlayService.stop(app)
                }
                if (prefs.gameFloatingHudEnabled) {
                    runCatching { repository.setGameFloatingHudEnabled(false) }
                }
            }
            if (!gameBoosterSystemController.hasDndPermission() && prefs.gameOptimizeDndEnabled) {
                runCatching { repository.setGameOptimizeDndEnabled(false) }
            }
            if (!gameBoosterSystemController.hasWriteSettingsPermission() && prefs.gameOptimizeRotationLockEnabled) {
                runCatching { repository.setGameOptimizeRotationLockEnabled(false) }
            }
            if (isGameBoosterScreenVisible) {
                refreshSystemTelemetry()
            }
        }
    }

    fun setAboutScreenVisible(visible: Boolean) {
        if (isAboutScreenVisible == visible) return
        isAboutScreenVisible = visible
        if (visible && isAppInForeground) {
            startAboutTelemetryLoopIfNeeded()
        } else {
            aboutTelemetryLoopJob?.cancel()
            aboutTelemetryLoopJob = null
            if (!visible) {
                updateDownloadPollJob?.cancel()
                updateDownloadPollJob = null
            }
        }
    }

    private fun startAboutTelemetryLoopIfNeeded() {
        refreshDeviceTelemetry()
        viewModelScope.launch {
            restoreActiveUpdateDownloadIfAny()
        }
        if (aboutTelemetryLoopJob?.isActive != true) {
            aboutTelemetryLoopJob = viewModelScope.launch {
                while (isActive) {
                    refreshDeviceTelemetry()
                    delay(3000L)
                }
            }
        }
    }

    fun refreshDeviceTelemetry() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val snap = runCatching {
                deviceTelemetryReader.readSnapshot(
                    vpnState = vpnState.value,
                    dnsProvider = preferences.value.dnsProvider
                )
            }.getOrNull()
            if (snap != null) {
                _deviceTelemetry.value = snap
            }
        }
    }

    override fun onCleared() {
        telemetryLoopJob?.cancel()
        aboutTelemetryLoopJob?.cancel()
        updateDownloadPollJob?.cancel()
        pingLoopJob?.cancel()
        pingNetworkChangeJob?.cancel()
        gameBoosterSystemController.unregisterBatteryReceiver("viewmodel")
        super.onCleared()
    }

    private fun startRotationTicker() {
        viewModelScope.launch {
            var lastIntervalMin = preferences.value.autoIpRotationIntervalMinutes
            var lastEnabled = preferences.value.autoIpRotationEnabled
            _rotationCountdownSeconds.value = lastIntervalMin * 60

            while (isActive) {
                try {
                    delay(1000L)
                    val prefs = preferences.value
                    if (prefs.autoIpRotationIntervalMinutes != lastIntervalMin ||
                        prefs.autoIpRotationEnabled != lastEnabled
                    ) {
                        lastIntervalMin = prefs.autoIpRotationIntervalMinutes
                        lastEnabled = prefs.autoIpRotationEnabled
                        _rotationCountdownSeconds.value = lastIntervalMin * 60
                    }

                    val hasRemotePool = serverProfiles.value.any { !it.isLocalDnsOnly && it.rawConfig.isNotBlank() }
                    val state = vpnState.value
                    val shouldTick = prefs.autoIpRotationEnabled &&
                        hasRemotePool &&
                        state.connectionState == VpnConnectionState.CONNECTED &&
                        !state.isRotatingIp &&
                        !vpnControlMutex.isLocked

                    if (shouldTick) {
                        val nextTick = _rotationCountdownSeconds.value - 1
                        if (nextTick <= 0) {
                            _rotationCountdownSeconds.value = prefs.autoIpRotationIntervalMinutes * 60
                            vpnControlMutex.withLock {
                                performRotateIpLocked()
                            }
                        } else {
                            _rotationCountdownSeconds.value = nextTick
                        }
                    } else if (!prefs.autoIpRotationEnabled || state.connectionState == VpnConnectionState.DISCONNECTED) {
                        _rotationCountdownSeconds.value = prefs.autoIpRotationIntervalMinutes * 60
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    delay(1000L)
                }
            }
        }
    }

    fun refreshBatteryOptimizationStatus() {
        _isIgnoringBatteryOptimizations.value = checkIgnoringBatteryOptimizations()
    }

    private fun checkIgnoringBatteryOptimizations(): Boolean {
        val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(app.packageName) }.getOrDefault(false)
    }

    fun refreshPublicIp(preferVpnNetwork: Boolean = isAnyRemoteTunnelRunning) {
        viewModelScope.launch {
            _isFetchingIp.value = true
            try {
                _publicIpInfo.value = auditEngine.fetchPublicIpInfo(preferVpnNetwork = preferVpnNetwork)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (_publicIpInfo.value.ip.isBlank()) {
                    _publicIpInfo.value = PublicIpInfo(ip = "Unavailable")
                }
            } finally {
                _isFetchingIp.value = false
            }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            try {
                val selected = repository.getSplitTunnelPackages().toSet()
                val customGames = repository.preferencesFlow.first().customGamePackages
                _allApps.value = repository.loadLaunchableApps(selected, customGames)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep previously loaded app list if package manager fails
            }
        }
    }

    fun startVpnService() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                startVpnServiceLocked()
            }
        }
    }

    private suspend fun startVpnServiceLocked(isRotation: Boolean = false) {
        try {
            app.cancelQuickPauseOnUserAction()
            val initialPrefs = repository.preferencesFlow.first()
            if (initialPrefs.gameBoosterEnabled || initialPrefs.gameNetworkFirewallEnabled ||
                GameNetworkVpnService.isRunning || GameNetworkVpnService.isWifiLocked
            ) {
                runCatching { app.finishAndSaveGameSessionSummary() }
                runCatching { repository.disableGameBoosterAndRestore() }
                runCatching { repository.setGameNetworkFirewallEnabled(false) }
                stateHolder.clearGameBoosterState()
                GameHudOverlayService.stop(app)
                app.stopGameNetworkFirewallLocked(restoreDesiredShieldIfNeeded = false)
                runCatching { gameBoosterSystemController.restoreSystemOptimizations(null) }
            }
            val profile = repository.getSelectedServer()
            val prefs = repository.preferencesFlow.first()
            val storedSplitPackages = repository.getSplitTunnelPackages()
            val effectiveSplitMode = SecurityDataRepository.resolveEffectiveSplitMode(prefs)
            val splitPackages = SecurityDataRepository.resolveEffectiveSplitPackages(prefs, storedSplitPackages)

            runCatching { repository.setVpnDesiredActive(true) }

            if (profile != null && !profile.isLocalDnsOnly && profile.rawConfig.isNotBlank()) {
                val preVpnIp = _publicIpInfo.value.ip
                val adDns = WireGuardTunnelManager.resolveAdBlockDns(
                    adBlockEnabled = prefs.adBlockEnabled,
                    trackerBlockEnabled = prefs.trackerBlockEnabled,
                    malwareBlockEnabled = prefs.malwareBlockEnabled,
                    preferredDnsProvider = prefs.dnsProvider,
                    gameBoosterEnabled = false,
                    socialBlockEnabled = prefs.socialBlockEnabled,
                    gamblingBlockEnabled = prefs.gamblingBlockEnabled,
                    customDnsIpv4 = prefs.customDnsIpv4
                )

                when (profile.protocol) {
                    VpnProtocol.OPENVPN.name -> {
                        val hasConsent = runCatching { VpnService.prepare(app) }.getOrNull() == null
                        if (!hasConsent) {
                            runCatching { repository.setVpnDesiredActive(false) }
                            _isFetchingIp.value = false
                            if (isRotation) stateHolder.setRotatingIp(false)
                            stateHolder.setError("VPN permission is required before starting OpenVPN.")
                            return
                        }
                        val parsed = OpenVpnConfigParser.parse(profile.rawConfig, profile.name).getOrNull()
                        if (parsed?.requiresUserPassPrompt == true && profile.authUsername.isBlank()) {
                            runCatching { repository.setVpnDesiredActive(false) }
                            _isFetchingIp.value = false
                            if (isRotation) {
                                stateHolder.setRotatingIp(false)
                            }
                            _pendingOpenVpnAuthProfile.value = profile
                            return
                        }

                        _publicIpInfo.value = PublicIpInfo("")
                        _isFetchingIp.value = true
                        stopOtherTunnelsLocked(keepProtocol = VpnProtocol.OPENVPN.name)
                        app.syncKeepAliveForRemoteVpn(true)

                        openVpnManager.connect(
                            profile = profile,
                            splitMode = effectiveSplitMode,
                            splitPackages = splitPackages,
                            adBlockDnsServers = adDns,
                            isRotation = isRotation
                        ) {
                            schedulePublicIpRefreshAfterConnect(
                                expectVpnNetwork = true,
                                previousIpToReplace = preVpnIp
                            )
                        }
                    }

                    VpnProtocol.IKEV2.name -> {
                        _publicIpInfo.value = PublicIpInfo("")
                        _isFetchingIp.value = true
                        stopOtherTunnelsLocked(keepProtocol = VpnProtocol.IKEV2.name)
                        app.syncKeepAliveForRemoteVpn(true)

                        when (val outcome = ikev2Manager.connect(
                            profile = profile,
                            isRotation = isRotation
                        ) {
                            schedulePublicIpRefreshAfterConnect(
                                expectVpnNetwork = true,
                                previousIpToReplace = preVpnIp
                            )
                        }) {
                            Ikev2ConnectOutcome.Started -> Unit
                            is Ikev2ConnectOutcome.NeedsConsent -> {
                                _isFetchingIp.value = false
                                app.syncKeepAliveForRemoteVpn(false)
                                pendingIkev2Profile = profile
                                pendingIkev2IsRotation = isRotation
                                _pendingIkev2ConsentIntent.value = outcome.intent
                            }
                            is Ikev2ConnectOutcome.Failed -> {
                                _isFetchingIp.value = false
                                app.syncKeepAliveForRemoteVpn(false)
                                runCatching { repository.setVpnDesiredActive(false) }
                            }
                        }
                    }

                    else -> {
                        val hasConsent = (runCatching { GoBackend.VpnService.prepare(app) }.getOrNull()
                            ?: runCatching { VpnService.prepare(app) }.getOrNull()) == null
                        if (!hasConsent) {
                            runCatching { repository.setVpnDesiredActive(false) }
                            _isFetchingIp.value = false
                            if (isRotation) stateHolder.setRotatingIp(false)
                            stateHolder.setError("VPN permission is required before starting WireGuard.")
                            return
                        }
                        _publicIpInfo.value = PublicIpInfo("")
                        _isFetchingIp.value = true
                        stopOtherTunnelsLocked(keepProtocol = VpnProtocol.WIREGUARD.name)
                        app.syncKeepAliveForRemoteVpn(true)

                        wgManager.connect(
                            profile = profile,
                            splitMode = effectiveSplitMode,
                            splitPackages = splitPackages,
                            adBlockDnsServers = adDns,
                            isRotation = isRotation
                        ) {
                            schedulePublicIpRefreshAfterConnect(
                                expectVpnNetwork = true,
                                previousIpToReplace = preVpnIp
                            )
                        }
                    }
                }
            } else {
                app.syncKeepAliveForRemoteVpn(false)
                stopOtherTunnelsLocked(keepProtocol = VpnProtocol.LOCAL_SHIELD.name)
                if (AegisVpnService.isRunning) {
                    stopLocalDnsServiceAndAwait()
                }
                startLocalDnsServiceOnly()
                schedulePublicIpRefreshAfterConnect(expectVpnNetwork = false, previousIpToReplace = "")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            _isFetchingIp.value = false
            stateHolder.setError(t.message ?: "Unable to start VPN service")
        }
    }

    private suspend fun stopOtherTunnelsLocked(keepProtocol: String) {
        var stoppedSomething = false
        if (keepProtocol != VpnProtocol.LOCAL_SHIELD.name) {
            if (AegisVpnService.isRunning ||
                (vpnState.value.isLocalDnsOnly && vpnState.value.connectionState != VpnConnectionState.DISCONNECTED)
            ) {
                stopLocalDnsServiceAndAwait()
                stoppedSomething = true
            }
        }
        if (keepProtocol != VpnProtocol.WIREGUARD.name && wgManager.isTunnelRunning) {
            wgManager.disconnect()
            stoppedSomething = true
        }
        if (keepProtocol != VpnProtocol.OPENVPN.name && openVpnManager.isTunnelRunning) {
            openVpnManager.disconnect()
            stoppedSomething = true
        }
        if (keepProtocol != VpnProtocol.IKEV2.name && ikev2Manager.isTunnelRunning) {
            ikev2Manager.disconnect()
            stoppedSomething = true
        }
        if (GameNetworkVpnService.isRunning || GameNetworkVpnService.isWifiLocked) {
            app.stopGameNetworkFirewallLocked(restoreDesiredShieldIfNeeded = false)
            stoppedSomething = true
        }
        if (stoppedSomething) {
            delay(250L)
        }
    }

    fun onIkev2ConsentResult(granted: Boolean) {
        _pendingIkev2ConsentIntent.value = null
        viewModelScope.launch {
            vpnControlMutex.withLock {
                val target = pendingIkev2Profile
                val isRotation = pendingIkev2IsRotation
                pendingIkev2Profile = null
                pendingIkev2IsRotation = false

                if (!granted) {
                    runCatching { repository.setVpnDesiredActive(false) }
                    stateHolder.setDisconnected()
                    return@withLock
                }

                if (target != null) {
                    runCatching { repository.selectServer(target.id) }
                }
                startVpnServiceLocked(isRotation = isRotation)
            }
        }
    }

    fun submitOpenVpnCredentialsAndConnect(profileId: Long, username: String, password: String) {
        viewModelScope.launch {
            runCatching { repository.updateServerCredentials(profileId, username.trim(), password) }
            _pendingOpenVpnAuthProfile.value = null
            vpnControlMutex.withLock {
                runCatching { repository.selectServer(profileId) }
                startVpnServiceLocked()
            }
        }
    }

    fun dismissOpenVpnCredentialsPrompt() {
        _pendingOpenVpnAuthProfile.value = null
    }

    fun stopVpnService() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                stopVpnServiceLocked()
            }
        }
    }

    private suspend fun stopVpnServiceLocked() {
        try {
            app.cancelQuickPauseOnUserAction()
            ipRefreshJob?.cancel()
            pendingIkev2Profile = null
            _pendingIkev2ConsentIntent.value = null
            runCatching { repository.setVpnDesiredActive(false) }
            runCatching { app.finishAndSaveGameSessionSummary() }
            runCatching { repository.disableGameBoosterAndRestore() }
            stateHolder.clearGameBoosterState()
            app.syncKeepAliveForRemoteVpn(false)
            if (wgManager.isTunnelRunning) {
                wgManager.disconnect()
            }
            if (openVpnManager.isTunnelRunning) {
                openVpnManager.disconnect()
            }
            if (ikev2Manager.isTunnelRunning) {
                ikev2Manager.disconnect()
            }
            stopLocalDnsServiceAndAwait()
            app.stopGameNetworkFirewallLocked(restoreDesiredShieldIfNeeded = false)
            stateHolder.setDisconnected()
            _rotationCountdownSeconds.value = preferences.value.autoIpRotationIntervalMinutes * 60
            delay(450L)
            refreshPublicIp(preferVpnNetwork = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            stateHolder.setDisconnected()
        }
    }

    fun selectGameForBooster(appItem: InstalledAppItem) {
        viewModelScope.launch {
            runCatching {
                repository.setSelectedGameApp(appItem.packageName, appItem.appName)
            }
            if (GameNetworkVpnService.isRunning || vpnState.value.isGameNetworkFirewallActive) {
                vpnControlMutex.withLock {
                    runCatching { app.finishAndSaveGameSessionSummary() }
                    if (preferences.value.gameBoosterEnabled) {
                        runCatching {
                            repository.enableGameBooster(
                                packageName = appItem.packageName,
                                appName = appItem.appName,
                                fastestDnsProvider = gamingLatency.value?.fastestProvider ?: preferences.value.dnsProvider
                            )
                        }
                        stateHolder.setGameBoosterState(
                            active = true,
                            gamePackage = appItem.packageName,
                            gameName = appItem.appName,
                            pingMs = vpnState.value.gamePingMs,
                            jitterMs = vpnState.value.gameJitterMs,
                            pingReductionMs = vpnState.value.gamePingReductionMs,
                            dnsLabel = "1.1.1.1 / 8.8.8.8"
                        )
                    }
                    app.startGameNetworkFirewallLocked(appItem.packageName, appItem.appName)
                    app.beginGameSessionTracking(
                        packageName = appItem.packageName,
                        gameName = appItem.appName,
                        initialPingMs = vpnState.value.gamePingMs
                    )
                }
            } else if (preferences.value.gameBoosterEnabled) {
                activateGameNetworkBoost(appItem, launchAfter = false)
            }
        }
    }

    fun measureGamingPingAndJitter() {
        viewModelScope.launch {
            _isMeasuringGamingLatency.value = true
            try {
                val prefs = preferences.value
                val result = auditEngine.measureGamingLatencyAndDns(
                    currentProvider = prefs.dnsProvider,
                    preferVpnNetwork = isAnyRemoteTunnelRunning
                )
                _gamingLatency.value = result
                _livePingMs.value = result.pingMs
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _livePingMs.value = -1
            } finally {
                _isMeasuringGamingLatency.value = false
            }
        }
    }

    fun runPreGameNetworkCheck() {
        viewModelScope.launch {
            if (_isRunningPreGameCheck.value) return@launch
            _isRunningPreGameCheck.value = true
            try {
                val result = auditEngine.runPreGameNetworkCheck()
                _preGameCheckResult.value = result
                if (result.avgPingMs > 0) {
                    _livePingMs.value = result.avgPingMs
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep UI responsive
            } finally {
                _isRunningPreGameCheck.value = false
            }
        }
    }

    fun activateGameNetworkBoost(
        game: InstalledAppItem,
        activity: Activity? = null,
        launchAfter: Boolean = true
    ) {
        viewModelScope.launch {
            _isActivatingGameBooster.value = true
            try {
                val latestPrefs = preferences.value
                val compatMode = latestPrefs.gameTurboCompatMode
                val profile = latestPrefs.perGameProfiles[game.packageName]
                val effectiveAutoHud = (profile?.autoHud ?: latestPrefs.gameFloatingHudEnabled) &&
                    gameBoosterSystemController.hasOverlayPermission()
                if (compatMode) {
                    // Keep Game Turbo in charge of DND/rotation/brightness, while still allowing
                    // our lightweight FPS/Ping HUD shifted clear of the Game Turbo sidebar.
                    _lastBoostExecution.value = null
                    refreshSystemTelemetry()
                } else {
                    val effectiveRotationLock = (profile?.rotationLock ?: latestPrefs.gameOptimizeRotationLockEnabled) &&
                        gameBoosterSystemController.hasWriteSettingsPermission()
                    val effectiveBrightnessLock = (profile?.brightnessLock ?: false) &&
                        gameBoosterSystemController.hasWriteSettingsPermission()

                    val boostExec = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        gameBoosterSystemController.performSystemBoost(
                            enableDnd = latestPrefs.gameOptimizeDndEnabled && gameBoosterSystemController.hasDndPermission(),
                            lockLandscape = effectiveRotationLock,
                            activity = activity,
                            lockBrightness = effectiveBrightnessLock,
                            targetBrightness = profile?.lockedBrightnessValue?.takeIf { it > 0 }
                        )
                    }
                    _lastBoostExecution.value = boostExec
                    refreshSystemTelemetry()
                }
                if (effectiveAutoHud) {
                    GameHudOverlayService.start(app)
                }

                vpnControlMutex.withLock {
                    app.cancelQuickPauseOnUserAction()
                    val currentPrefs = preferences.value
                    val measurement = auditEngine.measureGamingLatencyAndDns(
                        currentProvider = currentPrefs.dnsProvider,
                        preferVpnNetwork = false
                    )
                    _gamingLatency.value = measurement
                    _livePingMs.value = measurement.pingMs

                    val fastestDns = measurement.fastestProvider
                    runCatching { app.clearAppTempCache() }
                    repository.enableGameBooster(
                        packageName = game.packageName,
                        appName = game.appName,
                        fastestDnsProvider = fastestDns
                    )
                    stateHolder.setGameBoosterState(
                        active = true,
                        gamePackage = game.packageName,
                        gameName = game.appName,
                        pingMs = measurement.pingMs,
                        jitterMs = measurement.jitterMs,
                        pingReductionMs = measurement.pingReductionMs,
                        dnsLabel = "1.1.1.1 / 8.8.8.8"
                    )
                    app.disconnectAllNonGameVpnTunnelsLocked()
                    stateHolder.setDisconnected()
                    app.startGameNetworkFirewallLocked(
                        gamePackage = game.packageName,
                        gameName = game.appName
                    )
                    app.beginGameSessionTracking(
                        packageName = game.packageName,
                        gameName = game.appName,
                        initialPingMs = measurement.pingMs
                    )
                }
                if (launchAfter) {
                    delay(300L)
                    _pendingLaunchGamePackage.value = game.packageName
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                stateHolder.setError(t.message ?: "Unable to activate Game Booster")
            } finally {
                _isActivatingGameBooster.value = false
            }
        }
    }

    fun launchBoostedGame(packageName: String) {
        if (packageName.isNotBlank()) {
            _pendingLaunchGamePackage.value = packageName
        }
    }

    fun consumePendingLaunchGame() {
        _pendingLaunchGamePackage.value = null
    }

    fun resolveGameItemForPackage(packageName: String): InstalledAppItem? {
        val clean = packageName.trim()
        if (clean.isEmpty()) return null
        _allApps.value.firstOrNull { it.packageName == clean }?.let { return it }
        val pm = app.packageManager
        val appLabel = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(clean, android.content.pm.PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(clean, 0)
            }
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(clean)
        return InstalledAppItem(
            packageName = clean,
            appName = appLabel,
            icon = null,
            isSelectedForSplit = false,
            isGame = true
        )
    }

    fun handleGameShortcutLaunch(packageName: String, activity: Activity?) {
        val item = resolveGameItemForPackage(packageName) ?: return
        viewModelScope.launch {
            runCatching { repository.setSelectedGameApp(item.packageName, item.appName) }
            activateGameNetworkBoost(item, activity = activity, launchAfter = true)
        }
    }

    fun deactivateGameBooster(activity: Activity? = null) {
        gameBoosterSystemController.restoreSystemOptimizations(activity)
        GameHudOverlayService.stop(app)
        _lastBoostExecution.value = null
        refreshSystemTelemetry()
        app.stopGameBoosterAsync {
            measureGamingPingAndJitter()
        }
    }

    fun cleanRamForGamingNow(onDone: (Long) -> Unit = { _ -> }) {
        viewModelScope.launch {
            val freedMb = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                gameBoosterSystemController.cleanRam()
            }
            refreshSystemTelemetry()
            onDone(freedMb)
        }
    }

    fun addManualGamePackage(packageName: String, onNotFoundOrAdded: (Boolean) -> Unit = {}) {
        val clean = packageName.trim()
        if (clean.isEmpty()) {
            onNotFoundOrAdded(false)
            return
        }
        viewModelScope.launch {
            runCatching { repository.addCustomGamePackage(clean) }
            loadInstalledApps()
            val pm = app.packageManager
            val label = runCatching {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(clean, android.content.pm.PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(clean, 0)
                }
                pm.getApplicationLabel(info).toString()
            }.getOrDefault(clean)
            runCatching { repository.setSelectedGameApp(clean, label) }
            onNotFoundOrAdded(true)
        }
    }

    fun removeManualGamePackage(packageName: String) {
        viewModelScope.launch {
            val wasSelected = preferences.value.gameBoosterPackage == packageName
            val wasActive = vpnState.value.boostedGamePackage == packageName &&
                (vpnState.value.isGameBoosterActive || vpnState.value.isGameNetworkFirewallActive)
            runCatching { repository.removeCustomGamePackage(packageName) }
            if (wasActive) {
                deactivateGameBooster()
            }
            if (wasSelected) {
                runCatching { repository.setSelectedGameApp("", "") }
            }
            loadInstalledApps()
        }
    }

    fun setGameOptimizeDndEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !gameBoosterSystemController.hasDndPermission()) {
                runCatching { repository.setGameOptimizeDndEnabled(false) }
                refreshSystemTelemetry()
                return@launch
            }
            runCatching { repository.setGameOptimizeDndEnabled(enabled) }
            gameBoosterSystemController.setDndEnabled(enabled)
            refreshSystemTelemetry()
        }
    }

    fun toggleDndNow(): Boolean {
        val res = gameBoosterSystemController.toggleDndQuick()
        refreshSystemTelemetry()
        return res
    }

    fun setGameOptimizeRotationLockEnabled(enabled: Boolean, activity: Activity? = null) {
        viewModelScope.launch {
            if (enabled && !gameBoosterSystemController.hasWriteSettingsPermission()) {
                runCatching { repository.setGameOptimizeRotationLockEnabled(false) }
                refreshSystemTelemetry()
                return@launch
            }
            if (enabled) {
                val applied = gameBoosterSystemController.applyRotationLock(true, activity)
                runCatching { repository.setGameOptimizeRotationLockEnabled(applied) }
            } else {
                runCatching { repository.setGameOptimizeRotationLockEnabled(false) }
                gameBoosterSystemController.applyRotationLock(false, activity)
            }
            refreshSystemTelemetry()
        }
    }

    fun setGameFloatingHudEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !gameBoosterSystemController.hasOverlayPermission()) {
                runCatching { repository.setGameFloatingHudEnabled(false) }
                refreshSystemTelemetry()
                return@launch
            }
            runCatching { repository.setGameFloatingHudEnabled(enabled) }
            if (enabled) {
                GameHudOverlayService.start(app)
            } else {
                GameHudOverlayService.stop(app)
            }
            refreshSystemTelemetry()
        }
    }

    fun setGameTurboCompatMode(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setGameTurboCompatMode(enabled) }
            // Keep existing HUD visible if enabled; GameHudOverlayService shifts edge offset automatically.
            refreshSystemTelemetry()
        }
    }

    fun setMockLocationCoordinates(lat: String, lng: String) {
        viewModelScope.launch {
            runCatching { repository.setMockLocationCoordinates(lat, lng) }
        }
    }

    fun setMockLocationFavorites(favorites: List<com.example.location.MockLocationPreset>) {
        viewModelScope.launch {
            runCatching { repository.setMockLocationFavorites(favorites) }
        }
    }

    fun setMockLocationMode(mode: com.example.data.preferences.MockLocationMode) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setMockLocationMode(mode) }
        }
    }

    fun setMockJumpIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setMockJumpIntervalSeconds(seconds) }
        }
    }

    fun setMockJumpRadiusMeters(meters: Int) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setMockJumpRadiusMeters(meters) }
        }
    }

    fun setMockShuffleSavedList(shuffle: Boolean) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setMockShuffleSavedList(shuffle) }
        }
    }

    fun setNetworkAccelerationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setNetworkAccelerationEnabled(enabled) }
            if (enabled) {
                measureFastestDnsAndApply()
            }
        }
    }

    fun measureFastestDnsAndApply(onResult: ((String, Int) -> Unit)? = null) {
        if (_isMeasuringFastestDns.value) return
        viewModelScope.launch {
            _isMeasuringFastestDns.value = true
            try {
                val fastest = com.example.vpn.FastDnsProbe.probeFastest()
                if (fastest != null) {
                    app.preferencesRepository.setFastestDnsResult(fastest.provider.name, fastest.latencyMs)
                    app.vpnStateHolder.setFastestDns(fastest.provider.label, fastest.latencyMs)
                    if (preferences.value.networkAccelerationEnabled) {
                        runCatching { repository.setDnsProvider(fastest.provider) }
                    }
                    onResult?.invoke(fastest.provider.label, fastest.latencyMs)
                } else {
                    onResult?.invoke("", -1)
                }
            } finally {
                _isMeasuringFastestDns.value = false
            }
        }
    }

    fun setPreferredMtuMode(mtu: Int) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setPreferredMtuMode(mtu) }
        }
    }

    fun setDnsRaceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setDnsRaceEnabled(enabled) }
        }
    }

    fun setTcpUdpFastPathEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setTcpUdpFastPathEnabled(enabled) }
            val prefs = preferences.value
            com.example.vpn.HotspotProxyServer.updateRules(
                blockAdsAndTrackers = prefs.adBlockEnabled || prefs.trackerBlockEnabled,
                blockGamblingPhishing = prefs.gamblingBlockEnabled,
                customBlocklist = prefs.customDnsBlocklist,
                customAllowlist = prefs.customDnsAllowlist,
                fastPathEnabled = enabled
            )
        }
    }

    fun toggleHotspotProxy(enabled: Boolean) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val prefs = preferences.value
            com.example.vpn.HotspotProxyServer.updateRules(
                blockAdsAndTrackers = prefs.adBlockEnabled || prefs.trackerBlockEnabled,
                blockGamblingPhishing = prefs.gamblingBlockEnabled,
                customBlocklist = prefs.customDnsBlocklist,
                customAllowlist = prefs.customDnsAllowlist,
                fastPathEnabled = prefs.tcpUdpFastPathEnabled
            )
            if (enabled) {
                val ok = com.example.vpn.HotspotProxyServer.start()
                runCatching { app.preferencesRepository.setHotspotProxyEnabled(ok) }
            } else {
                com.example.vpn.HotspotProxyServer.stop()
                runCatching { app.preferencesRepository.setHotspotProxyEnabled(false) }
            }
        }
    }

    private var vpnAutoOffJob: kotlinx.coroutines.Job? = null

    fun setAppLockPinHash(pinHash: String) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setAppLockPinHash(pinHash) }
        }
    }

    fun setAutoRestoreOnBootEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setAutoRestoreOnBootEnabled(enabled) }
        }
    }

    fun setMockAutoOffMinutes(minutes: Int) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setMockAutoOffMinutes(minutes) }
        }
    }

    fun setGameLowBandwidthMode(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setGameLowBandwidthMode(enabled) }
            if (enabled && com.example.game.GameNetworkVpnService.isRunning) {
                val gamePkg = com.example.game.GameNetworkVpnService.currentGamePackage
                val gameName = stateHolder.state.value.boostedGameName.ifBlank { gamePkg }
                if (gamePkg.isNotBlank()) {
                    vpnControlMutex.withLock {
                        app.startGameNetworkFirewallLocked(gamePkg, gameName)
                    }
                }
            }
        }
    }

    fun setVpnAutoOffMinutes(minutes: Int) {
        viewModelScope.launch {
            runCatching { app.preferencesRepository.setVpnAutoOffMinutes(minutes) }
            restartVpnAutoOffTimer(minutes)
        }
    }

    fun restartVpnAutoOffTimer(minutes: Int = preferences.value.vpnAutoOffMinutes) {
        vpnAutoOffJob?.cancel()
        vpnAutoOffJob = null
        if (minutes <= 0) {
            stateHolder.setVpnAutoOffRemaining(0)
            return
        }
        vpnAutoOffJob = viewModelScope.launch {
            var remaining = minutes * 60
            while (remaining > 0) {
                if (stateHolder.state.value.connectionState != com.example.vpn.VpnConnectionState.CONNECTED) {
                    stateHolder.setVpnAutoOffRemaining(0)
                    return@launch
                }
                stateHolder.setVpnAutoOffRemaining(remaining)
                delay(1000L)
                remaining--
            }
            stateHolder.setVpnAutoOffRemaining(0)
            if (stateHolder.state.value.connectionState == com.example.vpn.VpnConnectionState.CONNECTED) {
                stopVpnService()
            }
        }
    }

    fun addCustomProxyServer(
        name: String,
        host: String,
        port: Int,
        protocol: VpnProtocol,
        countryCode: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        val cleanHost = host.trim()
        val cleanPort = port
        if (cleanHost.isEmpty() || cleanHost.contains(' ') || cleanPort !in 1..65535) {
            onResult(Result.failure(IllegalArgumentException("Invalid host or port")))
            return
        }
        val cleanCountry = countryCode.trim().uppercase().take(2).ifBlank { "GL" }
        val cleanName = name.trim().ifBlank { "${protocol.displayName} $cleanHost:$cleanPort" }
        val profile = VpnServerProfile(
            name = cleanName,
            regionLabel = "$cleanCountry • $cleanHost:$cleanPort",
            countryCode = cleanCountry,
            host = cleanHost,
            port = cleanPort,
            protocol = protocol.name,
            dnsServer = "1.1.1.1",
            virtualIp = "10.88.0.2",
            latencyMs = -1,
            isCustom = true,
            isSelected = false,
            isLocalDnsOnly = false,
            mtu = 1280,
            rawConfig = "${protocol.name.lowercase()}://$cleanHost:$cleanPort"
        )
        viewModelScope.launch {
            try {
                val id = repository.addCustomServer(profile)
                val measured = auditEngine.measureTcpLatency(cleanHost, cleanPort)
                if (measured > 0) {
                    repository.updateServerLatency(id, measured)
                }
                onResult(Result.success(Unit))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onResult(Result.failure(t))
            }
        }
    }

    fun setGameNetworkFirewallEnabled(enabled: Boolean, selectedGame: InstalledAppItem? = selectedGameApp.value) {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                if (enabled) {
                    val pkg = selectedGame?.packageName
                        ?: preferences.value.gameBoosterPackage.ifBlank {
                            gamePickerApps.value.firstOrNull { it.isGame }?.packageName.orEmpty()
                        }
                    val name = selectedGame?.appName
                        ?: preferences.value.gameBoosterAppName.ifBlank { pkg }
                    val started = app.startGameNetworkFirewallLocked(pkg, name)
                    if (started) {
                        if (pkg.isNotBlank()) {
                            app.beginGameSessionTracking(
                                packageName = pkg,
                                gameName = name.ifBlank { pkg },
                                initialPingMs = _livePingMs.value
                            )
                        }
                        measureGamingPingAndJitter()
                    }
                } else {
                    runCatching { app.finishAndSaveGameSessionSummary() }
                    app.stopGameNetworkFirewallLocked(restoreDesiredShieldIfNeeded = false)
                }
            }
        }
    }

    fun setHudPositionLocked(locked: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setHudPositionLocked(locked) }
        }
    }

    fun setHudAutoFadeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setHudAutoFadeEnabled(enabled) }
        }
    }

    fun setThermalAlertThresholdC(thresholdC: Int) {
        viewModelScope.launch {
            runCatching { repository.setThermalAlertThresholdC(thresholdC) }
        }
    }

    fun updatePerGameProfile(profile: PerGameProfile, activity: Activity? = null) {
        viewModelScope.launch {
            runCatching { repository.upsertPerGameProfile(profile) }
            val state = vpnState.value
            val isActiveForGame = (state.isGameBoosterActive || state.isGameNetworkFirewallActive) &&
                state.boostedGamePackage == profile.packageName
            if (isActiveForGame) {
                if (!preferences.value.gameTurboCompatMode &&
                    gameBoosterSystemController.hasWriteSettingsPermission()
                ) {
                    gameBoosterSystemController.applyRotationLock(profile.rotationLock, activity)
                    gameBoosterSystemController.applyBrightnessLock(
                        lockBrightness = profile.brightnessLock,
                        targetBrightness = profile.lockedBrightnessValue.takeIf { it > 0 }
                    )
                }
                if (gameBoosterSystemController.hasOverlayPermission()) {
                    if (profile.autoHud) {
                        GameHudOverlayService.start(app)
                    } else {
                        GameHudOverlayService.stop(app)
                    }
                }
            }
        }
    }

    fun clearGameSessionHistory() {
        viewModelScope.launch {
            runCatching { repository.clearGameSessionSummaries() }
        }
    }

    fun toggleGameWhitelistPackage(packageName: String, allowed: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setGameWhitelistPackage(packageName, allowed) }
            if (GameNetworkVpnService.isRunning || vpnState.value.isGameNetworkFirewallActive) {
                vpnControlMutex.withLock {
                    val pkg = vpnState.value.boostedGamePackage
                        .ifBlank { preferences.value.gameBoosterPackage }
                    val name = vpnState.value.boostedGameName
                        .ifBlank { preferences.value.gameBoosterAppName.ifBlank { pkg } }
                    app.startGameNetworkFirewallLocked(pkg, name)
                }
            }
        }
    }

    fun setSnoozeDurationMinutes(minutes: Int) {
        viewModelScope.launch {
            runCatching { repository.setSnoozeDurationMinutes(minutes) }
        }
    }

    fun quickPauseSelectedDuration(minutes: Int = preferences.value.snoozeDurationMinutes) {
        ipRefreshJob?.cancel()
        app.quickPauseMinutesAsync(minutes)
    }

    fun quickPause5Minutes() {
        quickPauseSelectedDuration(preferences.value.snoozeDurationMinutes)
    }

    fun resumeQuickPause() {
        app.resumeQuickPauseAsync()
    }

    fun runQuickDnsLatencyCheck() {
        runQuickConnectionCheck()
    }

    fun runQuickConnectionCheck(onDone: ((Int, String) -> Unit)? = null) {
        viewModelScope.launch {
            _isCheckingQuickDns.value = true
            try {
                val isVpn = vpnState.value.connectionState == VpnConnectionState.CONNECTED
                val isLocalDns = isVpn && !isAnyRemoteTunnelRunning
                val provider = preferences.value.dnsProvider
                val customIp = preferences.value.customDnsIpv4
                val res = auditEngine.runQuickDnsAndLatencyCheck(
                    vpnActive = isVpn,
                    isLocalDnsOnly = isLocalDns,
                    selectedDnsProvider = provider,
                    customDnsIpv4 = customIp
                )
                _quickDnsCheckResult.value = res
                onDone?.invoke(res.latencyMs, if (provider == DnsProvider.CUSTOM && customIp.isNotBlank()) customIp else provider.label)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                onDone?.invoke(-1, preferences.value.dnsProvider.label)
            } finally {
                _isCheckingQuickDns.value = false
            }
        }
    }

    fun runTunnelSpeedBenchmark() {
        viewModelScope.launch {
            if (_isRunningSpeedTest.value) return@launch
            _isRunningSpeedTest.value = true
            try {
                val isVpn = vpnState.value.connectionState == VpnConnectionState.CONNECTED
                val isLocalDns = isVpn && !isAnyRemoteTunnelRunning
                val result = auditEngine.runTunnelSpeedBenchmark(
                    vpnActive = isVpn,
                    isLocalDnsOnly = isLocalDns,
                    selectedDnsProvider = preferences.value.dnsProvider,
                    customDnsIpv4 = preferences.value.customDnsIpv4
                )
                _tunnelSpeedResult.value = result
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep UI responsive
            } finally {
                _isRunningSpeedTest.value = false
            }
        }
    }

    fun pingAllDnsProviders() {
        viewModelScope.launch {
            _isPingingDnsProviders.value = true
            try {
                val customIp = preferences.value.customDnsIpv4
                val results = mutableMapOf<DnsProvider, Int>()
                for (provider in DnsProvider.entries) {
                    if (provider == DnsProvider.CUSTOM && !com.example.vpn.CustomDnsRulesHelper.isValidIpv4(customIp)) {
                        continue
                    }
                    val ms = auditEngine.pingDnsProvider(provider, customDnsIpv4 = customIp)
                    if (ms > 0) {
                        results[provider] = ms
                    }
                }
                _dnsProviderLatencies.value = results
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Ignore transient ping error
            } finally {
                _isPingingDnsProviders.value = false
            }
        }
    }

    fun setAutoIpRotationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setAutoIpRotationEnabled(enabled) }
            _rotationCountdownSeconds.value = preferences.value.autoIpRotationIntervalMinutes * 60
            if (enabled &&
                vpnState.value.connectionState == VpnConnectionState.CONNECTED &&
                vpnState.value.isLocalDnsOnly
            ) {
                vpnControlMutex.withLock {
                    performRotateIpLocked()
                }
            }
        }
    }

    fun setAutoIpRotationInterval(minutes: Int) {
        viewModelScope.launch {
            runCatching { repository.setAutoIpRotationIntervalMinutes(minutes) }
            _rotationCountdownSeconds.value = minutes * 60
        }
    }

    fun rotateIpNow() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                performRotateIpLocked()
            }
        }
    }

    fun switchToWireGuardAndConnect(onNeedPermissionOrEmpty: () -> Unit) {
        viewModelScope.launch {
            val nextRemote = pickNextRemoteProfile(serverProfiles.value, null)
            if (nextRemote == null) {
                onNeedPermissionOrEmpty()
                return@launch
            }
            vpnControlMutex.withLock {
                runCatching { repository.selectServer(nextRemote.id) }
                if (nextRemote.protocol == VpnProtocol.IKEV2.name) {
                    startVpnServiceLocked()
                } else {
                    val needsConsent = (runCatching {
                        GoBackend.VpnService.prepare(app)
                    }.getOrNull() ?: runCatching { VpnService.prepare(app) }.getOrNull()) != null
                    if (needsConsent) {
                        onNeedPermissionOrEmpty()
                    } else {
                        startVpnServiceLocked()
                    }
                }
            }
        }
    }

    private suspend fun performRotateIpLocked() {
        val profiles = serverProfiles.value
        val currentSelectedId = profiles.firstOrNull { it.isSelected }?.id
            ?: vpnState.value.activeProfileId
        val nextProfile = pickNextRemoteProfile(profiles, currentSelectedId)
            ?: return

        val prefs = repository.preferencesFlow.first()
        val wasProtected = vpnState.value.connectionState == VpnConnectionState.CONNECTED

        _rotationCountdownSeconds.value = prefs.autoIpRotationIntervalMinutes * 60
        stateHolder.setRotatingIp(true)

        try {
            repository.selectServer(nextProfile.id)
            startVpnServiceLocked(isRotation = wasProtected)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            _isFetchingIp.value = false
            stateHolder.setError(t.message ?: "IP rotation error")
        } finally {
            if (vpnState.value.connectionState != VpnConnectionState.CONNECTED) {
                stateHolder.setRotatingIp(false)
            }
        }
    }

    private fun schedulePublicIpRefreshAfterConnect(
        expectVpnNetwork: Boolean,
        previousIpToReplace: String
    ) {
        ipRefreshJob?.cancel()
        ipRefreshJob = viewModelScope.launch {
            _isFetchingIp.value = true
            try {
                // Wait 1500ms after tunnel UP so handshake/routing stabilizes before probing public IP
                delay(1500L)
                var latest = auditEngine.fetchPublicIpInfo(preferVpnNetwork = expectVpnNetwork)
                val shouldRetry = latest.ip == "Unavailable" ||
                    (expectVpnNetwork && previousIpToReplace.isNotBlank() &&
                        previousIpToReplace != "Unavailable" && latest.ip == previousIpToReplace)
                if (shouldRetry) {
                    delay(1500L)
                    latest = auditEngine.fetchPublicIpInfo(preferVpnNetwork = expectVpnNetwork)
                }
                _publicIpInfo.value = latest
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _publicIpInfo.value = PublicIpInfo("Unavailable")
            } finally {
                _isFetchingIp.value = false
            }
        }
    }

    private fun startLocalDnsServiceOnly() {
        try {
            val intent = Intent(app, AegisVpnService::class.java).apply {
                action = AegisVpnService.ACTION_CONNECT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
        } catch (t: Throwable) {
            stateHolder.setError(t.message ?: "Unable to launch local DNS shield")
        }
    }

    private suspend fun stopLocalDnsServiceAndAwait() {
        if (AegisVpnService.isRunning ||
            (vpnState.value.isLocalDnsOnly && vpnState.value.connectionState != VpnConnectionState.DISCONNECTED)
        ) {
            runCatching {
                val intent = Intent(app, AegisVpnService::class.java).apply {
                    action = AegisVpnService.ACTION_DISCONNECT
                }
                app.startService(intent)
            }
            var waitedMs = 0
            while (AegisVpnService.isRunning && waitedMs < 1000) {
                delay(50L)
                waitedMs += 50
            }
            delay(150L)
        }
    }

    fun restartVpnIfConnected() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                    startVpnServiceLocked()
                }
            }
        }
    }

    fun selectServer(profile: VpnServerProfile) {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                runCatching { repository.selectServer(profile.id) }
                if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                    startVpnServiceLocked()
                }
            }
        }
    }

    fun importVpnConfigAuto(
        rawText: String,
        fileName: String,
        username: String = "",
        password: String = "",
        onResult: (VpnImportOutcome) -> Unit
    ) {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) {
            onResult(VpnImportOutcome.Failed("Empty configuration content."))
            return
        }

        val preferOpenVpn = fileName.endsWith(".ovpn", ignoreCase = true) ||
            OpenVpnConfigParser.isLikelyOpenVpnConfig(trimmed)

        if (preferOpenVpn) {
            val ovpnResult = OpenVpnConfigParser.parse(trimmed, fileName)
            if (ovpnResult.isFailure) {
                onResult(
                    VpnImportOutcome.Failed(
                        ovpnResult.exceptionOrNull()?.message ?: "Invalid OpenVPN (.ovpn) config."
                    )
                )
                return
            }
            val parsed = ovpnResult.getOrThrow()
            if (parsed.requiresUserPassPrompt && username.isBlank()) {
                onResult(VpnImportOutcome.NeedsOpenVpnCredentials(trimmed, fileName))
                return
            }
            val profile = OpenVpnConfigParser.toServerProfile(parsed, fileName, username, password)
            persistAndActivateImportedProfile(profile, VpnProtocol.OPENVPN, onResult)
            return
        }

        val wgResult = WireGuardConfigParser.parse(trimmed, fileName)
        if (wgResult.isSuccess) {
            val profile = WireGuardConfigParser.toServerProfile(wgResult.getOrThrow(), fileName)
            persistAndActivateImportedProfile(profile, VpnProtocol.WIREGUARD, onResult)
            return
        }

        val fallbackOvpn = OpenVpnConfigParser.parse(trimmed, fileName)
        if (fallbackOvpn.isSuccess) {
            val parsed = fallbackOvpn.getOrThrow()
            if (parsed.requiresUserPassPrompt && username.isBlank()) {
                onResult(VpnImportOutcome.NeedsOpenVpnCredentials(trimmed, fileName))
                return
            }
            val profile = OpenVpnConfigParser.toServerProfile(parsed, fileName, username, password)
            persistAndActivateImportedProfile(profile, VpnProtocol.OPENVPN, onResult)
            return
        }

        onResult(
            VpnImportOutcome.Failed(
                wgResult.exceptionOrNull()?.message
                    ?: "Unsupported or invalid WireGuard (.conf) / OpenVPN (.ovpn) config."
            )
        )
    }

    fun importWireGuardConfig(rawText: String, fileName: String, onResult: (Boolean) -> Unit) {
        importVpnConfigAuto(rawText, fileName) { outcome ->
            onResult(outcome is VpnImportOutcome.Imported)
        }
    }

    fun saveIkev2Profile(
        name: String,
        serverAddr: String,
        identity: String,
        authType: Ikev2AuthType,
        username: String,
        passwordOrPsk: String,
        caCertPem: String,
        mtu: Int = 1400,
        onResult: (Result<Unit>) -> Unit
    ) {
        val configResult = Ikev2ConfigCodec.validateAndBuild(
            serverAddr = serverAddr,
            identity = identity,
            authType = authType,
            username = username,
            passwordOrPsk = passwordOrPsk,
            caCertPem = caCertPem,
            mtu = mtu
        )
        if (configResult.isFailure) {
            onResult(Result.failure(configResult.exceptionOrNull() ?: IllegalArgumentException("Invalid IKEv2 settings")))
            return
        }
        val profile = Ikev2ConfigCodec.toServerProfile(name, configResult.getOrThrow())
        viewModelScope.launch {
            try {
                val id = repository.addCustomServer(profile)
                val measured = auditEngine.measureTcpLatency(profile.host, profile.port)
                if (measured > 0) {
                    repository.updateServerLatency(id, measured)
                }
                vpnControlMutex.withLock {
                    if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                        startVpnServiceLocked()
                    }
                }
                onResult(Result.success(Unit))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onResult(Result.failure(t))
            }
        }
    }

    private fun persistAndActivateImportedProfile(
        profile: VpnServerProfile,
        protocol: VpnProtocol,
        onResult: (VpnImportOutcome) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val id = repository.addCustomServer(profile)
                val measured = auditEngine.measureTcpLatency(profile.host, profile.port)
                if (measured > 0) {
                    repository.updateServerLatency(id, measured)
                }
                vpnControlMutex.withLock {
                    if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                        startVpnServiceLocked()
                    }
                }
                onResult(VpnImportOutcome.Imported(protocol))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onResult(VpnImportOutcome.Failed(t.message ?: "Failed to save VPN profile."))
            }
        }
    }

    fun deleteCustomServer(id: Long) {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                val wasSelected = serverProfiles.value.firstOrNull { it.id == id }?.isSelected == true
                runCatching { repository.deleteCustomServer(id) }
                runCatching { repository.removeFavoriteServerId(id) }
                if (wasSelected && vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                    startVpnServiceLocked()
                }
            }
        }
    }

    fun toggleFavoriteServer(serverId: Long) {
        viewModelScope.launch {
            runCatching { repository.toggleFavoriteServerId(serverId) }
        }
    }

    fun updateCustomServerProfile(id: Long, name: String, host: String, port: Int) {
        viewModelScope.launch {
            if (name.isBlank() || host.isBlank() || port !in 1..65535) return@launch
            runCatching { repository.updateCustomServerProfile(id, name, host, port) }
        }
    }

    fun pingSingleServer(profile: VpnServerProfile) {
        viewModelScope.launch {
            val ms = runCatching {
                auditEngine.measureTcpLatency(profile.host, profile.port, timeoutMs = 1500)
            }.getOrDefault(-1)
            runCatching { repository.updateServerLatency(profile.id, if (ms > 0) ms else -1) }
        }
    }

    fun selectFastestServer() {
        viewModelScope.launch {
            _isPingingServers.value = true
            try {
                val list = serverProfiles.value
                val measuredList = list.map { server ->
                    val ms = runCatching {
                        auditEngine.measureTcpLatency(server.host, server.port, timeoutMs = 1200)
                    }.getOrDefault(-1)
                    val normalized = if (ms > 0) ms else -1
                    runCatching { repository.updateServerLatency(server.id, normalized) }
                    server.copy(latencyMs = normalized)
                }
                val fastest = com.example.ui.screens.ServersFilterHelper.pickFastestServer(measuredList)
                if (fastest != null) {
                    selectServer(fastest)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Ignore transient ping errors
            } finally {
                _isPingingServers.value = false
            }
        }
    }

    fun pingAllServers() {
        viewModelScope.launch {
            _isPingingServers.value = true
            try {
                val list = serverProfiles.value
                for (server in list) {
                    val ms = runCatching {
                        auditEngine.measureTcpLatency(server.host, server.port, timeoutMs = 1500)
                    }.getOrDefault(-1)
                    runCatching { repository.updateServerLatency(server.id, if (ms > 0) ms else -1) }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Ignore transient ping errors
            } finally {
                _isPingingServers.value = false
            }
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setAppLockEnabled(enabled) }
        }
    }

    fun addCustomDnsBlockDomain(rawDomain: String, onError: (String?) -> Unit) {
        val current = preferences.value
        val result = com.example.vpn.CustomDnsRulesHelper.addMultipleToBlocklist(
            blocklist = current.customDnsBlocklist,
            allowlist = current.customDnsAllowlist,
            rawInput = rawDomain
        )
        result.fold(
            onSuccess = { batch ->
                com.example.vpn.DnsRamCache.clear()
                viewModelScope.launch {
                    runCatching { repository.setCustomDnsLists(batch.blocklist, batch.allowlist) }
                    com.example.system.SecurityLogStore.appendEvent(
                        context = app,
                        type = com.example.system.SecurityLogType.DNS_RULE_CHANGE,
                        message = "Block (+${batch.addedCount}): ${rawDomain.trim().replace('\n', ',').take(80)}"
                    )
                    notifyServiceReloadRules()
                }
                val notice = if (batch.invalidCount > 0 || batch.hitLimit) {
                    "BATCH_PARTIAL:${batch.addedCount}"
                } else {
                    "BATCH_OK:${batch.addedCount}"
                }
                onError(notice)
            },
            onFailure = { err -> onError(err.message) }
        )
    }

    fun addCustomDnsAllowDomain(rawDomain: String, onError: (String?) -> Unit) {
        val current = preferences.value
        val result = com.example.vpn.CustomDnsRulesHelper.addMultipleToAllowlist(
            blocklist = current.customDnsBlocklist,
            allowlist = current.customDnsAllowlist,
            rawInput = rawDomain
        )
        result.fold(
            onSuccess = { batch ->
                com.example.vpn.DnsRamCache.clear()
                viewModelScope.launch {
                    runCatching { repository.setCustomDnsLists(batch.blocklist, batch.allowlist) }
                    com.example.system.SecurityLogStore.appendEvent(
                        context = app,
                        type = com.example.system.SecurityLogType.DNS_RULE_CHANGE,
                        message = "Allow (+${batch.addedCount}): ${rawDomain.trim().replace('\n', ',').take(80)}"
                    )
                    notifyServiceReloadRules()
                }
                val notice = if (batch.invalidCount > 0 || batch.hitLimit) {
                    "BATCH_PARTIAL:${batch.addedCount}"
                } else {
                    "BATCH_OK:${batch.addedCount}"
                }
                onError(notice)
            },
            onFailure = { err -> onError(err.message) }
        )
    }

    fun removeCustomDnsDomain(domain: String) {
        val current = preferences.value
        val (nextBlock, nextAllow) = com.example.vpn.CustomDnsRulesHelper.removeDomain(
            blocklist = current.customDnsBlocklist,
            allowlist = current.customDnsAllowlist,
            domain = domain
        )
        com.example.vpn.DnsRamCache.clear()
        viewModelScope.launch {
            runCatching { repository.setCustomDnsLists(nextBlock, nextAllow) }
            com.example.system.SecurityLogStore.appendEvent(
                context = app,
                type = com.example.system.SecurityLogType.DNS_RULE_CHANGE,
                message = "Removed: ${domain.trim()}"
            )
            notifyServiceReloadRules()
        }
    }

    fun clearDnsCache(onDone: (Int) -> Unit = {}) {
        val previousSize = com.example.vpn.DnsRamCache.size()
        com.example.vpn.DnsRamCache.clear()
        notifyServiceReloadRules()
        onDone(previousSize)
    }

    fun saveCustomDnsIpv4(rawIp: String, onResult: (Boolean) -> Unit = {}) {
        val cleaned = rawIp.trim()
        if (!com.example.vpn.CustomDnsRulesHelper.isValidIpv4(cleaned)) {
            onResult(false)
            return
        }
        com.example.vpn.DnsRamCache.clear()
        viewModelScope.launch {
            runCatching {
                repository.setCustomDnsIpv4(cleaned)
                repository.setDnsProvider(DnsProvider.CUSTOM)
            }
            com.example.system.SecurityLogStore.appendEvent(
                context = app,
                type = com.example.system.SecurityLogType.DNS_RULE_CHANGE,
                message = "Custom DNS: $cleaned"
            )
            restartVpnIfConnected()
            onResult(true)
        }
    }

    fun scanSensitivePermissions() {
        if (_isScanningPermissions.value) return
        viewModelScope.launch {
            _isScanningPermissions.value = true
            try {
                val scanned = com.example.system.PermissionAuditHelper.scanUserInstalledApps(app)
                _permissionAuditEntries.value = scanned
                _hasScannedPermissions.value = true
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _hasScannedPermissions.value = true
            } finally {
                _isScanningPermissions.value = false
            }
        }
    }

    fun scanSideloadedApps() {
        if (_isScanningSideload.value) return
        viewModelScope.launch {
            _isScanningSideload.value = true
            try {
                val scanned = com.example.system.SideloadAuditHelper.scanSideloadedApps(app)
                _sideloadAuditEntries.value = scanned
                _hasScannedSideload.value = true
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _hasScannedSideload.value = true
            } finally {
                _isScanningSideload.value = false
            }
        }
    }

    fun clearSecurityLog() {
        com.example.system.SecurityLogStore.clear(app)
    }

    fun panicReset(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching { com.example.location.MockLocationService.stop(app) }
            runCatching {
                val curPrefs = preferences.value
                app.preferencesRepository.setMockLocationRuntimeDesired(
                    active = false,
                    latitude = curPrefs.mockLocationLat.replace('\u2212', '-').replace(',', '.').toDoubleOrNull() ?: 21.028511,
                    longitude = curPrefs.mockLocationLng.replace('\u2212', '-').replace(',', '.').toDoubleOrNull() ?: 105.854444
                )
            }
            runCatching { com.example.vpn.HotspotProxyServer.stop() }
            runCatching { app.preferencesRepository.setHotspotProxyEnabled(false) }
            runCatching { GameHudOverlayService.stop(app) }
            runCatching { gameBoosterSystemController.restoreSystemOptimizations(null) }
            _lastBoostExecution.value = null
            vpnControlMutex.withLock {
                stopVpnServiceLocked()
            }
            val isVi = preferences.value.language == AppLanguage.VI
            com.example.system.SecurityLogStore.appendEvent(
                context = app,
                type = com.example.system.SecurityLogType.PANIC_RESET,
                message = if (isVi) "Đã đặt lại an toàn toàn bộ dịch vụ" else "Panic reset: all services stopped"
            )
            refreshSystemTelemetry()
            onDone()
        }
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = hasAnyFilterActive(prev)
            runCatching { repository.setAdBlockEnabled(enabled) }
            val nextAny = hasAnyFilterActive(prev.copy(adBlockEnabled = enabled))
            handleFilterShieldToggleChanged(enabled = enabled, tunnelDnsModeChanged = prevAny != nextAny)
        }
    }

    fun setTrackerBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = hasAnyFilterActive(prev)
            runCatching { repository.setTrackerBlockEnabled(enabled) }
            val nextAny = hasAnyFilterActive(prev.copy(trackerBlockEnabled = enabled))
            handleFilterShieldToggleChanged(enabled = enabled, tunnelDnsModeChanged = prevAny != nextAny)
        }
    }

    fun setMalwareBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = hasAnyFilterActive(prev)
            runCatching { repository.setMalwareBlockEnabled(enabled) }
            val nextAny = hasAnyFilterActive(prev.copy(malwareBlockEnabled = enabled))
            handleFilterShieldToggleChanged(enabled = enabled, tunnelDnsModeChanged = prevAny != nextAny)
        }
    }

    fun setSocialBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = hasAnyFilterActive(prev)
            runCatching { repository.setSocialBlockEnabled(enabled) }
            val nextAny = hasAnyFilterActive(prev.copy(socialBlockEnabled = enabled))
            handleFilterShieldToggleChanged(enabled = enabled, tunnelDnsModeChanged = prevAny != nextAny)
        }
    }

    fun setGamblingBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = hasAnyFilterActive(prev)
            runCatching { repository.setGamblingBlockEnabled(enabled) }
            val nextAny = hasAnyFilterActive(prev.copy(gamblingBlockEnabled = enabled))
            handleFilterShieldToggleChanged(enabled = enabled, tunnelDnsModeChanged = prevAny != nextAny)
        }
    }

    private fun hasAnyFilterActive(p: UserSecurityPreferences): Boolean {
        return p.adBlockEnabled || p.trackerBlockEnabled || p.malwareBlockEnabled || p.socialBlockEnabled || p.gamblingBlockEnabled
    }

    private suspend fun handleFilterShieldToggleChanged(enabled: Boolean, tunnelDnsModeChanged: Boolean) {
        notifyServiceReloadRules()
        val tunnelSupportsDnsOverride = wgManager.isTunnelRunning || openVpnManager.isTunnelRunning
        if (tunnelDnsModeChanged && tunnelSupportsDnsOverride && vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
            vpnControlMutex.withLock {
                startVpnServiceLocked()
            }
            return
        }
        if (enabled && !AegisVpnService.isRunning && !isAnyRemoteTunnelRunning) {
            if (GameNetworkVpnService.isRunning || vpnState.value.isGameNetworkFirewallActive) {
                _shieldToggleFeedback.tryEmit(ShieldToggleFeedback.GameBoosterConflict)
            } else {
                _shieldToggleFeedback.tryEmit(ShieldToggleFeedback.AutoStartShieldNeeded)
            }
        }
    }

    fun addCustomRule(domain: String, isAllowlist: Boolean) {
        viewModelScope.launch {
            val category = if (isAllowlist) RuleCategory.ALLOWLIST else RuleCategory.CUSTOM_BLOCK
            runCatching { repository.addCustomRule(domain, category) }
            notifyServiceReloadRules()
        }
    }

    fun whitelistThreatLogDomain(domain: String) {
        viewModelScope.launch {
            runCatching { repository.addCustomRule(domain, RuleCategory.ALLOWLIST) }
            notifyServiceReloadRules()
        }
    }

    fun deleteRule(id: Long) {
        viewModelScope.launch {
            runCatching { repository.deleteRule(id) }
            notifyServiceReloadRules()
        }
    }

    fun verifyFilterWithSampleDomain(onResult: (Int, Int) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            runCatching {
                repository.ensureSeeded()
                val rules = repository.getEnabledRules()
                val prefs = preferences.value
                val engine = DomainFilterEngine()
                engine.updateRules(rules, prefs)
                val sampleDomains = listOf(
                    "doubleclick.net",
                    "app-measurement.com",
                    "malware-test.velovpn.local",
                    "analytics.tiktok.com",
                    "bet365.com"
                )
                val matchedCount = sampleDomains.count { engine.evaluate(it).isBlocked }
                onResult(matchedCount, rules.size)
            }.onFailure {
                onResult(0, 0)
            }
        }
    }

    fun clearThreatLogs() {
        viewModelScope.launch {
            runCatching { repository.clearThreatLogs() }
        }
    }

    fun updateAppSearchQuery(query: String) {
        _appSearchQuery.value = query
    }

    fun toggleSplitApp(packageName: String, selected: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setSplitAppSelected(packageName, selected) }
            rebuildActiveTunnelForSplitTunnelChange()
        }
    }

    fun setSplitTunnelMode(mode: SplitTunnelMode) {
        viewModelScope.launch {
            runCatching { repository.setSplitTunnelMode(mode) }
            rebuildActiveTunnelForSplitTunnelChange()
        }
    }

    private suspend fun rebuildActiveTunnelForSplitTunnelChange() {
        vpnControlMutex.withLock {
            if (ikev2Manager.isTunnelRunning) {
                return@withLock
            }
            if (GameNetworkVpnService.isRunning || vpnState.value.isGameNetworkFirewallActive) {
                val pkg = vpnState.value.boostedGamePackage
                    .ifBlank { preferences.value.gameBoosterPackage }
                val name = vpnState.value.boostedGameName
                    .ifBlank { preferences.value.gameBoosterAppName.ifBlank { pkg } }
                app.startGameNetworkFirewallLocked(pkg, name)
                stateHolder.clearSplitTunnelDirty()
            } else if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                startVpnServiceLocked()
                stateHolder.clearSplitTunnelDirty()
            }
        }
    }

    fun runNetworkAudit() {
        viewModelScope.launch {
            _isAuditing.value = true
            try {
                val isVpn = vpnState.value.connectionState == VpnConnectionState.CONNECTED
                val isLocalDns = isVpn && !isAnyRemoteTunnelRunning
                val prefs = preferences.value
                val report = auditEngine.runFullAudit(
                    vpnActive = isVpn,
                    ipv6ProtectionEnabled = prefs.ipv6LeakProtection,
                    isVietnamese = prefs.language == AppLanguage.VI,
                    isLocalDnsOnly = isLocalDns
                )
                _auditReport.value = report
                if (report.publicIpInfo.ip.isNotBlank()) {
                    _publicIpInfo.value = report.publicIpInfo
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep UI responsive even if network diagnostic fails offline
            } finally {
                _isAuditing.value = false
            }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            runCatching { repository.setLanguage(language) }
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            runCatching { repository.setThemeMode(mode) }
        }
    }

    fun setPublicWifiMode(mode: PublicWifiProtectionMode) {
        viewModelScope.launch {
            runCatching { repository.setPublicWifiMode(mode) }
            runCatching { app.evaluatePublicWifiWatchdog() }
        }
    }

    fun dismissPublicWifiWarning() {
        stateHolder.setPublicWifiWarning(false)
    }

    fun exportRulePackJson(onReady: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.exportRulePackJson() }
                .onSuccess(onReady)
        }
    }

    fun importRulePackJson(rawJson: String, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val res = runCatching { repository.importRulePackJson(rawJson) }.getOrElse { Result.failure(it) }
            if (res.isSuccess) {
                notifyServiceReloadRules()
            }
            onResult(res)
        }
    }

    fun setDnsProvider(provider: DnsProvider) {
        com.example.vpn.DnsRamCache.clear()
        viewModelScope.launch {
            runCatching { repository.setDnsProvider(provider) }
            restartVpnIfConnected()
        }
    }

    fun setKillSwitchAlert(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setKillSwitchAlertEnabled(enabled) }
        }
    }

    fun setAutoReconnectEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setAutoReconnectEnabled(enabled) }
        }
    }

    fun setIpv6Protection(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setIpv6LeakProtection(enabled) }
            restartVpnIfConnected()
        }
    }

    fun acceptPermissionDisclosure() {
        viewModelScope.launch {
            runCatching { repository.setDisclosureAccepted(true) }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            runCatching { repository.setOnboardingCompleted(true) }
        }
    }

    fun markWhatsNewSeen(versionName: String = BuildConfig.VERSION_NAME) {
        viewModelScope.launch {
            runCatching { repository.setLastSeenWhatsNewVersion(versionName) }
        }
    }

    fun applySecurityQuickMode(
        mode: com.example.data.preferences.SecurityQuickMode,
        onApplied: () -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching { repository.applySecurityQuickMode(mode) }
            if (mode != com.example.data.preferences.SecurityQuickMode.NONE) {
                com.example.system.SecurityLogStore.appendEvent(
                    context = app,
                    type = com.example.system.SecurityLogType.QUICK_MODE,
                    message = "Quick Mode: ${mode.name}"
                )
            }
            if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                restartVpnIfConnected()
            }
            onApplied()
        }
    }

    fun exportFullBackupJson(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val json = runCatching { repository.exportFullBackupJson() }.getOrDefault("")
            if (json.isNotBlank()) {
                onReady(json)
            }
        }
    }

    fun importFullBackupJson(
        rawJson: String,
        onResult: (Result<com.example.data.preferences.AegisBackupPayload>) -> Unit
    ) {
        viewModelScope.launch {
            val result = runCatching { repository.importFullBackupJson(rawJson) }
                .getOrElse { Result.failure(it) }
            if (result.isSuccess && vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                restartVpnIfConnected()
            }
            onResult(result)
        }
    }

    fun checkForAppUpdate() {
        viewModelScope.launch {
            checkForAppUpdateInternal(isAutoCheck = false)
        }
    }

    private suspend fun checkForAppUpdateInternal(isAutoCheck: Boolean) {
        updateMutex.withLock {
            if (!isAutoCheck) {
                _appUpdateStatus.value = AppUpdateStatus.Checking
            }
            val isVi = preferences.value.language == AppLanguage.VI
            when (
                val result = updateManager.checkLatestRelease(
                    repoInput = AppUpdateManager.DEFAULT_UPDATE_REPO,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE
                )
            ) {
                is ReleaseCheckResult.Available -> {
                    lastKnownUpdateRelease = result.release
                    val restored = restoreActiveUpdateDownloadIfAny(fallbackRelease = result.release)
                    if (!restored) {
                        _appUpdateStatus.value = AppUpdateStatus.UpdateAvailable(result.release)
                    }
                }
                is ReleaseCheckResult.UpToDate -> {
                    _appUpdateStatus.value = AppUpdateStatus.UpToDate(BuildConfig.VERSION_NAME)
                }
                is ReleaseCheckResult.NoReleaseFound -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(
                            if (isVi) "Hiện chưa có bản phát hành mới nào trên máy chủ cập nhật."
                            else "No published app updates are available yet."
                        )
                    }
                }
                is ReleaseCheckResult.NoApkAssetInReleases -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(
                            if (isVi) "Bản cập nhật đang được chuẩn bị và chưa sẵn sàng tải xuống. Vui lòng thử lại sau."
                            else "An update package is being prepared and is not ready for download yet. Please try again later."
                        )
                    }
                }
                is ReleaseCheckResult.RepositoryNotFound -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(
                            if (isVi) "Không thể kết nối đến kênh cập nhật ứng dụng. Vui lòng thử lại sau."
                            else "Unable to reach the official update channel right now. Please try again later."
                        )
                    }
                }
                is ReleaseCheckResult.Failure -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(formatUpdateErrorReason(result.reason, isVi))
                    }
                }
            }
        }
    }

    fun startUpdateDownload(release: AppReleaseInfo) {
        lastKnownUpdateRelease = release
        val isVi = preferences.value.language == AppLanguage.VI
        when (val start = updateManager.startUpdateDownload(release)) {
            is UpdateDownloadStartResult.Enqueued -> {
                _appUpdateStatus.value = AppUpdateStatus.Downloading(
                    release = release,
                    downloadId = start.downloadId,
                    percent = 0,
                    bytesDownloaded = 0L,
                    totalBytes = release.apkSizeBytes.coerceAtLeast(0L),
                    isPaused = false
                )
                viewModelScope.launch {
                    runCatching {
                        app.preferencesRepository.setActiveUpdateDownload(
                            downloadId = start.downloadId,
                            tagName = release.tagName,
                            fileName = start.fileName
                        )
                    }
                }
                startUpdateDownloadPolling(start.downloadId, release, start.fileName)
            }
            UpdateDownloadStartResult.OpenedInBrowser -> {
                // Direct APK asset URL was unavailable or DownloadManager rejected it; browser fallback opened.
            }
            is UpdateDownloadStartResult.Failed -> {
                _appUpdateStatus.value = AppUpdateStatus.Error(
                    if (isVi) "Không thể bắt đầu tải xuống: ${start.reason}"
                    else "Unable to start download: ${start.reason}"
                )
            }
        }
    }

    fun cancelUpdateDownload(downloadId: Long) {
        updateDownloadPollJob?.cancel()
        updateDownloadPollJob = null
        updateManager.cancelDownload(downloadId)
        viewModelScope.launch {
            runCatching { app.preferencesRepository.clearActiveUpdateDownload() }
        }
        val known = lastKnownUpdateRelease
        _appUpdateStatus.value = if (known != null) {
            AppUpdateStatus.UpdateAvailable(known)
        } else {
            AppUpdateStatus.Idle
        }
    }

    fun openSystemDownloads() {
        val isVi = preferences.value.language == AppLanguage.VI
        updateManager.openSystemDownloads().onFailure {
            _appUpdateStatus.value = AppUpdateStatus.Error(
                if (isVi) "Không thể mở thư mục Tải xuống trên thiết bị này."
                else "Unable to open the Downloads app on this device."
            )
        }
    }

    private suspend fun restoreActiveUpdateDownloadIfAny(
        fallbackRelease: AppReleaseInfo? = null
    ): Boolean {
        val prefs = runCatching { app.preferencesRepository.preferencesFlow.first() }.getOrNull()
            ?: return false
        val downloadId = prefs.activeUpdateDownloadId
        if (downloadId <= 0L) return false

        val savedTag = prefs.activeUpdateDownloadTag.trim()
        val savedFile = prefs.activeUpdateDownloadFileName.trim()
            .ifBlank { AppUpdateManager.buildVersionedApkName(
                fallbackRelease ?: AppReleaseInfo(
                    tagName = savedTag,
                    versionName = AppUpdateManager.stripVersionPrefix(savedTag),
                    releaseName = savedTag,
                    releaseNotes = "",
                    apkName = "",
                    apkDownloadUrl = "",
                    apkSizeBytes = 0L
                )
            ) }
        val release = lastKnownUpdateRelease
            ?.takeIf { savedTag.isBlank() || it.tagName.equals(savedTag, ignoreCase = true) }
            ?: fallbackRelease
            ?: AppReleaseInfo(
                tagName = savedTag.ifBlank { "update" },
                versionName = AppUpdateManager.stripVersionPrefix(savedTag),
                releaseName = savedTag,
                releaseNotes = "",
                apkName = savedFile,
                apkDownloadUrl = "",
                apkSizeBytes = 0L
            )

        val progress = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            updateManager.queryDownloadProgress(downloadId, release.tagName)
        }
        if (progress == null) {
            runCatching { app.preferencesRepository.clearActiveUpdateDownload() }
            return false
        }
        return when (progress.status) {
            UpdateDownloadProgress.Status.QUEUED,
            UpdateDownloadProgress.Status.RUNNING,
            UpdateDownloadProgress.Status.PAUSED -> {
                _appUpdateStatus.value = AppUpdateStatus.Downloading(
                    release = release,
                    downloadId = downloadId,
                    percent = progress.percent,
                    bytesDownloaded = progress.bytesDownloaded,
                    totalBytes = progress.totalBytes,
                    isPaused = progress.status == UpdateDownloadProgress.Status.PAUSED
                )
                if (isAboutScreenVisible) {
                    startUpdateDownloadPolling(downloadId, release, savedFile)
                }
                true
            }
            UpdateDownloadProgress.Status.SUCCESSFUL -> {
                _appUpdateStatus.value = AppUpdateStatus.DownloadCompleted(
                    release = release,
                    downloadId = downloadId,
                    fileName = savedFile
                )
                true
            }
            UpdateDownloadProgress.Status.FAILED,
            UpdateDownloadProgress.Status.UNKNOWN -> {
                runCatching { app.preferencesRepository.clearActiveUpdateDownload() }
                false
            }
        }
    }

    private fun startUpdateDownloadPolling(
        downloadId: Long,
        release: AppReleaseInfo,
        fileName: String
    ) {
        updateDownloadPollJob?.cancel()
        updateDownloadPollJob = viewModelScope.launch {
            val isVi = preferences.value.language == AppLanguage.VI
            while (isActive) {
                val progress = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    updateManager.queryDownloadProgress(downloadId, release.tagName)
                }
                if (progress == null) {
                    runCatching { app.preferencesRepository.clearActiveUpdateDownload() }
                    _appUpdateStatus.value = AppUpdateStatus.UpdateAvailable(release)
                    break
                }
                when (progress.status) {
                    UpdateDownloadProgress.Status.QUEUED,
                    UpdateDownloadProgress.Status.RUNNING,
                    UpdateDownloadProgress.Status.PAUSED -> {
                        _appUpdateStatus.value = AppUpdateStatus.Downloading(
                            release = release,
                            downloadId = downloadId,
                            percent = progress.percent,
                            bytesDownloaded = progress.bytesDownloaded,
                            totalBytes = progress.totalBytes,
                            isPaused = progress.status == UpdateDownloadProgress.Status.PAUSED
                        )
                    }
                    UpdateDownloadProgress.Status.SUCCESSFUL -> {
                        _appUpdateStatus.value = AppUpdateStatus.DownloadCompleted(
                            release = release,
                            downloadId = downloadId,
                            fileName = fileName
                        )
                        break
                    }
                    UpdateDownloadProgress.Status.FAILED,
                    UpdateDownloadProgress.Status.UNKNOWN -> {
                        runCatching { app.preferencesRepository.clearActiveUpdateDownload() }
                        _appUpdateStatus.value = AppUpdateStatus.Error(
                            if (isVi) "Tải xuống thất bại. Hãy thử lại hoặc mở trình duyệt."
                            else "Download failed. Retry or open in browser."
                        )
                        break
                    }
                }
                delay(1500L)
            }
        }
    }

    fun openUpdateInBrowser(release: AppReleaseInfo) {
        val isVi = preferences.value.language == AppLanguage.VI
        updateManager.openReleaseInBrowser(release).onFailure {
            _appUpdateStatus.value = AppUpdateStatus.Error(
                if (isVi) "Không tìm thấy trình duyệt để mở liên kết tải."
                else "No browser app found to open the download link."
            )
        }
    }

    fun openRollbackVersionPicker() {
        rollbackJob?.cancel()
        rollbackJob = viewModelScope.launch {
            _rollbackStatus.value = RollbackStatus.LoadingHistory
            val isVi = preferences.value.language == AppLanguage.VI
            when (
                val history = updateManager.fetchReleaseHistory(
                    repoInput = AppUpdateManager.DEFAULT_UPDATE_REPO,
                    currentVersionName = BuildConfig.VERSION_NAME
                )
            ) {
                is ReleaseHistoryResult.Success -> {
                    cachedRollbackReleases = history.releases
                    _rollbackStatus.value = RollbackStatus.SelectingVersion(history.releases)
                }
                is ReleaseHistoryResult.Failure -> {
                    _rollbackStatus.value = RollbackStatus.Error(
                        message = formatUpdateErrorReason(history.reason, isVi),
                        releases = cachedRollbackReleases
                    )
                }
            }
        }
    }

    fun openRollbackReleaseInBrowser(release: AppReleaseInfo) {
        val isVi = preferences.value.language == AppLanguage.VI
        val list = cachedRollbackReleases
        updateManager.openReleaseInBrowser(release).onFailure {
            _rollbackStatus.value = RollbackStatus.Error(
                message = if (isVi) "Không tìm thấy trình duyệt để mở liên kết tải."
                else "No browser app found to open the download link.",
                releases = list
            )
        }
    }

    fun backToRollbackVersionList() {
        rollbackJob?.cancel()
        _rollbackStatus.value = if (cachedRollbackReleases.isNotEmpty()) {
            RollbackStatus.SelectingVersion(cachedRollbackReleases)
        } else {
            RollbackStatus.Hidden
        }
    }

    fun dismissRollbackDialog() {
        rollbackJob?.cancel()
        _rollbackStatus.value = RollbackStatus.Hidden
    }

    private fun formatUpdateErrorReason(rawReason: String, isVi: Boolean): String {
        val clean = AppUpdateManager.sanitizeErrorReason(rawReason)
        if (!isVi) return clean
        val lower = clean.lowercase()
        return when {
            lower.contains("rate limit") || lower.contains("403") || lower.contains("429") ->
                "Máy chủ cập nhật đang quá tải tạm thời. Vui lòng thử lại sau ít phút."
            lower.contains("unable to resolve host") || lower.contains("unknownhost") || lower.contains("failed to connect") ->
                "Không thể kết nối máy chủ cập nhật. Kiểm tra Wi-Fi/4G rồi thử lại."
            lower.contains("timeout") || lower.contains("timed out") ->
                "Kết nối máy chủ cập nhật bị quá thời gian. Vui lòng thử lại."
            else -> "Lỗi kiểm tra/tải cập nhật: $clean"
        }
    }

    private fun notifyServiceReloadRules() {
        if (AegisVpnService.isRunning && !isAnyRemoteTunnelRunning) {
            runCatching {
                val intent = Intent(app, AegisVpnService::class.java).apply {
                    action = AegisVpnService.ACTION_RELOAD_RULES
                }
                app.startService(intent)
            }
        }
    }

    companion object {
        fun pickNextRemoteProfile(
            allProfiles: List<VpnServerProfile>,
            currentId: Long?
        ): VpnServerProfile? {
            val pool = allProfiles
                .filter { !it.isLocalDnsOnly && it.rawConfig.isNotBlank() }
                .sortedBy { it.id }
            if (pool.isEmpty()) return null
            val currentIdx = pool.indexOfFirst { it.id == currentId }
            return if (currentIdx == -1) {
                pool.first()
            } else {
                pool[(currentIdx + 1) % pool.size]
            }
        }

        fun pickNextWireGuardProfile(
            allProfiles: List<VpnServerProfile>,
            currentId: Long?
        ): VpnServerProfile? = pickNextRemoteProfile(allProfiles, currentId)
    }
}
