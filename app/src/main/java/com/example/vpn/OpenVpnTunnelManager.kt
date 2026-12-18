package com.example.vpn

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.util.Log
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.SplitTunnelMode
import com.tim.basevpn.vpn.api.CommandResult
import com.tim.basevpn.vpn.api.DisconnectReason
import com.tim.basevpn.vpn.api.VpnConfig
import com.tim.basevpn.vpn.api.VpnLogger
import com.tim.basevpn.vpn.api.VpnStateHolder as LibVpnStateHolder
import com.tim.basevpn.vpn.api.VpnStateObservers
import com.tim.basevpn.vpn.api.VpnUiState
import com.tim.openvpn.OpenVpnProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object OpenVpnSplitTunnelStore {
    private const val FILE_NAME = "ovpn_disallowed_pkgs.txt"

    fun writeDisallowedPackages(context: Context, packages: Set<String>) {
        runCatching {
            val target = File(context.filesDir, FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(packages.sorted().joinToString("\n"))
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun readDisallowedPackages(context: Context): Set<String> {
        return runCatching {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return emptySet()
            file.readLines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())
    }
}

class OpenVpnTunnelManager(
    private val context: Context,
    private val stateHolder: VpnStateHolder
) {
    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("OpenVpnTunnelManager", "Recovered OpenVPN scope error", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)
    private val opMutex = Mutex()
    private val logger = VpnLogger.androidLogcat("AegisOpenVPN")

    @Volatile
    private var libStateHolder: LibVpnStateHolder? = null
    private var stateSubscription: VpnStateObservers.Subscription? = null
    private var timeoutJob: Job? = null

    @Volatile
    private var activeProfileId: Long? = null
    @Volatile
    private var activeDnsDisplay: String = "94.140.14.14"
    @Volatile
    private var pendingConnectedCallback: (() -> Unit)? = null
    @Volatile
    private var suppressDisconnectSync: Boolean = false
    @Volatile
    private var wasConnectedSuccessfully: Boolean = false

    val isTunnelRunning: Boolean
        get() {
            val uiState = runCatching { libStateHolder?.currentState() }.getOrNull()
            return uiState is VpnUiState.Connected || uiState is VpnUiState.Connecting
        }

    private suspend fun ensureHolder(): LibVpnStateHolder {
        libStateHolder?.let { return it }
        val created = LibVpnStateHolder.createForDescriptorAsync(
            context.applicationContext,
            OpenVpnProtocol.descriptor,
            logger
        )
        libStateHolder = created
        attachObserver(created)
        return created
    }

    private fun attachObserver(holder: LibVpnStateHolder) {
        stateSubscription?.cancel()
        stateSubscription = VpnStateObservers.observe(
            holder,
            scope,
            object : VpnStateObservers.UiStateObserver {
                override fun onState(state: VpnUiState) {
                    if (suppressDisconnectSync && state !is VpnUiState.Connected) {
                        return
                    }
                    when (state) {
                        is VpnUiState.Connecting -> Unit
                        is VpnUiState.Connected -> {
                            if (activeProfileId != null) {
                                timeoutJob?.cancel()
                                wasConnectedSuccessfully = true
                                stateHolder.setConnected(activeDnsDisplay)
                                val cb = pendingConnectedCallback
                                pendingConnectedCallback = null
                                cb?.invoke()
                            }
                        }
                        is VpnUiState.Disconnected -> {
                            if (activeProfileId != null) {
                                timeoutJob?.cancel()
                                pendingConnectedCallback = null
                                val reason = state.reason
                                val hadConnected = wasConnectedSuccessfully
                                wasConnectedSuccessfully = false
                                activeProfileId = null
                                if (reason == DisconnectReason.ConnectionFailed) {
                                    stateHolder.setError("OpenVPN connection failed. Verify server, credentials, or network.")
                                } else {
                                    stateHolder.setDisconnected()
                                }
                                if (hadConnected) {
                                    (context.applicationContext as? com.example.AegisApplication)
                                        ?.onUnexpectedTunnelDrop("OpenVPN")
                                }
                            }
                        }
                        is VpnUiState.ServiceUnavailable -> {
                            if (activeProfileId != null) {
                                timeoutJob?.cancel()
                                pendingConnectedCallback = null
                                val hadConnected = wasConnectedSuccessfully
                                wasConnectedSuccessfully = false
                                activeProfileId = null
                                stateHolder.setError("OpenVPN service unavailable (${state.reason}).")
                                if (hadConnected) {
                                    (context.applicationContext as? com.example.AegisApplication)
                                        ?.onUnexpectedTunnelDrop("OpenVPN")
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }
        )
    }

    suspend fun connect(
        profile: VpnServerProfile,
        splitMode: SplitTunnelMode,
        splitPackages: List<String>,
        adBlockDnsServers: String? = null,
        isRotation: Boolean = false,
        onConnected: () -> Unit
    ) = withContext(Dispatchers.IO) {
        opMutex.withLock {
            try {
                val prepareIntent = runCatching { VpnService.prepare(context) }.getOrNull()
                if (prepareIntent != null) {
                    stateHolder.setError("VPN permission is required before starting OpenVPN.")
                    return@withContext
                }

                stateHolder.setConnecting(
                    profileName = profile.name,
                    regionLabel = profile.regionLabel,
                    protocol = "OpenVPN (libovpn3)",
                    virtualIp = profile.virtualIp,
                    profileId = profile.id,
                    isLocalDnsOnly = false,
                    isRotatingIp = isRotation
                )

                disconnectInternal()

                // Persist disallowed packages so the :openvpn process applies split-tunneling
                val disallowedPackages = resolveDisallowedPackages(splitMode, splitPackages)
                OpenVpnSplitTunnelStore.writeDisallowedPackages(context, disallowedPackages)

                val runtimeConfig = OpenVpnConfigParser.buildRuntimeConfig(
                    rawConfig = profile.rawConfig,
                    username = profile.authUsername,
                    password = profile.authPassword,
                    adBlockDnsServers = adBlockDnsServers
                )

                activeDnsDisplay = adBlockDnsServers?.takeIf { it.isNotBlank() }
                    ?: profile.dnsServer.ifBlank { "1.1.1.1" }
                activeProfileId = profile.id
                pendingConnectedCallback = onConnected
                wasConnectedSuccessfully = false

                val holder = ensureHolder()
                suppressDisconnectSync = false

                startConnectionTimeout(profile.id)

                when (val result = holder.connect(VpnConfig(runtimeConfig))) {
                    is CommandResult.Accepted -> {
                        // State observer handles transition to CONNECTED when OpenVPN3 establishes TUN
                        if (holder.currentState() is VpnUiState.Connected) {
                            timeoutJob?.cancel()
                            stateHolder.setConnected(activeDnsDisplay)
                            val cb = pendingConnectedCallback
                            pendingConnectedCallback = null
                            cb?.invoke()
                        }
                    }
                    is CommandResult.Rejected -> {
                        timeoutJob?.cancel()
                        pendingConnectedCallback = null
                        activeProfileId = null
                        stateHolder.setError(
                            result.detail?.toString()?.takeIf { it.isNotBlank() }
                                ?: "OpenVPN rejected connection (${result.reason})."
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                timeoutJob?.cancel()
                pendingConnectedCallback = null
                activeProfileId = null
                Log.e("OpenVpnTunnelManager", "OpenVPN connect error", t)
                stateHolder.setError(t.localizedMessage ?: t.message ?: "OpenVPN connection error.")
            }
        }
    }

    private fun startConnectionTimeout(expectedProfileId: Long) {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(25_000L)
            if (activeProfileId == expectedProfileId &&
                libStateHolder?.currentState() !is VpnUiState.Connected
            ) {
                pendingConnectedCallback = null
                activeProfileId = null
                runCatching { libStateHolder?.disconnect() }
                stateHolder.setError("OpenVPN connection timed out (25s). Check server host, port, or credentials.")
            }
        }
    }

    suspend fun disconnect(): Boolean = withContext(Dispatchers.IO) {
        opMutex.withLock {
            disconnectInternal()
        }
    }

    private suspend fun disconnectInternal(): Boolean {
        timeoutJob?.cancel()
        timeoutJob = null
        pendingConnectedCallback = null
        val wasActive = activeProfileId != null || isTunnelRunning
        wasConnectedSuccessfully = false
        activeProfileId = null
        val holder = libStateHolder ?: return false
        return try {
            suppressDisconnectSync = true
            val current = holder.currentState()
            if (current is VpnUiState.Connected ||
                current is VpnUiState.Connecting ||
                current is VpnUiState.Disconnecting
            ) {
                holder.disconnect()
                var waitedMs = 0
                while (waitedMs < 1500) {
                    val stateNow = runCatching { holder.currentState() }.getOrNull()
                    if (stateNow is VpnUiState.Disconnected || stateNow is VpnUiState.ServiceUnavailable) {
                        break
                    }
                    delay(50L)
                    waitedMs += 50
                }
                delay(150L)
            }
            wasActive
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("OpenVpnTunnelManager", "Error stopping OpenVPN tunnel", t)
            wasActive
        } finally {
            suppressDisconnectSync = false
        }
    }

    private fun resolveDisallowedPackages(
        splitMode: SplitTunnelMode,
        splitPackages: List<String>
    ): Set<String> {
        val selectedSet = splitPackages.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        val candidateSet = when (splitMode) {
            SplitTunnelMode.EXCLUDE_SELECTED,
            SplitTunnelMode.FIREWALL_BLOCK_SELECTED -> selectedSet - context.packageName
            SplitTunnelMode.INCLUDE_ONLY_SELECTED -> {
                if (selectedSet.isEmpty()) {
                    emptySet()
                } else {
                    val pm = context.packageManager
                    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.queryIntentActivities(intent, 0)
                    }
                    resolved.mapNotNull { it.activityInfo?.packageName }
                        .filter { pkg -> pkg != context.packageName && pkg !in selectedSet }
                        .toSet()
                }
            }
        }
        val pm = context.packageManager
        return candidateSet.filterTo(HashSet()) { pkg ->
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
    }
}
