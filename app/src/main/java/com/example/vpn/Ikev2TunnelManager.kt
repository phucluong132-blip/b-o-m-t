package com.example.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Ikev2VpnProfile
import android.net.NetworkCapabilities
import android.net.VpnManager
import android.net.VpnProfileState
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.example.data.local.VpnServerProfile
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

sealed interface Ikev2ConnectOutcome {
    data object Started : Ikev2ConnectOutcome
    data class NeedsConsent(val intent: Intent) : Ikev2ConnectOutcome
    data class Failed(val message: String) : Ikev2ConnectOutcome
}

class Ikev2TunnelManager(
    private val context: Context,
    private val stateHolder: VpnStateHolder
) {
    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("Ikev2TunnelManager", "Recovered IKEv2 scope error", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)
    private val ikev2Mutex = Mutex()

    private var monitorJob: Job? = null

    @Volatile
    private var activeProfileId: Long? = null

    val isTunnelRunning: Boolean
        get() {
            if (activeProfileId == null) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val mgr = getVpnManager() ?: return false
                val st = runCatching { mgr.provisionedVpnProfileState?.state }.getOrNull()
                return st == VpnProfileState.STATE_CONNECTED || st == VpnProfileState.STATE_CONNECTING
            }
            return hasActiveSystemVpnNetwork()
        }

    fun prepareConsentIntent(profile: VpnServerProfile): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val mgr = getVpnManager() ?: return null
        val ikev2Profile = buildPlatformProfile(profile).getOrNull() ?: return null
        return runCatching { mgr.provisionVpnProfile(ikev2Profile) }.getOrNull()
    }

    suspend fun connect(
        profile: VpnServerProfile,
        isRotation: Boolean = false,
        onConnected: () -> Unit
    ): Ikev2ConnectOutcome = withContext(Dispatchers.IO) {
        ikev2Mutex.withLock {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                val msg = "Native IKEv2/IPsec requires Android 11 (API 30) or higher."
                stateHolder.setError(msg)
                return@withContext Ikev2ConnectOutcome.Failed(msg)
            }

            try {
                val mgr = getVpnManager()
                if (mgr == null) {
                    val msg = "Android VpnManager service unavailable on this device."
                    stateHolder.setError(msg)
                    return@withContext Ikev2ConnectOutcome.Failed(msg)
                }

                val platformProfile = buildPlatformProfile(profile).getOrElse { err ->
                    val msg = err.localizedMessage ?: err.message ?: "Invalid IKEv2 profile."
                    stateHolder.setError(msg)
                    return@withContext Ikev2ConnectOutcome.Failed(msg)
                }

                stateHolder.setConnecting(
                    profileName = profile.name,
                    regionLabel = profile.regionLabel,
                    protocol = "IKEv2 / IPsec",
                    virtualIp = profile.virtualIp,
                    profileId = profile.id,
                    isLocalDnsOnly = false,
                    isRotatingIp = isRotation
                )

                stopInternal()

                val consentIntent = mgr.provisionVpnProfile(platformProfile)
                if (consentIntent != null) {
                    stateHolder.setDisconnected()
                    return@withContext Ikev2ConnectOutcome.NeedsConsent(consentIntent)
                }

                activeProfileId = profile.id
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mgr.startProvisionedVpnProfileSession()
                } else {
                    @Suppress("DEPRECATION")
                    mgr.startProvisionedVpnProfile()
                }

                startStateMonitor(profile.id, mgr, onConnected)
                Ikev2ConnectOutcome.Started
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                activeProfileId = null
                val msg = t.localizedMessage ?: t.message ?: "IKEv2 connection failed."
                Log.e("Ikev2TunnelManager", "IKEv2 connect error", t)
                stateHolder.setError(msg)
                Ikev2ConnectOutcome.Failed(msg)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun buildPlatformProfile(profile: VpnServerProfile): Result<Ikev2VpnProfile> {
        val cfg = Ikev2ConfigCodec.decode(profile)
            ?: return Result.failure(IllegalArgumentException("Malformed IKEv2 configuration."))

        return runCatching {
            val builder = Ikev2VpnProfile.Builder(cfg.serverAddr, cfg.identity)
            when (cfg.authType) {
                Ikev2AuthType.USERNAME_PASSWORD -> {
                    val caCert = cfg.caCertPem.takeIf { it.isNotBlank() }?.let {
                        Ikev2ConfigCodec.parseX509Certificate(it)
                            ?: throw IllegalArgumentException("Invalid IKEv2 Root CA PEM certificate.")
                    }
                    builder.setAuthUsernamePassword(cfg.username, cfg.passwordOrPsk, caCert)
                }
                Ikev2AuthType.PSK -> {
                    builder.setAuthPsk(cfg.passwordOrPsk.toByteArray(Charsets.UTF_8))
                }
            }
            builder.setMaxMtu(cfg.mtu.coerceIn(1280, 1500))
            builder.setBypassable(true)
            builder.build()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun startStateMonitor(
        expectedProfileId: Long,
        mgr: VpnManager,
        onConnected: () -> Unit
    ) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            var notifiedConnected = false
            var elapsedMs = 0L
            val connectTimeoutMs = 18_000L

            while (isActive && activeProfileId == expectedProfileId) {
                val stateCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching { mgr.provisionedVpnProfileState?.state }.getOrNull()
                } else {
                    null
                }
                val hasVpnNet = hasActiveSystemVpnNetwork()

                if (stateCode == VpnProfileState.STATE_FAILED) {
                    activeProfileId = null
                    stateHolder.setError("IKEv2 handshake failed. Check server address, identity, or credentials.")
                    return@launch
                }

                val isNowConnected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    stateCode == VpnProfileState.STATE_CONNECTED || (hasVpnNet && stateCode != VpnProfileState.STATE_DISCONNECTED)
                } else {
                    hasVpnNet
                }

                if (isNowConnected) {
                    if (!notifiedConnected) {
                        notifiedConnected = true
                        stateHolder.setConnected("System / IKEv2")
                        onConnected()
                    }
                } else if (notifiedConnected) {
                    activeProfileId = null
                    stateHolder.setDisconnected()
                    (context.applicationContext as? com.example.AegisApplication)
                        ?.onUnexpectedTunnelDrop("IKEv2")
                    return@launch
                } else if (stateCode == VpnProfileState.STATE_DISCONNECTED && elapsedMs > 2_500L) {
                    activeProfileId = null
                    stateHolder.setError("IKEv2 disconnected during handshake.")
                    return@launch
                } else if (elapsedMs >= connectTimeoutMs) {
                    activeProfileId = null
                    runCatching { mgr.stopProvisionedVpnProfile() }
                    stateHolder.setError("IKEv2 handshake timed out (18s). Check UDP 500/4500 reachability.")
                    return@launch
                }

                delay(if (notifiedConnected) 1500L else 400L)
                elapsedMs += if (notifiedConnected) 1500L else 400L
            }
        }
    }

    suspend fun disconnect(): Boolean = withContext(Dispatchers.IO) {
        ikev2Mutex.withLock {
            stopInternal()
        }
    }

    private suspend fun stopInternal(): Boolean {
        monitorJob?.cancel()
        monitorJob = null
        val wasActive = activeProfileId != null || hasActiveSystemVpnNetwork()
        activeProfileId = null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val mgr = getVpnManager() ?: return wasActive
        val stopOk = runCatching {
            mgr.stopProvisionedVpnProfile()
            true
        }.getOrDefault(false)
        if (stopOk && wasActive) {
            var waitedMs = 0
            while (waitedMs < 1200) {
                val stateCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching { mgr.provisionedVpnProfileState?.state }.getOrNull()
                } else {
                    null
                }
                if (!hasActiveSystemVpnNetwork() &&
                    (stateCode == null || stateCode == VpnProfileState.STATE_DISCONNECTED)
                ) {
                    break
                }
                delay(50L)
                waitedMs += 50
            }
            delay(150L)
        }
        return wasActive
    }

    private fun getVpnManager(): VpnManager? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return context.getSystemService(Context.VPN_MANAGEMENT_SERVICE) as? VpnManager
    }

    private fun hasActiveSystemVpnNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return runCatching {
            @Suppress("DEPRECATION")
            cm.allNetworks.any { network ->
                val caps = cm.getNetworkCapabilities(network)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
    }
}
