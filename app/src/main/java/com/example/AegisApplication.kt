package com.example

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.CustomDnsStore
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WireGuardProfileStore
import com.example.system.AppHealthHelper
import com.example.system.AppUpdater
import com.example.system.PinLockManager
import com.example.vpn.AegisVpnService
import com.example.vpn.DailyStatsStore
import com.example.vpn.DiagnosticHistoryStore
import com.example.vpn.DnsQueryLogBuffer
import com.example.vpn.DomainFilterEngine
import com.example.vpn.DynamicBlocklistManager
import com.example.vpn.FastDnsProbe
import com.example.vpn.FocusScheduleStore
import com.example.vpn.LdpNotificationHelper
import com.example.vpn.SystemVpnStateHelper
import com.example.vpn.VpnStateHolder
import com.example.vpn.WireGuardConfigParser
import com.example.vpn.WireGuardTunnelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AegisApplication : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferencesRepository: UserPreferencesRepository
        private set
    lateinit var wireGuardProfileStore: WireGuardProfileStore
        private set
    lateinit var customDnsStore: CustomDnsStore
        private set
    lateinit var dynamicBlocklistManager: DynamicBlocklistManager
        private set
    lateinit var focusScheduleStore: FocusScheduleStore
        private set
    lateinit var dailyStatsStore: DailyStatsStore
        private set
    lateinit var pinLockManager: PinLockManager
        private set
    lateinit var diagnosticHistoryStore: DiagnosticHistoryStore
        private set
    lateinit var appUpdater: AppUpdater
        private set
    lateinit var vpnStateHolder: VpnStateHolder
        private set
    lateinit var domainFilterEngine: DomainFilterEngine
        private set
    lateinit var wireGuardTunnelManager: WireGuardTunnelManager
        private set
    val dnsQueryLogBuffer: DnsQueryLogBuffer = DnsQueryLogBuffer()

    @Volatile
    var latestPreferences: AppPreferences = AppPreferences()
        private set

    private val modeSwitchMutex = Mutex()
    private var prevWgRx: Long = 0L
    private var prevWgTx: Long = 0L

    override fun onCreate() {
        super.onCreate()
        LdpNotificationHelper.ensureChannels(this)
        preferencesRepository = UserPreferencesRepository(this)
        wireGuardProfileStore = WireGuardProfileStore(this)
        customDnsStore = CustomDnsStore(this)
        dynamicBlocklistManager = DynamicBlocklistManager(this)
        focusScheduleStore = FocusScheduleStore(this)
        dailyStatsStore = DailyStatsStore(this)
        pinLockManager = PinLockManager(this)
        diagnosticHistoryStore = DiagnosticHistoryStore(this)
        appUpdater = AppUpdater(this)
        vpnStateHolder = VpnStateHolder()
        domainFilterEngine = DomainFilterEngine().also {
            it.attachDynamicBlocklistMatcher { domain -> dynamicBlocklistManager.matches(domain) }
        }
        wireGuardTunnelManager = WireGuardTunnelManager(
            context = this,
            stateHolder = vpnStateHolder,
            onUnexpectedDrop = { onUnexpectedTunnelDrop() },
            onHandshakeAlert = { msg ->
                vpnStateHolder.recordTechEvent("WG_HANDSHAKE_STALE")
                LdpNotificationHelper.postAlertNotification(
                    context = this,
                    title = "Cảnh báo kết nối WireGuard",
                    body = msg,
                    alertsEnabled = latestPreferences.notifAlertsEnabled
                )
            }
        )

        // Observe WireGuard stats deltas for aggregate daily stats (zero domain persistence)
        appScope.launch {
            vpnStateHolder.state.collectLatest { st ->
                if (st.activeMode == VpnMode.WIREGUARD && st.status == com.example.vpn.VpnStatus.CONNECTED) {
                    if (st.wgRxBytes >= prevWgRx && st.wgTxBytes >= prevWgTx) {
                        val dRx = st.wgRxBytes - prevWgRx
                        val dTx = st.wgTxBytes - prevWgTx
                        if (dRx > 0L || dTx > 0L) {
                            dailyStatsStore.recordWireGuardBytes(dRx, dTx)
                        }
                    }
                    prevWgRx = st.wgRxBytes
                    prevWgTx = st.wgTxBytes
                } else {
                    prevWgRx = 0L
                    prevWgTx = 0L
                }
            }
        }

        // Non-blocking background sync of preferences & 5-category asset lists (never blocks Frame 1)
        appScope.launch {
            var prevRuleSignature: String? = null
            var legacyMigrated = false
            preferencesRepository.preferencesFlow.collectLatest { prefs ->
                latestPreferences = prefs
                wireGuardTunnelManager.autoReconnectOnNetworkSwitch = prefs.wgAutoReconnectOnNetworkSwitch
                if (!legacyMigrated) {
                    legacyMigrated = true
                    wireGuardProfileStore.migrateLegacyIfNeeded(
                        legacyName = prefs.wireGuardProfileName,
                        legacyConfigText = prefs.wireGuardConfigText
                    )
                }
                dnsQueryLogBuffer.setMaxEntries(prefs.dnsLogCapacity)
                dnsQueryLogBuffer.enabled = prefs.dnsLogEnabled
                if (!prefs.dnsLogEnabled) {
                    dnsQueryLogBuffer.clear()
                }
                domainFilterEngine.updateRules(
                    blockAds = prefs.blockAdsTrackers,
                    blockGambling = prefs.blockGambling,
                    blockAdult = prefs.blockAdultNsfw,
                    blockPiracy = prefs.blockPiracySpam,
                    blockPhishing = prefs.blockPhishingMalware,
                    whitelist = prefs.customWhitelist,
                    blacklist = prefs.customBlacklist
                )
                val sig = buildString {
                    append(prefs.blockAdsTrackers).append('|')
                    append(prefs.blockGambling).append('|')
                    append(prefs.blockAdultNsfw).append('|')
                    append(prefs.blockPiracySpam).append('|')
                    append(prefs.blockPhishingMalware).append('|')
                    append(prefs.safeSearchEnabled).append('|')
                    append(prefs.antiRebindingEnabled).append('|')
                    append(prefs.blockIpv6DnsLeak).append('|')
                    append(prefs.customWhitelist.sorted().joinToString(",")).append('|')
                    append(prefs.customBlacklist.sorted().joinToString(","))
                }
                val rulesChanged = prevRuleSignature != null && prevRuleSignature != sig
                prevRuleSignature = sig
                if (rulesChanged && vpnStateHolder.state.value.isActive) {
                    AegisVpnService.clearCache(this@AegisApplication)
                }
            }
        }
        appScope.launch {
            domainFilterEngine.loadAssetsIfNeeded(this@AegisApplication)
        }
        appScope.launch {
            appUpdater.cleanupStaleApks(this@AegisApplication, BuildConfig.VERSION_CODE)
        }
        refreshSystemVpnState()
    }

    fun refreshSystemVpnState() {
        val sysActive = SystemVpnStateHelper.isSystemVpnActive(this)
        val appActive = vpnStateHolder.state.value.isActive
        vpnStateHolder.setSystemVpnStuck(sysActive && !appActive)
        vpnStateHolder.setLockdownVpnDetected(AppHealthHelper.isLockdownVpnEnabled(this))
    }

    suspend fun startPreferredVpnMode(
        overrideMode: VpnMode? = null,
        sessionGamePackage: String? = null,
        overrideWgProfileId: String? = null,
        overrideGameDurationMin: Int? = null
    ) {
        modeSwitchMutex.withLock {
            val prefs = preferencesRepository.getSnapshot()
            val targetMode = overrideMode ?: prefs.vpnMode
            if (overrideMode != null && overrideMode != prefs.vpnMode) {
                preferencesRepository.setVpnMode(targetMode)
            }

            if (targetMode == VpnMode.WIREGUARD) {
                AegisVpnService.stop(this)
                delay(220L)
                val profilesState = wireGuardProfileStore.getSnapshot()
                val chosenProfile = overrideWgProfileId?.let { id ->
                    profilesState.profiles.firstOrNull { it.id == id }
                } ?: profilesState.activeProfile
                val rawConfig = chosenProfile?.configText ?: prefs.wireGuardConfigText
                val profileName = chosenProfile?.name ?: prefs.wireGuardProfileName.ifBlank { "WireGuard.conf" }
                if (rawConfig.isBlank()) {
                    vpnStateHolder.setDisconnected()
                    vpnStateHolder.setError("Chưa có cấu hình WireGuard (.conf). Hãy thêm hoặc chọn một hồ sơ WireGuard.")
                    refreshSystemVpnState()
                    return
                }
                wireGuardTunnelManager.connect(
                    rawConfig = rawConfig,
                    profileName = profileName,
                    excludedPackages = prefs.vpnBypassApps,
                    forceFilterDns = prefs.wgForceFilterDns,
                    filterDnsProvider = prefs.wgFilterDnsProvider,
                    mtuMode = prefs.wgMtuMode,
                    ensureKeepAlive25s = prefs.wgKeepAlive25s,
                    profileId = chosenProfile?.id.orEmpty()
                )
                refreshSystemVpnState()
            } else {
                if (wireGuardTunnelManager.isTunnelRunning) {
                    wireGuardTunnelManager.disconnect()
                }
                if (targetMode == VpnMode.GAME_FOCUS) {
                    val plan = AegisVpnService.resolveGameFocusBypass(
                        userBypassPackages = prefs.vpnBypassApps,
                        sessionGamePackage = sessionGamePackage,
                        ownPackageName = packageName,
                        isInstalled = ::isPackageInstalled
                    )
                    if (!plan.allowedToEstablish) {
                        vpnStateHolder.setDisconnected()
                        vpnStateHolder.setError(plan.errorMessage ?: AegisVpnService.GAME_FOCUS_EMPTY_ERROR)
                        refreshSystemVpnState()
                        return
                    }
                }
                AegisVpnService.startMode(this, targetMode, sessionGamePackage, overrideGameDurationMin)
            }
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getApplicationInfo(pkg, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Throwable) {
        false
    }

    suspend fun reconnectWireGuard() {
        startPreferredVpnMode(overrideMode = VpnMode.WIREGUARD)
    }

    suspend fun applyHighSecurityPreset() {
        preferencesRepository.applyHighSecurityPreset()
        if (vpnStateHolder.state.value.isActive) {
            startPreferredVpnMode(overrideMode = VpnMode.DNS_FILTER)
        }
    }

    suspend fun prepareAndLaunchGame(profile: GameProfile): String? {
        val prefs = preferencesRepository.getSnapshot()
        val probeTarget = prefs.dnsProvider.primaryIp
        vpnStateHolder.setMeasuringNetwork(true)
        val probe = FastDnsProbe.measureNetworkQuality(targetDnsIp = probeTarget, probeCount = 4, timeoutMs = 1000)
        vpnStateHolder.setNetworkQuality(probe)

        return when (profile.launchMode) {
            GameLaunchMode.SAFE_OFF -> {
                AegisVpnService.clearCache(this)
                stopAllVpn()
                null
            }
            GameLaunchMode.GAME_FOCUS -> {
                val plan = AegisVpnService.resolveGameFocusBypass(
                    userBypassPackages = prefs.vpnBypassApps,
                    sessionGamePackage = profile.packageName,
                    ownPackageName = packageName,
                    isInstalled = ::isPackageInstalled
                )
                if (!plan.allowedToEstablish) {
                    plan.errorMessage ?: AegisVpnService.GAME_FOCUS_EMPTY_ERROR
                } else {
                    val durationMin = if (profile.defaultDuration == com.example.data.preferences.GameFocusDuration.CUSTOM) {
                        prefs.effectiveGameFocusMinutes
                    } else profile.defaultDuration.minutes
                    startPreferredVpnMode(
                        overrideMode = VpnMode.GAME_FOCUS,
                        sessionGamePackage = profile.packageName,
                        overrideGameDurationMin = durationMin
                    )
                    null
                }
            }
            GameLaunchMode.WIREGUARD -> {
                val profilesState = wireGuardProfileStore.getSnapshot()
                val chosenProfile = profile.wgProfileId?.let { id ->
                    profilesState.profiles.firstOrNull { it.id == id }
                } ?: profilesState.activeProfile
                val rawConfig = chosenProfile?.configText ?: prefs.wireGuardConfigText
                if (rawConfig.isBlank()) {
                    "Chưa có cấu hình WireGuard (.conf) cho ${profile.label}."
                } else {
                    val parsed = WireGuardConfigParser.parse(rawConfig, chosenProfile?.name ?: "WireGuard.conf")
                    if (parsed.isFailure) {
                        parsed.exceptionOrNull()?.message ?: "Cấu hình WireGuard không hợp lệ."
                    } else {
                        startPreferredVpnMode(
                            overrideMode = VpnMode.WIREGUARD,
                            overrideWgProfileId = chosenProfile?.id
                        )
                        null
                    }
                }
            }
        }
    }

    suspend fun stopAllVpn() {
        modeSwitchMutex.withLock {
            if (wireGuardTunnelManager.isTunnelRunning) {
                wireGuardTunnelManager.disconnect()
            }
            AegisVpnService.stop(this)
            LdpNotificationHelper.cancelStatusNotification(this)
            dailyStatsStore.flush()
            dnsQueryLogBuffer.clear()
            vpnStateHolder.setDnsPausedState(false, null)
            vpnStateHolder.setGamePausedState(false, null)
            vpnStateHolder.setWaitingForNetwork(false)
            vpnStateHolder.setDisconnected()
            delay(250L)
            refreshSystemVpnState()
        }
    }

    suspend fun emergencyStopVpn() {
        modeSwitchMutex.withLock {
            runCatching { wireGuardTunnelManager.disconnect() }
            runCatching { AegisVpnService.clearCache(this) }
            runCatching { AegisVpnService.stop(this) }
            LdpNotificationHelper.cancelStatusNotification(this)
            dailyStatsStore.flush()
            dnsQueryLogBuffer.clear()
            vpnStateHolder.setDnsPausedState(false, null)
            vpnStateHolder.setGamePausedState(false, null)
            vpnStateHolder.setPrivateDnsConflict(false, "")
            vpnStateHolder.setCaptivePortalDetected(false)
            vpnStateHolder.setWaitingForNetwork(false)
            vpnStateHolder.setDisconnected()
            delay(350L)
            refreshSystemVpnState()
        }
    }

    fun onUnexpectedTunnelDrop() {
        LdpNotificationHelper.cancelStatusNotification(this)
        dailyStatsStore.flush()
        refreshSystemVpnState()
    }
}
