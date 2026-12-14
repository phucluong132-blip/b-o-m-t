package com.example

import android.app.Application
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.util.Log
import com.example.data.local.AegisDatabase
import com.example.data.local.VpnProtocol
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.repository.SecurityDataRepository
import com.example.update.AppUpdateManager
import com.example.vpn.AegisVpnService
import com.example.vpn.Ikev2ConnectOutcome
import com.example.vpn.Ikev2TunnelManager
import com.example.vpn.NetworkAuditEngine
import com.example.vpn.OpenVpnConfigParser
import com.example.vpn.OpenVpnSplitTunnelStore
import com.example.vpn.OpenVpnTunnelManager
import com.example.vpn.VpnStateHolder
import com.example.vpn.WireGuardTunnelManager
import com.tim.basevpn.vpn.api.VpnApplicationsFilter
import com.tim.basevpn.vpn.api.VpnLibraryConfig
import com.tim.basevpn.vpn.api.VpnLogger
import com.tim.basevpn.vpn.api.VpnWarmBindingPolicy
import com.tim.basevpn.vpn.api.initializeVpnLibrary
import com.tim.openvpn.OpenVpnProtocol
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
    lateinit var openVpnTunnelManager: OpenVpnTunnelManager
        private set
    lateinit var ikev2TunnelManager: Ikev2TunnelManager
        private set
    lateinit var appUpdateManager: AppUpdateManager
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

        appScope.launch {
            runCatching { repository.ensureSeeded() }
            delay(800L)
            restoreDesiredVpnIfNeeded()
        }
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

    suspend fun restoreDesiredVpnIfNeeded() {
        if (!::repository.isInitialized) return
        vpnControlMutex.withLock {
            try {
                repository.ensureSeeded()
                val prefs = repository.preferencesFlow.first()
                if (!prefs.vpnDesiredActive) return@withLock
                if (AegisVpnService.isRunning ||
                    wireGuardTunnelManager.isTunnelRunning ||
                    openVpnTunnelManager.isTunnelRunning ||
                    ikev2TunnelManager.isTunnelRunning
                ) {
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
                    when (profile.protocol) {
                        VpnProtocol.OPENVPN.name -> {
                            val hasConsent = runCatching { VpnService.prepare(this) }.getOrNull() == null
                            if (!hasConsent) {
                                repository.setVpnDesiredActive(false)
                                return@withLock
                            }
                            val parsed = OpenVpnConfigParser.parse(profile.rawConfig, profile.name).getOrNull()
                            if (parsed?.requiresUserPassPrompt == true && profile.authUsername.isBlank()) {
                                repository.setVpnDesiredActive(false)
                                return@withLock
                            }
                            openVpnTunnelManager.connect(
                                profile = profile,
                                splitMode = prefs.splitTunnelMode,
                                splitPackages = splitApps,
                                adBlockDnsServers = adDns
                            ) {}
                        }
                        VpnProtocol.IKEV2.name -> {
                            val outcome = ikev2TunnelManager.connect(profile = profile) {}
                            if (outcome is Ikev2ConnectOutcome.NeedsConsent) {
                                repository.setVpnDesiredActive(false)
                                vpnStateHolder.setDisconnected()
                            }
                        }
                        else -> {
                            val hasConsent = (runCatching { GoBackend.VpnService.prepare(this) }.getOrNull()
                                ?: runCatching { VpnService.prepare(this) }.getOrNull()) == null
                            if (!hasConsent) {
                                repository.setVpnDesiredActive(false)
                                return@withLock
                            }
                            wireGuardTunnelManager.connect(
                                profile = profile,
                                splitMode = prefs.splitTunnelMode,
                                splitPackages = splitApps,
                                adBlockDnsServers = adDns
                            ) {}
                        }
                    }
                } else {
                    val hasConsent = runCatching { VpnService.prepare(this) }.getOrNull() == null
                    if (!hasConsent) {
                        repository.setVpnDesiredActive(false)
                        return@withLock
                    }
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
