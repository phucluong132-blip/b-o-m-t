package com.example.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import android.util.Log
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.local.RuleCategory
import com.example.data.local.VpnProtocol
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SecurityQuickMode
import com.example.data.preferences.SplitTunnelMode
import com.example.data.repository.SecurityDataRepository
import com.example.system.SecurityLogStore
import com.example.system.SecurityLogType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

class AegisVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"
        const val ACTION_USER_DISCONNECT = "com.example.vpn.ACTION_USER_DISCONNECT"
        const val ACTION_RELOAD_RULES = "com.example.vpn.ACTION_RELOAD_RULES"
        const val ACTION_STOP_GAME_BOOSTER = "com.example.vpn.ACTION_STOP_GAME_BOOSTER"

        private const val CHANNEL_ID = "aegis_vpn_channel"
        private const val ALERT_CHANNEL_ID = "aegis_alert_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ALERT_NOTIFICATION_ID = 1002
        private const val VIRTUAL_DNS_V4 = "10.88.0.1"
        private const val VIRTUAL_CLIENT_V6 = "fd00:88::2"
        private const val VIRTUAL_DNS_V6 = "fd00:88::1"
        private const val DNS_SCRATCH_BUFFER_SIZE = 4096
        private const val MAX_SCRATCH_POOL_SIZE = 8
        private val DOH_MEDIA_TYPE = "application/dns-message".toMediaType()

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("AegisVpnService", "Recovered service coroutine failure", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)
    private val filterEngine = DomainFilterEngine()

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile
    private var activeDnsProvider: DnsProvider = DnsProvider.ADGUARD
    @Volatile
    private var activeCustomDnsIpv4: String = ""
    @Volatile
    private var lowLatencyGamingMode: Boolean = false
    @Volatile
    private var dnsRaceEnabled: Boolean = true
    @Volatile
    private var tcpUdpFastPathEnabled: Boolean = true
    @Volatile
    private var activeMtuMode: Int = 0
    @Volatile
    private var lastAppliedMtu: Int = 1400
    @Volatile
    private var systemDnsServers: List<String> = emptyList()
    @Volatile
    private var lastFilterSignature: Int = 0
    private val inFlightRevalidations: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var tunnelJob: Job? = null
    private var activeWorkersJob: Job? = null
    private var rulesObserverJob: Job? = null
    private var stateObserverJob: Job? = null
    private var networkRestartJob: Job? = null
    private var physicalNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private val networkTransitionTracker = NetworkTransitionTracker(debounceMs = 600L)

    private val scratchPoolLock = Any()
    private val dnsScratchPool = ArrayDeque<ByteArray>(MAX_SCRATCH_POOL_SIZE)

    @Volatile
    private var dohClientInitialized: Boolean = false

    private data class NotificationKey(
        val isGameBoosterActive: Boolean,
        val boostedGameName: String,
        val gameDnsLabel: String,
        val dnsServer: String,
        val gamePingMs: Int,
        val activeProfileName: String,
        val connectionState: VpnConnectionState
    )

    private val bootstrapDnsHosts = mapOf(
        "cloudflare-dns.com" to listOf("1.1.1.1", "1.0.0.1"),
        "dns.adguard-dns.com" to listOf("94.140.14.14", "94.140.15.15"),
        "dns.google" to listOf("8.8.8.8", "8.8.4.4"),
        "dns.quad9.net" to listOf("9.9.9.9", "149.112.112.112"),
        "adblock.dns.mullvad.net" to listOf("194.242.2.4", "194.242.2.2")
    )

    private val dohClient: OkHttpClient by lazy {
        dohClientInitialized = true
        OkHttpClient.Builder()
            .connectTimeout(1400L, TimeUnit.MILLISECONDS)
            .readTimeout(1400L, TimeUnit.MILLISECONDS)
            .writeTimeout(1400L, TimeUnit.MILLISECONDS)
            .callTimeout(1500L, TimeUnit.MILLISECONDS)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val bootstrap = bootstrapDnsHosts[hostname.lowercase()]
                    if (!bootstrap.isNullOrEmpty()) {
                        val resolved = bootstrap.mapNotNull { ip ->
                            runCatching { InetAddress.getByName(ip) }.getOrNull()
                        }
                        if (resolved.isNotEmpty()) return resolved
                    }
                    return Dns.SYSTEM.lookup(hostname)
                }
            })
            .socketFactory(object : SocketFactory() {
                private val defaultFactory = getDefault()
                override fun createSocket(): Socket = defaultFactory.createSocket().also { protect(it) }
                override fun createSocket(host: String?, port: Int): Socket =
                    defaultFactory.createSocket(host, port).also { protect(it) }
                override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                    defaultFactory.createSocket(host, port, localHost, localPort).also { protect(it) }
                override fun createSocket(host: InetAddress?, port: Int): Socket =
                    defaultFactory.createSocket(host, port).also { protect(it) }
                override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                    defaultFactory.createSocket(address, port, localAddress, localPort).also { protect(it) }
            })
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_USER_DISCONNECT -> {
                val app = application as? AegisApplication
                app?.launchPersist {
                    app.repository.setVpnDesiredActive(false)
                }
                stopVpnTunnel()
                return START_NOT_STICKY
            }
            ACTION_DISCONNECT -> {
                stopVpnTunnel()
                return START_NOT_STICKY
            }
            ACTION_STOP_GAME_BOOSTER -> {
                val app = application as? AegisApplication
                app?.stopGameBoosterAsync()
                return START_STICKY
            }
            ACTION_RELOAD_RULES -> {
                DnsRamCache.clear()
                serviceScope.launch {
                    runCatching { reloadRulesSnapshot() }
                }
                return START_STICKY
            }
            else -> {
                val needsConsent = prepare(this) != null
                VpnKeepAliveService.stop(this)
                if (!startForegroundWithNotification()) {
                    isRunning = false
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (needsConsent) {
                    isRunning = false
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    stopSelf()
                    return START_NOT_STICKY
                }
                isRunning = true
                registerPhysicalNetworkMonitor()
                observeStateForNotification()
                startVpnTunnel(makeBeforeBreak = false)
                return START_STICKY
            }
        }
    }

    private fun buildServiceNotification(app: AegisApplication): android.app.Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AegisVpnService::class.java).apply { action = ACTION_USER_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val isVi = app.currentLanguageSnapshot() == AppLanguage.VI
        val state = app.vpnStateHolder.state.value
        val disconnectLabel = if (isVi) "Ngắt VPN" else "Disconnect"

        if (state.isGameBoosterActive && state.boostedGameName.isNotBlank()) {
            val stopBoostIntent = PendingIntent.getService(
                this,
                3,
                Intent(this, AegisVpnService::class.java).apply { action = ACTION_STOP_GAME_BOOSTER },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val dnsPart = state.gameDnsLabel.ifBlank { state.dnsServer }
            val pingPart = if (state.gamePingMs > 0) " • ${state.gamePingMs}ms" else ""
            val title = if (isVi) {
                "Tối ưu mạng Game: ${state.boostedGameName}"
            } else {
                "Game Network Boost: ${state.boostedGameName}"
            }
            val text = if (isVi) {
                "Game đi mạng gốc • Chặn app nền ($dnsPart$pingPart) • Tự mở game từ màn hình chính"
            } else {
                "Game bypasses VPN • Background blocked ($dnsPart$pingPart) • Open game from Home"
            }
            val stopBoostLabel = if (isVi) "Tắt tăng tốc" else "Stop Boost"
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openAppIntent)
                .addAction(0, stopBoostLabel, stopBoostIntent)
                .addAction(0, disconnectLabel, disconnectIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        val quickPauseIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, VpnKeepAliveService::class.java).apply {
                action = VpnKeepAliveService.ACTION_QUICK_PAUSE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val snoozeMin = app.currentSnoozeMinutesSnapshot()
        val pauseLabel = if (isVi) "Tạm dừng ${snoozeMin}p" else "Pause ${snoozeMin}m"
        val shieldTag = if (isVi) "Lá chắn DoH & Mối đe dọa" else "DoH & Threat Shield"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle("LDP VPN")
            .setContentText("${state.activeProfileName} • $shieldTag")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, pauseLabel, quickPauseIntent)
            .addAction(0, disconnectLabel, disconnectIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun startForegroundWithNotification(): Boolean {
        return try {
            createChannels()
            val app = application as? AegisApplication ?: return false
            val notification = buildServiceNotification(app)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (t: Throwable) {
            val app = application as? AegisApplication
            app?.vpnStateHolder?.setError(t.message ?: "Unable to start VPN foreground service")
            false
        }
    }

    private fun observeStateForNotification() {
        if (stateObserverJob?.isActive == true) return
        val app = application as? AegisApplication ?: return
        stateObserverJob = serviceScope.launch {
            app.vpnStateHolder.state
                .map { s ->
                    NotificationKey(
                        isGameBoosterActive = s.isGameBoosterActive,
                        boostedGameName = s.boostedGameName,
                        gameDnsLabel = s.gameDnsLabel,
                        dnsServer = s.dnsServer,
                        gamePingMs = s.gamePingMs,
                        activeProfileName = s.activeProfileName,
                        connectionState = s.connectionState
                    )
                }
                .distinctUntilChanged()
                .collect {
                    if (!isRunning) return@collect
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    runCatching { nm?.notify(NOTIFICATION_ID, buildServiceNotification(app)) }
                }
        }
    }

    private fun registerPhysicalNetworkMonitor() {
        if (physicalNetworkCallback != null) return
        physicalNetworkCallback = VpnNetworkMonitor.registerPhysicalNetworkCallback(
            context = this,
            onNetworkReady = { network, transport ->
                if (!isRunning) return@registerPhysicalNetworkCallback
                runCatching { setUnderlyingNetworks(arrayOf(network)) }
                val switched = networkTransitionTracker.onPhysicalNetworkAvailable(transport, SystemClock.elapsedRealtime())
                if (switched) {
                    flushDnsStateAndSockets()
                    systemDnsServers = resolveUnderlyingSystemDnsServers()
                    scheduleTunnelRestartForNetworkChange()
                } else {
                    systemDnsServers = resolveUnderlyingSystemDnsServers()
                }
            },
            onNetworkLost = { _, remainingNetwork ->
                if (!isRunning) return@registerPhysicalNetworkCallback
                flushDnsStateAndSockets()
                // Keep tun0 UP on disconnect so apps do not fall back to direct/unprotected routes
                if (remainingNetwork != null) {
                    runCatching { setUnderlyingNetworks(arrayOf(remainingNetwork)) }
                } else {
                    networkTransitionTracker.onAllPhysicalNetworksLost()
                    runCatching { setUnderlyingNetworks(emptyArray()) }
                }
            }
        )
    }

    private fun flushDnsStateAndSockets() {
        DnsRamCache.clear()
        inFlightRevalidations.clear()
        if (dohClientInitialized) {
            runCatching { dohClient.connectionPool.evictAll() }
        }
    }

    private fun unregisterPhysicalNetworkMonitor() {
        VpnNetworkMonitor.unregister(this, physicalNetworkCallback)
        physicalNetworkCallback = null
        networkTransitionTracker.reset()
        networkRestartJob?.cancel()
        networkRestartJob = null
    }

    private fun scheduleTunnelRestartForNetworkChange() {
        networkRestartJob?.cancel()
        networkRestartJob = serviceScope.launch {
            kotlinx.coroutines.delay(180L)
            if (!isRunning) return@launch
            Log.i("AegisVpnService", "Physical network switched; rebuilding VPN tunnel seamlessly")
            startVpnTunnel(makeBeforeBreak = true)
            val app = application as? AegisApplication ?: return@launch
            val prefs = runCatching { app.repository.preferencesFlow.first() }.getOrNull() ?: return@launch
            if (prefs.networkAccelerationEnabled || prefs.dnsRaceEnabled || lowLatencyGamingMode) {
                runCatching {
                    val best = FastDnsProbe.probeFastest(timeoutMs = 800)
                    if (best != null && best.latencyMs > 0) {
                        app.vpnStateHolder.setFastestDns(best.provider.label, best.latencyMs)
                        app.preferencesRepository.setFastestDnsResult(best.provider.name, best.latencyMs)
                        Log.i("AegisVpnService", "Auto re-optimized fastest DNS: ${best.provider.label} (${best.latencyMs}ms)")
                    }
                }
            }
        }
    }

    private fun startVpnTunnel(makeBeforeBreak: Boolean = false) {
        tunnelJob?.cancel()
        rulesObserverJob?.cancel()
        val previousPfd: ParcelFileDescriptor? = if (makeBeforeBreak) {
            vpnInterface
        } else {
            closeTunnelDescriptor()
            null
        }

        val app = application as? AegisApplication ?: run {
            stopVpnTunnel()
            return
        }
        tunnelJob = serviceScope.launch {
            try {
                val repo = app.repository
                val stateHolder = app.vpnStateHolder
                repo.ensureSeeded()
                val prefs = repo.preferencesFlow.first()
                lowLatencyGamingMode = prefs.activeQuickMode == SecurityQuickMode.GAMING || prefs.gameBoosterEnabled
                val profile = repo.getSelectedServer()
                if (profile != null && !profile.isLocalDnsOnly && profile.rawConfig.isNotBlank()) {
                    isRunning = false
                    app.restoreDesiredVpnAsync()
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    stopSelf()
                    return@launch
                }
                val storedSplitApps = repo.getSplitTunnelPackages()
                val splitApps = storedSplitApps.map { it.trim() }.filter { it.isNotBlank() }.distinct()
                val effectiveSplitMode = prefs.splitTunnelMode
                val isPerAppFirewallMode =
                    effectiveSplitMode == SplitTunnelMode.FIREWALL_BLOCK_SELECTED && splitApps.isNotEmpty()

                val profileName = when {
                    isPerAppFirewallMode -> "LDP Per-App Firewall"
                    else -> profile?.name ?: "LDP Local Privacy Shield"
                }
                val regionLabel = when {
                    isPerAppFirewallMode -> "10.0.0.2/32 • Chặn ${splitApps.size} app • DNS ${prefs.dnsProvider.label}"
                    else -> profile?.regionLabel ?: "Giữ nguyên IP gốc • Lọc DNS DoH nội bộ"
                }
                val protocolLabel = profile?.protocol?.let {
                    runCatching { VpnProtocol.valueOf(it).displayName }.getOrNull()
                } ?: VpnProtocol.LOCAL_SHIELD.displayName
                val isLocalDnsOnly = profile?.isLocalDnsOnly ?: true
                val virtualIp = if (isPerAppFirewallMode) {
                    "10.0.0.2"
                } else {
                    profile?.virtualIp?.ifBlank { "10.88.0.2" } ?: "10.88.0.2"
                }
                val virtualPrefix = if (isPerAppFirewallMode) 32 else 24
                // Auto mode keeps MTU = 1400 for smooth HD video, downloads, and Hotspot throughput
                // (or 1280 when low-latency/gaming mode is active). Explicit 1280/1400/1500 overrides.
                activeMtuMode = prefs.preferredMtuMode
                dnsRaceEnabled = prefs.dnsRaceEnabled
                tcpUdpFastPathEnabled = prefs.tcpUdpFastPathEnabled
                val mtu = when (prefs.preferredMtuMode) {
                    1280, 1400, 1500 -> prefs.preferredMtuMode
                    else -> if (lowLatencyGamingMode) 1280 else (profile?.mtu?.coerceIn(1350, 1500) ?: 1400)
                }
                lastAppliedMtu = mtu

                stateHolder.setConnecting(
                    profileName = profileName,
                    regionLabel = regionLabel,
                    protocol = protocolLabel,
                    virtualIp = virtualIp,
                    profileId = profile?.id ?: 1L,
                    isLocalDnsOnly = isLocalDnsOnly,
                    serverPort = profile?.port ?: 0,
                    countryCode = profile?.countryCode.orEmpty()
                )

                reloadRulesSnapshot()
                observeRulesReactively()

                val builder = Builder()
                    .setSession(profileName)
                    .setMtu(mtu)
                    .addAddress(virtualIp, virtualPrefix)
                    .setBlocking(true)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                if (isPerAppFirewallMode) {
                    // Per-App Local Firewall (10.0.0.2/32):
                    // Allowed apps bypass the local TUN via addDisallowedApplication() to keep native speed,
                    // while blocked apps stay inside 0.0.0.0/0 + ::/0 local TUN where packets are dropped on-device.
                    if (prefs.dnsProvider == DnsProvider.CUSTOM &&
                        CustomDnsRulesHelper.isValidIpv4(prefs.customDnsIpv4)
                    ) {
                        builder.addDnsServer(prefs.customDnsIpv4.trim())
                    } else if (prefs.dnsProvider != DnsProvider.DEFAULT) {
                        builder.addDnsServer(prefs.dnsProvider.ipAddress)
                        builder.addDnsServer(prefs.dnsProvider.secondaryIp)
                    }
                    builder.addRoute("0.0.0.0", 0)
                    if (prefs.ipv6LeakProtection) {
                        runCatching {
                            builder.addAddress("fd00:10::2", 128)
                            builder.addRoute("::", 0)
                        }
                    }
                    val blockedSet = splitApps.toSet()
                    val installedApps = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                        } else {
                            @Suppress("DEPRECATION")
                            packageManager.getInstalledApplications(0)
                        }
                    }.getOrDefault(emptyList())
                    safeDisallowPackage(builder, packageName)
                    for (appInfo in installedApps) {
                        val pkg = appInfo.packageName
                        if (pkg != packageName && !blockedSet.contains(pkg)) {
                            safeDisallowPackage(builder, pkg)
                        }
                    }
                    for (commPkg in SecurityDataRepository.DEFAULT_BYPASS_COMM_PACKAGES) {
                        if (commPkg != packageName && !blockedSet.contains(commPkg)) {
                            safeDisallowPackage(builder, commPkg)
                        }
                    }
                } else {
                    // Local Privacy Shield (Keep Original IP): route ONLY virtual DNS (/32 & /128)
                    // into tun0 so ALL non-DNS IPv4/IPv6 traffic (HD video, downloads, Hotspot)
                    // goes straight over the native physical interface at full speed.
                    builder.addDnsServer(VIRTUAL_DNS_V4)
                    builder.addRoute(VIRTUAL_DNS_V4, 32)
                    val ipv6Ready = runCatching {
                        builder.addAddress(VIRTUAL_CLIENT_V6, 128)
                        true
                    }.getOrDefault(false)
                    if (ipv6Ready) {
                        runCatching {
                            builder.addDnsServer(VIRTUAL_DNS_V6)
                            builder.addRoute(VIRTUAL_DNS_V6, 128)
                        }
                    }

                    val externalAllowedApps = splitApps.filter { it != packageName }
                    if (effectiveSplitMode == SplitTunnelMode.INCLUDE_ONLY_SELECTED &&
                        externalAllowedApps.isNotEmpty()
                    ) {
                        for (pkg in externalAllowedApps) {
                            safeAllowPackage(builder, pkg)
                        }
                    } else {
                        safeDisallowPackage(builder, packageName)
                        if (effectiveSplitMode == SplitTunnelMode.EXCLUDE_SELECTED) {
                            for (pkg in splitApps) {
                                if (pkg != packageName) {
                                    safeDisallowPackage(builder, pkg)
                                }
                            }
                        }
                    }
                }

                val pfd = builder.establish()
                if (pfd == null) {
                    if (previousPfd != null) {
                        // Keep existing TUN alive rather than dropping to unprotected direct connection
                        Log.w("AegisVpnService", "Replacement TUN establish() returned null; preserving existing tunnel")
                        return@launch
                    }
                    isRunning = false
                    stateHolder.setError("VPN interface could not be established.")
                    stopSelf()
                    return@launch
                }
                vpnInterface = pfd
                if (previousPfd != null && previousPfd !== pfd) {
                    runCatching { previousPfd.close() }
                }
                isRunning = true
                val activeDnsBadge = if (isPerAppFirewallMode) {
                    when (prefs.dnsProvider) {
                        DnsProvider.DEFAULT -> "System DNS"
                        DnsProvider.CUSTOM -> prefs.dnsProvider.resolveEffectiveIp(prefs.customDnsIpv4)
                        else -> prefs.dnsProvider.ipAddress
                    }
                } else {
                    VIRTUAL_DNS_V4
                }
                stateHolder.setConnected(activeDnsBadge)
                SecurityLogStore.appendEvent(
                    context = this@AegisVpnService,
                    type = SecurityLogType.VPN_ON,
                    message = if (prefs.language == AppLanguage.VI) {
                        "Đã bật VPN • $profileName"
                    } else {
                        "VPN connected • $profileName"
                    }
                )

                val fallbackDnsIp = prefs.dnsProvider.resolveEffectiveIp(prefs.customDnsIpv4)
                    .takeIf { it.contains('.') } ?: "1.1.1.1"

                runPacketLoop(
                    pfd = pfd,
                    fallbackDnsIp = fallbackDnsIp,
                    dropAllTunTraffic = isPerAppFirewallMode
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                app.vpnStateHolder.setError(t.message ?: "VPN tunnel error")
                stopVpnTunnel()
            }
        }
    }

    private fun safeDisallowPackage(builder: Builder, pkg: String) {
        if (pkg.isBlank()) return
        try {
            builder.addDisallowedApplication(pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            // App not installed on this device; continue remaining exclusions
        } catch (_: IllegalArgumentException) {
            // Invalid or conflicting package rule; skip safely
        }
    }

    private fun safeAllowPackage(builder: Builder, pkg: String) {
        if (pkg.isBlank()) return
        try {
            builder.addAllowedApplication(pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            // App not installed on this device; continue remaining rules
        } catch (_: IllegalArgumentException) {
            // Invalid or conflicting package rule; skip safely
        }
    }

    private fun observeRulesReactively() {
        val app = application as? AegisApplication ?: return
        rulesObserverJob?.cancel()
        rulesObserverJob = serviceScope.launch {
            runCatching {
                combine(
                    app.repository.filterRulesFlow,
                    app.repository.preferencesFlow
                ) { rules, prefs -> rules to prefs }
                    .collect { (rules, prefs) ->
                        activeDnsProvider = prefs.dnsProvider
                        activeCustomDnsIpv4 = prefs.customDnsIpv4
                        dnsRaceEnabled = prefs.dnsRaceEnabled
                        tcpUdpFastPathEnabled = prefs.tcpUdpFastPathEnabled
                        val newLowLatency = prefs.activeQuickMode == SecurityQuickMode.GAMING || prefs.gameBoosterEnabled
                        lowLatencyGamingMode = newLowLatency
                        if (prefs.dnsProvider == DnsProvider.DEFAULT) {
                            systemDnsServers = resolveUnderlyingSystemDnsServers()
                        }
                        filterEngine.updateRules(rules, prefs)
                        val sig = computeFilterSignature(rules, prefs)
                        if (lastFilterSignature != 0 && sig != lastFilterSignature) {
                            DnsRamCache.clear()
                            inFlightRevalidations.clear()
                        }
                        lastFilterSignature = sig
                        val desiredMtu = when (prefs.preferredMtuMode) {
                            1280, 1400, 1500 -> prefs.preferredMtuMode
                            else -> if (newLowLatency) 1280 else 1400
                        }
                        if (isRunning && vpnInterface != null && activeMtuMode != prefs.preferredMtuMode && desiredMtu != lastAppliedMtu) {
                            activeMtuMode = prefs.preferredMtuMode
                            scheduleTunnelRestartForNetworkChange()
                        } else {
                            activeMtuMode = prefs.preferredMtuMode
                        }
                    }
            }
        }
    }

    private suspend fun reloadRulesSnapshot() {
        val app = application as? AegisApplication ?: return
        app.repository.ensureSeeded()
        val rules = app.repository.getEnabledRules()
        val prefs = app.repository.preferencesFlow.first()
        activeDnsProvider = prefs.dnsProvider
        activeCustomDnsIpv4 = prefs.customDnsIpv4
        dnsRaceEnabled = prefs.dnsRaceEnabled
        tcpUdpFastPathEnabled = prefs.tcpUdpFastPathEnabled
        activeMtuMode = prefs.preferredMtuMode
        lowLatencyGamingMode = prefs.activeQuickMode == SecurityQuickMode.GAMING || prefs.gameBoosterEnabled
        systemDnsServers = resolveUnderlyingSystemDnsServers()
        filterEngine.updateRules(rules, prefs)
        lastFilterSignature = computeFilterSignature(rules, prefs)
        DnsRamCache.clear()
        inFlightRevalidations.clear()
    }

    private fun computeFilterSignature(
        rules: List<com.example.data.local.FilterRuleEntity>,
        prefs: com.example.data.preferences.UserSecurityPreferences
    ): Int {
        var h = prefs.dnsProvider.hashCode()
        h = 31 * h + prefs.customDnsIpv4.hashCode()
        h = 31 * h + prefs.adBlockEnabled.hashCode()
        h = 31 * h + prefs.trackerBlockEnabled.hashCode()
        h = 31 * h + prefs.malwareBlockEnabled.hashCode()
        h = 31 * h + prefs.socialBlockEnabled.hashCode()
        h = 31 * h + prefs.gamblingBlockEnabled.hashCode()
        h = 31 * h + prefs.customDnsBlocklist.hashCode()
        h = 31 * h + prefs.customDnsAllowlist.hashCode()
        h = 31 * h + rules.size
        for (rule in rules) {
            if (rule.isEnabled) {
                h = 31 * h + rule.domain.hashCode()
                h = 31 * h + rule.category.hashCode()
            }
        }
        return h
    }

    private fun resolveUnderlyingSystemDnsServers(): List<String> {
        return runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return emptyList()
            val candidates = mutableListOf<InetAddress>()
            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            for (network in networks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                val lp = cm.getLinkProperties(network) ?: continue
                candidates.addAll(lp.dnsServers)
            }
            candidates
                .sortedByDescending { it is Inet4Address }
                .mapNotNull { it.hostAddress?.substringBefore('%') }
                .filter { it.isNotBlank() && it != VIRTUAL_DNS_V4 && it != VIRTUAL_DNS_V6 }
                .distinct()
        }.getOrDefault(emptyList())
    }

    private fun acquireScratchBuffer(): ByteArray {
        synchronized(scratchPoolLock) {
            if (dnsScratchPool.isNotEmpty()) {
                return dnsScratchPool.removeFirst()
            }
        }
        return ByteArray(DNS_SCRATCH_BUFFER_SIZE)
    }

    private fun releaseScratchBuffer(buffer: ByteArray) {
        if (buffer.size != DNS_SCRATCH_BUFFER_SIZE) return
        synchronized(scratchPoolLock) {
            if (dnsScratchPool.size < MAX_SCRATCH_POOL_SIZE) {
                dnsScratchPool.addLast(buffer)
            }
        }
    }

    private fun clearPacketBuffers() {
        synchronized(scratchPoolLock) {
            dnsScratchPool.clear()
        }
    }

    private fun runPacketLoop(
        pfd: ParcelFileDescriptor,
        fallbackDnsIp: String,
        dropAllTunTraffic: Boolean
    ) {
        // Fixed reusable ByteBuffer-backed packet buffers tuned for 2-4GB RAM (no per-packet GC churn)
        val readCapacity = if (dropAllTunTraffic) 16384 else DNS_SCRATCH_BUFFER_SIZE
        val buffer = ByteArray(readCapacity)
        val readByteBuffer = ByteBuffer.wrap(buffer)
        val outPacketBuffer = ByteArray(DNS_SCRATCH_BUFFER_SIZE)
        val writeByteBuffer = ByteBuffer.wrap(outPacketBuffer)
        val app = application as? AegisApplication ?: return
        val writeLock = Any()
        val dnsSemaphore = Semaphore(permits = 16)
        val workersJob = SupervisorJob()
        activeWorkersJob = workersJob
        val workersScope = CoroutineScope(workersJob + Dispatchers.IO + scopeExceptionHandler)

        try {
            FileInputStream(pfd.fileDescriptor).use { input ->
                FileOutputStream(pfd.fileDescriptor).use { output ->
                    val inChannel = input.channel
                    val outChannel = output.channel
                    while (!Thread.currentThread().isInterrupted && vpnInterface != null) {
                        readByteBuffer.clear()
                        val length = try {
                            inChannel.read(readByteBuffer)
                        } catch (_: Throwable) {
                            break
                        }
                        if (length <= 0) continue
                        // In Per-App Firewall mode, blocked apps' traffic hits 0.0.0.0/0 TUN and is silently dropped.
                        if (dropAllTunTraffic) continue

                        val parsed = DnsPacketProcessor.parseDnsUdpPacket(buffer, length)
                        if (parsed == null) {
                            // Fail fast with TCP RST for any DNS-over-TCP port 53 fallback packet so resolvers don't stall
                            val rstLen = DnsPacketProcessor.buildTcpPort53RstInto(buffer, length, outPacketBuffer)
                            if (rstLen > 0 && vpnInterface === pfd) {
                                synchronized(writeLock) {
                                    runCatching {
                                        writeByteBuffer.clear()
                                        writeByteBuffer.limit(rstLen)
                                        while (writeByteBuffer.hasRemaining()) {
                                            outChannel.write(writeByteBuffer)
                                        }
                                    }
                                }
                            }
                            continue
                        }
                        if (!dnsSemaphore.tryAcquire()) {
                            // Drop excess burst packet cleanly so UDP retries gracefully instead of OOMing workers
                            continue
                        }
                        workersScope.launch {
                            val dnsReplyScratch = acquireScratchBuffer()
                            try {
                                val decision = filterEngine.evaluate(parsed.queryDomain)
                                val gamingFastPath = lowLatencyGamingMode
                                val dnsReplyLength: Int = if (decision.isBlocked) {
                                    val cat = decision.matchedCategory ?: RuleCategory.CUSTOM_BLOCK
                                    if (gamingFastPath) {
                                        app.vpnStateHolder.recordBlocked(
                                            isAd = (cat == RuleCategory.AD || cat == RuleCategory.SOCIAL_TRACKER),
                                            appPackageName = ""
                                        )
                                    } else {
                                        val attribution = AppAttributionHelper.resolveForDnsPacket(
                                            this@AegisVpnService,
                                            parsed
                                        )
                                        app.vpnStateHolder.recordBlocked(
                                            isAd = (cat == RuleCategory.AD || cat == RuleCategory.SOCIAL_TRACKER),
                                            appPackageName = attribution.packageName
                                        )
                                        app.vpnStateHolder.recordDnsLogInMemory(
                                            domain = parsed.queryDomain,
                                            categoryName = cat.name,
                                            blocked = true,
                                            appPackageName = attribution.packageName
                                        )
                                        runCatching {
                                            app.repository.recordThreatLog(
                                                domain = parsed.queryDomain,
                                                category = cat,
                                                actionTaken = "BLOCKED",
                                                appPackageName = attribution.packageName,
                                                appLabel = attribution.appLabel
                                            )
                                        }
                                    }
                                    DnsPacketProcessor.buildBlockedDnsPayloadInto(parsed.dnsPayload, dnsReplyScratch)
                                } else {
                                    app.vpnStateHolder.recordQueryAllowed()
                                    if (!gamingFastPath) {
                                        app.vpnStateHolder.recordDnsLogInMemory(
                                            domain = parsed.queryDomain,
                                            categoryName = "ALLOWED",
                                            blocked = false
                                        )
                                    }
                                    val cacheKey = DnsRamCache.buildKey(parsed.queryDomain, parsed.dnsPayload)
                                    val cacheLookup = if (cacheKey != null) {
                                        DnsRamCache.getWithStatusInto(cacheKey, parsed.dnsPayload, dnsReplyScratch)
                                    } else {
                                        DnsRamCache.LookupResult(-1)
                                    }
                                    if (cacheLookup.isHit) {
                                        if (cacheLookup.needsRevalidate && cacheKey != null && inFlightRevalidations.add(cacheKey)) {
                                            val bgQuery = parsed.dnsPayload.copyOf()
                                            workersScope.launch {
                                                val bgBuf = acquireScratchBuffer()
                                                try {
                                                    val refreshedLen = forwardDnsWithFallbackInto(
                                                        provider = activeDnsProvider,
                                                        fallbackDnsIp = fallbackDnsIp,
                                                        queryPayload = bgQuery,
                                                        outBuffer = bgBuf
                                                    )
                                                    if (refreshedLen > 0) {
                                                        DnsRamCache.put(cacheKey, bgBuf, refreshedLen)
                                                    }
                                                } finally {
                                                    releaseScratchBuffer(bgBuf)
                                                    inFlightRevalidations.remove(cacheKey)
                                                }
                                            }
                                        }
                                        cacheLookup.length
                                    } else {
                                        val fetchedLen = forwardDnsWithFallbackInto(
                                            provider = activeDnsProvider,
                                            fallbackDnsIp = fallbackDnsIp,
                                            queryPayload = parsed.dnsPayload,
                                            outBuffer = dnsReplyScratch
                                        )
                                        if (fetchedLen > 0 && cacheKey != null) {
                                            DnsRamCache.put(cacheKey, dnsReplyScratch, fetchedLen)
                                        }
                                        fetchedLen
                                    }
                                }

                                if (dnsReplyLength > 0 && vpnInterface === pfd) {
                                    synchronized(writeLock) {
                                        val pktLen = DnsPacketProcessor.buildDnsUdpResponseInto(
                                            request = parsed,
                                            dnsResponse = dnsReplyScratch,
                                            dnsResponseLength = dnsReplyLength,
                                            outBuffer = outPacketBuffer
                                        )
                                        if (pktLen > 0) {
                                            runCatching {
                                                writeByteBuffer.clear()
                                                writeByteBuffer.limit(pktLen)
                                                while (writeByteBuffer.hasRemaining()) {
                                                    outChannel.write(writeByteBuffer)
                                                }
                                            }
                                        }
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // Never let an individual DNS packet failure kill the tunnel
                            } finally {
                                releaseScratchBuffer(dnsReplyScratch)
                                dnsSemaphore.release()
                            }
                        }
                    }
                }
            }
        } finally {
            workersJob.cancel()
            if (activeWorkersJob === workersJob) {
                activeWorkersJob = null
            }
        }
    }

    private fun forwardDnsWithFallbackInto(
        provider: DnsProvider,
        fallbackDnsIp: String,
        queryPayload: ByteArray,
        outBuffer: ByteArray
    ): Int {
        val primaryDohUrl = provider.dohUrl
        if (provider == DnsProvider.CUSTOM) {
            val customIp = activeCustomDnsIpv4.trim()
            if (CustomDnsRulesHelper.isValidIpv4(customIp)) {
                val customLen = forwardProtectedUdpDnsInto(customIp, queryPayload, outBuffer)
                if (customLen > 0) return customLen
            }
            val fallbackCustom = forwardProtectedUdpDnsInto(provider.ipAddress, queryPayload, outBuffer)
            if (fallbackCustom > 0) return fallbackCustom
        } else if (dnsRaceEnabled && (tcpUdpFastPathEnabled || lowLatencyGamingMode)) {
            // Fast Path + DNS Race: fire concurrent UDP/53 queries to 1.1.1.1 / 8.8.8.8 / 94.140.14.14
            val primaryIp = provider.ipAddress.takeIf { it.isNotBlank() && it != "system" }
            val raceLen = FastDnsProbe.raceUdpDnsInto(
                primaryIp = primaryIp,
                queryPayload = queryPayload,
                outBuffer = outBuffer,
                timeoutMs = 1000,
                protectSocket = { protect(it) }
            )
            if (raceLen > 0) return raceLen
            if (primaryDohUrl.isNotBlank()) {
                val dohLen = forwardDnsOverHttpsInto(primaryDohUrl, queryPayload, outBuffer)
                if (dohLen > 0) return dohLen
            }
        } else if (primaryDohUrl.isNotBlank()) {
            // 1. Primary encrypted DoH with short 1400ms timeout (1500ms call timeout)
            val primaryLen = forwardDnsOverHttpsInto(primaryDohUrl, queryPayload, outBuffer)
            if (primaryLen > 0) return primaryLen

            // 2. Smart immediate fallback: concurrent UDP DNS Race or direct UDP/53
            if (dnsRaceEnabled) {
                val raceLen = FastDnsProbe.raceUdpDnsInto(
                    primaryIp = provider.ipAddress,
                    queryPayload = queryPayload,
                    outBuffer = outBuffer,
                    timeoutMs = 1000,
                    protectSocket = { protect(it) }
                )
                if (raceLen > 0) return raceLen
            } else {
                val udpPrimaryLen = forwardProtectedUdpDnsInto(provider.ipAddress, queryPayload, outBuffer)
                if (udpPrimaryLen > 0) return udpPrimaryLen
            }
        } else {
            // System Default DNS chosen: query underlying physical network's DNS via protect()ed socket
            for (sysIp in systemDnsServers) {
                val sysLen = forwardProtectedUdpDnsInto(sysIp, queryPayload, outBuffer)
                if (sysLen > 0) return sysLen
            }
        }

        // 3. Fast resilient protected UDP fallbacks (deduplicated)
        val attemptedPrimary = provider.ipAddress
        val fallbacks = arrayOf(fallbackDnsIp, "1.1.1.1", "8.8.8.8", "94.140.14.14")
        for (ip in fallbacks) {
            if (ip.isBlank() || ip == attemptedPrimary) continue
            val len = forwardProtectedUdpDnsInto(ip, queryPayload, outBuffer)
            if (len > 0) return len
        }
        return -1
    }

    private fun forwardDnsOverHttpsInto(
        dohUrl: String,
        queryPayload: ByteArray,
        outBuffer: ByteArray
    ): Int {
        if (dohUrl.isBlank()) return -1
        return try {
            val body = queryPayload.toRequestBody(DOH_MEDIA_TYPE)
            val request = Request.Builder()
                .url(dohUrl)
                .post(body)
                .header("Accept", "application/dns-message")
                .build()
            dohClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return -1
                val responseBody = response.body ?: return -1
                val stream = responseBody.byteStream()
                var total = 0
                while (total < outBuffer.size) {
                    val n = stream.read(outBuffer, total, outBuffer.size - total)
                    if (n < 0) break
                    total += n
                }
                if (total >= 12) total else -1
            }
        } catch (_: Exception) {
            -1
        }
    }

    private fun forwardProtectedUdpDnsInto(
        dnsServerIp: String,
        queryPayload: ByteArray,
        outBuffer: ByteArray
    ): Int {
        if (dnsServerIp.isBlank()) return -1
        return try {
            DatagramSocket().use { socket ->
                protect(socket)
                socket.soTimeout = 1200
                val address = InetAddress.getByName(dnsServerIp)
                val outPacket = DatagramPacket(queryPayload, queryPayload.size, address, 53)
                socket.send(outPacket)
                val inPacket = DatagramPacket(outBuffer, outBuffer.size)
                socket.receive(inPacket)
                if (inPacket.length >= 12) inPacket.length else -1
            }
        } catch (_: Exception) {
            -1
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (isRunning) {
            VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onRevoke() {
        val app = application as? AegisApplication
        if (app != null) {
            serviceScope.launch {
                runCatching { app.repository.setVpnDesiredActive(false) }
                val prefs = runCatching { app.repository.preferencesFlow.first() }.getOrNull()
                if (prefs?.killSwitchAlertEnabled == true) {
                    showKillSwitchAlert(prefs.language)
                }
            }
        }
        stopVpnTunnel()
        super.onRevoke()
    }

    private fun showKillSwitchAlert(language: AppLanguage) {
        runCatching {
            createChannels()
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val title = if (language == AppLanguage.VI) {
                "Cảnh báo mất kết nối VPN"
            } else {
                "VPN Tunnel Disconnected"
            }
            val text = if (language == AppLanguage.VI) {
                "Kết nối bảo vệ đã bị ngắt. Hãy mở LDP VPN để kích hoạt lại."
            } else {
                "Your privacy shield was revoked. Open LDP VPN to reconnect."
            }
            val alert = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            manager.notify(ALERT_NOTIFICATION_ID, alert)
        }
    }

    private fun stopVpnTunnel() {
        val wasRunning = isRunning
        isRunning = false
        unregisterPhysicalNetworkMonitor()
        activeWorkersJob?.cancel()
        activeWorkersJob = null
        tunnelJob?.cancel()
        tunnelJob = null
        rulesObserverJob?.cancel()
        rulesObserverJob = null
        stateObserverJob?.cancel()
        stateObserverJob = null
        closeTunnelDescriptor()
        clearPacketBuffers()
        flushDnsStateAndSockets()
        val app = application as? AegisApplication
        app?.vpnStateHolder?.setDisconnected()
        if (wasRunning) {
            val isVi = app?.currentLanguageSnapshot() == AppLanguage.VI
            SecurityLogStore.appendEvent(
                context = this,
                type = SecurityLogType.VPN_OFF,
                message = if (isVi) "Đã ngắt kết nối VPN" else "VPN disconnected"
            )
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun closeTunnelDescriptor() {
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val vpnChannel = NotificationChannel(
                CHANNEL_ID,
                "LDP VPN Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "LDP VPN Security Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(vpnChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    override fun onDestroy() {
        val wasUnexpectedStop = isRunning
        isRunning = false
        unregisterPhysicalNetworkMonitor()
        activeWorkersJob?.cancel()
        activeWorkersJob = null
        tunnelJob?.cancel()
        tunnelJob = null
        rulesObserverJob?.cancel()
        rulesObserverJob = null
        stateObserverJob?.cancel()
        stateObserverJob = null
        closeTunnelDescriptor()
        clearPacketBuffers()
        DnsRamCache.clear()
        if (dohClientInitialized) {
            runCatching {
                dohClient.connectionPool.evictAll()
                dohClient.dispatcher.executorService.shutdown()
            }
        }
        serviceScope.cancel()
        if (wasUnexpectedStop) {
            VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1500L)
        }
        super.onDestroy()
    }
}
