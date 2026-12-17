package com.example.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import android.util.Log
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.local.RuleCategory
import com.example.data.local.VpnProtocol
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    private var systemDnsServers: List<String> = emptyList()
    private var tunnelJob: Job? = null
    private var rulesObserverJob: Job? = null
    private var stateObserverJob: Job? = null

    private val bootstrapDnsHosts = mapOf(
        "cloudflare-dns.com" to listOf("1.1.1.1", "1.0.0.1"),
        "dns.adguard-dns.com" to listOf("94.140.14.14", "94.140.15.15"),
        "dns.google" to listOf("8.8.8.8", "8.8.4.4"),
        "dns.quad9.net" to listOf("9.9.9.9", "149.112.112.112"),
        "adblock.dns.mullvad.net" to listOf("194.242.2.4", "194.242.2.2")
    )

    private val dohClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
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
                serviceScope.launch {
                    runCatching { app?.repository?.setVpnDesiredActive(false) }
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
                observeStateForNotification()
                startVpnTunnel()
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
        val pauseLabel = if (isVi) "Tạm dừng 5p" else "Pause 5m"
        val shieldTag = if (isVi) "Lá chắn DoH & Mối đe dọa" else "DoH & Threat Shield"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle("Velo VPN")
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
            val app = application as AegisApplication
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
            app.vpnStateHolder.state.collect {
                if (!isRunning) return@collect
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                runCatching { nm?.notify(NOTIFICATION_ID, buildServiceNotification(app)) }
            }
        }
    }

    private fun startVpnTunnel() {
        tunnelJob?.cancel()
        rulesObserverJob?.cancel()
        closeTunnelDescriptor()

        val app = application as AegisApplication
        tunnelJob = serviceScope.launch {
            try {
                val repo = app.repository
                val stateHolder = app.vpnStateHolder
                val prefs = repo.preferencesFlow.first()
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
                    isPerAppFirewallMode -> "Velo Per-App Firewall"
                    else -> profile?.name ?: "Velo Local Privacy Shield"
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
                val mtu = profile?.mtu?.coerceIn(1280, 1500) ?: 1500

                stateHolder.setConnecting(
                    profileName = profileName,
                    regionLabel = regionLabel,
                    protocol = protocolLabel,
                    virtualIp = virtualIp,
                    profileId = profile?.id ?: 1L,
                    isLocalDnsOnly = isLocalDnsOnly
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
                    if (prefs.dnsProvider != DnsProvider.DEFAULT) {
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
                            packageManager.getInstalledApplications(android.content.pm.PackageManager.ApplicationInfoFlags.of(0L))
                        } else {
                            @Suppress("DEPRECATION")
                            packageManager.getInstalledApplications(0)
                        }
                    }.getOrDefault(emptyList())
                    runCatching { builder.addDisallowedApplication(packageName) }
                    for (appInfo in installedApps) {
                        val pkg = appInfo.packageName
                        if (pkg != packageName && !blockedSet.contains(pkg)) {
                            runCatching { builder.addDisallowedApplication(pkg) }
                        }
                    }
                } else {
                    // Normal Local Privacy Shield: route ONLY local virtual DNS (10.88.0.1/32 & fd00:88::1/128)
                    // into tun0 so ALL DNS queries are intercepted locally without leaking to ISP/public DNS.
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
                            runCatching { builder.addAllowedApplication(pkg) }
                        }
                    } else {
                        runCatching { builder.addDisallowedApplication(packageName) }
                        if (effectiveSplitMode == SplitTunnelMode.EXCLUDE_SELECTED) {
                            for (pkg in splitApps) {
                                runCatching { builder.addDisallowedApplication(pkg) }
                            }
                        }
                    }
                }

                val pfd = builder.establish()
                if (pfd == null) {
                    isRunning = false
                    stateHolder.setError("VPN interface could not be established.")
                    stopSelf()
                    return@launch
                }
                vpnInterface = pfd
                isRunning = true
                val activeDnsBadge = if (isPerAppFirewallMode) {
                    if (prefs.dnsProvider == DnsProvider.DEFAULT) "System DNS" else prefs.dnsProvider.ipAddress
                } else {
                    VIRTUAL_DNS_V4
                }
                stateHolder.setConnected(activeDnsBadge)

                val fallbackDnsIp = prefs.dnsProvider.ipAddress.takeIf { it.contains('.') } ?: "1.1.1.1"

                runPacketLoop(
                    pfd = pfd,
                    fallbackDnsIp = fallbackDnsIp,
                    dropAllTunTraffic = isPerAppFirewallMode
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                isRunning = false
                app.vpnStateHolder.setError(t.message ?: "VPN tunnel error")
                stopSelf()
            }
        }
    }

    private fun observeRulesReactively() {
        val app = application as AegisApplication
        rulesObserverJob?.cancel()
        rulesObserverJob = serviceScope.launch {
            runCatching {
                combine(
                    app.repository.filterRulesFlow,
                    app.repository.preferencesFlow
                ) { rules, prefs -> rules to prefs }
                    .collect { (rules, prefs) ->
                        activeDnsProvider = prefs.dnsProvider
                        if (prefs.dnsProvider == DnsProvider.DEFAULT) {
                            systemDnsServers = resolveUnderlyingSystemDnsServers()
                        }
                        filterEngine.updateRules(rules, prefs)
                    }
            }
        }
    }

    private suspend fun reloadRulesSnapshot() {
        val app = application as AegisApplication
        app.repository.ensureSeeded()
        val rules = app.repository.getEnabledRules()
        val prefs = app.repository.preferencesFlow.first()
        activeDnsProvider = prefs.dnsProvider
        systemDnsServers = resolveUnderlyingSystemDnsServers()
        filterEngine.updateRules(rules, prefs)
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

    private fun runPacketLoop(
        pfd: ParcelFileDescriptor,
        fallbackDnsIp: String,
        dropAllTunTraffic: Boolean
    ) {
        val buffer = ByteArray(32767)
        val app = application as AegisApplication
        val writeLock = Any()
        val dnsSemaphore = Semaphore(permits = 32)
        val workersJob = SupervisorJob()
        val workersScope = CoroutineScope(workersJob + Dispatchers.IO + scopeExceptionHandler)

        try {
            FileInputStream(pfd.fileDescriptor).use { input ->
                FileOutputStream(pfd.fileDescriptor).use { output ->
                    while (!Thread.currentThread().isInterrupted && vpnInterface != null) {
                        val length = try {
                            input.read(buffer)
                        } catch (_: Throwable) {
                            break
                        }
                        if (length <= 0) continue
                        // In Per-App Firewall mode, blocked apps' traffic hits 0.0.0.0/0 TUN and is silently dropped.
                        if (dropAllTunTraffic) continue

                        val parsed = DnsPacketProcessor.parseDnsUdpPacket(buffer, length) ?: continue
                        if (!dnsSemaphore.tryAcquire()) {
                            // Drop excess burst packet cleanly so UDP retries gracefully instead of OOMing workers
                            continue
                        }
                        workersScope.launch {
                            try {
                                val decision = filterEngine.evaluate(parsed.queryDomain)
                                val dnsReplyBytes: ByteArray? = if (decision.isBlocked) {
                                    val cat = decision.matchedCategory ?: RuleCategory.CUSTOM_BLOCK
                                    val attribution = AppAttributionHelper.resolveForDnsPacket(
                                        this@AegisVpnService,
                                        parsed
                                    )
                                    app.vpnStateHolder.recordBlocked(
                                        isAd = (cat == RuleCategory.AD || cat == RuleCategory.SOCIAL_TRACKER),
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
                                    DnsPacketProcessor.buildNxDomainDnsPayload(parsed.dnsPayload)
                                } else {
                                    app.vpnStateHolder.recordQueryAllowed()
                                    forwardDnsWithFallback(activeDnsProvider, fallbackDnsIp, parsed.dnsPayload)
                                }

                                if (dnsReplyBytes != null && vpnInterface != null) {
                                    val ipPacket = DnsPacketProcessor.buildDnsUdpResponse(parsed, dnsReplyBytes)
                                    synchronized(writeLock) {
                                        runCatching {
                                            output.write(ipPacket)
                                            output.flush()
                                        }
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // Never let an individual DNS packet failure kill the tunnel
                            } finally {
                                dnsSemaphore.release()
                            }
                        }
                    }
                }
            }
        } finally {
            workersJob.cancel()
        }
    }

    private fun forwardDnsWithFallback(
        provider: DnsProvider,
        fallbackDnsIp: String,
        queryPayload: ByteArray
    ): ByteArray? {
        val primaryDohUrl = provider.dohUrl
        if (primaryDohUrl.isNotBlank()) {
            // 1. Primary encrypted DoH (Cloudflare / Quad9 / AdGuard / Google / Mullvad)
            forwardDnsOverHttps(primaryDohUrl, queryPayload)?.let { return it }

            // 2. Secondary DoH provider in case primary is momentarily unreachable
            val secondaryUrl = if (primaryDohUrl.contains("cloudflare")) {
                DnsProvider.QUAD9.dohUrl
            } else {
                DnsProvider.CLOUDFLARE.dohUrl
            }
            forwardDnsOverHttps(secondaryUrl, queryPayload)?.let { return it }

            // 3. Protected UDP port 53 fallback to chosen provider IPs
            forwardProtectedUdpDns(provider.ipAddress, queryPayload)?.let { return it }
            forwardProtectedUdpDns(provider.secondaryIp, queryPayload)?.let { return it }
        } else {
            // System Default DNS chosen: query underlying physical network's DNS via protect()ed socket
            for (sysIp in systemDnsServers) {
                forwardProtectedUdpDns(sysIp, queryPayload)?.let { return it }
            }
        }

        // 4. Final resilient protected UDP port 53 fallbacks
        return forwardProtectedUdpDns(fallbackDnsIp, queryPayload)
            ?: forwardProtectedUdpDns("1.1.1.1", queryPayload)
            ?: forwardProtectedUdpDns("8.8.8.8", queryPayload)
    }

    private fun forwardDnsOverHttps(dohUrl: String, queryPayload: ByteArray): ByteArray? {
        if (dohUrl.isBlank()) return null
        return try {
            val body = queryPayload.toRequestBody("application/dns-message".toMediaType())
            val request = Request.Builder()
                .url(dohUrl)
                .post(body)
                .header("Accept", "application/dns-message")
                .build()
            dohClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    response.body?.bytes()
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun forwardProtectedUdpDns(dnsServerIp: String, queryPayload: ByteArray): ByteArray? {
        return try {
            DatagramSocket().use { socket ->
                protect(socket)
                socket.soTimeout = 2500
                val address = InetAddress.getByName(dnsServerIp)
                val outPacket = DatagramPacket(queryPayload, queryPayload.size, address, 53)
                socket.send(outPacket)
                val respBuffer = ByteArray(4096)
                val inPacket = DatagramPacket(respBuffer, respBuffer.size)
                socket.receive(inPacket)
                respBuffer.copyOf(inPacket.length)
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (isRunning) {
            VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onRevoke() {
        val app = application as AegisApplication
        serviceScope.launch {
            runCatching { app.repository.setVpnDesiredActive(false) }
            val prefs = runCatching { app.repository.preferencesFlow.first() }.getOrNull()
            if (prefs?.killSwitchAlertEnabled == true) {
                showKillSwitchAlert(prefs.language)
            }
        }
        stopVpnTunnel()
        super.onRevoke()
    }

    private fun showKillSwitchAlert(language: AppLanguage) {
        runCatching {
            createChannels()
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val title = if (language == AppLanguage.VI) {
                "Cảnh báo mất kết nối VPN"
            } else {
                "VPN Tunnel Disconnected"
            }
            val text = if (language == AppLanguage.VI) {
                "Kết nối bảo vệ đã bị ngắt. Hãy mở Velo VPN để kích hoạt lại."
            } else {
                "Your privacy shield was revoked. Open Velo VPN to reconnect."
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
        isRunning = false
        tunnelJob?.cancel()
        rulesObserverJob?.cancel()
        stateObserverJob?.cancel()
        closeTunnelDescriptor()
        val app = application as? AegisApplication
        app?.vpnStateHolder?.setDisconnected()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun closeTunnelDescriptor() {
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val vpnChannel = NotificationChannel(
                CHANNEL_ID,
                "Velo VPN Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Velo VPN Security Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(vpnChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    override fun onDestroy() {
        val wasUnexpectedStop = isRunning
        isRunning = false
        stateObserverJob?.cancel()
        closeTunnelDescriptor()
        serviceScope.cancel()
        if (wasUnexpectedStop) {
            VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1500L)
        }
        super.onDestroy()
    }
}
