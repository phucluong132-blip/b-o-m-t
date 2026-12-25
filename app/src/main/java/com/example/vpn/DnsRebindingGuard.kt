package com.example.vpn

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Defends against DNS Rebinding attacks where a public domain resolves to a private,
 * loopback, or link-local IP address. Skips Allowlisted domains and local suffixes
 * (.local, .lan, .home.arpa).
 */
object DnsRebindingGuard {

    private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home.arpa", ".internal")

    fun isLocalSuffix(rawDomain: String): Boolean {
        val d = rawDomain.trim().trimEnd('.').lowercase()
        return d == "localhost" || LOCAL_SUFFIXES.any { d.endsWith(it) }
    }

    fun isPrivateOrLocalAddress(addr: InetAddress): Boolean {
        val bytes = addr.address
        return when (addr) {
            is Inet4Address -> {
                if (bytes.size != 4) return false
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                when {
                    b0 == 127 -> true                          // 127.0.0.0/8 loopback
                    b0 == 10 -> true                           // 10.0.0.0/8 private
                    b0 == 172 && b1 in 16..31 -> true          // 172.16.0.0/12 private
                    b0 == 192 && b1 == 168 -> true             // 192.168.0.0/16 private
                    b0 == 169 && b1 == 254 -> true             // 169.254.0.0/16 link-local
                    else -> false
                }
            }
            is Inet6Address -> {
                if (bytes.size != 16) return false
                val isLoopback = addr.isLoopbackAddress        // ::1
                val isUniqueLocal = (bytes[0].toInt() and 0xFE) == 0xFC // fc00::/7
                val isLinkLocal = (bytes[0].toInt() and 0xFF) == 0xFE &&
                    (bytes[1].toInt() and 0xC0) == 0x80        // fe80::/10
                isLoopback || isUniqueLocal || isLinkLocal
            }
            else -> false
        }
    }

    /**
     * Returns the offending private/local IP string if DNS rebinding is detected, or null if safe.
     */
    fun detectRebinding(
        domain: String,
        addresses: List<InetAddress>,
        isAllowlisted: Boolean
    ): String? {
        if (isAllowlisted || isLocalSuffix(domain) || addresses.isEmpty()) return null
        val bad = addresses.firstOrNull { isPrivateOrLocalAddress(it) } ?: return null
        return bad.hostAddress ?: "local-ip"
    }
}
