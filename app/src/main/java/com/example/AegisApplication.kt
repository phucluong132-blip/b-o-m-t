package com.example

import android.app.Application
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.VpnMode
import com.example.vpn.AegisVpnService
import com.example.vpn.DomainFilterEngine
import com.example.vpn.SystemVpnStateHelper
import com.example.vpn.VpnStateHolder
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
    lateinit var vpnStateHolder: VpnStateHolder
        private set
    lateinit var domainFilterEngine: DomainFilterEngine
        private set
    lateinit var wireGuardTunnelManager: WireGuardTunnelManager
        private set

    @Volatile
    var latestPreferences: AppPreferences = AppPreferences()
        private set

    private val modeSwitchMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = UserPreferencesRepository(this)
        vpnStateHolder = VpnStateHolder()
        domainFilterEngine = DomainFilterEngine()
        wireGuardTunnelManager = WireGuardTunnelManager(
            context = this,
            stateHolder = vpnStateHolder,
            onUnexpectedDrop = { onUnexpectedTunnelDrop() }
        )

        // Non-blocking background sync of preferences & asset lists (never blocks Frame 1)
        appScope.launch {
            preferencesRepository.preferencesFlow.collectLatest { prefs ->
                latestPreferences = prefs
                domainFilterEngine.updateRules(
                    blockAds = prefs.blockAdsTrackers,
                    blockGambling = prefs.blockGambling,
                    blockPhishing = prefs.blockPhishingMalware,
                    whitelist = prefs.customWhitelist,
                    blacklist = prefs.customBlacklist
                )
            }
        }
        appScope.launch {
            domainFilterEngine.loadAssetsIfNeeded(this@AegisApplication)
        }
        refreshSystemVpnState()
    }

    fun refreshSystemVpnState() {
        val sysActive = SystemVpnStateHelper.isSystemVpnActive(this)
        val appActive = vpnStateHolder.state.value.isActive
        vpnStateHolder.setSystemVpnStuck(sysActive && !appActive)
    }

    suspend fun startPreferredVpnMode(overrideMode: VpnMode? = null) {
        modeSwitchMutex.withLock {
            val prefs = preferencesRepository.getSnapshot()
            val targetMode = overrideMode ?: prefs.vpnMode
            if (overrideMode != null && overrideMode != prefs.vpnMode) {
                preferencesRepository.setVpnMode(targetMode)
            }

            // Guarantee strictly 1 active VPN service/tunnel at any time
            if (targetMode == VpnMode.WIREGUARD) {
                AegisVpnService.stop(this)
                delay(220L)
                if (prefs.wireGuardConfigText.isBlank()) {
                    vpnStateHolder.setError("Chưa có cấu hình WireGuard (.conf). Hãy nhập hoặc dán cấu hình.")
                    refreshSystemVpnState()
                    return
                }
                wireGuardTunnelManager.connect(
                    rawConfig = prefs.wireGuardConfigText,
                    profileName = prefs.wireGuardProfileName.ifBlank { "WireGuard.conf" },
                    excludedPackages = prefs.vpnBypassApps,
                    forceFilterDns = prefs.wgForceFilterDns,
                    filterDnsProvider = prefs.wgFilterDnsProvider,
                    mtuMode = prefs.wgMtuMode,
                    ensureKeepAlive25s = prefs.wgKeepAlive25s
                )
                refreshSystemVpnState()
            } else {
                if (wireGuardTunnelManager.isTunnelRunning) {
                    wireGuardTunnelManager.disconnect()
                }
                if (targetMode == VpnMode.GAME_FOCUS && prefs.gameFocusBlockedApps.isEmpty()) {
                    vpnStateHolder.setDisconnected()
                    vpnStateHolder.setError(AegisVpnService.GAME_FOCUS_EMPTY_ERROR)
                    refreshSystemVpnState()
                    return
                }
                AegisVpnService.startMode(this, targetMode)
            }
        }
    }

    suspend fun stopAllVpn() {
        modeSwitchMutex.withLock {
            if (wireGuardTunnelManager.isTunnelRunning) {
                wireGuardTunnelManager.disconnect()
            }
            AegisVpnService.stop(this)
            vpnStateHolder.setDisconnected()
            delay(250L)
            refreshSystemVpnState()
        }
    }

    suspend fun emergencyStopVpn() {
        modeSwitchMutex.withLock {
            runCatching { wireGuardTunnelManager.disconnect() }
            runCatching { AegisVpnService.stop(this) }
            vpnStateHolder.setDisconnected()
            delay(350L)
            refreshSystemVpnState()
        }
    }

    fun onUnexpectedTunnelDrop() {
        refreshSystemVpnState()
    }
}
