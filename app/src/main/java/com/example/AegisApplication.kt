package com.example

import android.app.Application
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.VpnMode
import com.example.update.AppUpdateManager
import com.example.vpn.AegisVpnService
import com.example.vpn.DomainFilterEngine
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
    lateinit var appUpdateManager: AppUpdateManager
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
        appUpdateManager = AppUpdateManager(this)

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
    }

    suspend fun startPreferredVpnMode(overrideMode: VpnMode? = null) {
        modeSwitchMutex.withLock {
            val prefs = preferencesRepository.getSnapshot()
            val targetMode = overrideMode ?: prefs.vpnMode
            if (overrideMode != null && overrideMode != prefs.vpnMode) {
                preferencesRepository.setVpnMode(targetMode)
            }
            preferencesRepository.setDesiredActive(true)

            // Guarantee strictly 1 active VPN service/tunnel at any time
            if (targetMode == VpnMode.WIREGUARD) {
                AegisVpnService.stop(this)
                delay(220L)
                if (prefs.wireGuardConfigText.isBlank()) {
                    vpnStateHolder.setError("Chưa có cấu hình WireGuard (.conf). Hãy nhập hoặc dán cấu hình.")
                    preferencesRepository.setDesiredActive(false)
                    return
                }
                val result = wireGuardTunnelManager.connect(
                    rawConfig = prefs.wireGuardConfigText,
                    profileName = prefs.wireGuardProfileName.ifBlank { "WireGuard.conf" },
                    excludedPackages = prefs.vpnBypassApps,
                    forceFilterDns = prefs.wgForceFilterDns,
                    filterDnsProvider = prefs.wgFilterDnsProvider,
                    mtuMode = prefs.wgMtuMode
                )
                if (result.isFailure) {
                    preferencesRepository.setDesiredActive(false)
                }
            } else {
                if (wireGuardTunnelManager.isTunnelRunning) {
                    wireGuardTunnelManager.disconnect()
                }
                if (targetMode == VpnMode.GAME_FOCUS && prefs.gameFocusBlockedApps.isEmpty()) {
                    vpnStateHolder.setError("Chọn ít nhất 1 ứng dụng nền cần chặn trong tab Game & Bộ lọc.")
                    preferencesRepository.setDesiredActive(false)
                    return
                }
                AegisVpnService.startMode(this, targetMode)
            }
        }
    }

    suspend fun stopAllVpn() {
        modeSwitchMutex.withLock {
            preferencesRepository.setDesiredActive(false)
            if (wireGuardTunnelManager.isTunnelRunning) {
                wireGuardTunnelManager.disconnect()
            }
            AegisVpnService.stop(this)
            vpnStateHolder.setDisconnected()
        }
    }

    fun onUnexpectedTunnelDrop() {
        appScope.launch {
            preferencesRepository.setDesiredActive(false)
        }
    }
}
