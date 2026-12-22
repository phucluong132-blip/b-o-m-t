package com.example.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.SplitTunnelMode
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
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

class WireGuardTunnelManager(
    private val context: Context,
    private val stateHolder: VpnStateHolder
) {
    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("WireGuardTunnelManager", "Recovered tunnel scope error", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)
    private val backend: GoBackend by lazy { GoBackend(context.applicationContext) }
    private val tunnelMutex = Mutex()

    private var statsJob: Job? = null
    @Volatile
    private var activeTunnel: AegisWgTunnel? = null
    @Volatile
    private var suppressDownCallback: Boolean = false

    val isTunnelRunning: Boolean
        get() {
            val current = activeTunnel ?: return false
            return runCatching {
                backend.getState(current) == Tunnel.State.UP
            }.getOrDefault(false)
        }

    suspend fun connect(
        profile: VpnServerProfile,
        splitMode: SplitTunnelMode,
        splitPackages: List<String>,
        adBlockDnsServers: String? = null,
        isRotation: Boolean = false,
        onConnected: () -> Unit
    ) = withContext(Dispatchers.IO) {
        tunnelMutex.withLock {
            try {
                val prepareIntent = runCatching {
                    GoBackend.VpnService.prepare(context)
                }.getOrElse { throwable ->
                    stateHolder.setError(throwable.message ?: "WireGuard backend unavailable.")
                    return@withContext
                }
                if (prepareIntent != null) {
                    stateHolder.setError("VPN permission is required before starting WireGuard.")
                    return@withContext
                }

                stateHolder.setConnecting(
                    profileName = profile.name,
                    regionLabel = profile.regionLabel,
                    protocol = "WireGuard GoBackend",
                    virtualIp = profile.virtualIp,
                    profileId = profile.id,
                    isLocalDnsOnly = false,
                    isRotatingIp = isRotation
                )

                // Completely tear down any previous WireGuard tunnel before establishing the next one
                val hadPreviousTunnel = disconnectInternal()
                if (hadPreviousTunnel) {
                    // Allow GoBackend$VpnService.stopSelf() / onDestroy() to finish cleaning up
                    delay(450L)
                }

                val installedSplitPackages = filterInstalledPackages(splitPackages)
                val preparedRaw = buildRoutedConfigText(
                    rawConfig = profile.rawConfig,
                    splitMode = splitMode,
                    splitPackages = installedSplitPackages,
                    appPackageName = context.packageName,
                    adBlockDnsServers = adBlockDnsServers
                )
                val wgConfig = Config.parse(
                    ByteArrayInputStream(preparedRaw.toByteArray(StandardCharsets.UTF_8))
                )

                val tunnelName = sanitizeTunnelName(profile.name)
                lateinit var tunnel: AegisWgTunnel
                tunnel = AegisWgTunnel(tunnelName) { newState ->
                    if (!suppressDownCallback && newState == Tunnel.State.DOWN && activeTunnel === tunnel) {
                        statsJob?.cancel()
                        activeTunnel = null
                        stateHolder.setDisconnected()
                        (context.applicationContext as? com.example.AegisApplication)
                            ?.onUnexpectedTunnelDrop("WireGuard")
                    }
                }

                // Note: com.wireguard.android:tunnel prebuilt libwg-go.so attempts an optional UAPI
                // socket mkdir under /data/data/com.wireguard.android which logs permission denied
                // on non-official package IDs, then continues establishing the TUN tunnel normally.
                backend.setState(tunnel, Tunnel.State.UP, wgConfig)
                activeTunnel = tunnel
                val activeDnsDisplay = adBlockDnsServers?.takeIf { it.isNotBlank() }
                    ?: profile.dnsServer.ifBlank { "1.1.1.1" }
                stateHolder.setConnected(activeDnsDisplay)
                startStatsPolling(tunnel)
                onConnected()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: BackendException) {
                statsJob?.cancel()
                activeTunnel = null
                stateHolder.setError("WireGuard ${e.reason}: ${e.localizedMessage ?: e.message.orEmpty()}")
            } catch (t: Throwable) {
                statsJob?.cancel()
                activeTunnel = null
                stateHolder.setError(t.message ?: "WireGuard tunnel error")
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        tunnelMutex.withLock {
            val hadPrevious = disconnectInternal()
            if (hadPrevious) {
                delay(200L)
            }
            stateHolder.setDisconnected()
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

    private fun startStatsPolling(tunnel: AegisWgTunnel) {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive && activeTunnel === tunnel) {
                runCatching {
                    val stats = backend.getStatistics(tunnel)
                    stateHolder.updateTrafficStats(
                        rxBytes = stats.totalRx(),
                        txBytes = stats.totalTx()
                    )
                }
                delay(2000L)
            }
        }
    }

    private fun filterInstalledPackages(packages: List<String>): List<String> {
        if (packages.isEmpty()) return emptyList()
        val pm = context.packageManager
        return packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it != context.packageName }
            .distinct()
            .filter { pkg ->
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                    true
                } catch (_: PackageManager.NameNotFoundException) {
                    false
                } catch (_: Throwable) {
                    false
                }
            }
            .toList()
    }

    private fun sanitizeTunnelName(name: String): String {
        val cleaned = name.replace(Regex("[^a-zA-Z0-9_=+.-]"), "_")
            .trim('_')
            .take(15)
        return cleaned.ifBlank { "aegis_wg0" }
    }

    private class AegisWgTunnel(
        private val tunnelName: String,
        private val stateCallback: (Tunnel.State) -> Unit
    ) : Tunnel {
        override fun getName(): String = tunnelName
        override fun onStateChange(newState: Tunnel.State) {
            stateCallback(newState)
        }
    }

    companion object {
        const val ADGUARD_FILTER_DNS = "94.140.14.14, 94.140.15.15"
        const val MULLVAD_ADBLOCK_DNS = "194.242.2.4, 94.140.14.14"

        fun resolveAdBlockDns(
            adBlockEnabled: Boolean,
            trackerBlockEnabled: Boolean,
            malwareBlockEnabled: Boolean,
            preferredDnsProvider: com.example.data.preferences.DnsProvider,
            gameBoosterEnabled: Boolean = false,
            socialBlockEnabled: Boolean = false,
            gamblingBlockEnabled: Boolean = false,
            customDnsIpv4: String = ""
        ): String? {
            if (preferredDnsProvider == com.example.data.preferences.DnsProvider.CUSTOM &&
                CustomDnsRulesHelper.isValidIpv4(customDnsIpv4)
            ) {
                val customIp = customDnsIpv4.trim()
                return if (gameBoosterEnabled || (!adBlockEnabled && !trackerBlockEnabled &&
                    !malwareBlockEnabled && !socialBlockEnabled && !gamblingBlockEnabled)
                ) {
                    customIp
                } else {
                    "$customIp, 94.140.14.14"
                }
            }
            if (gameBoosterEnabled) {
                return "${preferredDnsProvider.ipAddress}, ${preferredDnsProvider.secondaryIp}"
            }
            if (!adBlockEnabled && !trackerBlockEnabled && !malwareBlockEnabled &&
                !socialBlockEnabled && !gamblingBlockEnabled
            ) {
                return "${com.example.data.preferences.DnsProvider.CLOUDFLARE.ipAddress}, ${com.example.data.preferences.DnsProvider.CLOUDFLARE.secondaryIp}"
            }
            return if (preferredDnsProvider == com.example.data.preferences.DnsProvider.MULLVAD) {
                MULLVAD_ADBLOCK_DNS
            } else {
                ADGUARD_FILTER_DNS
            }
        }

        /**
         * Ensures full traffic routing (0.0.0.0/0) through the WireGuard peer, injects
         * ad/malware-filtering DNS when protection shields are enabled, and applies
         * Split Tunneling application filters configured in the Apps tab.
         */
        internal fun buildRoutedConfigText(
            rawConfig: String,
            splitMode: SplitTunnelMode,
            splitPackages: List<String>,
            appPackageName: String,
            adBlockDnsServers: String? = null
        ): String {
            val outputLines = mutableListOf<String>()
            var currentSection = ""
            var hasAllowedIpsInPeer = false
            var injectedInterfaceDns = false
            val overrideDns = adBlockDnsServers?.trim()?.takeIf { it.isNotBlank() }

            val splitFiltered = splitPackages.filter { it != appPackageName }.distinct()

            for (rawLine in rawConfig.lines()) {
                val trimmed = rawLine.trim()
                if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                    if (currentSection == "interface") {
                        if (overrideDns != null && !injectedInterfaceDns) {
                            outputLines.add("DNS = $overrideDns")
                            injectedInterfaceDns = true
                        }
                        if (splitFiltered.isNotEmpty()) {
                            val key = if (splitMode == SplitTunnelMode.EXCLUDE_SELECTED) {
                                "ExcludedApplications"
                            } else {
                                "IncludedApplications"
                            }
                            outputLines.add("$key = ${splitFiltered.joinToString(", ")}")
                        }
                    }
                    if (currentSection == "peer" && !hasAllowedIpsInPeer) {
                        outputLines.add("AllowedIPs = 0.0.0.0/0, ::/0")
                    }
                    currentSection = trimmed.substring(1, trimmed.length - 1).trim().lowercase()
                    if (currentSection == "peer") {
                        hasAllowedIpsInPeer = false
                    }
                    outputLines.add(rawLine)
                    continue
                }

                val lowerKey = trimmed.substringBefore('=').trim().lowercase()
                if (currentSection == "interface" &&
                    (lowerKey == "excludedapplications" || lowerKey == "includedapplications")
                ) {
                    continue
                }
                if (currentSection == "interface" && lowerKey == "dns" && overrideDns != null) {
                    if (!injectedInterfaceDns) {
                        outputLines.add("DNS = $overrideDns")
                        injectedInterfaceDns = true
                    }
                    continue
                }
                if (currentSection == "peer" && lowerKey == "allowedips") {
                    hasAllowedIpsInPeer = true
                    val existingVal = trimmed.substringAfter('=', "").trim()
                    val updatedVal = if (existingVal.contains("0.0.0.0/0")) {
                        existingVal
                    } else {
                        "0.0.0.0/0"
                    }
                    outputLines.add("AllowedIPs = $updatedVal")
                    continue
                }
                outputLines.add(rawLine)
            }

            if (currentSection == "interface") {
                if (overrideDns != null && !injectedInterfaceDns) {
                    outputLines.add("DNS = $overrideDns")
                }
                if (splitFiltered.isNotEmpty()) {
                    val key = if (splitMode == SplitTunnelMode.EXCLUDE_SELECTED) {
                        "ExcludedApplications"
                    } else {
                        "IncludedApplications"
                    }
                    outputLines.add("$key = ${splitFiltered.joinToString(", ")}")
                }
            }
            if (currentSection == "peer" && !hasAllowedIpsInPeer) {
                outputLines.add("AllowedIPs = 0.0.0.0/0, ::/0")
            }

            return outputLines.joinToString("\n")
        }
    }
}
