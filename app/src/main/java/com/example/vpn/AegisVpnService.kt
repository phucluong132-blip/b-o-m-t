package com.example.vpn

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Network
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.OsConstants
import androidx.core.app.ServiceCompat
import com.example.AegisApplication
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.DnsServerTarget
import com.example.data.preferences.VpnMode
import com.example.system.PrivateDnsAuditHelper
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
 * - START_NOT_STICKY, STOP_FOREGROUND_REMOVE, serialized via [lifecycleMutex].
 * - Unified routing: addDisallowedApplication() ONLY (never addAllowedApplication()).
 * - Phase 1 upgrades: real TTL + Serve-Stale, primary->backup failover, Custom DNS,
 *   Strict Fail-Closed, Wi-Fi/4G auto-profile, Captive Portal detection, CNAME cloaking guard,
 *   SafeSearch dynamic rewrite, Anti DNS Rebinding, Focus Schedules, and daily aggregate stats.
 */
class AegisVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val sessionGeneration = AtomicLong(0L)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var loopJob: Job? = null
    private var autoStopJob: Job? = null
    private var dnsPauseJob: Job? = null
    private var gamePauseJob: Job? = null
    private var networkLostAlertJob: Job? = null
    private var dangerousFlushJob: Job? = null
    private var zeroDnsWatchdogJob: Job? = null
    private val writeLock = Any()
    private val running = AtomicBoolean(false)
    private val dnsCache = DnsRamCache()
    private val dotClient = DnsTransportClient()
    private val failover = DnsFailoverCoordinator()
    private val inflightPrefetches = ConcurrentHashMap.newKeySet<String>()
    private var networkMonitor: VpnNetworkMonitor? = null

    private val dnsPauseTimer = PauseTimerController { SystemClock.elapsedRealtime() }
    private val gameFocusTimer = PauseTimerController { SystemClock.elapsedRealtime() }
    private val gamePauseTimer = PauseTimerController { SystemClock.elapsedRealtime() }
    @Volatile private var savedGameSessionPackage: String? = null
    @Volatile private var savedGameRemainingMin: Int? = null
    private val dangerousPendingCount = AtomicLong(0L)
    private val lastDangerousBatchSentMs = AtomicLong(0L)
    private val lastNetworkLostAlertMs = AtomicLong(0L)
    private val lastCaptiveAlertMs = AtomicLong(0L)
    private val lastStatusNotifUpdateMs = AtomicLong(0L)
    private val privateDnsAlertSentThisSession = AtomicBoolean(false)

    @Volatile private var activeMode: VpnMode = VpnMode.DNS_FILTER
    @Volatile private var activeNetworkKind: NetworkKind = NetworkKind.OTHER
    @Volatile private var lastUnderlyingNetworkKey: String? = null

    private var dohClientInstance: OkHttpClient? = null
    private val dohLock = Any()

    private data class UpstreamResult(
        val bytes: ByteArray,
        val transport: DnsTransport,
        val serverIp: String,
        val serverLabel: String,
        val fromBackup: Boolean = false
    )

    private fun getOrCreateDohClient(): OkHttpClient = synchronized(dohLock) {
        dohClientInstance ?: OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
            .connectTimeout(3000, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .writeTimeout(3500, TimeUnit.MILLISECONDS)
            .callTimeout(3500, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val builtin = DnsProvider.entries.firstOrNull {
                        com.example.data.preferences.CustomDnsStore.matchesDohHost(it.dohUrl, hostname)
                    }
                    if (builtin != null) {
                        return listOf(
                            InetAddress.getByName(builtin.primaryIp),
                            InetAddress.getByName(builtin.secondaryIp)
                        )
                    }
                    val custom = appOrNull()?.customDnsStore?.loadAll()
                        ?.firstOrNull { com.example.data.preferences.CustomDnsStore.matchesDohHost(it.dohUrl, hostname) }
                    if (custom != null) {
                        return listOf(InetAddress.getByName(custom.ipv4))
                    }
                    return Dns.SYSTEM.lookup(hostname)
                }
            })
            .socketFactory(object : SocketFactory() {
                private val delegate = getDefault()
                override fun createSocket(): Socket = delegate.createSocket().also { protect(it) }
                override fun createSocket(host: String?, port: Int): Socket =
                    delegate.createSocket(host, port).also { protect(it) }
                override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                    delegate.createSocket(host, port, localHost, localPort).also { protect(it) }
                override fun createSocket(host: InetAddress?, port: Int): Socket =
                    delegate.createSocket(host, port).also { protect(it) }
                override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                    delegate.createSocket(address, port, localAddress, localPort).also { protect(it) }
            })
            .build()
            .also { dohClientInstance = it }
    }

    private fun evictDohPool(): Unit = synchronized(dohLock) {
        dohClientInstance?.let { runCatching { it.connectionPool.evictAll() } }
    }

    private fun closeDohClient(): Unit = synchronized(dohLock) {
        val client = dohClientInstance ?: return
        runCatching { client.dispatcher.cancelAll() }
        runCatching { client.connectionPool.evictAll() }
        runCatching { client.dispatcher.executorService.shutdown() }
        dohClientInstance = null
    }

    override fun onCreate() {
        super.onCreate()
        LdpNotificationHelper.ensureChannels(this)
        networkMonitor = VpnNetworkMonitor(
            context = this,
            requireNonVpnRequest = true,
            debounceMs = VpnNetworkMonitor.DEFAULT_DEBOUNCE_MS,
            onNetworkEvent = ::handleUnderlyingNetworkEvent,
            onCaptivePortalChanged = ::handleCaptivePortalChanged,
            onNetworkKindChanged = { newKind ->
                activeNetworkKind = newKind
                appOrNull()?.vpnStateHolder?.setNetworkTransportLabel(newKind.labelVi)
            }
        ).also { it.start() }
        appOrNull()?.vpnStateHolder?.setHealthTelemetry(dnsCache.size(), networkMonitor?.isCallbackRegistered == true)
    }

    private fun handleCaptivePortalChanged(detected: Boolean) {
        val app = appOrNull() ?: return
        app.vpnStateHolder.setCaptivePortalDetected(detected)
        if (detected && running.get()) {
            val now = System.currentTimeMillis()
            if (LdpNotificationHelper.canSendAlert(lastCaptiveAlertMs.get(), now)) {
                lastCaptiveAlertMs.set(now)
                LdpNotificationHelper.postAlertNotification(
                    context = this,
                    title = "Wi-Fi yêu cầu đăng nhập web",
                    body = "Phát hiện Captive Portal. Tạm ngắt VPN để đăng nhập xong rồi bật lại.",
                    alertsEnabled = app.latestPreferences.notifAlertsEnabled
                )
            }
        }
    }

    private fun handleUnderlyingNetworkEvent(network: Network?, kind: NetworkKind, hasInternet: Boolean) {
        val app = appOrNull()
        val prevKey = lastUnderlyingNetworkKey
        val newKey = network?.toString()
        val kindChanged = kind != activeNetworkKind
        activeNetworkKind = kind

        if (!hasInternet || network == null) {
            if (running.get()) {
                app?.vpnStateHolder?.setWaitingForNetwork(true)
                scheduleNetworkLostAlert()
            }
            app?.vpnStateHolder?.setNetworkTransportLabel("Mất mạng nền")
            return
        }

        networkLostAlertJob?.cancel()
        networkLostAlertJob = null
        val networkSwitched = (prevKey != null && prevKey != newKey) || kindChanged
        lastUnderlyingNetworkKey = newKey
        app?.vpnStateHolder?.setNetworkTransportLabel(kind.labelVi)
        app?.vpnStateHolder?.setWaitingForNetwork(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1 && running.get()) {
            runCatching { setUnderlyingNetworks(arrayOf(network)) }
        }

        checkPrivateDnsConflict(network, app)

        if (networkSwitched) {
            dnsCache.clear()
            failover.reset()
            evictDohPool()
            dotClient.resetDotConnections()
            app?.vpnStateHolder?.setHealthTelemetry(0, networkMonitor?.isCallbackRegistered == true)
            app?.vpnStateHolder?.recordTechEvent("NET_SWITCH_${kind.name}")
        }
    }

    private fun checkPrivateDnsConflict(underlyingNetwork: Network?, app: AegisApplication?) {
        val snap = PrivateDnsAuditHelper.evaluateStatus(this, underlyingNetwork)
        val conflict = snap.isSupported && snap.systemPrivateDnsActive
        app?.vpnStateHolder?.setPrivateDnsConflict(conflict, snap.systemPrivateDnsHost)
        if (conflict && running.get() && activeMode == VpnMode.DNS_FILTER &&
            privateDnsAlertSentThisSession.compareAndSet(false, true)
        ) {
            val hostNote = snap.systemPrivateDnsHost.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            LdpNotificationHelper.postAlertNotification(
                context = this,
                title = "Phát hiện DNS riêng hệ thống",
                body = "Private DNS$hostNote đang bật và có thể bỏ qua bộ lọc LDP VPN. Chạm để kiểm tra Cài đặt mạng.",
                alertsEnabled = app?.latestPreferences?.notifAlertsEnabled ?: true
            )
        }
    }

    private fun scheduleNetworkLostAlert() {
        if (networkLostAlertJob?.isActive == true) return
        networkLostAlertJob = serviceScope.launch {
            delay(18_000L)
            val app = appOrNull() ?: return@launch
            if (!running.get() || !app.vpnStateHolder.state.value.isWaitingForNetwork) return@launch
            val now = System.currentTimeMillis()
            if (LdpNotificationHelper.canSendAlert(lastNetworkLostAlertMs.get(), now)) {
                lastNetworkLostAlertMs.set(now)
                LdpNotificationHelper.postAlertNotification(
                    context = this@AegisVpnService,
                    title = "Mạng nền gián đoạn",
                    body = "Đã mất kết nối mạng hơn 18 giây. LDP VPN đang chờ mạng khôi phục tự động.",
                    alertsEnabled = app.latestPreferences.notifAlertsEnabled
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_CLEAR_CACHE -> {
                dnsCache.clear()
                evictDohPool()
                dotClient.resetDotConnections()
                appOrNull()?.vpnStateHolder?.setHealthTelemetry(0, networkMonitor?.isCallbackRegistered == true)
                return START_NOT_STICKY
            }
            ACTION_PAUSE_DNS_5M -> { startDnsPause(5); return START_NOT_STICKY }
            ACTION_PAUSE_DNS_15M -> { startDnsPause(15); return START_NOT_STICKY }
            ACTION_PAUSE_DNS_30M -> { startDnsPause(30); return START_NOT_STICKY }
            ACTION_PAUSE_DNS -> {
                startDnsPause(intent.getIntExtra(EXTRA_PAUSE_MINUTES, 15).coerceIn(1, 120))
                return START_NOT_STICKY
            }
            ACTION_RESUME_DNS -> { resumeDnsFromPause(notifyAutoResume = false); return START_NOT_STICKY }
            ACTION_EXTEND_GAME_30M -> { extendGameFocusTimer(30); return START_NOT_STICKY }
            ACTION_PAUSE_GAME_5M -> { startGameFocusPause(5); return START_NOT_STICKY }
            ACTION_RESUME_GAME_NOW -> { resumeGameFocusFromPause(notifyAutoResume = false); return START_NOT_STICKY }
            ACTION_RECONNECT_WG -> {
                appOrNull()?.let { app -> app.appScope.launch { app.reconnectWireGuard() } }
                return START_NOT_STICKY
            }
        }

        if (action == null || action == ACTION_STOP ||
            (action != ACTION_START_DNS_FILTER && action != ACTION_START_GAME_FOCUS)
        ) {
            val gen = sessionGeneration.incrementAndGet()
            stopTunnelLoopOnly()
            closeDohClient()
            dotClient.resetDotConnections()
            dnsCache.clear()
            appOrNull()?.dnsQueryLogBuffer?.clear()
            appOrNull()?.dailyStatsStore?.flush()
            if (action == ACTION_STOP || !running.get()) {
                appOrNull()?.let { app ->
                    app.vpnStateHolder.setWaitingForNetwork(false)
                    app.vpnStateHolder.setHealthTelemetry(0, networkMonitor?.isCallbackRegistered == true)
                    app.vpnStateHolder.setDisconnected()
                    if (action == ACTION_STOP) app.appScope.launch { app.refreshSystemVpnState() }
                }
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            if (gen == sessionGeneration.get()) stopSelf()
            return START_NOT_STICKY
        }

        val requestedMode = if (action == ACTION_START_GAME_FOCUS) VpnMode.GAME_FOCUS else VpnMode.DNS_FILTER
        val sessionGamePackage = intent.getStringExtra(EXTRA_SESSION_GAME_PACKAGE)?.trim()?.takeIf { it.isNotBlank() }
        val overrideDurationMin = intent.getIntExtra(EXTRA_OVERRIDE_GAME_DURATION_MIN, -1).takeIf { it >= 0 }
        val gen = sessionGeneration.incrementAndGet()

        startForegroundCompat(
            LdpNotificationHelper.buildStatusNotification(
                context = this,
                mode = requestedMode,
                title = "LDP VPN • ${requestedMode.labelVi}",
                body = if (requestedMode == VpnMode.GAME_FOCUS) "Đang chuẩn bị chế độ Tập trung Game"
                else "Đang khởi động bộ lọc DNS cục bộ",
                isDnsPaused = false,
                hasGameTimer = false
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
                app.dnsQueryLogBuffer.setMaxEntries(prefs.dnsLogCapacity)
                app.dnsQueryLogBuffer.enabled = prefs.dnsLogEnabled

                stopTunnelLoopOnly()
                if (gen != sessionGeneration.get()) return@withLock
                activeMode = requestedMode

                val started = when (requestedMode) {
                    VpnMode.DNS_FILTER -> startDnsFilterTunnel(app, prefs, gen)
                    VpnMode.GAME_FOCUS -> startGameFocusTunnel(app, prefs, gen, sessionGamePackage, overrideDurationMin)
                    VpnMode.WIREGUARD -> false
                }
                if (!started) rollbackAndStopSelf(notifyDisconnected = false) else app.refreshSystemVpnState()
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        sessionGeneration.incrementAndGet()
        stopTunnelLoopOnly()
        closeDohClient()
        dotClient.resetDotConnections()
        dnsCache.clear()
        appOrNull()?.dnsQueryLogBuffer?.clear()
        appOrNull()?.dailyStatsStore?.flush()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        appOrNull()?.vpnStateHolder?.setWaitingForNetwork(false)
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
        dotClient.resetDotConnections()
        dnsCache.clear()
        appOrNull()?.dnsQueryLogBuffer?.clear()
        appOrNull()?.dailyStatsStore?.flush()
        appOrNull()?.vpnStateHolder?.setWaitingForNetwork(false)
        appOrNull()?.vpnStateHolder?.setHealthTelemetry(0, false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun rollbackAndStopSelf(notifyDisconnected: Boolean) {
        stopTunnelLoopOnly()
        closeDohClient()
        dotClient.resetDotConnections()
        dnsCache.clear()
        appOrNull()?.dnsQueryLogBuffer?.clear()
        if (notifyDisconnected) {
            appOrNull()?.vpnStateHolder?.setWaitingForNetwork(false)
            appOrNull()?.vpnStateHolder?.setDisconnected()
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startDnsFilterTunnel(app: AegisApplication, prefs: AppPreferences, gen: Long): Boolean {
        if (gen != sessionGeneration.get()) return false
        failover.reset()
        val (effectiveProtocol, targets) = failover.resolvePlan(prefs, app.customDnsStore.loadAll(), activeNetworkKind)
        val primary = targets.first()
        app.vpnStateHolder.setConnecting(VpnMode.DNS_FILTER, primary.label)

        val established = try {
            val builder = Builder()
                .setSession("LDP VPN DNS")
                .setMtu(1400)
                .addAddress(DNS_TUN_ADDRESS_IPV4, 32)
            val routeIps = buildDnsFilterRouteIps(
                primaryIp = primary.primaryIp,
                secondaryIp = primary.secondaryIp,
                backupIp = targets.getOrNull(1)?.primaryIp
            )
            for (dnsIp in routeIps) {
                builder.addDnsServer(dnsIp)
                builder.addRoute(dnsIp, 32)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
            builder.allowFamily(OsConstants.AF_INET)
            builder.allowFamily(OsConstants.AF_INET6)
            val excludedList = WireGuardConfigParser.resolveExcludedPackages(
                selectedPackages = prefs.vpnBypassApps,
                ownPackageName = packageName,
                isInstalled = ::isPackageInstalled
            )
            for (pkg in excludedList) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
            builder.establish() to excludedList.count { it != packageName }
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
        privateDnsAlertSentThisSession.set(false)
        dnsPauseTimer.cancel()
        bindCurrentUnderlyingNetworkIfAvailable()

        val initialTransport = when (effectiveProtocol) {
            DnsProtocol.DOH -> DnsTransport.DOH
            DnsProtocol.DOT -> DnsTransport.DOT
            DnsProtocol.UDP -> DnsTransport.UDP_53
        }
        app.vpnStateHolder.setDnsFilterConnected(
            dnsIp = primary.primaryIp,
            dnsLabel = primary.label,
            transport = initialTransport,
            bypassedCount = userBypassCount
        )
        checkPrivateDnsConflict(networkMonitor?.findBestNonVpnNetwork(), app)
        updateStatusNotification(
            mode = VpnMode.DNS_FILTER,
            title = "LDP VPN • ${primary.label}",
            body = when (initialTransport) {
                DnsTransport.DOH -> if (prefs.strictFailClosed) "DoH khóa chặt (không tụt UDP)" else "Lọc DNS mã hóa (DoH)"
                DnsTransport.DOT -> if (prefs.strictFailClosed) "DoT khóa chặt (không tụt UDP)" else "Lọc DNS mã hóa (DoT TLS 853)"
                else -> "Lọc DNS (UDP/53)"
            },
            force = true
        )

        loopJob = serviceScope.launch { runDnsLoop(app, pfd, gen) }
        zeroDnsWatchdogJob?.cancel()
        zeroDnsWatchdogJob = serviceScope.launch {
            delay(ZERO_DNS_WARNING_DELAY_MS)
            if (running.get() && activeMode == VpnMode.DNS_FILTER && gen == sessionGeneration.get()) {
                if (app.vpnStateHolder.state.value.receivedDnsPackets == 0L) {
                    app.vpnStateHolder.setZeroDnsPacketWarning(true)
                    app.vpnStateHolder.recordTechEvent("ZERO_DNS_PACKETS_5S")
                }
            }
        }
        return true
    }

    private fun startDnsPause(minutes: Int) {
        val app = appOrNull() ?: return
        if (!running.get() || activeMode != VpnMode.DNS_FILTER) return
        dnsPauseTimer.startMinutes(minutes)
        dnsCache.clear()
        val initialSec = dnsPauseTimer.remainingSeconds()
        app.vpnStateHolder.setDnsPausedState(paused = true, remainingSec = initialSec)
        updateStatusNotification(
            mode = VpnMode.DNS_FILTER,
            title = "LDP VPN • Đang tạm dừng",
            body = "Đang tạm dừng lọc — còn ${PauseTimerController.formatMmSs(initialSec)}",
            isDnsPaused = true,
            force = true
        )
        dnsPauseJob?.cancel()
        val gen = sessionGeneration.get()
        dnsPauseJob = serviceScope.launch {
            while (isActive && running.get() && gen == sessionGeneration.get() && dnsPauseTimer.isActive) {
                delay(1000L)
                if (!dnsPauseTimer.isActive) break
                val rem = dnsPauseTimer.remainingSeconds()
                app.vpnStateHolder.setDnsPausedState(paused = true, remainingSec = rem)
                if (rem <= 0 || dnsPauseTimer.isExpired()) {
                    resumeDnsFromPause(notifyAutoResume = true)
                    break
                }
                if (LdpNotificationHelper.isScreenInteractive(this@AegisVpnService)) {
                    updateStatusNotification(
                        mode = VpnMode.DNS_FILTER,
                        title = "LDP VPN • Đang tạm dừng",
                        body = "Đang tạm dừng lọc — còn ${PauseTimerController.formatMmSs(rem)}",
                        isDnsPaused = true,
                        force = false
                    )
                }
            }
        }
    }

    private fun resumeDnsFromPause(notifyAutoResume: Boolean) {
        val app = appOrNull() ?: return
        dnsPauseJob?.cancel()
        dnsPauseJob = null
        dnsPauseTimer.cancel()
        dnsCache.clear()
        app.vpnStateHolder.setDnsPausedState(paused = false, remainingSec = null)
        if (!running.get() || activeMode != VpnMode.DNS_FILTER) return
        val prefs = app.latestPreferences
        updateStatusNotification(
            mode = VpnMode.DNS_FILTER,
            title = "LDP VPN • ${prefs.dnsProvider.label}",
            body = "Đã bật lại bộ lọc DNS (${prefs.dnsProtocol.shortLabel})",
            isDnsPaused = false,
            force = true
        )
        if (notifyAutoResume) {
            LdpNotificationHelper.postAlertNotification(
                context = this,
                title = "LDP VPN đã bật lại bộ lọc",
                body = "Thời gian tạm dừng đã hết — bộ lọc DNS đã tự động hoạt động trở lại.",
                alertsEnabled = prefs.notifAlertsEnabled
            )
        }
    }

    private fun extendGameFocusTimer(minutes: Int) {
        val app = appOrNull() ?: return
        if (!running.get() || activeMode != VpnMode.GAME_FOCUS || !gameFocusTimer.isActive) return
        gameFocusTimer.extendMinutes(minutes)
        val rem = gameFocusTimer.remainingSeconds()
        app.vpnStateHolder.setGameFocusRemainingSec(rem)
        updateStatusNotification(
            mode = VpnMode.GAME_FOCUS,
            title = "LDP VPN • Tập trung Game",
            body = "Đã gia hạn +${minutes}p — còn ${PauseTimerController.formatMmSs(rem)}",
            hasGameTimer = true,
            isGamePaused = gamePauseTimer.isActive,
            force = true
        )
    }

    /**
     * Temporarily releases the blocking Game Focus tunnel for [minutes] so background apps
     * can sync/update, keeping the session app list and remaining Game Focus timer intact,
     * then automatically re-locks Game Focus when the pause timer expires.
     */
    private fun startGameFocusPause(minutes: Int) {
        val app = appOrNull() ?: return
        if (!running.get() || activeMode != VpnMode.GAME_FOCUS) return
        if (gamePauseTimer.isActive) return
        val remGameSec = if (gameFocusTimer.isActive) gameFocusTimer.remainingSeconds() else null
        savedGameRemainingMin = remGameSec?.let { ((it + 59) / 60).coerceAtLeast(1) }

        // Close blocking tun0 PFD only (do NOT clear session state / savedGameSessionPackage / foreground service)
        loopJob?.cancel(); loopJob = null
        autoStopJob?.cancel(); autoStopJob = null
        val pfd = vpnInterface
        vpnInterface = null
        runCatching { pfd?.close() }

        gamePauseTimer.startMinutes(minutes)
        val initialSec = gamePauseTimer.remainingSeconds()
        app.vpnStateHolder.setGamePausedState(paused = true, remainingSec = initialSec)
        app.vpnStateHolder.recordTechEvent("GAME_FOCUS_PAUSE_${minutes}M")
        updateStatusNotification(
            mode = VpnMode.GAME_FOCUS,
            title = "LDP VPN • Tạm nghỉ ${minutes}p",
            body = "Đang mở lại mạng nền tạm thời — tự khóa lại sau ${PauseTimerController.formatMmSs(initialSec)}",
            hasGameTimer = savedGameRemainingMin != null,
            isGamePaused = true,
            force = true
        )

        gamePauseJob?.cancel()
        val gen = sessionGeneration.get()
        gamePauseJob = serviceScope.launch {
            while (isActive && running.get() && gen == sessionGeneration.get() && gamePauseTimer.isActive) {
                delay(1000L)
                if (!gamePauseTimer.isActive) break
                val rem = gamePauseTimer.remainingSeconds()
                app.vpnStateHolder.setGamePausedState(paused = true, remainingSec = rem)
                if (rem <= 0 || gamePauseTimer.isExpired()) {
                    resumeGameFocusFromPause(notifyAutoResume = true)
                    break
                }
                if (LdpNotificationHelper.isScreenInteractive(this@AegisVpnService)) {
                    updateStatusNotification(
                        mode = VpnMode.GAME_FOCUS,
                        title = "LDP VPN • Tạm nghỉ",
                        body = "Tự khóa lại Tập trung Game sau ${PauseTimerController.formatMmSs(rem)}",
                        hasGameTimer = savedGameRemainingMin != null,
                        isGamePaused = true,
                        force = false
                    )
                }
            }
        }
    }

    private fun resumeGameFocusFromPause(notifyAutoResume: Boolean) {
        val app = appOrNull() ?: return
        gamePauseJob?.cancel(); gamePauseJob = null
        gamePauseTimer.cancel()
        app.vpnStateHolder.setGamePausedState(paused = false, remainingSec = null)
        if (activeMode != VpnMode.GAME_FOCUS) return
        val resumeMin = savedGameRemainingMin
        val savedPkg = savedGameSessionPackage
        val gen = sessionGeneration.incrementAndGet()
        serviceScope.launch {
            lifecycleMutex.withLock {
                if (gen != sessionGeneration.get()) return@withLock
                val prefs = app.preferencesRepository.getSnapshot()
                val ok = startGameFocusTunnel(app, prefs, gen, savedPkg, resumeMin)
                if (!ok) {
                    rollbackAndStopSelf(notifyDisconnected = true)
                } else if (notifyAutoResume) {
                    LdpNotificationHelper.postAlertNotification(
                        context = this@AegisVpnService,
                        title = "Đã khóa lại Tập trung Game",
                        body = "Hết 5 phút tạm nghỉ — chế độ Tập trung Game đã tự động bật lại.",
                        alertsEnabled = prefs.notifAlertsEnabled
                    )
                }
            }
        }
    }

    private fun startGameFocusTunnel(
        app: AegisApplication,
        prefs: AppPreferences,
        gen: Long,
        sessionGamePackage: String?,
        overrideDurationMin: Int?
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

            var userBypassAdded = 0
            for (pkg in plan.disallowedPackages) {
                val added = runCatching { builder.addDisallowedApplication(pkg) }.isSuccess
                if (added && pkg in plan.userSelectedInstalled) userBypassAdded++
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
        savedGameSessionPackage = sessionGamePackage
        bindCurrentUnderlyingNetworkIfAvailable()

        val effectiveMinutes = overrideDurationMin ?: prefs.effectiveGameFocusMinutes
        val durationSec = if (effectiveMinutes > 0) effectiveMinutes * 60 else null
        app.vpnStateHolder.setGameFocusConnected(plan.userSelectedInstalled.size, durationSec)
        val timerText = if (effectiveMinutes > 0) " • Tự tắt sau ${effectiveMinutes}p" else ""
        updateStatusNotification(
            mode = VpnMode.GAME_FOCUS,
            title = "LDP VPN • Tập trung Game",
            body = "$GAME_FOCUS_ACTIVE_WARNING$timerText",
            hasGameTimer = durationSec != null,
            force = true
        )

        gameFocusTimer.cancel()
        if (durationSec != null) {
            gameFocusTimer.startMinutes(effectiveMinutes)
            autoStopJob = serviceScope.launch {
                while (isActive && running.get() && gen == sessionGeneration.get() && gameFocusTimer.isActive) {
                    delay(5_000L)
                    if (!gameFocusTimer.isActive) break
                    val remaining = gameFocusTimer.remainingSeconds()
                    app.vpnStateHolder.setGameFocusRemainingSec(remaining)
                    if (gameFocusTimer.consumeFiveMinuteWarning()) {
                        LdpNotificationHelper.postAlertNotification(
                            context = this@AegisVpnService,
                            title = "Sắp hết hẹn giờ Tập trung Game",
                            body = "Còn khoảng 5 phút trước khi tự động mở lại mạng cho tất cả ứng dụng.",
                            alertsEnabled = app.latestPreferences.notifAlertsEnabled
                        )
                    }
                    if (remaining <= 0 || gameFocusTimer.isExpired()) {
                        LdpNotificationHelper.postAlertNotification(
                            context = this@AegisVpnService,
                            title = "Đã kết thúc Tập trung Game",
                            body = "Hết thời gian hẹn giờ — mạng đã được mở lại bình thường cho mọi ứng dụng.",
                            alertsEnabled = app.latestPreferences.notifAlertsEnabled
                        )
                        app.stopAllVpn()
                        break
                    }
                }
            }
        }

        loopJob = serviceScope.launch {
            val input = FileInputStream(pfd.fileDescriptor)
            val buffer = ByteArray(4096)
            try {
                while (running.get() && gen == sessionGeneration.get()) {
                    val readLen = input.read(buffer)
                    if (readLen < 0) break
                    if (readLen > 0) {
                        app.vpnStateHolder.recordBackgroundPacketDropped()
                    }
                }
            } catch (t: Throwable) {
                if (running.get() && gen == sessionGeneration.get()) {
                    app.vpnStateHolder.recordTechEvent("GAME_LOOP_ERR")
                    app.vpnStateHolder.setError("Mất kết nối giao diện Tập trung Game: ${t.message ?: "Lỗi đọc tun0"}")
                    rollbackAndStopSelf(notifyDisconnected = false)
                }
            }
        }
        return true
    }

    private fun bindCurrentUnderlyingNetworkIfAvailable() {
        val net = networkMonitor?.findBestNonVpnNetwork()
        val app = appOrNull()
        if (net != null) {
            lastUnderlyingNetworkKey = net.toString()
            app?.vpnStateHolder?.setWaitingForNetwork(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                runCatching { setUnderlyingNetworks(arrayOf(net)) }
            }
        } else {
            app?.vpnStateHolder?.setWaitingForNetwork(true)
        }
    }

    private fun runDnsLoop(app: AegisApplication, pfd: ParcelFileDescriptor, gen: Long) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val readBuf = ByteArray(4096)
        val queryLimiter = kotlinx.coroutines.sync.Semaphore(permits = MAX_CONCURRENT_DNS_QUERIES)

        try {
            while (running.get() && gen == sessionGeneration.get()) {
                val len = input.read(readBuf)
                if (len < 0) break
                if (len == 0) continue

                val rst = DnsPacketProcessor.buildTcpDnsResetPacket(readBuf, len)
                if (rst != null) {
                    writePacket(output, rst, gen)
                    continue
                }

                val query = DnsPacketProcessor.parseUdpDnsQuery(readBuf, len) ?: continue
                app.vpnStateHolder.recordDnsPacketReceived()
                if (!queryLimiter.tryAcquire()) {
                    // Drop excess burst queries cleanly rather than exhausting IO threads
                    continue
                }
                serviceScope.launch {
                    try {
                        handleDnsQuery(app, output, query, gen)
                    } finally {
                        queryLimiter.release()
                    }
                }
            }
        } catch (t: Throwable) {
            if (running.get() && gen == sessionGeneration.get()) {
                app.vpnStateHolder.recordTechEvent("DNS_LOOP_ERR")
                app.vpnStateHolder.setError("Vòng đọc DNS gặp lỗi: ${t.message ?: "Lỗi tun0"}")
                rollbackAndStopSelf(notifyDisconnected = false)
            }
        }
    }

    private fun handleDnsQuery(app: AegisApplication, output: FileOutputStream, query: ParsedDnsQuery, gen: Long) {
        if (!running.get() || gen != sessionGeneration.get()) return
        val prefs = app.latestPreferences
        val startNs = System.nanoTime()

        val isPaused = dnsPauseTimer.isActive && !dnsPauseTimer.isExpired()
        val focusRules = if (isPaused) ActiveFocusRules() else app.focusScheduleStore.evaluateNow()
        val decision = if (isPaused) {
            FilterDecision(BlockCategory.NONE, isCustomAllow = false)
        } else {
            app.domainFilterEngine.evaluateDetailed(
                rawDomain = query.domain,
                extraCategories = focusRules.extraCategories,
                extraBlockedDomains = focusRules.extraBlockedDomains
            )
        }

        if (decision.category != BlockCategory.NONE) {
            app.vpnStateHolder.recordQuery(cacheHit = false)
            app.vpnStateHolder.recordBlocked(decision.category)
            app.dailyStatsStore.recordDns(queriesDelta = 1L, blockedDelta = 1L)
            val blockedResp = DnsPacketProcessor.buildBlockedResponse(query)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, blockedResp), gen)
            val isCustomBlock = decision.category == BlockCategory.CUSTOM
            app.dnsQueryLogBuffer.record(
                domain = query.domain,
                qType = query.qType,
                outcome = if (isCustomBlock) DnsLogOutcome.BLOCKED_CUSTOM else DnsLogOutcome.BLOCKED_FILTER,
                detailVi = if (decision.fromFocusSchedule) "Khung giờ: ${decision.matchedRuleLabel}"
                else if (isCustomBlock) "Tự chặn (NXDOMAIN)"
                else "Chặn lọc: ${decision.matchedRuleLabel}",
                protocolLabel = "LOCAL",
                latencyMs = elapsedMs(startNs)
            )
            if (prefs.notifDangerousAlertsEnabled && LdpNotificationHelper.isEligibleForDangerousAlert(decision.category)) {
                enqueueDangerousBlockAlert(app)
            }
            return
        }

        if (prefs.blockIpv6DnsLeak && DnsPacketProcessor.isIpv6OrHttpsHintQuery(query.qType) &&
            query.qType == DnsPacketProcessor.QTYPE_AAAA
        ) {
            app.vpnStateHolder.recordQuery(cacheHit = true)
            app.dailyStatsStore.recordDns(queriesDelta = 1L, blockedDelta = 0L)
            val noData = DnsPacketProcessor.buildNoDataResponse(query)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, noData), gen)
            app.dnsQueryLogBuffer.record(
                domain = query.domain,
                qType = query.qType,
                outcome = if (decision.isCustomAllow) DnsLogOutcome.ALLOWED_CUSTOM else DnsLogOutcome.ALLOWED,
                detailVi = if (decision.isCustomAllow) "Tự cho phép • AAAA NODATA" else "Chống rò IPv6 (NODATA)",
                protocolLabel = "LOCAL",
                latencyMs = elapsedMs(startNs)
            )
            return
        }

        // Dynamic SafeSearch rewrite (no hardcoded IPs)
        val safeSearchHost = if (!isPaused && prefs.safeSearchEnabled && !decision.isCustomAllow &&
            (query.qType == DnsPacketProcessor.QTYPE_A || query.qType == DnsPacketProcessor.QTYPE_AAAA)
        ) {
            SafeSearchHelper.targetHostFor(query.domain)
        } else null

        if (safeSearchHost != null) {
            val subPayload = DnsPacketProcessor.buildQueryPacket(query.txId, safeSearchHost, query.qType)
            val resolvedSafe = resolveUpstreamPayload(app, prefs, subPayload, query.txId)
            if (resolvedSafe != null) {
                val parsedSafe = DnsPacketProcessor.parseDnsAnswers(resolvedSafe.bytes)
                val synth = DnsPacketProcessor.buildSyntheticAddressResponse(query, parsedSafe.addresses, parsedSafe.minTtlSec)
                app.vpnStateHolder.recordQuery(cacheHit = false)
                app.dailyStatsStore.recordDns(queriesDelta = 1L, blockedDelta = 0L)
                writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, synth), gen)
                app.dnsQueryLogBuffer.record(
                    domain = query.domain,
                    qType = query.qType,
                    outcome = DnsLogOutcome.SAFESEARCH,
                    detailVi = "SafeSearch → $safeSearchHost",
                    protocolLabel = transportShortLabel(resolvedSafe.transport),
                    latencyMs = elapsedMs(startNs)
                )
                return
            }
        }

        // Fresh RAM cache hit
        val freshHit = dnsCache.getFresh(query.domain, query.qType, query.txId)
        if (freshHit != null) {
            app.vpnStateHolder.recordQuery(cacheHit = true)
            app.dailyStatsStore.recordDns(queriesDelta = 1L, blockedDelta = 0L)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, freshHit.response), gen)
            app.dnsQueryLogBuffer.record(
                domain = query.domain,
                qType = query.qType,
                outcome = if (decision.isCustomAllow) DnsLogOutcome.ALLOWED_CUSTOM else DnsLogOutcome.CACHE_HIT,
                detailVi = if (decision.isCustomAllow) "Tự cho phép (Cache)" else "Cache RAM (${freshHit.remainingTtlSec}s)",
                protocolLabel = "RAM",
                latencyMs = elapsedMs(startNs)
            )
            if (freshHit.needsPrefetch) schedulePrefetch(prefs, query, gen)
            return
        }

        app.vpnStateHolder.recordQuery(cacheHit = false)
        app.dailyStatsStore.recordDns(queriesDelta = 1L, blockedDelta = 0L)
        val resolved = resolveUpstreamPayload(app, prefs, query.dnsPayload, query.txId)
        if (resolved != null) {
            // Inspect CNAME chain & DNS Rebinding when not paused
            if (!isPaused) {
                val answers = DnsPacketProcessor.parseDnsAnswers(resolved.bytes)
                val cnameHit = app.domainFilterEngine.evaluateCnameChain(
                    cnameChain = answers.cnameChain,
                    originalDomainAllowlisted = decision.isCustomAllow,
                    extraCategories = focusRules.extraCategories,
                    extraBlockedDomains = focusRules.extraBlockedDomains
                )
                if (cnameHit != null) {
                    app.vpnStateHolder.recordBlocked(cnameHit.second.category)
                    app.dailyStatsStore.recordDns(queriesDelta = 0L, blockedDelta = 1L)
                    val nx = DnsPacketProcessor.buildNxDomainResponse(query)
                    writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, nx), gen)
                    app.dnsQueryLogBuffer.record(
                        domain = query.domain,
                        qType = query.qType,
                        outcome = DnsLogOutcome.BLOCKED_CNAME,
                        detailVi = "CNAME: ${cnameHit.first}",
                        protocolLabel = transportShortLabel(resolved.transport),
                        latencyMs = elapsedMs(startNs)
                    )
                    return
                }
                if (prefs.antiRebindingEnabled) {
                    val badIp = DnsRebindingGuard.detectRebinding(
                        domain = query.domain,
                        addresses = answers.addresses,
                        isAllowlisted = decision.isCustomAllow
                    )
                    if (badIp != null) {
                        app.vpnStateHolder.recordBlocked(BlockCategory.PHISHING_MALWARE)
                        app.dailyStatsStore.recordDns(queriesDelta = 0L, blockedDelta = 1L)
                        val nx = DnsPacketProcessor.buildNxDomainResponse(query)
                        writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, nx), gen)
                        app.dnsQueryLogBuffer.record(
                            domain = query.domain,
                            qType = query.qType,
                            outcome = DnsLogOutcome.BLOCKED_REBINDING,
                            detailVi = "Rebinding ($badIp)",
                            protocolLabel = transportShortLabel(resolved.transport),
                            latencyMs = elapsedMs(startNs)
                        )
                        return
                    }
                }
            }

            dnsCache.put(query.domain, query.qType, resolved.bytes, resolved.serverLabel)
            app.vpnStateHolder.setHealthTelemetry(dnsCache.size(), networkMonitor?.isCallbackRegistered == true)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, resolved.bytes), gen)
            app.dnsQueryLogBuffer.record(
                domain = query.domain,
                qType = query.qType,
                outcome = if (decision.isCustomAllow) DnsLogOutcome.ALLOWED_CUSTOM else DnsLogOutcome.ALLOWED,
                detailVi = if (resolved.fromBackup) "Dự phòng: ${resolved.serverLabel}"
                else if (decision.isCustomAllow) "Tự cho phép → ${resolved.serverLabel}"
                else resolved.serverLabel,
                protocolLabel = transportShortLabel(resolved.transport),
                latencyMs = elapsedMs(startNs)
            )
            return
        }

        // RFC 8767 Serve-Stale fallback on slow/timeout upstream
        val stale = dnsCache.getStaleOnly(query.domain, query.qType, query.txId)
        if (stale != null) {
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, stale.response), gen)
            app.dnsQueryLogBuffer.record(
                domain = query.domain,
                qType = query.qType,
                outcome = DnsLogOutcome.CACHE_STALE,
                detailVi = "Cache (stale)",
                protocolLabel = "RAM",
                latencyMs = elapsedMs(startNs)
            )
            schedulePrefetch(prefs, query, gen)
            return
        }

        if (query.qType == QTYPE_AAAA) {
            val noData = DnsPacketProcessor.buildNoDataResponse(query)
            writePacket(output, DnsPacketProcessor.buildUdpResponsePacket(query, noData), gen)
        }
    }

    private fun enqueueDangerousBlockAlert(app: AegisApplication) {
        val count = dangerousPendingCount.incrementAndGet()
        val now = System.currentTimeMillis()
        val last = lastDangerousBatchSentMs.get()
        if ((now - last) >= LdpNotificationHelper.DANGEROUS_BATCH_WINDOW_MS) {
            if (lastDangerousBatchSentMs.compareAndSet(last, now)) {
                val batched = dangerousPendingCount.getAndSet(0L).toInt()
                LdpNotificationHelper.postDangerousBatchNotification(
                    context = this,
                    blockedCount = batched,
                    dangerousAlertsEnabled = app.latestPreferences.notifDangerousAlertsEnabled
                )
            }
        } else if (count >= 1L && dangerousFlushJob?.isActive != true) {
            val waitMs = (LdpNotificationHelper.DANGEROUS_BATCH_WINDOW_MS - (now - last)).coerceAtLeast(1000L)
            dangerousFlushJob = serviceScope.launch {
                delay(waitMs)
                if (!running.get()) return@launch
                val pending = dangerousPendingCount.getAndSet(0L).toInt()
                if (pending > 0) {
                    lastDangerousBatchSentMs.set(System.currentTimeMillis())
                    LdpNotificationHelper.postDangerousBatchNotification(
                        context = this@AegisVpnService,
                        blockedCount = pending,
                        dangerousAlertsEnabled = app.latestPreferences.notifDangerousAlertsEnabled
                    )
                }
            }
        }
    }

    private fun schedulePrefetch(prefs: AppPreferences, query: ParsedDnsQuery, gen: Long) {
        val key = "${query.domain}|${query.qType}"
        if (!inflightPrefetches.add(key)) return
        serviceScope.launch {
            try {
                val app = appOrNull() ?: return@launch
                if (!running.get() || gen != sessionGeneration.get()) return@launch
                val refreshed = resolveUpstreamPayload(app, prefs, query.dnsPayload, query.txId)
                if (refreshed != null && gen == sessionGeneration.get()) {
                    dnsCache.put(query.domain, query.qType, refreshed.bytes, refreshed.serverLabel)
                }
            } finally {
                inflightPrefetches.remove(key)
            }
        }
    }

    private fun resolveUpstreamPayload(
        app: AegisApplication,
        prefs: AppPreferences,
        dnsPayload: ByteArray,
        txId: Int
    ): UpstreamResult? {
        val customEntries = app.customDnsStore.loadAll()
        val (effectiveProtocol, targets) = failover.resolvePlan(prefs, customEntries, activeNetworkKind)

        // Try encrypted protocol across Primary -> Backup targets first
        if (effectiveProtocol == DnsProtocol.DOH || effectiveProtocol == DnsProtocol.DOT) {
            for ((idx, target) in targets.withIndex()) {
                val reply = if (effectiveProtocol == DnsProtocol.DOH) {
                    if (target.dohUrl.startsWith("https://")) resolveViaDoh(target, dnsPayload, txId) else null
                } else {
                    if (target.dotHost.isNotBlank()) {
                        dotClient.queryDot(
                            serverIp = target.primaryIp,
                            dotHost = target.dotHost,
                            dnsPayload = dnsPayload,
                            expectedTxId = txId,
                            protectSocket = { sock -> protect(sock) },
                            timeoutMs = DnsTransportClient.TRANSPORT_TIMEOUT_MS
                        )
                    } else null
                }
                if (reply != null) {
                    if (idx == 0) failover.recordPrimarySuccess() else failover.recordPrimaryFailure()
                    val transport = if (effectiveProtocol == DnsProtocol.DOH) DnsTransport.DOH else DnsTransport.DOT
                    app.vpnStateHolder.updateDnsRuntime(
                        dnsIp = target.primaryIp,
                        dnsLabel = target.label,
                        transport = transport,
                        failoverActive = idx > 0
                    )
                    return UpstreamResult(reply, transport, target.primaryIp, target.label, fromBackup = idx > 0)
                } else if (idx == 0) {
                    failover.recordPrimaryFailure()
                }
            }

            // Strict Fail-Closed: NEVER fall back to unencrypted UDP/53 when locked!
            if (!DnsFailoverCoordinator.allowPlainUdpFallback(effectiveProtocol, prefs.strictFailClosed)) {
                app.vpnStateHolder.setStrictFailClosedBlocked(true)
                return null
            }
        }

        // Plaintext UDP/53 (only race within selected targets — never leak to unfiltered 8.8.8.8/1.1.1.1!)
        val candidates = LinkedHashSet<String>()
        for (t in targets) {
            candidates.add(t.primaryIp)
            candidates.add(t.secondaryIp)
        }

        val winner = FastDnsProbe.resolveUdpWithRace(
            dnsPayload = dnsPayload,
            expectedTxId = txId,
            candidates = candidates.toList(),
            networkKind = activeNetworkKind,
            protectSocket = { sock -> protect(sock) },
            timeoutMs = 1500
        ) ?: return null

        val (serverIp, udpReply) = winner
        val matchedLabel = targets.firstOrNull { it.primaryIp == serverIp || it.secondaryIp == serverIp }?.label
            ?: DnsProvider.entries.firstOrNull { it.primaryIp == serverIp || it.secondaryIp == serverIp }?.label
            ?: serverIp
        val isBackup = targets.size > 1 && serverIp == targets[1].primaryIp

        if (DnsPacketProcessor.isTruncatedResponse(udpReply)) {
            val tcpReply = dotClient.queryTcp53(
                serverIp = serverIp,
                dnsPayload = dnsPayload,
                expectedTxId = txId,
                protectSocket = { sock -> protect(sock) },
                timeoutMs = DnsTransportClient.TRANSPORT_TIMEOUT_MS
            )
            if (tcpReply != null) {
                app.vpnStateHolder.updateDnsRuntime(serverIp, matchedLabel, DnsTransport.TCP_53, failoverActive = isBackup)
                return UpstreamResult(tcpReply, DnsTransport.TCP_53, serverIp, matchedLabel, fromBackup = isBackup)
            }
        }

        app.vpnStateHolder.updateDnsRuntime(serverIp, matchedLabel, DnsTransport.UDP_53, failoverActive = isBackup)
        return UpstreamResult(udpReply, DnsTransport.UDP_53, serverIp, matchedLabel, fromBackup = isBackup)
    }

    private fun resolveViaDoh(target: DnsServerTarget, dnsPayload: ByteArray, expectedTxId: Int): ByteArray? {
        return try {
            val req = Request.Builder()
                .url(target.dohUrl)
                .header("Accept", "application/dns-message")
                .post(dnsPayload.toRequestBody(DOH_MEDIA_TYPE))
                .build()
            getOrCreateDohClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (!DnsPacketProcessor.isValidDnsResponse(bytes, expectedTxId, bytes.size)) return null
                bytes
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun transportShortLabel(transport: DnsTransport): String = when (transport) {
        DnsTransport.DOH -> "DoH"
        DnsTransport.DOT -> "DoT"
        DnsTransport.UDP_53 -> "UDP"
        DnsTransport.TCP_53 -> "TCP"
        DnsTransport.NONE -> "-"
    }

    private fun elapsedMs(startNs: Long): Int =
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(0)

    private fun writePacket(output: FileOutputStream, packet: ByteArray, gen: Long) {
        synchronized(writeLock) {
            if (!running.get() || gen != sessionGeneration.get()) return
            runCatching { output.write(packet) }
        }
    }

    private fun stopTunnelLoopOnly() {
        running.set(false)
        autoStopJob?.cancel(); autoStopJob = null
        dnsPauseJob?.cancel(); dnsPauseJob = null
        gamePauseJob?.cancel(); gamePauseJob = null
        dnsPauseTimer.cancel()
        gameFocusTimer.cancel()
        gamePauseTimer.cancel()
        savedGameSessionPackage = null
        savedGameRemainingMin = null
        networkLostAlertJob?.cancel(); networkLostAlertJob = null
        dangerousFlushJob?.cancel(); dangerousFlushJob = null
        zeroDnsWatchdogJob?.cancel(); zeroDnsWatchdogJob = null
        dangerousPendingCount.set(0L)
        privateDnsAlertSentThisSession.set(false)
        appOrNull()?.vpnStateHolder?.setDnsPausedState(false, null)
        appOrNull()?.vpnStateHolder?.setGamePausedState(false, null)
        appOrNull()?.vpnStateHolder?.setZeroDnsPacketWarning(false)
        loopJob?.cancel(); loopJob = null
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
    } catch (_: Throwable) {
        false
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(LdpNotificationHelper.NOTIFICATION_ID_STATUS, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(LdpNotificationHelper.NOTIFICATION_ID_STATUS, notification)
        }
    }

    private fun updateStatusNotification(
        mode: VpnMode,
        title: String,
        body: String,
        isDnsPaused: Boolean = false,
        hasGameTimer: Boolean = false,
        isGamePaused: Boolean = false,
        force: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val last = lastStatusNotifUpdateMs.get()
        if (!force && (now - last) < LdpNotificationHelper.STATUS_THROTTLE_MS) return
        lastStatusNotifUpdateMs.set(now)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val prefs = appOrNull()?.latestPreferences
        val displayBody = if (prefs?.notifShowLiveStats == false && !isDnsPaused && !isGamePaused) "Đang bảo vệ thiết bị" else body
        val notif = LdpNotificationHelper.buildStatusNotification(
            context = this,
            mode = mode,
            title = title,
            body = displayBody,
            isDnsPaused = isDnsPaused,
            hasGameTimer = hasGameTimer,
            isGamePaused = isGamePaused
        )
        runCatching { nm.notify(LdpNotificationHelper.NOTIFICATION_ID_STATUS, notif) }
    }

    private fun appOrNull(): AegisApplication? = application as? AegisApplication

    companion object {
        const val ACTION_START_DNS_FILTER = "com.example.vpn.ACTION_START_DNS_FILTER"
        const val ACTION_START_GAME_FOCUS = "com.example.vpn.ACTION_START_GAME_FOCUS"
        const val ACTION_CLEAR_CACHE = "com.example.vpn.ACTION_CLEAR_CACHE"
        const val ACTION_PAUSE_DNS = "com.example.vpn.ACTION_PAUSE_DNS"
        const val ACTION_PAUSE_DNS_5M = "com.example.vpn.ACTION_PAUSE_DNS_5M"
        const val ACTION_PAUSE_DNS_15M = "com.example.vpn.ACTION_PAUSE_DNS_15M"
        const val ACTION_PAUSE_DNS_30M = "com.example.vpn.ACTION_PAUSE_DNS_30M"
        const val ACTION_RESUME_DNS = "com.example.vpn.ACTION_RESUME_DNS"
        const val ACTION_EXTEND_GAME_30M = "com.example.vpn.ACTION_EXTEND_GAME_30M"
        const val ACTION_PAUSE_GAME_5M = "com.example.vpn.ACTION_PAUSE_GAME_5M"
        const val ACTION_RESUME_GAME_NOW = "com.example.vpn.ACTION_RESUME_GAME_NOW"
        const val ACTION_RECONNECT_WG = "com.example.vpn.ACTION_RECONNECT_WG"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        const val EXTRA_SESSION_GAME_PACKAGE = "extra_session_game_package"
        const val EXTRA_PAUSE_MINUTES = "extra_pause_minutes"
        const val EXTRA_OVERRIDE_GAME_DURATION_MIN = "extra_override_game_duration_min"
        const val GAME_FOCUS_EMPTY_ERROR =
            "Hãy chọn ít nhất 1 game/ứng dụng để bỏ qua trước khi bật Tập trung Game (tránh mất mạng toàn máy)"
        const val GAME_FOCUS_ACTIVE_WARNING =
            "Đang chặn mạng tất cả ứng dụng khác — chỉ các ứng dụng đã bỏ qua được truy cập internet"
        const val DNS_TUN_ADDRESS_IPV4 = "10.0.0.2"
        const val ZERO_DNS_WARNING_DELAY_MS = 5_000L
        const val ZERO_DNS_WARNING_TEXT =
            "Chưa nhận được gói DNS nào — hãy tắt Private DNS (DNS riêng) trong Cài đặt Android và tắt Secure DNS trong Chrome."
        private const val QTYPE_AAAA = 28
        private const val MAX_CONCURRENT_DNS_QUERIES = 32
        private val DOH_MEDIA_TYPE = "application/dns-message".toMediaType()

        /** Returns the /32 IPv4 DNS server IPs routed into tun0 in DNS_FILTER mode. */
        fun buildDnsFilterRouteIps(
            primaryIp: String,
            secondaryIp: String? = null,
            backupIp: String? = null
        ): List<String> {
            val out = LinkedHashSet<String>()
            val p = primaryIp.trim()
            if (p.isNotBlank() && p.contains('.')) out.add(p)
            val s = secondaryIp?.trim().orEmpty()
            if (s.isNotBlank() && s.contains('.') && s != p) out.add(s)
            val b = backupIp?.trim().orEmpty()
            if (b.isNotBlank() && b.contains('.')) out.add(b)
            if (out.isEmpty()) out.add("94.140.14.14")
            return out.toList()
        }

        /** Returns full-device routes used by GAME_FOCUS so background TCP/UDP is dropped in tun0. */
        fun buildGameFocusRoutes(): List<Pair<String, Int>> = listOf(
            "0.0.0.0" to 0,
            "::" to 0
        )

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
            sessionGamePackage?.trim()?.takeIf { it.isNotBlank() }?.let { candidateUserAndGame.add(it) }
            val userSelectedInstalled = candidateUserAndGame
                .filter { it != cleanOwn && it !in essentialPackages && isInstalled(it) }
            if (userSelectedInstalled.isEmpty()) {
                return GameFocusBypassPlan(emptyList(), emptyList(), false, GAME_FOCUS_EMPTY_ERROR)
            }
            val disallowed = LinkedHashSet<String>()
            if (cleanOwn.isNotBlank()) disallowed.add(cleanOwn)
            for (sysPkg in essentialPackages) if (isInstalled(sysPkg)) disallowed.add(sysPkg)
            disallowed.addAll(userSelectedInstalled)
            return GameFocusBypassPlan(userSelectedInstalled, disallowed.toList(), true, null)
        }

        fun collectProtectedSystemPackages(context: Context): Set<String> = BASE_ESSENTIAL_PACKAGES + context.packageName

        fun startMode(
            context: Context,
            mode: VpnMode,
            sessionGamePackage: String? = null,
            overrideGameDurationMin: Int? = null
        ) {
            val intent = Intent(context, AegisVpnService::class.java).apply {
                action = if (mode == VpnMode.GAME_FOCUS) ACTION_START_GAME_FOCUS else ACTION_START_DNS_FILTER
                if (mode == VpnMode.GAME_FOCUS && !sessionGamePackage.isNullOrBlank()) {
                    putExtra(EXTRA_SESSION_GAME_PACKAGE, sessionGamePackage.trim())
                }
                if (mode == VpnMode.GAME_FOCUS && overrideGameDurationMin != null) {
                    putExtra(EXTRA_OVERRIDE_GAME_DURATION_MIN, overrideGameDurationMin)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun pauseDns(context: Context, minutes: Int) {
            val intent = Intent(context, AegisVpnService::class.java).apply {
                action = when (minutes) {
                    5 -> ACTION_PAUSE_DNS_5M
                    15 -> ACTION_PAUSE_DNS_15M
                    30 -> ACTION_PAUSE_DNS_30M
                    else -> ACTION_PAUSE_DNS
                }
                putExtra(EXTRA_PAUSE_MINUTES, minutes)
            }
            runCatching { context.startService(intent) }
        }

        fun resumeDns(context: Context) {
            runCatching { context.startService(Intent(context, AegisVpnService::class.java).apply { action = ACTION_RESUME_DNS }) }
        }

        fun extendGameFocus30m(context: Context) {
            runCatching { context.startService(Intent(context, AegisVpnService::class.java).apply { action = ACTION_EXTEND_GAME_30M }) }
        }

        fun pauseGameFocus5m(context: Context) {
            runCatching { context.startService(Intent(context, AegisVpnService::class.java).apply { action = ACTION_PAUSE_GAME_5M }) }
        }

        fun resumeGameFocusNow(context: Context) {
            runCatching { context.startService(Intent(context, AegisVpnService::class.java).apply { action = ACTION_RESUME_GAME_NOW }) }
        }

        fun clearCache(context: Context) {
            runCatching { context.startService(Intent(context, AegisVpnService::class.java).apply { action = ACTION_CLEAR_CACHE }) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, AegisVpnService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}
