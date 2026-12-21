package com.example.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build

enum class NetworkTransportType {
    WIFI,
    CELLULAR,
    ETHERNET,
    NONE
}

enum class WifiSecurityLevel {
    OPEN_DANGEROUS,
    WPA2,
    WPA3,
    UNKNOWN,
    NOT_APPLICABLE
}

data class WifiSecuritySnapshot(
    val transportType: NetworkTransportType = NetworkTransportType.NONE,
    val networkName: String = "",
    val securityLevel: WifiSecurityLevel = WifiSecurityLevel.NOT_APPLICABLE,
    val activeDnsServers: List<String> = emptyList(),
    val isVpnActive: Boolean = false,
    val hasUnexpectedDns: Boolean = false,
    val needsVpnProtection: Boolean = false
)

object WifiSecurityAuditHelper {
    private val KNOWN_TRUSTED_DNS = setOf(
        "1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001",
        "8.8.8.8", "8.8.4.4", "2001:4860:4860::8888", "2001:4860:4860::8844",
        "9.9.9.9", "149.112.112.112", "2620:fe::fe",
        "94.140.14.14", "94.140.15.15", "2a10:50c0::ad1:ff",
        "194.242.2.4", "194.242.2.2",
        "10.88.0.1", "fd00:88::1"
    )

    fun inspect(context: Context, isVpnActive: Boolean): WifiSecuritySnapshot {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return WifiSecuritySnapshot(isVpnActive = isVpnActive)
            val activeNetwork = cm.activeNetwork
            val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }

            val transportType = when {
                caps == null -> NetworkTransportType.NONE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportType.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportType.CELLULAR
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportType.ETHERNET
                else -> findPhysicalTransport(cm)
            }

            val dnsServers = collectDnsServers(cm, activeNetwork)
            val vpnRunning = isVpnActive || (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)

            var ssid = ""
            var rawSecurityType: Int? = null
            if (transportType == NetworkTransportType.WIFI) {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val info: WifiInfo? = runCatching { wm?.connectionInfo }.getOrNull()
                if (info != null) {
                    val rawSsid = runCatching { info.ssid }.getOrNull().orEmpty()
                        .removePrefix("\"")
                        .removeSuffix("\"")
                    if (rawSsid.isNotBlank() && rawSsid != "<unknown ssid>") {
                        ssid = rawSsid
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        rawSecurityType = runCatching { info.currentSecurityType }.getOrNull()
                    }
                }
            }

            classify(
                transportType = transportType,
                networkName = ssid,
                wifiSecurityType = rawSecurityType,
                activeDnsServers = dnsServers,
                isVpnActive = vpnRunning
            )
        } catch (_: Throwable) {
            WifiSecuritySnapshot(isVpnActive = isVpnActive)
        }
    }

    fun classify(
        transportType: NetworkTransportType,
        networkName: String,
        wifiSecurityType: Int?,
        activeDnsServers: List<String>,
        isVpnActive: Boolean
    ): WifiSecuritySnapshot {
        val securityLevel = when (transportType) {
            NetworkTransportType.WIFI -> mapSecurityType(wifiSecurityType)
            NetworkTransportType.CELLULAR,
            NetworkTransportType.ETHERNET,
            NetworkTransportType.NONE -> WifiSecurityLevel.NOT_APPLICABLE
        }

        val cleanedDns = activeDnsServers
            .map { it.substringBefore('%').trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val hasUnexpectedDns = !isVpnActive &&
            cleanedDns.isNotEmpty() &&
            cleanedDns.any { it !in KNOWN_TRUSTED_DNS }

        val needsVpn = !isVpnActive && (
            securityLevel == WifiSecurityLevel.OPEN_DANGEROUS ||
                (transportType == NetworkTransportType.WIFI && hasUnexpectedDns)
            )

        return WifiSecuritySnapshot(
            transportType = transportType,
            networkName = networkName,
            securityLevel = securityLevel,
            activeDnsServers = cleanedDns,
            isVpnActive = isVpnActive,
            hasUnexpectedDns = hasUnexpectedDns,
            needsVpnProtection = needsVpn
        )
    }

    private fun mapSecurityType(securityType: Int?): WifiSecurityLevel {
        if (securityType == null) return WifiSecurityLevel.UNKNOWN
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (securityType) {
                WifiInfo.SECURITY_TYPE_OPEN,
                WifiInfo.SECURITY_TYPE_WEP -> WifiSecurityLevel.OPEN_DANGEROUS
                WifiInfo.SECURITY_TYPE_PSK,
                WifiInfo.SECURITY_TYPE_EAP,
                WifiInfo.SECURITY_TYPE_WAPI_PSK,
                WifiInfo.SECURITY_TYPE_WAPI_CERT -> WifiSecurityLevel.WPA2
                WifiInfo.SECURITY_TYPE_SAE,
                WifiInfo.SECURITY_TYPE_OWE,
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE,
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> WifiSecurityLevel.WPA3
                else -> WifiSecurityLevel.UNKNOWN
            }
        } else {
            WifiSecurityLevel.UNKNOWN
        }
    }

    private fun findPhysicalTransport(cm: ConnectivityManager): NetworkTransportType {
        @Suppress("DEPRECATION")
        val networks = runCatching { cm.allNetworks }.getOrDefault(emptyArray())
        for (net in networks) {
            val c = cm.getNetworkCapabilities(net) ?: continue
            if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return NetworkTransportType.WIFI
            if (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return NetworkTransportType.CELLULAR
            if (c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return NetworkTransportType.ETHERNET
        }
        return NetworkTransportType.NONE
    }

    private fun collectDnsServers(cm: ConnectivityManager, activeNetwork: android.net.Network?): List<String> {
        val out = ArrayList<String>(4)
        activeNetwork?.let { net ->
            cm.getLinkProperties(net)?.dnsServers?.forEach { addr ->
                addr.hostAddress?.substringBefore('%')?.let { if (it.isNotBlank()) out.add(it) }
            }
        }
        if (out.isEmpty()) {
            @Suppress("DEPRECATION")
            val networks = runCatching { cm.allNetworks }.getOrDefault(emptyArray())
            for (net in networks) {
                val c = cm.getNetworkCapabilities(net) ?: continue
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                cm.getLinkProperties(net)?.dnsServers?.forEach { addr ->
                    addr.hostAddress?.substringBefore('%')?.let { if (it.isNotBlank()) out.add(it) }
                }
            }
        }
        return out.distinct().take(4)
    }
}
