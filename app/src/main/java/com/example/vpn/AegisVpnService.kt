package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.VpnMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory

/**
 * Single lightweight VPN core for LDP VPN.
 * Supports:
 * - Mode A [VpnMode.DNS_FILTER]: DNS-only TUN (10.88.0.1/32, fd00:88::1/128) with DoH + UDP/53 fallback,
 *   200-entry LRU SWR cache, strict reply validation, NXDOMAIN blocking, and bypass apps.
 * - Mode B [VpnMode.GAME_FOCUS]: Blackhole sink TUN applying only to user-selected background apps
 *   via addAllowedApplication(). Games and all other apps bypass completely.
 *
 * Mode C ([VpnMode.WIREGUARD]) is handled exclusively by WireGuardTunnelManager (GoBackend),
 * and callers must tear down one before starting the other.
 */
class AegisVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var loopJob: Job? = null
    private var writeLock = Any()
    private val running = AtomicBoolean(false)
    private val dnsCache = DnsRamCache()
    private val inflightPrefetches = ConcurrentHashMap.newKeySet<String>()
    private var networkMonitor: VpnNetworkMonitor? = null

    @Volatile private var currentPrefs: AppPreferences = AppPreferences()
    @Volatile private var activeMode: VpnMode = VpnMode.DNS_FILTER
    @Volatile private var activeNetworkKind: NetworkKind = NetworkKind.OTHER
    @Volatile private var dohTemporarilyDisabledUntilMs: Long = 0L

    private val dohClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
            .connectTimeout(1200, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .writeTimeout(1200, TimeUnit.MILLISECONDS)
            .callTimeout(1500, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val provider = DnsProvider.entries.firstOrNull { it.dohUrl.contains(hostname) }
                    if (provider != null) {
                        return listOf(
                            InetAddress.getByName(provider.primaryIp),
                            InetAddress.getByName(provider.secondaryIp)
                        )
                    }
                    return Dns.SYSTEM.lookup(hostname)
                }
            })
            .socketFactory(object : SocketFactory() {
                private val delegate = getDefault()
                override fun createSocket(): Socket = delegate.createSocket().also { protect(it) }
                override fun createSocket(host: String?, port: Int): Socket =
                    delegate.createSocket(host, port).also { protect(it) }
                override fun createSocket(
                    host: String?,
                    port: Int,
                    localHost: InetAddress?,
                    localPort: Int
                ): Socket = delegate.createSocket(host, port, localHost, localPort).also { protect(it) }
                override fun createSocket(host: InetAddress?, port: Int): Socket =
                    delegate.createSocket(host, port).also { protect(it) }
                override fun createSocket(
                    address: InetAddress?,
                    port: Int,
                    localAddress: InetAddress?,
                    localPort: Int
                ): Socket = delegate.createSocket(address, port, localAddress, localPort).also { protect(it) }
            })
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannelIfNeeded()
        networkMonitor = VpnNetworkMonitor(this) { newKind ->
            val changed = newKind != activeNetworkKind
            activeNetworkKind = newKind
            if (changed) {
                dnsCache.clear()
                dohTemporarilyDisabledUntilMs = 0L
            }
            appOrNull()?.vpnStateHolder?.setNetworkTransportLabel(newKind.labelVi)
        }.also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_DNS_FILTER
        if (action == ACTION_STOP) {
            stopVpnInternal(notifyDisconnected = true)
            stopSelf()
            return START_NOT_STICKY
        }

        val requestedMode = when (action) {
            ACTION_START_GAME_FOCUS -> VpnMode.GAME_FOCUS
            else -> VpnMode.DNS_FILTER
        }

        startForegroundCompat(
            buildNotification(
                title = "LDP VPN • ${requestedMode.labelVi}",
                text = if (requestedMode == VpnMode.GAME_FOCUS) {
                    "Đang chặn nền ứng dụng đã chọn"
                } else {
                    "Đang lọc DNS cục bộ"
                }
            )
        )

        serviceScope.launch {
            val app = appOrNull() ?: run {
                stopSelf()
                return@launch
            }
            app.domainFilterEngine.loadAssetsIfNeeded(this@AegisVpnService)
            val prefs = app.preferencesRepository.getSnapshot()
            currentPrefs = prefs
            app.domainFilterEngine.updateRules(
                blockAds = prefs.blockAdsTrackers,
                blockGambling = prefs.blockGambling,
                blockPhishing = prefs.blockPhishingMalware,
                whitelist = prefs.customWhitelist,
                blacklist = prefs.customBlacklist
            )

            stopTunnelLoopOnly()
            activeMode = requestedMode
            when (requestedMode) {
                VpnMode.DNS_FILTER -> startDnsFilterTunnel(app, prefs)
                VpnMode.GAME_FOCUS -> startGameFocusTunnel(app, prefs)
                VpnMode.WIREGUARD -> {
                    stopVpnInternal(notifyDisconnected = false)
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        stopVpnInternal(notifyDisconnected = true)
        appOrNull()?.onUnexpectedTunnelDrop()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        networkMonitor?.stop()
        networkMonitor = null
        stopVpnInternal(notifyDisconnected = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startDnsFilterTunnel(app: AegisApplication, prefs: AppPreferences) {
        app.vpnStateHolder.setConnecting(VpnMode.DNS_FILTER, prefs.dnsProvider.label)
        val pfd = try {
            val builder = Builder()
                .setSession("LDP VPN DNS")
                .setMtu(1400)
                .addAddress("10.88.0.1", 32)
                .addRoute("10.88.0.2", 32)
                .addDnsServer("10.88.0.2")
                .addAddress("fd00:88::1", 128)
                .addRoute("fd00:88::2", 128)
                .addDnsServer("fd00:88::2")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                builder.allowFamily(OsConstants.AF_INET)
                builder.allowFamily(OsConstants.AF_INET6)
            }
            // Only addDisallowedApplication() in DNS_FILTER mode
            runCatching { builder.addDisallowedApplication(packageName) }
            for (pkg in filterInstalled(prefs.vpnBypassApps)) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
            builder.establish()
        } catch (t: Throwable) {
            app.vpnStateHolder.setError(t.message ?: "Không thể tạo giao diện VPN DNS")
            stopSelf()
            return
        }

        if (pfd == null) {
            app.vpnStateHolder.setError("Quyền VPN chưa sẵn sàng.")
            stopSelf()
            return
        }

        vpnInterface = pfd
        running.set(true)
        val initialTransport = if (prefs.preferDoh && System.currentTimeMillis() >= dohTemporarilyDisabledUntilMs) {
            DnsTransport.DOH
        } else {
            DnsTransport.UDP_53
        }
        app.vpnStateHolder.setDnsFilterConnected(
            dnsIp = prefs.dnsProvider.primaryIp,
            dnsLabel = prefs.dnsProvider.label,
            transport = initialTransport
        )
        updateNotification(
            "LDP VPN • ${prefs.dnsProvider.label}",
            if (initialTransport == DnsTransport.DOH) "Lọc DNS mã hóa (DoH)" else "Lọc DNS (UDP/53)"
        )

        loopJob = serviceScope.launch {
            runDnsLoop(app, pfd)
        }
    }

    private fun startGameFocusTunnel(app: AegisApplication, prefs: AppPreferences) {
        val blockedInstalled = filterInstalled(prefs.gameFocusBlockedApps)
        if (blockedInstalled.isEmpty()) {
            app.vpnStateHolder.setError("Chọn ít nhất 1 ứng dụng nền cần chặn ở tab Game & Bộ lọc.")
            stopSelf()
            return
        }

        app.vpnStateHolder.setConnecting(VpnMode.GAME_FOCUS, "Chặn ${blockedInstalled.size} app")
        val pfd = try {
            val builder = Builder()
                .setSession("LDP VPN Game Focus")
                .setMtu(1400)
                .addAddress("10.99.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd00:99::1", 128)
                .addRoute("::", 0)

            // Only addAllowedApplication() in GAME_FOCUS mode — unselected games bypass 100%
            for (pkg in blockedInstalled) {
                runCatching { builder.addAllowedApplication(pkg) }
            }
            builder.establish()
        } catch (t: Throwable) {
            app.vpnStateHolder.setError(t.message ?: "Không thể bật chế độ Tập trung Game")
            stopSelf()
            return
        }

        if (pfd == null) {
            app.vpnStateHolder.setError("Quyền VPN chưa sẵn sàng.")
            stopSelf()
            return
        }

        vpnInterface = pfd
        running.set(true)
        app.vpnStateHolder.setGameFocusConnected(blockedInstalled.size)
        updateNotification(
            "LDP VPN • Tập trung Game",
            "Đang chặn mạng nền ${blockedInstalled.size} ứng dụng (game chạy trực tiếp)"
        )

        // Pure blackhole sink loop: zero parsing, near-zero CPU/RAM
        loopJob = serviceScope.launch {
            val input = FileInputStream(pfd.fileDescriptor)
            val buffer = ByteArray(2048)
            try {
                while (running.get()) {
                    val read = input.read(buffer)
                    if (read < 0) break
                }
            } catch (_: Throwable) {
                // Closed normally on stop
            }
        }
    }

    private fun runDnsLoop(app: AegisApplication, pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val readBuf = ByteArray(4096)

        try {
            while (running.get()) {
                val len = input.read(readBuf)
                if (len <= 0) continue

                // Instant TCP RST for TCP/53 probes so apps fall back to UDP/53 smoothly
                val rst = DnsPacketProcessor.buildTcpDnsResetPacket(readBuf, len)
                if (rst != null) {
                    writePacket(output, rst)
                    continue
                }

                val query = DnsPacketProcessor.parseUdpDnsQuery(readBuf, len) ?: continue
                serviceScope.launch {
                    handleDnsQuery(app, output, query)
                }
            }
        } catch (_: Throwable) {
            // Normal exit when TUN descriptor is closed
        }
    }

    private fun handleDnsQuery(app: AegisApplication, output: FileOutputStream, query: ParsedDnsQuery) {
        if (!running.get()) return

        // Refresh latest prefs snapshot cheaply from Application memory
        val prefs = app.latestPreferences
        currentPrefs = prefs

        val blockCategory = app.domainFilterEngine.evaluate(query.domain)
        if (blockCategory != BlockCategory.NONE) {
            app.vpnStateHolder.recordQuery(cacheHit = false)
            app.vpnStateHolder.recordBlocked(blockCategory)
            val nx = DnsPacketProcessor.buildNxDomainResponse(query)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, nx))
            return
        }

        val cached = dnsCache.get(query.domain, query.qType, query.txId)
        if (cached != null) {
            app.vpnStateHolder.recordQuery(cacheHit = true)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, cached.response))
            if (cached.needsPrefetch) {
                schedulePrefetch(prefs, query)
            }
            return
        }

        app.vpnStateHolder.recordQuery(cacheHit = false)
        val resolved = resolveUpstream(app, prefs, query)
        if (resolved != null) {
            dnsCache.put(query.domain, query.qType, resolved)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, resolved))
        }
    }

    private fun schedulePrefetch(prefs: AppPreferences, query: ParsedDnsQuery) {
        val key = "${query.domain}|${query.qType}"
        if (!inflightPrefetches.add(key)) return
        serviceScope.launch {
            try {
                val refreshed = resolveUpstream(appOrNull() ?: return@launch, prefs, query)
                if (refreshed != null) {
                    dnsCache.put(query.domain, query.qType, refreshed)
                }
            } finally {
                inflightPrefetches.remove(key)
            }
        }
    }

    private fun resolveUpstream(
        app: AegisApplication,
        prefs: AppPreferences,
        query: ParsedDnsQuery
    ): ByteArray? {
        val now = System.currentTimeMillis()
        val tryDoh = prefs.preferDoh && now >= dohTemporarilyDisabledUntilMs
        if (tryDoh) {
            val dohReply = resolveViaDoh(prefs.dnsProvider, query.dnsPayload, query.txId)
            if (dohReply != null) {
                app.vpnStateHolder.updateDnsRuntime(
                    dnsIp = prefs.dnsProvider.primaryIp,
                    dnsLabel = prefs.dnsProvider.label,
                    transport = DnsTransport.DOH
                )
                return dohReply
            } else {
                // Cool down DoH briefly on TLS/captive-portal errors (helps Android 5-7 smoothness)
                dohTemporarilyDisabledUntilMs = now + 20_000L
            }
        }

        val candidates = FastDnsProbe.orderedCandidateIps(
            primaryProvider = prefs.dnsProvider,
            networkKind = activeNetworkKind,
            raceEnabled = prefs.dnsRaceEnabled
        )
        val winner = FastDnsProbe.resolveUdpWithRace(
            dnsPayload = query.dnsPayload,
            expectedTxId = query.txId,
            candidates = candidates,
            networkKind = activeNetworkKind,
            protectSocket = { sock -> protect(sock) },
            timeoutMs = 1400
        ) ?: return null

        val (serverIp, reply) = winner
        val matchedLabel = DnsProvider.entries.firstOrNull {
            it.primaryIp == serverIp || it.secondaryIp == serverIp
        }?.label ?: serverIp
        app.vpnStateHolder.updateDnsRuntime(
            dnsIp = serverIp,
            dnsLabel = matchedLabel,
            transport = DnsTransport.UDP_53
        )
        return reply
    }

    private fun resolveViaDoh(provider: DnsProvider, dnsPayload: ByteArray, expectedTxId: Int): ByteArray? {
        return try {
            val req = Request.Builder()
                .url(provider.dohUrl)
                .header("Accept", "application/dns-message")
                .post(dnsPayload.toRequestBody(DOH_MEDIA_TYPE))
                .build()
            dohClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (!DnsPacketProcessor.isValidDnsResponse(bytes, expectedTxId, bytes.size)) {
                    return null
                }
                bytes
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun writePacket(output: FileOutputStream, packet: ByteArray) {
        synchronized(writeLock) {
            if (!running.get()) return
            runCatching { output.write(packet) }
        }
    }

    private fun stopTunnelLoopOnly() {
        running.set(false)
        loopJob?.cancel()
        loopJob = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun stopVpnInternal(notifyDisconnected: Boolean) {
        stopTunnelLoopOnly()
        dnsCache.clear()
        if (notifyDisconnected) {
            appOrNull()?.vpnStateHolder?.setDisconnected()
        }
    }

    private fun filterInstalled(packages: Set<String>): List<String> {
        if (packages.isEmpty()) return emptyList()
        val pm = packageManager
        return packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it != packageName }
            .distinct()
            .filter { pkg ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                    true
                }.getOrDefault(false)
            }
            .toList()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Trạng thái LDP VPN",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Hiển thị chế độ VPN đang chạy và nút tắt nhanh"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(title: String, text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(title, text)) }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val contentPi = PendingIntent.getActivity(this, 0, openIntent, piFlags)

        val stopIntent = Intent(this, AegisVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(this, 1, stopIntent, piFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPi)
            .addAction(0, "Tắt VPN", stopPi)
            .build()
    }

    private fun appOrNull(): AegisApplication? = application as? AegisApplication

    companion object {
        const val ACTION_START_DNS_FILTER = "com.example.vpn.ACTION_START_DNS_FILTER"
        const val ACTION_START_GAME_FOCUS = "com.example.vpn.ACTION_START_GAME_FOCUS"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        private const val CHANNEL_ID = "ldp_vpn_status"
        private const val NOTIFICATION_ID = 1001
        private val DOH_MEDIA_TYPE = "application/dns-message".toMediaType()

        fun startMode(context: Context, mode: VpnMode) {
            val intent = Intent(context, AegisVpnService::class.java).apply {
                action = if (mode == VpnMode.GAME_FOCUS) ACTION_START_GAME_FOCUS else ACTION_START_DNS_FILTER
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AegisVpnService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
