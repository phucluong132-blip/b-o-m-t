package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.data.local.AegisDatabase
import com.example.data.local.VpnProtocol
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.GameSessionSummary
import com.example.data.preferences.PublicWifiProtectionMode
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.SecurityDataRepository
import com.example.game.GameBoosterSystemController
import com.example.game.GameNetworkVpnService
import com.example.game.TelemetryMetricsHelper
import com.example.update.AppUpdateManager
import com.example.vpn.AegisVpnService
import com.example.vpn.Ikev2ConnectOutcome
import com.example.vpn.Ikev2TunnelManager
import com.example.vpn.NetworkAuditEngine
import com.example.vpn.OpenVpnConfigParser
import com.example.vpn.OpenVpnSplitTunnelStore
import com.example.vpn.OpenVpnTunnelManager
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnKeepAliveService
import com.example.vpn.VpnStateHolder
import com.example.vpn.WireGuardTunnelManager
import com.tim.basevpn.vpn.api.VpnApplicationsFilter
import com.tim.basevpn.vpn.api.VpnLibraryConfig
import com.tim.basevpn.vpn.api.VpnLogger
import com.tim.basevpn.vpn.api.VpnWarmBindingPolicy
import com.tim.basevpn.vpn.api.initializeVpnLibrary
import com.tim.openvpn.OpenVpnProtocol
import com.wireguard.android.backend.GoBackend
import android.content.ComponentCallbacks2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AegisApplication : Application() {
    private val appExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("AegisApplication", "Recovered background scope error", throwable)
    }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)

    val vpnControlMutex = Mutex()

    @Volatile
    private var latestLanguage: AppLanguage = AppLanguage.VI
    @Volatile
    private var latestSnoozeMinutes: Int = 5
    private var networkRecoveryJob: Job? = null
    private var unexpectedDropJob: Job? = null
    private var speedSamplerJob: Job? = null
    private var quickPauseJob: Job? = null
    private var networkCallbackRegistered: Boolean = false
    @Volatile
    private var lastPublicWifiAlertMillis: Long = 0L

    private val sessionTrackLock = Any()
    private var activeGameSessionPkg: String = ""
    private var activeGameSessionName: String = ""
    private var activeGameSessionStartMs: Long = 0L
    private var activeGameSessionStartBattery: Int = -1
    private var activeGameSessionMaxTempC: Float = 0f
    private var activeGameSessionPingSum: Long = 0L
    private var activeGameSessionPingCount: Int = 0

    private val _networkChangeSignal = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val networkChangeSignal: kotlinx.coroutines.flow.SharedFlow<Unit> = _networkChangeSignal

    lateinit var database: AegisDatabase
        private set
    lateinit var preferencesRepository: UserPreferencesRepository
        private set
    lateinit var repository: SecurityDataRepository
        private set
    lateinit var vpnStateHolder: VpnStateHolder
        private set
    lateinit var networkAuditEngine: NetworkAuditEngine
        private set
    lateinit var wireGuardTunnelManager: WireGuardTunnelManager
        private set
    lateinit var openVpnTunnelManager: OpenVpnTunnelManager
        private set
    lateinit var ikev2TunnelManager: Ikev2TunnelManager
        private set
    lateinit var appUpdateManager: AppUpdateManager
        private set
    lateinit var gameBoosterSystemController: GameBoosterSystemController
        private set

    override fun onCreate() {
        super.onCreate()
        val libraryConfig = VpnLibraryConfig.fromDescriptor(
            descriptor = OpenVpnProtocol.descriptor,
            onMainProcess = { initializeMainProcessDependencies() },
            vpnLogger = VpnLogger.androidLogcat("AegisOpenVPN"),
            notificationFactory = null,
            applicationsFilter = VpnApplicationsFilter.Disallowed {
                OpenVpnSplitTunnelStore.readDisallowedPackages(this@AegisApplication)
            },
            warmBindingPolicy = VpnWarmBindingPolicy.Disabled
        )
        runCatching {
            initializeVpnLibrary(libraryConfig)
        }.onFailure { err ->
            Log.w("AegisApplication", "OpenVPN library init warning; falling back to main-process init", err)
            initializeMainProcessDependencies()
        }
    }

    private fun initializeMainProcessDependencies() {
        if (::database.isInitialized) return
        database = AegisDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        repository = SecurityDataRepository(this, database, preferencesRepository)
        vpnStateHolder = VpnStateHolder()
        networkAuditEngine = NetworkAuditEngine(this)
        wireGuardTunnelManager = WireGuardTunnelManager(this, vpnStateHolder)
        openVpnTunnelManager = OpenVpnTunnelManager(this, vpnStateHolder)
        ikev2TunnelManager = Ikev2TunnelManager(this, vpnStateHolder)
        appUpdateManager = AppUpdateManager(this)
        gameBoosterSystemController = GameBoosterSystemController(this)

        appScope.launch {
            repository.preferencesFlow.collect { prefs ->
                latestLanguage = prefs.language
                latestSnoozeMinutes = prefs.snoozeDurationMinutes
            }
        }

        registerNetworkRecoveryCallback()
        startSpeedSampler()
        com.example.update.UpdateCheckWorker.schedule(this)
        com.example.vpn.ServiceRecoveryWorker.schedule(this)

        appScope.launch {
            runCatching { repository.ensureSeeded() }
            val initialPrefs = runCatching { repository.preferencesFlow.first() }.getOrNull()
            if (initialPrefs?.gameBoosterEnabled == true && initialPrefs.gameBoosterPackage.isNotBlank()) {
                vpnStateHolder.setGameBoosterState(
                    active = true,
                    gamePackage = initialPrefs.gameBoosterPackage,
                    gameName = initialPrefs.gameBoosterAppName.ifBlank { initialPrefs.gameBoosterPackage },
                    dnsLabel = initialPrefs.dnsProvider.ipAddress
                )
            }
            delay(800L)
            restoreDesiredVpnIfNeeded()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            com.example.ui.components.AppIconMemoryCache.clear()
            com.example.vpn.AppAttributionHelper.clearCache()
            com.example.vpn.DnsRamCache.clear()
        }
    }

    private fun startSpeedSampler() {
        speedSamplerJob?.cancel()
        speedSamplerJob = appScope.launch {
            if (!::vpnStateHolder.isInitialized) return@launch
            vpnStateHolder.state
                .map { it.connectionState == VpnConnectionState.CONNECTED }
                .distinctUntilChanged()
                .collectLatest { isConnected ->
                    if (!isConnected) {
                        vpnStateHolder.updateSpeedStats(0L, 0L)
                        return@collectLatest
                    }
                    val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                    var lastRx = readTotalRxBytes()
                    var lastTx = readTotalTxBytes()
                    var lastSampleMs = System.currentTimeMillis()
                    while (true) {
                        val screenOn = runCatching { pm?.isInteractive ?: true }.getOrDefault(true)
                        if (!screenOn) {
                            delay(10_000L)
                            lastRx = readTotalRxBytes()
                            lastTx = readTotalTxBytes()
                            lastSampleMs = System.currentTimeMillis()
                            continue
                        }
                        delay(2500L)
                        val now = System.currentTimeMillis()
                        val currentRx = readTotalRxBytes()
                        val currentTx = readTotalTxBytes()
                        if (lastRx >= 0L && currentRx >= 0L && lastTx >= 0L && currentTx >= 0L) {
                            val elapsedMs = (now - lastSampleMs).coerceAtLeast(500L)
                            val deltaRx = (currentRx - lastRx).coerceAtLeast(0L)
                            val deltaTx = (currentTx - lastTx).coerceAtLeast(0L)
                            val rxBps = deltaRx * 1000L / elapsedMs
                            val txBps = deltaTx * 1000L / elapsedMs
                            vpnStateHolder.updateSpeedStats(rxBps, txBps)
                        }
                        lastRx = currentRx
                        lastTx = currentTx
                        lastSampleMs = now
                    }
                }
        }
    }

    private fun readTotalRxBytes(): Long {
        val v = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
        return if (v == TrafficStats.UNSUPPORTED.toLong() || v < 0L) -1L else v
    }

    private fun readTotalTxBytes(): Long {
        val v = runCatching { TrafficStats.getTotalTxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
        return if (v == TrafficStats.UNSUPPORTED.toLong() || v < 0L) -1L else v
    }

    fun currentLanguageSnapshot(): AppLanguage = latestLanguage

    fun currentSnoozeMinutesSnapshot(): Int = latestSnoozeMinutes

    fun launchPersist(block: suspend () -> Unit) {
        appScope.launch {
            runCatching { block() }.onFailure { err ->
                Log.w("AegisApplication", "Persistence job failed", err)
            }
        }
    }

    fun beginGameSessionTracking(
        packageName: String,
        gameName: String,
        initialPingMs: Int = -1
    ) {
        if (!::gameBoosterSystemController.isInitialized) return
        val startBattery = gameBoosterSystemController.readBatteryLevelSnapshot()
        val initialTemp = TelemetryMetricsHelper.resolveBestTemperature(-1, readSystemThermalZone = true).celsius
        synchronized(sessionTrackLock) {
            activeGameSessionPkg = packageName.trim()
            activeGameSessionName = gameName.trim().ifBlank { packageName.trim() }
            activeGameSessionStartMs = System.currentTimeMillis()
            activeGameSessionStartBattery = startBattery
            activeGameSessionMaxTempC = initialTemp
            activeGameSessionPingSum = if (initialPingMs > 0) initialPingMs.toLong() else 0L
            activeGameSessionPingCount = if (initialPingMs > 0) 1 else 0
        }
    }

    fun recordGameSessionTelemetrySample(tempCelsius: Float, pingMs: Int) {
        synchronized(sessionTrackLock) {
            if (activeGameSessionStartMs <= 0L) return
            if (tempCelsius > activeGameSessionMaxTempC) {
                activeGameSessionMaxTempC = tempCelsius
            }
            if (pingMs > 0) {
                activeGameSessionPingSum += pingMs.toLong()
                activeGameSessionPingCount += 1
            }
        }
    }

    suspend fun finishAndSaveGameSessionSummary() {
        if (!::repository.isInitialized || !::gameBoosterSystemController.isInitialized) return
        val snapshot = synchronized(sessionTrackLock) {
            if (activeGameSessionStartMs <= 0L || activeGameSessionPkg.isBlank()) {
                return
            }
            val endMs = System.currentTimeMillis()
            val durationSec = ((endMs - activeGameSessionStartMs) / 1000L).coerceAtLeast(1L)
            val endBattery = gameBoosterSystemController.readBatteryLevelSnapshot()
            val avgPing = if (activeGameSessionPingCount > 0) {
                (activeGameSessionPingSum / activeGameSessionPingCount).toInt().coerceAtLeast(1)
            } else {
                -1
            }
            val summary = GameSessionSummary(
                packageName = activeGameSessionPkg,
                gameName = activeGameSessionName,
                startedAtMillis = activeGameSessionStartMs,
                endedAtMillis = endMs,
                durationSeconds = durationSec,
                batteryStartPercent = activeGameSessionStartBattery,
                batteryEndPercent = endBattery,
                maxTempCelsius = activeGameSessionMaxTempC,
                avgPingMs = avgPing
            )
            activeGameSessionPkg = ""
            activeGameSessionName = ""
            activeGameSessionStartMs = 0L
            activeGameSessionStartBattery = -1
            activeGameSessionMaxTempC = 0f
            activeGameSessionPingSum = 0L
            activeGameSessionPingCount = 0
            summary
        }
        runCatching { repository.recordGameSessionSummary(snapshot) }
    }

    fun isAnyTunnelCurrentlyRunning(): Boolean {
        if (!::wireGuardTunnelManager.isInitialized) {
            return AegisVpnService.isRunning || GameNetworkVpnService.isRunning
        }
        return AegisVpnService.isRunning ||
            GameNetworkVpnService.isRunning ||
            wireGuardTunnelManager.isTunnelRunning ||
            openVpnTunnelManager.isTunnelRunning ||
            ikev2TunnelManager.isTunnelRunning
    }

    fun syncKeepAliveForRemoteVpn(active: Boolean) {
        if (active) {
            VpnKeepAliveService.start(this)
        } else {
            VpnKeepAliveService.stop(this)
        }
    }

    fun cancelQuickPauseOnUserAction() {
        quickPauseJob?.cancel()
        quickPauseJob = null
        VpnKeepAliveService.cancelQuickPauseResumeAlarm(this)
        if (::vpnStateHolder.isInitialized) {
            vpnStateHolder.clearQuickPause()
        }
    }

    fun quickPause5MinutesAsync(onFinished: () -> Unit = {}) {
        quickPauseMinutesAsync(5, onFinished)
    }

    fun quickPauseMinutesAsync(minutes: Int = 5, onFinished: () -> Unit = {}) {
        if (!::repository.isInitialized) {
            onFinished()
            return
        }
        val clampedMin = if (minutes in listOf(5, 15, 30)) minutes else 5
        val totalSeconds = clampedMin * 60
        appScope.launch {
            try {
                vpnControlMutex.withLock {
                    quickPauseJob?.cancel()
                    VpnKeepAliveService.cancelQuickPauseResumeAlarm(this@AegisApplication)
                    runCatching { repository.setVpnDesiredActive(false) }
                    disconnectAllActiveTunnelsOnlyLocked()
                    vpnStateHolder.setQuickPaused(totalSeconds)
                    VpnKeepAliveService.startQuickPauseMonitor(this@AegisApplication)
                    VpnKeepAliveService.scheduleQuickPauseResumeAlarm(
                        this@AegisApplication,
                        totalSeconds * 1000L
                    )
                    quickPauseJob = appScope.launch {
                        var remaining = totalSeconds
                        while (remaining > 0) {
                            delay(1000L)
                            remaining -= 1
                            if (!vpnStateHolder.state.value.isQuickPaused) return@launch
                            if (remaining > 0) {
                                vpnStateHolder.setQuickPaused(remaining)
                            }
                        }
                        if (vpnStateHolder.state.value.isQuickPaused) {
                            resumeQuickPauseInternal()
                        }
                    }
                }
            } finally {
                onFinished()
            }
        }
    }

    fun resumeQuickPauseAsync(onFinished: () -> Unit = {}) {
        if (!::repository.isInitialized) {
            onFinished()
            return
        }
        appScope.launch {
            try {
                resumeQuickPauseInternal()
            } finally {
                onFinished()
            }
        }
    }

    private suspend fun resumeQuickPauseInternal() {
        quickPauseJob?.cancel()
        quickPauseJob = null
        VpnKeepAliveService.cancelQuickPauseResumeAlarm(this)
        vpnStateHolder.clearQuickPause()
        runCatching { repository.setVpnDesiredActive(true) }
        restoreDesiredVpnIfNeeded()
    }

    fun onGameNetworkFirewallStoppedByUser() {
        if (!::repository.isInitialized) return
        appScope.launch {
            vpnControlMutex.withLock {
                finishAndSaveGameSessionSummary()
                runCatching { repository.setGameNetworkFirewallEnabled(false) }
                runCatching { repository.disableGameBoosterAndRestore() }
                vpnStateHolder.clearGameBoosterState()
                runCatching { gameBoosterSystemController.restoreSystemOptimizations(null) }
                com.example.game.GameHudOverlayService.stop(this@AegisApplication)
            }
        }
    }

    fun onGameNetworkFirewallStartFailed() {
        if (!::repository.isInitialized) return
        appScope.launch {
            runCatching { repository.setGameNetworkFirewallEnabled(false) }
            if (::vpnStateHolder.isInitialized) {
                vpnStateHolder.setGameNetworkFirewallState(active = false, wifiLocked = false)
            }
        }
    }

    suspend fun startGameNetworkFirewallLocked(gamePackage: String, gameName: String): Boolean {
        if (VpnService.prepare(this) != null) {
            runCatching { repository.setGameNetworkFirewallEnabled(false) }
            vpnStateHolder.setGameNetworkFirewallState(active = false, wifiLocked = false)
            return false
        }
        cancelQuickPauseOnUserAction()
        disconnectAllNonGameVpnTunnelsLocked()
        delay(250L)
        syncKeepAliveForRemoteVpn(false)
        repository.ensureSeeded()
        val prefs = runCatching { repository.preferencesFlow.first() }.getOrNull()
        val storedSplitApps = runCatching { repository.getSplitTunnelPackages() }.getOrDefault(emptyList())
        val whitelist = if (prefs != null) {
            SecurityDataRepository.resolveGameFirewallBypassPackages(prefs, storedSplitApps)
        } else {
            SecurityDataRepository.DEFAULT_BYPASS_COMM_PACKAGES
        }
        val prevGeneration = GameNetworkVpnService.configGeneration
        val blockIpv6 = prefs?.ipv6LeakProtection ?: true
        val accelOn = prefs?.networkAccelerationEnabled ?: true
        val bestDns = prefs?.fastestDnsProviderName
            ?.takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { com.example.data.preferences.DnsProvider.valueOf(name) }.getOrNull() }
        val profileMode = prefs?.perGameProfiles?.get(gamePackage)?.profileMode
            ?: com.example.data.preferences.GameProfileMode.BALANCED
        val lowBandwidth = prefs?.gameLowBandwidthMode ?: false
        val tuning = GameNetworkVpnService.resolveNetworkTuning(
            profileMode = profileMode,
            lowBandwidthOverride = lowBandwidth,
            preferredFastestDns = bestDns,
            preferredMtuMode = prefs?.preferredMtuMode ?: 0
        )
        vpnStateHolder.setActiveGameProfileMode(profileMode.name)
        GameNetworkVpnService.start(
            context = this,
            gamePackage = gamePackage,
            gameName = gameName,
            whitelistPackages = whitelist,
            blockIpv6 = blockIpv6,
            primaryDns = tuning.primaryDns,
            secondaryDns = tuning.secondaryDns,
            mtu = tuning.mtu,
            lowBandwidthMode = tuning.lowBandwidthMode
        )
        var waited = 0
        while ((!GameNetworkVpnService.isRunning || GameNetworkVpnService.configGeneration <= prevGeneration) &&
            waited < 1500
        ) {
            delay(50L)
            waited += 50
        }
        val running = GameNetworkVpnService.isRunning
        runCatching { repository.setGameNetworkFirewallEnabled(running) }
        if (!running) {
            vpnStateHolder.setGameNetworkFirewallState(active = false, wifiLocked = false)
        }
        return running
    }

    suspend fun stopGameNetworkFirewallLocked(restoreDesiredShieldIfNeeded: Boolean = false) {
        if (GameNetworkVpnService.isRunning || GameNetworkVpnService.isWifiLocked) {
            GameNetworkVpnService.stop(this)
            var waited = 0
            while (GameNetworkVpnService.isRunning && waited < 1000) {
                delay(50L)
                waited += 50
            }
        }
        vpnStateHolder.setGameNetworkFirewallState(active = false, wifiLocked = false)
        if (::repository.isInitialized) {
            runCatching { repository.setGameNetworkFirewallEnabled(false) }
            if (restoreDesiredShieldIfNeeded) {
                val prefs = runCatching { repository.preferencesFlow.first() }.getOrNull()
                if (prefs?.vpnDesiredActive == true) {
                    restoreDesiredVpnInternalLocked()
                }
            }
        }
    }

    fun toggleGameNetworkFirewallFromHud(
        onToggled: (Boolean) -> Unit = {},
        onNeedsVpnConsent: () -> Unit = {}
    ) {
        if (!::repository.isInitialized) return
        appScope.launch(Dispatchers.IO) {
            val currentlyRunning = GameNetworkVpnService.isRunning ||
                vpnStateHolder.state.value.isGameNetworkFirewallActive
            if (currentlyRunning) {
                vpnControlMutex.withLock {
                    stopGameNetworkFirewallLocked(restoreDesiredShieldIfNeeded = false)
                }
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onToggled(false)
                }
            } else {
                if (VpnService.prepare(this@AegisApplication) != null) {
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        onNeedsVpnConsent()
                    }
                    return@launch
                }
                vpnControlMutex.withLock {
                    val prefs = runCatching { repository.preferencesFlow.first() }.getOrNull()
                    val pkg = vpnStateHolder.state.value.boostedGamePackage
                        .ifBlank { prefs?.gameBoosterPackage.orEmpty() }
                    val name = vpnStateHolder.state.value.boostedGameName
                        .ifBlank { prefs?.gameBoosterAppName.orEmpty() }
                    startGameNetworkFirewallLocked(pkg, name)
                }
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onToggled(true)
                }
            }
        }
    }

    fun stopGameBoosterAsync(onFinished: () -> Unit = {}) {
        if (!::repository.isInitialized) {
            onFinished()
            return
        }
        appScope.launch {
            try {
                vpnControlMutex.withLock {
                    finishAndSaveGameSessionSummary()
                    runCatching { repository.disableGameBoosterAndRestore() }
                    runCatching { repository.setGameNetworkFirewallEnabled(false) }
                    vpnStateHolder.clearGameBoosterState()
                    runCatching { gameBoosterSystemController.restoreSystemOptimizations(null) }
                    com.example.game.GameHudOverlayService.stop(this@AegisApplication)
                    val wasConnected = isAnyTunnelCurrentlyRunning()
                    if (wasConnected) {
                        disconnectAllActiveTunnelsOnlyLocked()
                        delay(200L)
                        val prefs = runCatching { repository.preferencesFlow.first() }.getOrNull()
                        if (prefs?.vpnDesiredActive == true) {
                            restoreDesiredVpnInternalLocked()
                        } else {
                            vpnStateHolder.setDisconnected()
                            VpnKeepAliveService.stop(this@AegisApplication)
                        }
                    }
                }
            } finally {
                onFinished()
            }
        }
    }

    suspend fun disconnectAllNonGameVpnTunnelsLocked() {
        if (wireGuardTunnelManager.isTunnelRunning) {
            runCatching { wireGuardTunnelManager.disconnect() }
        }
        if (openVpnTunnelManager.isTunnelRunning) {
            runCatching { openVpnTunnelManager.disconnect() }
        }
        if (ikev2TunnelManager.isTunnelRunning) {
            runCatching { ikev2TunnelManager.disconnect() }
        }
        if (AegisVpnService.isRunning) {
            runCatching {
                val stopIntent = Intent(this@AegisApplication, AegisVpnService::class.java).apply {
                    action = AegisVpnService.ACTION_DISCONNECT
                }
                startService(stopIntent)
            }
            var waited = 0
            while (AegisVpnService.isRunning && waited < 1000) {
                delay(50L)
                waited += 50
            }
        }
        VpnKeepAliveService.stop(this@AegisApplication)
    }

    private suspend fun disconnectAllActiveTunnelsOnlyLocked() {
        disconnectAllNonGameVpnTunnelsLocked()
        if (GameNetworkVpnService.isRunning || GameNetworkVpnService.isWifiLocked) {
            GameNetworkVpnService.stop(this@AegisApplication)
            var waited = 0
            while (GameNetworkVpnService.isRunning && waited < 1000) {
                delay(50L)
                waited += 50
            }
        }
        vpnStateHolder.setGameNetworkFirewallState(active = false, wifiLocked = false)
    }

    fun disconnectAllByUserAsync(onFinished: () -> Unit = {}) {
        if (!::repository.isInitialized) {
            VpnKeepAliveService.stop(this)
            onFinished()
            return
        }
        appScope.launch {
            try {
                vpnControlMutex.withLock {
                    cancelQuickPauseOnUserAction()
                    runCatching { repository.setVpnDesiredActive(false) }
                    disconnectAllActiveTunnelsOnlyLocked()
                    vpnStateHolder.setDisconnected()
                    VpnKeepAliveService.stop(this@AegisApplication)
                }
            } finally {
                onFinished()
            }
        }
    }

    fun onUnexpectedTunnelDrop(protocolName: String) {
        if (!::repository.isInitialized) return
        unexpectedDropJob?.cancel()
        unexpectedDropJob = appScope.launch {
            delay(1500L)
            try {
                if (vpnControlMutex.isLocked || isAnyTunnelCurrentlyRunning()) return@launch
                val prefs = repository.preferencesFlow.first()
                if (!prefs.vpnDesiredActive || !prefs.autoReconnectEnabled) {
                    VpnKeepAliveService.stop(this@AegisApplication)
                    return@launch
                }
                val selected = repository.getSelectedServer()
                val needsVpnServiceConsent = selected?.protocol != VpnProtocol.IKEV2.name
                if (needsVpnServiceConsent) {
                    val hasConsent = (runCatching { GoBackend.VpnService.prepare(this@AegisApplication) }.getOrNull()
                        ?: runCatching { VpnService.prepare(this@AegisApplication) }.getOrNull()) == null
                    if (!hasConsent) {
                        Log.i("AegisApplication", "System VPN consent revoked while $protocolName was active; disabling desired flag")
                        runCatching { repository.setVpnDesiredActive(false) }
                        VpnKeepAliveService.stop(this@AegisApplication)
                        return@launch
                    }
                }
                Log.i("AegisApplication", "Unexpected $protocolName drop detected; restoring persistent tunnel")
                restoreDesiredVpnIfNeeded()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w("AegisApplication", "Unexpected drop recovery failed", t)
            }
        }
    }

    private fun registerNetworkRecoveryCallback() {
        if (networkCallbackRegistered) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _networkChangeSignal.tryEmit(Unit)
                    scheduleNetworkRestoreCheck()
                }

                override fun onLost(network: Network) {
                    _networkChangeSignal.tryEmit(Unit)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    _networkChangeSignal.tryEmit(Unit)
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        scheduleNetworkRestoreCheck()
                    }
                }
            })
            networkCallbackRegistered = true
        }.onFailure { err ->
            Log.w("AegisApplication", "Unable to register default network callback", err)
        }
    }

    private fun scheduleNetworkRestoreCheck() {
        if (!::repository.isInitialized) return
        networkRecoveryJob?.cancel()
        networkRecoveryJob = appScope.launch {
            delay(2000L)
            try {
                evaluatePublicWifiWatchdog()
                if (vpnControlMutex.isLocked || isAnyTunnelCurrentlyRunning()) return@launch
                val prefs = repository.preferencesFlow.first()
                if (prefs.vpnDesiredActive && prefs.autoReconnectEnabled) {
                    Log.i("AegisApplication", "Network available; verifying desired persistent VPN")
                    restoreDesiredVpnIfNeeded()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w("AegisApplication", "Network recovery check failed", t)
            }
        }
    }

    suspend fun evaluatePublicWifiWatchdog() {
        if (!::repository.isInitialized || !::networkAuditEngine.isInitialized) return
        val prefs = runCatching { repository.preferencesFlow.first() }.getOrNull() ?: return
        val wifiSnapshot = networkAuditEngine.inspectCurrentWifiSecurity()
        val isOpen = wifiSnapshot.isWifi && wifiSnapshot.isOpenUnencrypted
        val isProtected = isAnyTunnelCurrentlyRunning() ||
            vpnStateHolder.state.value.connectionState == VpnConnectionState.CONNECTED
        vpnStateHolder.setPublicWifiWarning(isOpen && !isProtected)

        if (!isOpen || isProtected || vpnStateHolder.state.value.isQuickPaused) return
        when (prefs.publicWifiMode) {
            PublicWifiProtectionMode.OFF -> Unit
            PublicWifiProtectionMode.AUTO_PROTECT -> {
                val selected = repository.getSelectedServer()
                val hasConsent = if (selected?.protocol == VpnProtocol.IKEV2.name) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching { ikev2TunnelManager.prepareConsentIntent(selected) == null }.getOrDefault(false)
                    } else {
                        false
                    }
                } else {
                    (runCatching { GoBackend.VpnService.prepare(this) }.getOrNull()
                        ?: runCatching { VpnService.prepare(this) }.getOrNull()) == null
                }
                if (hasConsent && !vpnControlMutex.isLocked) {
                    runCatching { repository.setVpnDesiredActive(true) }
                    restoreDesiredVpnIfNeeded()
                    vpnStateHolder.setPublicWifiWarning(false)
                } else {
                    postPublicWifiAlertNotification(prefs.language)
                }
            }
            PublicWifiProtectionMode.NOTIFY_ONLY -> {
                postPublicWifiAlertNotification(prefs.language)
            }
        }
    }

    private fun postPublicWifiAlertNotification(language: AppLanguage) {
        val now = System.currentTimeMillis()
        if (now - lastPublicWifiAlertMillis < 5 * 60_000L) return
        lastPublicWifiAlertMillis = now
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    "velo_public_wifi_alert",
                    "LDP VPN Wi-Fi Watchdog",
                    NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(ch)
            }
            val openPending = PendingIntent.getActivity(
                this,
                1401,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val isVi = language == AppLanguage.VI
            val notif = NotificationCompat.Builder(this, "velo_public_wifi_alert")
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(
                    if (isVi) "Phát hiện Wi-Fi công cộng không mật khẩu"
                    else "Unencrypted Public Wi-Fi Detected"
                )
                .setContentText(
                    if (isVi) "Chạm để bật lá chắn LDP VPN bảo vệ dữ liệu của bạn."
                    else "Tap to engage LDP VPN protection on this network."
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .build()
            nm.notify(1009, notif)
        }
    }

    fun restoreOnBootIfEnabledAsync(onFinished: (() -> Unit)? = null) {
        if (!::preferencesRepository.isInitialized) {
            onFinished?.invoke()
            return
        }
        appScope.launch {
            try {
                val prefs = runCatching { preferencesRepository.preferencesFlow.first() }.getOrNull()
                if (prefs?.autoRestoreOnBootEnabled == false) {
                    Log.i("AegisApplication", "Boot auto-restore skipped by user setting")
                    return@launch
                }
                com.example.vpn.ServiceRecoveryWorker.schedule(this@AegisApplication)
                restoreDesiredVpnIfNeeded()
                restoreDesiredMockLocationSuspend()
            } finally {
                onFinished?.invoke()
            }
        }
    }

    fun clearAppTempCache(): Long {
        com.example.vpn.DnsRamCache.clear()
        var freedBytes = 0L
        runCatching {
            cacheDir?.walkBottomUp()?.forEach { file ->
                if (file != cacheDir && file.isFile) {
                    val len = file.length()
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        freedBytes += len
                    }
                }
            }
        }
        return freedBytes
    }

    fun restoreDesiredVpnAsync(onFinished: (() -> Unit)? = null) {
        if (!::repository.isInitialized) {
            onFinished?.invoke()
            return
        }
        appScope.launch {
            try {
                restoreDesiredVpnIfNeeded()
            } finally {
                onFinished?.invoke()
            }
        }
    }

    fun restoreDesiredMockLocationAsync(onFinished: (() -> Unit)? = null) {
        if (!::preferencesRepository.isInitialized) {
            onFinished?.invoke()
            return
        }
        appScope.launch {
            try {
                restoreDesiredMockLocationSuspend()
            } finally {
                onFinished?.invoke()
            }
        }
    }

    private suspend fun restoreDesiredMockLocationSuspend() {
        if (!::preferencesRepository.isInitialized) return
        try {
            val prefs = runCatching { preferencesRepository.preferencesFlow.first() }.getOrNull()
            if (prefs?.mockLocationDesiredActive == true &&
                !com.example.location.MockLocationService.state.value.isRunning
            ) {
                val hasFine = androidx.core.content.ContextCompat.checkSelfPermission(
                    this@AegisApplication,
                    android.Manifest.permission.ACCESS_FINE_LOCATION
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val hasCoarse = androidx.core.content.ContextCompat.checkSelfPermission(
                    this@AegisApplication,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!hasFine && !hasCoarse) {
                    Log.w("AegisApplication", "Skipping MockLocationService restore: location permission missing")
                    return
                }
                if (!com.example.system.SystemDiagnosticsHelper.isMockLocationAppSelected(this@AegisApplication)) {
                    Log.w("AegisApplication", "Skipping MockLocationService restore: mock app not selected")
                    return
                }
                val lat = prefs.mockLocationLat.replace('\u2212', '-').replace('\u2013', '-').trim().replace(',', '.').toDoubleOrNull()
                val lng = prefs.mockLocationLng.replace('\u2212', '-').replace('\u2013', '-').trim().replace(',', '.').toDoubleOrNull()
                if (lat != null && lng != null && lat.isFinite() && lng.isFinite() &&
                    lat in -90.0..90.0 && lng in -180.0..180.0
                ) {
                    com.example.location.MockLocationService.start(
                        context = this@AegisApplication,
                        latitude = lat,
                        longitude = lng,
                        mode = prefs.mockLocationMode,
                        intervalSeconds = prefs.mockJumpIntervalSeconds,
                        radiusMeters = prefs.mockJumpRadiusMeters,
                        shuffleSavedList = prefs.mockShuffleSavedList,
                        favorites = prefs.mockLocationFavorites,
                        autoOffMinutes = prefs.mockAutoOffMinutes
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w("AegisApplication", "Unable to auto-restore MockLocationService", t)
        }
    }

    suspend fun restoreDesiredVpnIfNeeded() {
        if (!::repository.isInitialized) return
        vpnControlMutex.withLock {
            restoreDesiredVpnInternalLocked()
        }
    }

    suspend fun restoreDesiredVpnInternalLocked() {
        if (!::repository.isInitialized) return
        try {
            repository.ensureSeeded()
            val prefs = repository.preferencesFlow.first()
            if (prefs.gameNetworkFirewallEnabled && prefs.gameBoosterPackage.isNotBlank()) {
                if (!GameNetworkVpnService.isRunning) {
                    val hasConsent = runCatching { VpnService.prepare(this) }.getOrNull() == null
                    if (hasConsent) {
                        startGameNetworkFirewallLocked(
                            gamePackage = prefs.gameBoosterPackage,
                            gameName = prefs.gameBoosterAppName.ifBlank { prefs.gameBoosterPackage }
                        )
                    } else {
                        runCatching { repository.setGameNetworkFirewallEnabled(false) }
                    }
                }
                return
            }
            if (!prefs.vpnDesiredActive) {
                VpnKeepAliveService.stop(this)
                return
            }
            if (isAnyTunnelCurrentlyRunning()) {
                val selected = repository.getSelectedServer()
                if (selected != null && !selected.isLocalDnsOnly && !AegisVpnService.isRunning) {
                    VpnKeepAliveService.start(this)
                }
                return
            }

            val profile = repository.getSelectedServer()
            val isGameFocus = prefs.gameBoosterEnabled && prefs.gameBoosterPackage.isNotBlank()
            val storedSplitApps = repository.getSplitTunnelPackages()
            val effectiveSplitMode = SecurityDataRepository.resolveEffectiveSplitMode(prefs)
            val effectiveSplitApps = SecurityDataRepository.resolveEffectiveSplitPackages(prefs, storedSplitApps)

            if (profile != null && !profile.isLocalDnsOnly && profile.rawConfig.isNotBlank() &&
                !(isGameFocus && profile.protocol == VpnProtocol.IKEV2.name)
            ) {
                val adDns = WireGuardTunnelManager.resolveAdBlockDns(
                    adBlockEnabled = prefs.adBlockEnabled,
                    trackerBlockEnabled = prefs.trackerBlockEnabled,
                    malwareBlockEnabled = prefs.malwareBlockEnabled,
                    preferredDnsProvider = prefs.dnsProvider,
                    gameBoosterEnabled = isGameFocus,
                    socialBlockEnabled = prefs.socialBlockEnabled,
                    gamblingBlockEnabled = prefs.gamblingBlockEnabled
                )
                when (profile.protocol) {
                    VpnProtocol.OPENVPN.name -> {
                        val hasConsent = runCatching { VpnService.prepare(this) }.getOrNull() == null
                        if (!hasConsent) {
                            repository.setVpnDesiredActive(false)
                            VpnKeepAliveService.stop(this)
                            return
                        }
                        val parsed = OpenVpnConfigParser.parse(profile.rawConfig, profile.name).getOrNull()
                        if (parsed?.requiresUserPassPrompt == true && profile.authUsername.isBlank()) {
                            repository.setVpnDesiredActive(false)
                            VpnKeepAliveService.stop(this)
                            return
                        }
                        VpnKeepAliveService.start(this)
                        openVpnManagerConnect(profile, effectiveSplitMode, effectiveSplitApps, adDns)
                    }
                    VpnProtocol.IKEV2.name -> {
                        VpnKeepAliveService.start(this)
                        val outcome = ikev2TunnelManager.connect(profile = profile) {}
                        if (outcome is Ikev2ConnectOutcome.NeedsConsent) {
                            repository.setVpnDesiredActive(false)
                            vpnStateHolder.setDisconnected()
                            VpnKeepAliveService.stop(this)
                        }
                    }
                    else -> {
                        val hasConsent = (runCatching { GoBackend.VpnService.prepare(this) }.getOrNull()
                            ?: runCatching { VpnService.prepare(this) }.getOrNull()) == null
                        if (!hasConsent) {
                            repository.setVpnDesiredActive(false)
                            VpnKeepAliveService.stop(this)
                            return
                        }
                        VpnKeepAliveService.start(this)
                        wireGuardTunnelManager.connect(
                            profile = profile,
                            splitMode = effectiveSplitMode,
                            splitPackages = effectiveSplitApps,
                            adBlockDnsServers = adDns
                        ) {}
                    }
                }
            } else {
                val hasConsent = runCatching { VpnService.prepare(this) }.getOrNull() == null
                if (!hasConsent) {
                    repository.setVpnDesiredActive(false)
                    VpnKeepAliveService.stop(this)
                    return
                }
                VpnKeepAliveService.stop(this)
                val intent = Intent(this, AegisVpnService::class.java).apply {
                    action = AegisVpnService.ACTION_CONNECT
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                }.onFailure { err ->
                    Log.w("AegisApplication", "Unable to start AegisVpnService from background state", err)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("AegisApplication", "Unable to auto-restore VPN", t)
        }
    }

    private suspend fun openVpnManagerConnect(
        profile: com.example.data.local.VpnServerProfile,
        splitMode: com.example.data.preferences.SplitTunnelMode,
        splitApps: List<String>,
        adDns: String?
    ) {
        openVpnTunnelManager.connect(
            profile = profile,
            splitMode = splitMode,
            splitPackages = splitApps,
            adBlockDnsServers = adDns
        ) {}
    }

    companion object {
        const val QUICK_PAUSE_DURATION_SECONDS = 5 * 60
    }
}
