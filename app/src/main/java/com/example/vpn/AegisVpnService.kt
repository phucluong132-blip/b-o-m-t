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
import androidx.core.app.ServiceCompat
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import java.util.concurrent.atomic.AtomicLong
import javax.net.SocketFactory

/**
 * Single safe VPN core for LDP VPN (DNS_FILTER + GAME_FOCUS).
 * Key safety invariants:
 * - Always returns START_NOT_STICKY (never silently restarts with null intent).
 * - Immediately cleans up FD, notification, sockets, and calls stopSelf() on null/invalid intent.
 * - Serializes start/stop/switch via [lifecycleMutex] + [sessionGeneration].
 * - Uses ONE unified routing mechanism: addDisallowedApplication() ONLY (never addAllowedApplication()).
 * - Always excludes LDP VPN itself to prevent loops.
 * - GAME_FOCUS auto-bypasses essential system packages, supports session-only game package bypass,
 *   and refuses establishing 0.0.0.0/0 + ::/0 if no user/game app is selected.
 * - GAME_FOCUS supports optional in-session auto-stop timer and 1-tap restore notification action.
 */
class AegisVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val sessionGeneration = AtomicLong(0L)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var loopJob: Job? = null
    private var autoStopJob: Job? = null
    private val writeLock = Any()
    private val running = AtomicBoolean(false)
    private val dnsCache = DnsRamCache()
    private val inflightPrefetches = ConcurrentHashMap.newKeySet<String>()
    private var networkMonitor: VpnNetworkMonitor? = null

    @Volatile private var activeMode: VpnMode = VpnMode.DNS_FILTER
    @Volatile private var activeNetworkKind: NetworkKind = NetworkKind.OTHER
    @Volatile private var dohTemporarilyDisabledUntilMs: Long = 0L

    private var dohClientInstance: OkHttpClient? = null
    private val dohLock = Any()

    private fun getOrCreateDohClient(): OkHttpClient = synchronized(dohLock) {
        dohClientInstance ?: OkHttpClient.Builder()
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
            .also { dohClientInstance = it }
    }

    private fun closeDohClient() = synchronized(dohLock) {
        val client = dohClientInstance ?: return
        runCatching { client.dispatcher.cancelAll() }
        runCatching { client.connectionPool.evictAll() }
        dohClientInstance = null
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
        val action = intent?.action
        if (action == ACTION_CLEAR_CACHE) {
            dnsCache.clear()
            return START_NOT_STICKY
        }
        if (action == null || action == ACTION_STOP ||
            (action != ACTION_START_DNS_FILTER && action != ACTION_START_GAME_FOCUS)
        ) {
            val gen = sessionGeneration.incrementAndGet()
            stopTunnelLoopOnly()
            closeDohClient()
            dnsCache.clear()
            if (action == ACTION_STOP || !running.get()) {
                appOrNull()?.let { app ->
                    app.vpnStateHolder.setDisconnected()
                    if (action == ACTION_STOP) {
                        app.appScope.launch { app.refreshSystemVpnState() }
                    }
                }
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            if (gen == sessionGeneration.get()) {
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val requestedMode = if (action == ACTION_START_GAME_FOCUS) VpnMode.GAME_FOCUS else VpnMode.DNS_FILTER
        val sessionGamePackage = intent.getStringExtra(EXTRA_SESSION_GAME_PACKAGE)?.trim()?.takeIf { it.isNotBlank() }
        val gen = sessionGeneration.incrementAndGet()

        startForegroundCompat(
            buildNotification(
                title = "LDP VPN • ${requestedMode.labelVi}",
                text = if (requestedMode == VpnMode.GAME_FOCUS) {
                    "Đang chuẩn bị chế độ Tập trung Game"
                } else {
                    "Đang khởi động bộ lọc DNS cục bộ"
                },
                isGameFocus = requestedMode == VpnMode.GAME_FOCUS
            )
        )

        serviceScope.launch {
            lifecycleMutex.withLock {
                if (gen != sessionGeneration.get()) return@withLock
                val app = appOrNull() ?: run {
                    rollbackAndStopSelf(notifyDisconnected = false)
                    return@withLock
                }
                app.domainFilterEngine.loadAssetsIfNeeded(this@AegisVpnService)
                val prefs = app.preferencesRepository.getSnapshot()
                app.domainFilterEngine.updateRules(
                    blockAds = prefs.blockAdsTrackers,
                    blockGambling = prefs.blockGambling,
                    blockAdult = prefs.blockAdultNsfw,
                    blockPiracy = prefs.blockPiracySpam,
                    blockPhishing = prefs.blockPhishingMalware,
                    whitelist = prefs.customWhitelist,
                    blacklist = prefs.customBlacklist
                )

                stopTunnelLoopOnly()
                if (gen != sessionGeneration.get()) return@withLock
                activeMode = requestedMode

                val started = when (requestedMode) {
                    VpnMode.DNS_FILTER -> startDnsFilterTunnel(app, prefs, gen)
                    VpnMode.GAME_FOCUS -> startGameFocusTunnel(app, prefs, gen, sessionGamePackage)
                    VpnMode.WIREGUARD -> false
                }
                if (!started) {
                    rollbackAndStopSelf(notifyDisconnected = false)
                } else {
                    app.refreshSystemVpnState()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        sessionGeneration.incrementAndGet()
        stopTunnelLoopOnly()
        closeDohClient()
        dnsCache.clear()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        appOrNull()?.vpnStateHolder?.setDisconnected()
        appOrNull()?.onUnexpectedTunnelDrop()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        sessionGeneration.incrementAndGet()
        networkMonitor?.stop()
        networkMonitor = null
        stopTunnelLoopOnly()
        closeDohClient()
        dnsCache.clear()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun rollbackAndStopSelf(notifyDisconnected: Boolean) {
        stopTunnelLoopOnly()
        closeDohClient()
        dnsCache.clear()
        if (notifyDisconnected) {
            appOrNull()?.vpnStateHolder?.setDisconnected()
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startDnsFilterTunnel(app: AegisApplication, prefs: AppPreferences, gen: Long): Boolean {
        if (gen != sessionGeneration.get()) return false
        app.vpnStateHolder.setConnecting(VpnMode.DNS_FILTER, prefs.dnsProvider.label)
        val established = try {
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
            builder.allowFamily(OsConstants.AF_INET)
            builder.allowFamily(OsConstants.AF_INET6)
            // Unified addDisallowedApplication() ONLY — always excludes self + installed bypassed apps
            val excludedList = WireGuardConfigParser.resolveExcludedPackages(
                selectedPackages = prefs.vpnBypassApps,
                ownPackageName = packageName,
                isInstalled = ::isPackageInstalled
            )
            for (pkg in excludedList) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
            val userBypassCount = excludedList.count { it != packageName }
            builder.establish() to userBypassCount
        } catch (t: Throwable) {
            app.vpnStateHolder.setDisconnected()
            app.vpnStateHolder.setError(t.message ?: "Không thể tạo giao diện VPN DNS.")
            return false
        }

        val (pfd, userBypassCount) = established
        if (pfd == null || gen != sessionGeneration.get()) {
            runCatching { pfd?.close() }
            if (pfd == null) {
                app.vpnStateHolder.setDisconnected()
                app.vpnStateHolder.setError("Quyền VPN chưa sẵn sàng.")
            }
            return false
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
            transport = initialTransport,
            bypassedCount = userBypassCount
        )
        updateNotification(
            "LDP VPN • ${prefs.dnsProvider.label}",
            if (initialTransport == DnsTransport.DOH) "Lọc DNS mã hóa (DoH)" else "Lọc DNS (UDP/53)",
            isGameFocus = false
        )

        loopJob = serviceScope.launch {
            runDnsLoop(app, pfd)
        }
        return true
    }

    private fun startGameFocusTunnel(
        app: AegisApplication,
        prefs: AppPreferences,
        gen: Long,
        sessionGamePackage: String?
    ): Boolean {
        if (gen != sessionGeneration.get()) return false
        val plan = resolveGameFocusBypass(
            userBypassPackages = prefs.vpnBypassApps,
            sessionGamePackage = sessionGamePackage,
            ownPackageName = packageName,
            essentialPackages = BASE_ESSENTIAL_PACKAGES,
            isInstalled = ::isPackageInstalled
        )
        if (!plan.allowedToEstablish) {
            app.vpnStateHolder.setDisconnected()
            app.vpnStateHolder.setError(plan.errorMessage ?: GAME_FOCUS_EMPTY_ERROR)
            return false
        }

        app.vpnStateHolder.setConnecting(VpnMode.GAME_FOCUS, "Bỏ qua ${plan.userSelectedInstalled.size} app")
        val pfd = try {
            val builder = Builder()
                .setSession("LDP VPN Game Focus")
                .setMtu(1400)
                .addAddress("10.99.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd00:99::1", 128)
                .addRoute("::", 0)

            // Unified addDisallowedApplication() ONLY — blocks all other apps via blackhole
            var userBypassAdded = 0
            for (pkg in plan.disallowedPackages) {
                val added = runCatching { builder.addDisallowedApplication(pkg) }.isSuccess
                if (added && pkg in plan.userSelectedInstalled) {
                    userBypassAdded++
                }
            }
            if (userBypassAdded == 0) {
                app.vpnStateHolder.setDisconnected()
                app.vpnStateHolder.setError(GAME_FOCUS_EMPTY_ERROR)
                return false
            }
            builder.establish()
        } catch (t: Throwable) {
            app.vpnStateHolder.setDisconnected()
            app.vpnStateHolder.setError(t.message ?: "Không thể bật chế độ Tập trung Game.")
            return false
        }

        if (pfd == null || gen != sessionGeneration.get()) {
            runCatching { pfd?.close() }
            if (pfd == null) {
                app.vpnStateHolder.setDisconnected()
                app.vpnStateHolder.setError("Quyền VPN chưa sẵn sàng.")
            }
            return false
        }

        vpnInterface = pfd
        running.set(true)
        val durationSec = if (prefs.gameFocusDuration.minutes > 0) {
            prefs.gameFocusDuration.minutes * 60
        } else {
            null
        }
        app.vpnStateHolder.setGameFocusConnected(plan.userSelectedInstalled.size, durationSec)
        val timerText = if (durationSec != null) " • Tự tắt sau ${prefs.gameFocusDuration.labelVi}" else ""
        updateNotification(
            "LDP VPN • Tập trung Game",
            "$GAME_FOCUS_ACTIVE_WARNING$timerText",
            isGameFocus = true
        )

        durationSec?.let { startSec ->
            autoStopJob = serviceScope.launch {
                var remaining: Int = startSec
                while (isActive && running.get() && gen == sessionGeneration.get() && remaining > 0) {
                    delay(10_000L)
                    remaining = (remaining - 10).coerceAtLeast(0)
                    app.vpnStateHolder.setGameFocusRemainingSec(remaining)
                }
                if (isActive && running.get() && gen == sessionGeneration.get() && remaining <= 0) {
                    app.stopAllVpn()
                }
            }
        }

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
        return true
    }

    private fun runDnsLoop(app: AegisApplication, pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val readBuf = ByteArray(4096)

        try {
            while (running.get()) {
                val len = input.read(readBuf)
                if (len <= 0) continue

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
        val prefs = app.latestPreferences

        val blockCategory = app.domainFilterEngine.evaluate(query.domain)
        if (blockCategory != BlockCategory.NONE) {
            app.vpnStateHolder.recordQuery(cacheHit = false)
            app.vpnStateHolder.recordBlocked(blockCategory)
            val nx = DnsPacketProcessor.buildNxDomainResponse(query)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, nx))
            return
        }

        // Prevent IPv6/AAAA DNS leaks & long timeouts when enabled
        if (prefs.blockIpv6DnsLeak && query.qType == QTYPE_AAAA) {
            app.vpnStateHolder.recordQuery(cacheHit = true)
            val noData = DnsPacketProcessor.buildNoDataResponse(query)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, noData))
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
        } else if (query.qType == QTYPE_AAAA) {
            val noData = DnsPacketProcessor.buildNoDataResponse(query)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, noData))
        }
    }

    private fun schedulePrefetch(prefs: AppPreferences, query: ParsedDnsQuery) {
        val key = "${query.domain}|${query.qType}"
        if (!inflightPrefetches.add(key)) return
        serviceScope.launch {
            try {
                val app = appOrNull() ?: return@launch
                if (!running.get()) return@launch
                val refreshed = resolveUpstream(app, prefs, query)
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
            timeoutMs = 1500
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
            getOrCreateDohClient().newCall(req).execute().use { resp ->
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
        autoStopJob?.cancel()
        autoStopJob = null
        loopJob?.cancel()
        loopJob = null
        val pfd = vpnInterface
        vpnInterface = null
        runCatching { pfd?.close() }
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

    private fun updateNotification(title: String, text: String, isGameFocus: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(title, text, isGameFocus)) }
    }

    private fun buildNotification(title: String, text: String, isGameFocus: Boolean): Notification {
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
        val stopLabel = if (isGameFocus) "Kết thúc game — Mở lại mạng" else "Tắt VPN"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPi)
            .addAction(0, stopLabel, stopPi)
            .build()
    }

    private fun appOrNull(): AegisApplication? = application as? AegisApplication

    companion object {
        const val ACTION_START_DNS_FILTER = "com.example.vpn.ACTION_START_DNS_FILTER"
        const val ACTION_START_GAME_FOCUS = "com.example.vpn.ACTION_START_GAME_FOCUS"
        const val ACTION_CLEAR_CACHE = "com.example.vpn.ACTION_CLEAR_CACHE"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        const val EXTRA_SESSION_GAME_PACKAGE = "extra_session_game_package"
        const val GAME_FOCUS_EMPTY_ERROR =
            "Hãy chọn ít nhất 1 game/ứng dụng để bỏ qua trước khi bật Tập trung Game (tránh mất mạng toàn máy)"
        const val GAME_FOCUS_ACTIVE_WARNING =
            "Đang chặn mạng tất cả ứng dụng khác — chỉ các ứng dụng đã bỏ qua được truy cập internet"
        private const val QTYPE_AAAA = 28
        private const val CHANNEL_ID = "ldp_vpn_status"
        private const val NOTIFICATION_ID = 1001
        private val DOH_MEDIA_TYPE = "application/dns-message".toMediaType()

        val BASE_ESSENTIAL_PACKAGES: Set<String> = setOf(
            "android",
            "com.android.systemui",
            "com.android.phone",
            "com.android.providers.telephony",
            "com.google.android.gms",
            "com.google.android.gsf"
        )

        data class GameFocusBypassPlan(
            val userSelectedInstalled: List<String>,
            val disallowedPackages: List<String>,
            val allowedToEstablish: Boolean,
            val errorMessage: String? = null
        )

        /**
         * Pure safety resolver for GAME_FOCUS mode using addDisallowedApplication() ONLY:
         * 1) Always auto-bypasses essential system apps + [ownPackageName].
         * 2) Optionally merges [sessionGamePackage] (when launching via a Game Profile) for this session only.
         * 3) Filters out uninstalled packages from user/game bypass list.
         * 4) Refuses establish() when effective user/game bypass list is empty (anti-total-disconnect lock).
         */
        fun resolveGameFocusBypass(
            userBypassPackages: Set<String>,
            sessionGamePackage: String? = null,
            ownPackageName: String,
            essentialPackages: Set<String> = BASE_ESSENTIAL_PACKAGES,
            isInstalled: (String) -> Boolean
        ): GameFocusBypassPlan {
            val cleanOwn = ownPackageName.trim()
            val candidateUserAndGame = LinkedHashSet<String>()
            for (raw in userBypassPackages) {
                val pkg = raw.trim()
                if (pkg.isNotBlank()) candidateUserAndGame.add(pkg)
            }
            sessionGamePackage?.trim()?.takeIf { it.isNotBlank() }?.let {
                candidateUserAndGame.add(it)
            }

            val userSelectedInstalled = candidateUserAndGame
                .filter { it != cleanOwn && it !in essentialPackages && isInstalled(it) }

            if (userSelectedInstalled.isEmpty()) {
                return GameFocusBypassPlan(
                    userSelectedInstalled = emptyList(),
                    disallowedPackages = emptyList(),
                    allowedToEstablish = false,
                    errorMessage = GAME_FOCUS_EMPTY_ERROR
                )
            }

            val disallowed = LinkedHashSet<String>()
            if (cleanOwn.isNotBlank()) disallowed.add(cleanOwn)
            for (sysPkg in essentialPackages) {
                if (isInstalled(sysPkg)) disallowed.add(sysPkg)
            }
            disallowed.addAll(userSelectedInstalled)

            return GameFocusBypassPlan(
                userSelectedInstalled = userSelectedInstalled,
                disallowedPackages = disallowed.toList(),
                allowedToEstablish = true,
                errorMessage = null
            )
        }

        fun collectProtectedSystemPackages(context: Context): Set<String> {
            return BASE_ESSENTIAL_PACKAGES + context.packageName
        }

        fun startMode(context: Context, mode: VpnMode, sessionGamePackage: String? = null) {
            val intent = Intent(context, AegisVpnService::class.java).apply {
                action = if (mode == VpnMode.GAME_FOCUS) ACTION_START_GAME_FOCUS else ACTION_START_DNS_FILTER
                if (mode == VpnMode.GAME_FOCUS && !sessionGamePackage.isNullOrBlank()) {
                    putExtra(EXTRA_SESSION_GAME_PACKAGE, sessionGamePackage.trim())
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun clearCache(context: Context) {
            val intent = Intent(context, AegisVpnService::class.java).apply {
                action = ACTION_CLEAR_CACHE
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AegisVpnService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
