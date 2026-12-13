package com.example

import android.app.Application
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.util.Log
import com.example.data.local.AegisDatabase
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.SecurityDataRepository
import com.example.update.AppUpdateManager
import com.example.vpn.AegisVpnService
import com.example.vpn.NetworkAuditEngine
import com.example.vpn.VpnStateHolder
import com.example.vpn.WireGuardTunnelManager
import com.wireguard.android.backend.GoBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AegisApplication : Application() {
    private val appExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("AegisApplication", "Recovered background scope error", throwable)
    }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)

    val vpnControlMutex = Mutex()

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
    lateinit var appUpdateManager: AppUpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = AegisDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        repository = SecurityDataRepository(this, database, preferencesRepository)
        vpnStateHolder = VpnStateHolder()
        networkAuditEngine = NetworkAuditEngine(this)
        wireGuardTunnelManager = WireGuardTunnelManager(this, vpnStateHolder)
        appUpdateManager = AppUpdateManager(this)

        appScope.launch {
            runCatching { repository.ensureSeeded() }
            delay(800L)
            restoreDesiredVpnIfNeeded()
        }
    }

    fun restoreDesiredVpnAsync(onFinished: (() -> Unit)? = null) {
        appScope.launch {
            try {
                restoreDesiredVpnIfNeeded()
            } finally {
                onFinished?.invoke()
            }
        }
    }

    suspend fun restoreDesiredVpnIfNeeded() {
        vpnControlMutex.withLock {
            try {
                repository.ensureSeeded()
                val prefs = repository.preferencesFlow.first()
                if (!prefs.vpnDesiredActive) return@withLock
                if (AegisVpnService.isRunning || wireGuardTunnelManager.isTunnelRunning) return@withLock

                val hasConsent = (runCatching { GoBackend.VpnService.prepare(this) }.getOrNull()
                    ?: runCatching { VpnService.prepare(this) }.getOrNull()) == null
                if (!hasConsent) {
                    repository.setVpnDesiredActive(false)
                    return@withLock
                }

                val profile = repository.getSelectedServer()
                if (profile != null && !profile.isLocalDnsOnly && profile.rawConfig.isNotBlank()) {
                    val splitApps = repository.getSplitTunnelPackages()
                    val adDns = WireGuardTunnelManager.resolveAdBlockDns(
                        adBlockEnabled = prefs.adBlockEnabled,
                        trackerBlockEnabled = prefs.trackerBlockEnabled,
                        malwareBlockEnabled = prefs.malwareBlockEnabled,
                        preferredDnsProvider = prefs.dnsProvider
                    )
                    wireGuardTunnelManager.connect(
                        profile = profile,
                        splitMode = prefs.splitTunnelMode,
                        splitPackages = splitApps,
                        adBlockDnsServers = adDns
                    ) {}
                } else {
                    val intent = Intent(this, AegisVpnService::class.java).apply {
                        action = AegisVpnService.ACTION_CONNECT
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w("AegisApplication", "Unable to auto-restore VPN", t)
            }
        }
    }
}
