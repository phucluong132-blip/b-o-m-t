package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

enum class NetworkTransportKind {
    NONE,
    WIFI,
    CELLULAR,
    ETHERNET,
    OTHER;

    companion object {
        fun fromCapabilities(caps: NetworkCapabilities?): NetworkTransportKind {
            if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return NONE
            }
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> CELLULAR
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> ETHERNET
                else -> OTHER
            }
        }
    }
}

/**
 * Pure transition tracker shared by [AegisVpnService] and [GameNetworkVpnService]
 * to detect Wi-Fi <-> Cellular switches while debouncing rapid oscillation.
 */
class NetworkTransitionTracker(
    private val debounceMs: Long = 600L
) {
    var lastTransport: NetworkTransportKind = NetworkTransportKind.NONE
        private set
    private var lastRestartMs: Long = 0L

    fun onPhysicalNetworkAvailable(transport: NetworkTransportKind, nowMs: Long): Boolean {
        if (transport == NetworkTransportKind.NONE) return false
        val previous = lastTransport
        lastTransport = transport
        if (previous == NetworkTransportKind.NONE || previous == transport) {
            return false
        }
        if (lastRestartMs != 0L && nowMs - lastRestartMs < debounceMs) {
            return false
        }
        lastRestartMs = nowMs
        return true
    }

    fun onAllPhysicalNetworksLost() {
        lastTransport = NetworkTransportKind.NONE
    }

    fun reset() {
        lastTransport = NetworkTransportKind.NONE
        lastRestartMs = 0L
    }
}

object VpnNetworkMonitor {
    fun registerPhysicalNetworkCallback(
        context: Context,
        onNetworkReady: (network: Network, transport: NetworkTransportKind) -> Unit,
        onNetworkLost: (network: Network, remainingNetwork: Network?) -> Unit
    ): ConnectivityManager.NetworkCallback? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return
                onNetworkReady(network, NetworkTransportKind.fromCapabilities(caps))
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                onNetworkReady(network, NetworkTransportKind.fromCapabilities(networkCapabilities))
            }

            override fun onLost(network: Network) {
                val remaining = findActivePhysicalNetwork(cm, excluding = network)
                onNetworkLost(network, remaining)
            }
        }
        return if (runCatching { cm.registerNetworkCallback(request, callback) }.isSuccess) {
            callback
        } else {
            null
        }
    }

    fun unregister(context: Context, callback: ConnectivityManager.NetworkCallback?) {
        if (callback == null) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    fun findActivePhysicalNetwork(cm: ConnectivityManager, excluding: Network? = null): Network? {
        return runCatching {
            @Suppress("DEPRECATION")
            cm.allNetworks.firstOrNull { net ->
                if (excluding != null && net == excluding) return@firstOrNull false
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }.getOrNull()
    }
}
