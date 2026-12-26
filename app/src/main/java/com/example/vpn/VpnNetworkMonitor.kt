package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Lightweight ConnectivityManager monitor supporting Android 5.0 (API 21) through Android 16.
 * - Never reads SSID and never requests location permission.
 * - Detects Wi-Fi vs Cellular vs Other and Captive Portal capability.
 * - When [requireNonVpnRequest] is true, filters strictly for INTERNET + NOT_VPN so tun0 is never matched.
 * - Debounces rapid network flaps (~600ms).
 */
class VpnNetworkMonitor(
    context: Context,
    private val requireNonVpnRequest: Boolean = false,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val onNetworkEvent: ((network: Network?, kind: NetworkKind, hasInternet: Boolean) -> Unit)? = null,
    private val onCaptivePortalChanged: ((Boolean) -> Unit)? = null,
    private val onNetworkKindChanged: (NetworkKind) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var registered = false

    private var pendingDispatch: Runnable? = null
    private var lastDispatchedNetworkKey: String? = null
    private var lastDispatchedHasInternet: Boolean? = null
    private var lastDispatchedCaptive: Boolean? = null

    @Volatile
    var currentKind: NetworkKind = detectCurrentKind()
        private set

    @Volatile
    var isCaptivePortal: Boolean = false
        private set

    @Volatile
    var isCallbackRegistered: Boolean = false
        private set

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scheduleEvaluation()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (requireNonVpnRequest) {
                if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                scheduleEvaluation()
            } else {
                val newKind = kindFromCapabilities(networkCapabilities)
                if (newKind != currentKind) {
                    currentKind = newKind
                    onNetworkKindChanged(newKind)
                }
                val captive = isCaptivePortalCap(networkCapabilities)
                if (captive != isCaptivePortal) {
                    isCaptivePortal = captive
                    onCaptivePortalChanged?.invoke(captive)
                }
            }
        }

        override fun onLost(network: Network) {
            if (requireNonVpnRequest) {
                scheduleEvaluation()
            } else {
                val newKind = detectCurrentKind()
                if (newKind != currentKind) {
                    currentKind = newKind
                    onNetworkKindChanged(newKind)
                }
                val captive = detectCaptivePortal()
                if (captive != isCaptivePortal) {
                    isCaptivePortal = captive
                    onCaptivePortalChanged?.invoke(captive)
                }
            }
        }
    }

    fun start() {
        val manager = cm ?: return
        if (registered) return
        val initialNet = if (requireNonVpnRequest) findBestNonVpnNetwork() else null
        currentKind = if (requireNonVpnRequest) kindForNetwork(initialNet) else detectCurrentKind()
        isCaptivePortal = detectCaptivePortal(initialNet)
        onNetworkKindChanged(currentKind)
        onCaptivePortalChanged?.invoke(isCaptivePortal)
        if (requireNonVpnRequest && onNetworkEvent != null) {
            val hasNet = initialNet != null
            lastDispatchedNetworkKey = initialNet?.toString()
            lastDispatchedHasInternet = hasNet
            lastDispatchedCaptive = isCaptivePortal
            onNetworkEvent.invoke(initialNet, currentKind, hasNet)
        }
        runCatching {
            if (!requireNonVpnRequest && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                manager.registerDefaultNetworkCallback(callback)
            } else {
                val builder = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                if (requireNonVpnRequest) {
                    builder.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                }
                manager.registerNetworkCallback(builder.build(), callback)
            }
            registered = true
            isCallbackRegistered = true
        }
    }

    fun stop() {
        pendingDispatch?.let { mainHandler.removeCallbacks(it) }
        pendingDispatch = null
        val manager = cm ?: return
        if (!registered) return
        runCatching { manager.unregisterNetworkCallback(callback) }
        registered = false
        isCallbackRegistered = false
    }

    fun findBestNonVpnNetwork(): Network? {
        val manager = cm ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            val candidates = manager.allNetworks.mapNotNull { net ->
                val caps = manager.getNetworkCapabilities(net) ?: return@mapNotNull null
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) return@mapNotNull null
                val validated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                } else true
                val priority = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 3
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 2
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 1
                    else -> 0
                }
                Triple(net, validated, priority)
            }
            candidates.maxWithOrNull(
                compareBy<Triple<Network, Boolean, Int>> { if (it.second) 1 else 0 }
                    .thenBy { it.third }
            )?.first
        }.getOrNull()
    }

    fun detectCurrentKind(): NetworkKind {
        val manager = cm ?: return NetworkKind.OTHER
        return runCatching {
            if (requireNonVpnRequest) {
                return@runCatching kindForNetwork(findBestNonVpnNetwork())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = manager.activeNetwork ?: return NetworkKind.OTHER
                val caps = manager.getNetworkCapabilities(active) ?: return NetworkKind.OTHER
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return@runCatching kindForNetwork(findBestNonVpnNetwork())
                }
                kindFromCapabilities(caps)
            } else {
                @Suppress("DEPRECATION")
                val info = manager.activeNetworkInfo ?: return NetworkKind.OTHER
                @Suppress("DEPRECATION")
                when (info.type) {
                    ConnectivityManager.TYPE_WIFI -> NetworkKind.WIFI
                    ConnectivityManager.TYPE_MOBILE -> NetworkKind.CELLULAR
                    else -> NetworkKind.OTHER
                }
            }
        }.getOrDefault(NetworkKind.OTHER)
    }

    fun detectCaptivePortal(preferredNet: Network? = null): Boolean {
        val manager = cm ?: return false
        return runCatching {
            val net = preferredNet ?: if (requireNonVpnRequest) findBestNonVpnNetwork() else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) manager.activeNetwork else null
            }
            if (net != null) {
                val caps = manager.getNetworkCapabilities(net) ?: return@runCatching false
                isCaptivePortalCap(caps)
            } else false
        }.getOrDefault(false)
    }

    private fun isCaptivePortalCap(caps: NetworkCapabilities): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
    }

    private fun scheduleEvaluation() {
        pendingDispatch?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingDispatch = null
            if (!registered) return@Runnable
            val best = findBestNonVpnNetwork()
            val hasInternet = best != null
            val newKind = kindForNetwork(best)
            val captive = detectCaptivePortal(best)
            val newKey = best?.toString()
            val kindChanged = newKind != currentKind
            val captiveChanged = captive != lastDispatchedCaptive
            currentKind = newKind
            isCaptivePortal = captive
            if (kindChanged) onNetworkKindChanged(newKind)
            if (captiveChanged) {
                lastDispatchedCaptive = captive
                onCaptivePortalChanged?.invoke(captive)
            }
            if (newKey != lastDispatchedNetworkKey || hasInternet != lastDispatchedHasInternet || kindChanged) {
                lastDispatchedNetworkKey = newKey
                lastDispatchedHasInternet = hasInternet
                onNetworkEvent?.invoke(best, newKind, hasInternet)
            }
        }
        pendingDispatch = task
        mainHandler.postDelayed(task, debounceMs.coerceAtLeast(0L))
    }

    private fun kindForNetwork(network: Network?): NetworkKind {
        if (network == null) return NetworkKind.OTHER
        val manager = cm ?: return NetworkKind.OTHER
        val caps = runCatching { manager.getNetworkCapabilities(network) }.getOrNull() ?: return NetworkKind.OTHER
        return kindFromCapabilities(caps)
    }

    private fun kindFromCapabilities(caps: NetworkCapabilities): NetworkKind = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
        else -> NetworkKind.OTHER
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 600L
    }
}
