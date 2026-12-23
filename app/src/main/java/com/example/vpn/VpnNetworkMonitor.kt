package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build

/**
 * Lightweight ConnectivityManager monitor supporting Android 5.0 (API 21) through Android 16.
 * Never requests location permission to classify Wi-Fi vs Cellular.
 */
class VpnNetworkMonitor(
    context: Context,
    private val onNetworkKindChanged: (NetworkKind) -> Unit
) {
    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var registered = false

    @Volatile
    var currentKind: NetworkKind = detectCurrentKind()
        private set

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            dispatchIfChanged(network)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val newKind = kindFromCapabilities(networkCapabilities)
            if (newKind != currentKind) {
                currentKind = newKind
                onNetworkKindChanged(newKind)
            }
        }

        override fun onLost(network: Network) {
            val newKind = detectCurrentKind()
            if (newKind != currentKind) {
                currentKind = newKind
                onNetworkKindChanged(newKind)
            }
        }
    }

    fun start() {
        val manager = cm ?: return
        if (registered) return
        currentKind = detectCurrentKind()
        onNetworkKindChanged(currentKind)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                manager.registerDefaultNetworkCallback(callback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                manager.registerNetworkCallback(request, callback)
            }
            registered = true
        }
    }

    fun stop() {
        val manager = cm ?: return
        if (!registered) return
        runCatching { manager.unregisterNetworkCallback(callback) }
        registered = false
    }

    fun detectCurrentKind(): NetworkKind {
        val manager = cm ?: return NetworkKind.OTHER
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = manager.activeNetwork ?: return NetworkKind.OTHER
                val caps = manager.getNetworkCapabilities(active) ?: return NetworkKind.OTHER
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

    private fun dispatchIfChanged(network: Network) {
        val manager = cm ?: return
        val caps = runCatching { manager.getNetworkCapabilities(network) }.getOrNull() ?: return
        val newKind = kindFromCapabilities(caps)
        if (newKind != currentKind) {
            currentKind = newKind
            onNetworkKindChanged(newKind)
        }
    }

    private fun kindFromCapabilities(caps: NetworkCapabilities): NetworkKind {
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
            else -> NetworkKind.OTHER
        }
    }
}
