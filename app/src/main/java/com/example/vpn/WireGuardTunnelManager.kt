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
 * Exposes real GoBackend.getStatistics(tunnel) (handshake timestamp, Rx/Tx bytes).
 * Never logs PrivateKey or raw .conf contents.
 */
class WireGuardTunnelManager(
    private val context: Context,
    private val stateHolder: VpnStateHolder,
    private val onUnexpectedDrop: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val backend: GoBackend by lazy { GoBackend(context.applicationContext) }
    private val mutex = Mutex()

    private var statsJob: Job? = null
    @Volatile private var activeTunnel: LdpWgTunnel? = null
    @Volatile private var suppressDownCallback = false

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
        ensureKeepAlive25s: Boolean = true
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
                val installedExcluded = filterInstalledPackages(excludedPackages)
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
                val dnsShown = overrideDns ?: parsed.dnsServer
                stateHolder.setWireGuardConnected(endpoint = parsed.endpoint, dnsDisplay = dnsShown)
                startStatsPolling(tunnel)
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (be: BackendException) {
                statsJob?.cancel()
                activeTunnel = null
                val msg = "Lỗi WireGuard (${be.reason}): ${be.localizedMessage ?: "Không thể tạo hầm VPN"}"
                stateHolder.setError(msg)
                Result.failure(be)
            } catch (t: Throwable) {
                statsJob?.cancel()
                activeTunnel = null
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

    private suspend fun disconnectInternal(): Boolean {
        statsJob?.cancel()
        statsJob = null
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
                while (waitedMs < 1000) {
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

    private fun startStatsPolling(tunnel: LdpWgTunnel) {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive && activeTunnel === tunnel) {
                runCatching {
                    val stats = backend.getStatistics(tunnel)
                    var latestHandshake = 0L
                    for (peerKey in stats.peers()) {
                        val peerStats = stats.peer(peerKey) ?: continue
                        if (peerStats.latestHandshakeEpochMillis > latestHandshake) {
                            latestHandshake = peerStats.latestHandshakeEpochMillis
                        }
                    }
                    stateHolder.updateWireGuardStats(
                        latestHandshakeMs = latestHandshake,
                        rxBytes = stats.totalRx(),
                        txBytes = stats.totalTx()
                    )
                }
                delay(2000L)
            }
        }
    }

    private fun filterInstalledPackages(packages: Set<String>): List<String> {
        if (packages.isEmpty()) return emptyList()
        val pm = context.packageManager
        return packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it != context.packageName }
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
}
