package com.example.vpn

import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile

data class ParsedWireGuardConfig(
    val privateKey: String,
    val addressCidr: String,
    val virtualIpv4: String,
    val dnsServer: String,
    val mtu: Int,
    val peerPublicKey: String,
    val host: String,
    val port: Int,
    val allowedIps: String,
    val rawConfig: String,
    val peerComment: String? = null
)

object WireGuardConfigParser {

    fun parse(rawText: String, fileName: String = "WireGuard"): Result<ParsedWireGuardConfig> {
        val lines = rawText.lines()
        var section = ""
        val iface = mutableMapOf<String, String>()
        val peer = mutableMapOf<String, String>()
        var peerComment: String? = null

        for (rawLine in lines) {
            val trimmedRaw = rawLine.trim()
            if (section == "peer" && trimmedRaw.startsWith("#") && peerComment == null) {
                val commentText = trimmedRaw.removePrefix("#").trim()
                if (commentText.isNotEmpty() &&
                    commentText.length <= 36 &&
                    !commentText.contains('=') &&
                    !commentText.startsWith("Uncomment", ignoreCase = true)
                ) {
                    peerComment = commentText
                }
            }
            val cleanLine = rawLine.substringBefore('#').substringBefore(';').trim()
            if (cleanLine.isEmpty()) continue
            if (cleanLine.startsWith("[") && cleanLine.endsWith("]")) {
                section = cleanLine.substring(1, cleanLine.length - 1).trim().lowercase()
                continue
            }
            val eqIdx = cleanLine.indexOf('=')
            if (eqIdx <= 0) continue
            val key = cleanLine.substring(0, eqIdx).trim().lowercase()
            val value = cleanLine.substring(eqIdx + 1).trim()
            when (section) {
                "interface" -> iface[key] = value
                "peer" -> peer[key] = value
            }
        }

        val privateKey = iface["privatekey"].orEmpty()
        val rawAddress = iface["address"].orEmpty()
        val rawDns = iface["dns"].orEmpty()
        val mtu = iface["mtu"]?.toIntOrNull()?.coerceIn(1280, 1500) ?: 1420

        val publicKey = peer["publickey"].orEmpty()
        val endpoint = peer["endpoint"].orEmpty()
        val allowedIps = peer["allowedips"].orEmpty().ifBlank { "0.0.0.0/0" }

        if (privateKey.isBlank() || publicKey.isBlank() || endpoint.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Missing [Interface] PrivateKey or [Peer] PublicKey/Endpoint in $fileName")
            )
        }

        val (host, port) = parseEndpoint(endpoint)
            ?: return Result.failure(IllegalArgumentException("Invalid WireGuard Endpoint: $endpoint"))

        val firstAddressCidr = rawAddress
            .split(',')
            .map { it.trim() }
            .firstOrNull { it.contains('.') }
            ?: "10.66.66.2/24"
        val virtualIpv4 = firstAddressCidr.substringBefore('/').ifBlank { "10.66.66.2" }

        val firstDns = rawDns
            .split(',')
            .map { it.trim() }
            .firstOrNull { it.contains('.') }
            ?: "1.1.1.1"

        return Result.success(
            ParsedWireGuardConfig(
                privateKey = privateKey,
                addressCidr = firstAddressCidr,
                virtualIpv4 = virtualIpv4,
                dnsServer = firstDns,
                mtu = mtu,
                peerPublicKey = publicKey,
                host = host,
                port = port,
                allowedIps = allowedIps,
                rawConfig = rawText.trim(),
                peerComment = peerComment
            )
        )
    }

    fun toServerProfile(
        parsed: ParsedWireGuardConfig,
        displayName: String
    ): VpnServerProfile {
        val stripped = displayName
            .removeSuffix(".conf")
            .removeSuffix(".CONF")
            .trim()
        val cleanName = when {
            stripped.isBlank() || stripped.equals("WireGuard", ignoreCase = true) ->
                parsed.peerComment ?: "WireGuard ${parsed.host}"
            else -> stripped
        }

        val badgeCode = Regex("^(?:wg[-_])?([A-Za-z]{2})(?:[-_#]|$)")
            .find(parsed.peerComment ?: cleanName)
            ?.groupValues?.getOrNull(1)
            ?.uppercase()
            ?: "WG"

        return VpnServerProfile(
            name = cleanName,
            regionLabel = "WireGuard .conf • ${parsed.host}:${parsed.port}",
            countryCode = badgeCode,
            host = parsed.host,
            port = parsed.port,
            protocol = VpnProtocol.WIREGUARD.name,
            publicKey = parsed.peerPublicKey,
            dnsServer = parsed.dnsServer,
            virtualIp = parsed.virtualIpv4,
            latencyMs = 0,
            isCustom = true,
            isSelected = true,
            isLocalDnsOnly = false,
            addressCidr = parsed.addressCidr,
            mtu = parsed.mtu,
            allowedIps = parsed.allowedIps,
            rawConfig = parsed.rawConfig
        )
    }

    private fun parseEndpoint(endpoint: String): Pair<String, Int>? {
        val trimmed = endpoint.trim()
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1) return null
            val host = trimmed.substring(1, closeIdx)
            val portStr = trimmed.substring(closeIdx + 1).removePrefix(":")
            val port = portStr.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return host to port
        }
        val lastColon = trimmed.lastIndexOf(':')
        if (lastColon <= 0) return null
        val host = trimmed.substring(0, lastColon).trim()
        val port = trimmed.substring(lastColon + 1).trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        if (host.isBlank()) return null
        return host to port
    }
}
