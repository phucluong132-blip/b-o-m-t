package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class VpnProtocol(val displayName: String) {
    LOCAL_SHIELD("Local DoH Shield"),
    WIREGUARD("WireGuard Tunnel"),
    OPENVPN("OpenVPN (libovpn3)"),
    IKEV2("IKEv2 / IPsec"),
    DOH_TUNNEL("Encrypted DNS Tunnel"),
    HTTP_PROXY("HTTP Proxy"),
    SOCKS5_PROXY("SOCKS5 Proxy")
}

@Entity(tableName = "vpn_server_profiles")
data class VpnServerProfile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val regionLabel: String,
    val countryCode: String,
    val host: String,
    val port: Int,
    val protocol: String,
    val publicKey: String = "",
    val dnsServer: String = "1.1.1.1",
    val virtualIp: String = "10.88.0.2",
    val latencyMs: Int = 24,
    val isCustom: Boolean = false,
    val isSelected: Boolean = false,
    val isLocalDnsOnly: Boolean = false,
    val addressCidr: String = "10.88.0.2/24",
    val mtu: Int = 1420,
    val allowedIps: String = "0.0.0.0/0",
    val rawConfig: String = "",
    val authUsername: String = "",
    val authPassword: String = ""
)

enum class RuleCategory {
    AD,
    TRACKER,
    MALWARE,
    SOCIAL_TRACKER,
    GAMBLING,
    CUSTOM_BLOCK,
    ALLOWLIST
}

@Entity(tableName = "filter_rules")
data class FilterRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val category: String,
    val isEnabled: Boolean = true
)

@Entity(tableName = "threat_logs")
data class ThreatLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val category: String,
    val actionTaken: String,
    val timestamp: Long = System.currentTimeMillis(),
    val appPackageName: String = "",
    val appLabel: String = ""
)

@Entity(tableName = "split_tunnel_apps")
data class SplitTunnelAppEntity(
    @PrimaryKey val packageName: String,
    val isBypassed: Boolean = true
)

@Entity(tableName = "daily_block_stats")
data class DailyBlockStatEntity(
    @PrimaryKey val dateKey: String, // yyyy-MM-dd
    val adsBlocked: Int = 0,
    val trackersBlocked: Int = 0,
    val malwareBlocked: Int = 0,
    val savedBytes: Long = 0L
) {
    val totalBlocked: Int
        get() = adsBlocked + trackersBlocked + malwareBlocked
}
