package com.example.ui.screens

import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile

enum class ServerFilterChip {
    ALL,
    FAVORITES,
    WIREGUARD,
    OPENVPN,
    IKEV2
}

object ServersFilterHelper {
    fun filterAndSort(
        servers: List<VpnServerProfile>,
        query: String,
        chip: ServerFilterChip,
        favoriteIds: Set<String>,
        sortByPing: Boolean
    ): List<VpnServerProfile> {
        val needle = query.trim().lowercase()
        val filtered = servers.filter { profile ->
            val matchesChip = when (chip) {
                ServerFilterChip.ALL -> true
                ServerFilterChip.FAVORITES -> profile.id.toString() in favoriteIds
                ServerFilterChip.WIREGUARD -> profile.protocol == VpnProtocol.WIREGUARD.name
                ServerFilterChip.OPENVPN -> profile.protocol == VpnProtocol.OPENVPN.name
                ServerFilterChip.IKEV2 -> profile.protocol == VpnProtocol.IKEV2.name
            }
            if (!matchesChip) return@filter false
            if (needle.isEmpty()) return@filter true
            profile.name.lowercase().contains(needle) ||
                profile.regionLabel.lowercase().contains(needle) ||
                profile.countryCode.lowercase().contains(needle) ||
                profile.protocol.lowercase().contains(needle) ||
                profile.host.lowercase().contains(needle)
        }

        val comparator = Comparator<VpnServerProfile> { a, b ->
            val aFav = a.id.toString() in favoriteIds
            val bFav = b.id.toString() in favoriteIds
            if (aFav != bFav) return@Comparator if (aFav) -1 else 1

            if (sortByPing) {
                val aScore = if (a.latencyMs > 0) a.latencyMs else Int.MAX_VALUE
                val bScore = if (b.latencyMs > 0) b.latencyMs else Int.MAX_VALUE
                if (aScore != bScore) return@Comparator aScore.compareTo(bScore)
            } else {
                if (a.isLocalDnsOnly != b.isLocalDnsOnly) {
                    return@Comparator if (a.isLocalDnsOnly) -1 else 1
                }
            }
            a.id.compareTo(b.id)
        }
        return filtered.sortedWith(comparator)
    }

    fun pickFastestServer(servers: List<VpnServerProfile>): VpnServerProfile? {
        return servers
            .filter { it.latencyMs > 0 }
            .minByOrNull { it.latencyMs }
    }
}
