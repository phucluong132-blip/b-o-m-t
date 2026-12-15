package com.example.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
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

        private const val CHANNEL_ID = "aegis_vpn_channel"
        private const val ALERT_CHANNEL_ID = "aegis_alert_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ALERT_NOTIFICATION_ID = 1002
        private const val VIRTUAL_DNS_V4 = "10.88.0.1"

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
    private var tunnelJob: Job? = null
    private var rulesObserverJob: Job? = null

    private val dohClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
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
            ACTION_RELOAD_RULES -> {
                serviceScope.launch {
                    runCatching { reloadRulesSnapshot() }
                }
                return START_STICKY
            }
            else -> {
                if (prepare(this) != null) {
                    isRunning = false
                    stopSelf()
                    return START_NOT_STICKY
                }
                VpnKeepAliveService.stop(this)
                if (startForegroundWithNotification()) {
                    isRunning = true
                    startVpnTunnel()
                    return START_STICKY
                } else {
                    isRunning = false
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
    }

    private fun startForegroundWithNotification(): Boolean {
        return try {
            createChannels()
            val app = application as AegisApplication
            val openAppIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val quickPauseIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, VpnKeepAliveService::class.java).apply {
                    action = VpnKeepAliveService.ACTION_QUICK_PAUSE
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val disconnectIntent = PendingIntent.getService(
                this,
                1,
                Intent(this, AegisVpnService::class.java).apply { action = ACTION_USER_DISCONNECT },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val isVi = app.currentLanguageSnapshot() == AppLanguage.VI
            val pauseLabel = if (isVi) "Tạm dừng 5p" else "Pause 5m"
            val disconnectLabel = if (isVi) "Ngắt VPN" else "Disconnect"
            val state = app.vpnStateHolder.state.value
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle("AegisGuard VPN")
                .setContentText("${state.activeProfileName} • DoH & Threat Shield")
                .setOngoing(true)
                .setContentIntent(openAppIntent)
                .addAction(0, pauseLabel, quickPauseIntent)
                .addAction(0, disconnectLabel, disconnectIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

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
                    stopSelf()
                    return@launch
                }
                val splitApps = repo.getSplitTunnelPackages()

                val profileName = profile?.name ?: "Aegis Local Privacy Shield"
                val regionLabel = profile?.regionLabel ?: "Giữ nguyên IP gốc • Lọc DNS DoH nội bộ"
                val protocolLabel = profile?.protocol?.let {
                    runCatching { VpnProtocol.valueOf(it).displayName }.getOrNull()
                } ?: VpnProtocol.LOCAL_SHIELD.displayName
                val isLocalDnsOnly = profile?.isLocalDnsOnly ?: true
                val virtualIp = profile?.virtualIp?.ifBlank { "10.88.0.2" } ?: "10.88.0.2"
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

                // Route ONLY DNS virtual IP (10.88.0.1/32, port 53) into TUN — NEVER block 0.0.0.0/0 —
                // so web browsing, gaming, and streaming never drop connectivity on Android 14-16 / HyperOS.
                val builder = Builder()
                    .setSession(profileName)
                    .setMtu(mtu)
                    .addAddress(virtualIp, 24)
                    .addDnsServer(VIRTUAL_DNS_V4)
                    .addRoute(VIRTUAL_DNS_V4, 32)
                    .setBlocking(true)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                // VpnService.Builder forbids mixing addDisallowedApplication and addAllowedApplication.
                // In INCLUDE_ONLY_SELECTED mode, allowing only the user's chosen apps automatically
                // excludes our own package so DoH HTTPS & fallback UDP queries never loop into TUN.
                val externalAllowedApps = splitApps.filter { it != packageName }
                if (prefs.splitTunnelMode == SplitTunnelMode.INCLUDE_ONLY_SELECTED &&
                    externalAllowedApps.isNotEmpty()
                ) {
                    for (pkg in externalAllowedApps) {
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                } else {
                    runCatching { builder.addDisallowedApplication(packageName) }
                    if (prefs.splitTunnelMode == SplitTunnelMode.EXCLUDE_SELECTED) {
                        for (pkg in splitApps) {
                            runCatching { builder.addDisallowedApplication(pkg) }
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
                stateHolder.setConnected(VIRTUAL_DNS_V4)

                // Resolve active DoH URL + fallback UDP resolver IP (Cloudflare 1.1.1.1 / Quad9 9.9.9.9)
                val primaryDohUrl = prefs.dnsProvider.dohUrl
                val fallbackDnsIp = profile?.dnsServer?.takeIf { it.contains('.') } ?: prefs.dnsProvider.ipAddress

                runPacketLoop(pfd, primaryDohUrl, fallbackDnsIp)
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
        rulesObserverJob = serviceScope.launch {
            runCatching {
                app.repository.filterRulesFlow.collect { rules ->
                    val prefs = app.repository.preferencesFlow.first()
                    filterEngine.updateRules(rules, prefs)
                }
            }
        }
    }

    private suspend fun reloadRulesSnapshot() {
        val app = application as AegisApplication
        val rules = app.repository.getEnabledRules()
        val prefs = app.repository.preferencesFlow.first()
        filterEngine.updateRules(rules, prefs)
    }

    private fun runPacketLoop(
        pfd: ParcelFileDescriptor,
        primaryDohUrl: String,
        fallbackDnsIp: String
    ) {
        val buffer = ByteArray(32767)
        val app = application as AegisApplication
        val writeLock = Any()

        FileInputStream(pfd.fileDescriptor).use { input ->
            FileOutputStream(pfd.fileDescriptor).use { output ->
                while (!Thread.currentThread().isInterrupted && vpnInterface != null) {
                    val length = try {
                        input.read(buffer)
                    } catch (_: Throwable) {
                        break
                    }
                    if (length <= 0) continue

                    val parsed = DnsPacketProcessor.parseIpv4UdpDns(buffer, length) ?: continue
                    serviceScope.launch {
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
                                forwardDnsWithFallback(primaryDohUrl, fallbackDnsIp, parsed.dnsPayload)
                            }

                            if (dnsReplyBytes != null && vpnInterface != null) {
                                val ipPacket = DnsPacketProcessor.buildIpv4UdpResponse(parsed, dnsReplyBytes)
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
                        }
                    }
                }
            }
        }
    }

    private fun forwardDnsWithFallback(
        primaryDohUrl: String,
        fallbackDnsIp: String,
        queryPayload: ByteArray
    ): ByteArray? {
        // 1. Primary encrypted DoH (Cloudflare / Quad9 / AdGuard)
        forwardDnsOverHttps(primaryDohUrl, queryPayload)?.let { return it }

        // 2. Secondary DoH provider in case primary is momentarily unreachable
        val secondaryUrl = if (primaryDohUrl.contains("cloudflare")) {
            DnsProvider.QUAD9.dohUrl
        } else {
            DnsProvider.CLOUDFLARE.dohUrl
        }
        forwardDnsOverHttps(secondaryUrl, queryPayload)?.let { return it }

        // 3. Protected UDP port 53 fallback so internet access never hangs
        return forwardProtectedUdpDns(fallbackDnsIp, queryPayload)
            ?: forwardProtectedUdpDns("1.1.1.1", queryPayload)
    }

    private fun forwardDnsOverHttps(dohUrl: String, queryPayload: ByteArray): ByteArray? {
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
                "Kết nối bảo vệ đã bị ngắt. Hãy mở AegisGuard để kích hoạt lại."
            } else {
                "Your privacy shield was revoked. Open AegisGuard to reconnect."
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
                "AegisGuard VPN Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "AegisGuard Security Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(vpnChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    override fun onDestroy() {
        val wasUnexpectedStop = isRunning
        isRunning = false
        closeTunnelDescriptor()
        serviceScope.cancel()
        if (wasUnexpectedStop) {
            VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1500L)
        }
        super.onDestroy()
    }
}
