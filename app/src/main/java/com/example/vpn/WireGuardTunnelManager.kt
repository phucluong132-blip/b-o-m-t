package com.example.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

/**
 * Official WireGuard GoBackend manager.
 * Unified routing: applies to all apps and excludes only user-selected bypassed apps + LDP VPN itself.
 * Exposes real GoBackend.getStatistics(tunnel) (handshake timestamp, Rx/Tx bytes) + stale warning.
 * Never logs PrivateKey or raw .conf contents.
 */
class WireGuardTunnelManager(
    private val context: Context,
    private val stateHolder: VpnStateHolder,
    private val onUnexpectedDrop: () -> Unit,
    private val onHandshakeAlert: (String) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val backend: GoBackend by lazy { GoBackend(context.applicationContext) }
    private val mutex = Mutex()

    private var statsJob: Job? = null
    private var wgNetMonitor: VpnNetworkMonitor? = null
    @Volatile private var activeTunnel: LdpWgTunnel? = null
    @Volatile private var activeSession: ActiveWgSession? = null
    @Volatile private var lastNetworkKey: String? = null
    @Volatile private var suppressDownCallback = false
    @Volatile private var lastHandshakeAlertMs = 0L
    @Volatile var isUiForeground: Boolean = false
    @Volatile var autoReconnectOnNetworkSwitch: Boolean = true

    private data class ActiveWgSession(
        val rawConfig: String,
        val profileName: String,
        val excludedPackages: Set<String>,
        val forceFilterDns: Boolean,
        val filterDnsProvider: DnsProvider,
        val mtuMode: WgMtuMode,
        val ensureKeepAlive25s: Boolean,
        val profileId: String,
        val endpointHost: String
    )

    val isTunnelRunning: Boolean
        get() {
            val current = activeTunnel ?: return false
            return runCatching { backend.getState(current) == Tunnel.State.UP }.getOrDefault(false)
        }

    suspend fun connect(
        rawConfig: String,
        profileName: String,
        excludedPackages: Set<String>,
        forceFilterDns: Boolean,
        filterDnsProvider: DnsProvider,
        mtuMode: WgMtuMode,
        ensureKeepAlive25s: Boolean = true,
        profileId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val parsed = WireGuardConfigParser.parse(rawConfig, profileName.ifBlank { "WireGuard.conf" })
                    .getOrElse { err ->
                        val msg = err.message ?: "Cấu hình WireGuard không hợp lệ"
                        stateHolder.setError(msg)
                        return@withContext Result.failure(err)
                    }

                val prepareIntent = runCatching { GoBackend.VpnService.prepare(context) }.getOrNull()
                if (prepareIntent != null) {
                    val msg = "Chưa cấp quyền VPN hệ thống."
                    stateHolder.setDisconnected()
                    stateHolder.setError(msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                stateHolder.setConnecting(VpnMode.WIREGUARD, parsed.endpoint)

                val hadPrev = disconnectInternal()
                if (hadPrev) delay(350L)

                val overrideDns = if (forceFilterDns) {
                    "${filterDnsProvider.primaryIp}, ${filterDnsProvider.secondaryIp}"
                } else {
                    null
                }
                val installedExcluded = WireGuardConfigParser.resolveExcludedPackages(
                    selectedPackages = excludedPackages,
                    ownPackageName = context.packageName,
                    isInstalled = ::isPackageInstalled
                )
                val routedText = WireGuardConfigParser.buildRoutedConfig(
                    rawConfig = parsed.rawConfig,
                    excludedPackages = installedExcluded,
                    appPackageName = context.packageName,
                    overrideDns = overrideDns,
                    overrideMtu = mtuMode.mtuValue,
                    ensureKeepAlive25s = ensureKeepAlive25s
                )

                val wgConfig = Config.parse(
                    ByteArrayInputStream(routedText.toByteArray(StandardCharsets.UTF_8))
                )

                val tunnelName = sanitizeTunnelName(profileName)
                lateinit var tunnel: LdpWgTunnel
                tunnel = LdpWgTunnel(tunnelName) { newState ->
                    if (!suppressDownCallback && newState == Tunnel.State.DOWN && activeTunnel === tunnel) {
                        statsJob?.cancel()
                        activeTunnel = null
                        stateHolder.setDisconnected()
                        onUnexpectedDrop()
                    }
                }

                backend.setState(tunnel, Tunnel.State.UP, wgConfig)
                activeTunnel = tunnel
                activeSession = ActiveWgSession(
                    rawConfig = parsed.rawConfig,
                    profileName = profileName,
                    excludedPackages = excludedPackages,
                    forceFilterDns = forceFilterDns,
                    filterDnsProvider = filterDnsProvider,
                    mtuMode = mtuMode,
                    ensureKeepAlive25s = ensureKeepAlive25s,
                    profileId = profileId,
                    endpointHost = parsed.host
                )
                val dnsShown = overrideDns ?: parsed.dnsServer
                val userBypassCount = installedExcluded.count { it != context.packageName }
                stateHolder.setWireGuardConnected(
                    endpoint = parsed.endpoint,
                    dnsDisplay = dnsShown,
                    bypassedCount = userBypassCount,
                    profileId = profileId,
                    profileName = profileName.ifBlank { "WireGuard" }
                )
                lastHandshakeAlertMs = 0L
                startNetworkSwitchWatcher()
                startStatsPolling(tunnel, System.currentTimeMillis(), profileName.ifBlank { "WireGuard" })
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (be: BackendException) {
                statsJob?.cancel()
                activeTunnel = null
                stateHolder.setDisconnected()
                val msg = "Lỗi WireGuard (${be.reason}): ${be.localizedMessage ?: "Không thể tạo hầm VPN"}"
                stateHolder.setError(msg)
                Result.failure(be)
            } catch (t: Throwable) {
                statsJob?.cancel()
                activeTunnel = null
                stateHolder.setDisconnected()
                val msg = t.message ?: "Không thể khởi động WireGuard"
                stateHolder.setError(msg)
                Result.failure(t)
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val hadPrev = disconnectInternal()
            if (hadPrev) delay(250L)
        }
    }

    private fun startNetworkSwitchWatcher() {
        stopNetworkSwitchWatcher()
        wgNetMonitor = VpnNetworkMonitor(
            context = context,
            requireNonVpnRequest = true,
            debounceMs = VpnNetworkMonitor.DEFAULT_DEBOUNCE_MS,
            onNetworkEvent = { net, kind, hasInternet ->
                val newKey = net?.toString()
                val prev = lastNetworkKey
                if (hasInternet && newKey != null && prev != null && newKey != prev) {
                    lastNetworkKey = newKey
                    val session = activeSession
                    if (session != null && autoReconnectOnNetworkSwitch && activeTunnel != null) {
                        stateHolder.recordTechEvent("WG_NET_SWITCH_${kind.name}")
                        if (WireGuardConfigParser.isDomainEndpoint(session.endpointHost)) {
                            runCatching { java.net.InetAddress.getByName(session.endpointHost) }
                        }
                        scope.launch {
                            connect(
                                rawConfig = session.rawConfig,
                                profileName = session.profileName,
                                excludedPackages = session.excludedPackages,
                                forceFilterDns = session.forceFilterDns,
                                filterDnsProvider = session.filterDnsProvider,
                                mtuMode = session.mtuMode,
                                ensureKeepAlive25s = session.ensureKeepAlive25s,
                                profileId = session.profileId
                            )
                        }
                    }
                } else if (newKey != null) {
                    lastNetworkKey = newKey
                }
            }
        ).also { it.start() }
    }

    private fun stopNetworkSwitchWatcher() {
        wgNetMonitor?.stop()
        wgNetMonitor = null
        lastNetworkKey = null
    }

    private suspend fun disconnectInternal(): Boolean {
        stopNetworkSwitchWatcher()
        statsJob?.cancel()
        statsJob = null
        activeSession = null
        val current = activeTunnel
        activeTunnel = null
        if (current != null) {
            suppressDownCallback = true
            try {
                runCatching {
                    if (backend.getState(current) != Tunnel.State.DOWN) {
                        backend.setState(current, Tunnel.State.DOWN, null)
                    }
                }
                var waitedMs = 0
                while (waitedMs < 1500) {
                    val stateNow = runCatching { backend.getState(current) }.getOrDefault(Tunnel.State.DOWN)
                    if (stateNow == Tunnel.State.DOWN) break
                    delay(50L)
                    waitedMs += 50
                }
            } finally {
                suppressDownCallback = false
            }
            return true
        }
        return false
    }

    private fun startStatsPolling(tunnel: LdpWgTunnel, connectedAtMs: Long, profileName: String) {
        statsJob?.cancel()
        statsJob = scope.launch {
            var prevRx = 0L
            var prevTx = 0L
            var prevSampleMs = 0L
            while (isActive && activeTunnel === tunnel) {
                val shouldPollLive = isUiForeground && LdpNotificationHelper.isScreenInteractive(context)
                if (shouldPollLive) {
                    runCatching {
                        val stats = backend.getStatistics(tunnel)
                        var latestHandshake = 0L
                        for (peerKey in stats.peers()) {
                            val peerStats = stats.peer(peerKey) ?: continue
                            if (peerStats.latestHandshakeEpochMillis > latestHandshake) {
                                latestHandshake = peerStats.latestHandshakeEpochMillis
                            }
                        }
                        val now = System.currentTimeMillis()
                        val rx = stats.totalRx().coerceAtLeast(0L)
                        val tx = stats.totalTx().coerceAtLeast(0L)
                        val dtMs = if (prevSampleMs > 0L) (now - prevSampleMs) else 0L
                        val rxSpeed = WireGuardConfigParser.computeSpeedBps(prevRx, rx, dtMs)
                        val txSpeed = WireGuardConfigParser.computeSpeedBps(prevTx, tx, dtMs)
                        prevRx = rx
                        prevTx = tx
                        prevSampleMs = now

                        val warning = shouldWarnHandshake(connectedAtMs, latestHandshake, now)
                        if (warning && LdpNotificationHelper.canSendAlert(lastHandshakeAlertMs, now)) {
                            lastHandshakeAlertMs = now
                            onHandshakeAlert("Hồ sơ $profileName chưa nhận phản hồi handshake quá lâu. Kiểm tra mạng hoặc nhấn Kết nối lại.")
                        }
                        stateHolder.updateWireGuardStats(
                            latestHandshakeMs = latestHandshake,
                            rxBytes = rx,
                            txBytes = tx,
                            handshakeWarning = warning,
                            rxSpeedBps = rxSpeed,
                            txSpeedBps = txSpeed
                        )
                    }
                    delay(2000L)
                } else {
                    prevSampleMs = 0L
                    delay(2500L)
                }
            }
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(pkg, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Throwable) {
        false
    }

    private fun sanitizeTunnelName(name: String): String {
        val cleaned = name.removeSuffix(".conf")
            .replace(Regex("[^a-zA-Z0-9_=+.-]"), "_")
            .trim('_')
            .take(15)
        return cleaned.ifBlank { "ldp_wg0" }
    }

    private class LdpWgTunnel(
        private val tunnelName: String,
        private val callback: (Tunnel.State) -> Unit
    ) : Tunnel {
        override fun getName(): String = tunnelName
        override fun onStateChange(newState: Tunnel.State) = callback(newState)
    }

    companion object {
        const val HANDSHAKE_INITIAL_WARN_MS = 15_000L
        const val HANDSHAKE_STALE_WARN_MS = 180_000L

        fun shouldWarnHandshake(
            connectedAtMs: Long,
            latestHandshakeMs: Long,
            nowMs: Long
        ): Boolean {
            return if (latestHandshakeMs <= 0L) {
                (nowMs - connectedAtMs) >= HANDSHAKE_INITIAL_WARN_MS
            } else {
                (nowMs - latestHandshakeMs) > HANDSHAKE_STALE_WARN_MS
            }
        }
    }
}
