package com.example

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.VpnMode
import com.example.vpn.AegisVpnService
import com.example.vpn.DomainFilterEngine
import com.example.vpn.FastDnsProbe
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

        // Non-blocking background sync of preferences & 5-category asset lists (never blocks Frame 1)
        appScope.launch {
            preferencesRepository.preferencesFlow.collectLatest { prefs ->
                latestPreferences = prefs
                domainFilterEngine.updateRules(
                    blockAds = prefs.blockAdsTrackers,
                    blockGambling = prefs.blockGambling,
                    blockAdult = prefs.blockAdultNsfw,
                    blockPiracy = prefs.blockPiracySpam,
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

    suspend fun startPreferredVpnMode(
        overrideMode: VpnMode? = null,
        sessionGamePackage: String? = null
    ) {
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
                    vpnStateHolder.setDisconnected()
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
                AegisVpnService.startMode(this, targetMode, sessionGamePackage)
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
        // Measure quick real DNS probe before launching game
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
                    startPreferredVpnMode(
                        overrideMode = VpnMode.GAME_FOCUS,
                        sessionGamePackage = profile.packageName
                    )
                    null
                }
            }
            GameLaunchMode.WIREGUARD -> {
                if (prefs.wireGuardConfigText.isBlank()) {
                    "Chưa có cấu hình WireGuard (.conf) cho ${profile.label}."
                } else {
                    val parsed = WireGuardConfigParser.parse(prefs.wireGuardConfigText)
                    if (parsed.isFailure) {
                        parsed.exceptionOrNull()?.message ?: "Cấu hình WireGuard không hợp lệ."
                    } else {
                        startPreferredVpnMode(overrideMode = VpnMode.WIREGUARD)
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
