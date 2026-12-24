package com.example.vpn

data class ParsedWireGuardConfig(
    val addressCidr: String,
    val virtualIpv4: String,
    val dnsServer: String,
    val mtu: Int?,
    val host: String,
    val port: Int,
    val allowedIps: String,
    val endpoint: String,
    val rawConfig: String
) {
    // Redact raw config (contains PrivateKey) in toString()
    override fun toString(): String {
        return "ParsedWireGuardConfig(endpoint=$endpoint, dns=$dnsServer, mtu=$mtu, allowedIps=$allowedIps)"
    }
}

/**
 * Parses and transforms WireGuard .conf files safely without ever logging PrivateKey.
 */
object WireGuardConfigParser {

    fun parse(rawText: String, fileName: String = "WireGuard.conf"): Result<ParsedWireGuardConfig> {
        var section = ""
        val iface = mutableMapOf<String, String>()
        val peer = mutableMapOf<String, String>()

        for (rawLine in rawText.lines()) {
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
        val mtu = iface["mtu"]?.toIntOrNull()?.coerceIn(1280, 1500)

        val publicKey = peer["publickey"].orEmpty()
        val endpoint = peer["endpoint"].orEmpty()
        val allowedIps = peer["allowedips"].orEmpty().ifBlank { "0.0.0.0/0, ::/0" }

        if (privateKey.isBlank() || publicKey.isBlank() || endpoint.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Thiếu PrivateKey, PublicKey hoặc Endpoint trong $fileName")
            )
        }
        if (rawAddress.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Thiếu [Interface] Address trong $fileName")
            )
        }

        val (host, port) = parseEndpoint(endpoint)
            ?: return Result.failure(IllegalArgumentException("Endpoint WireGuard không hợp lệ: $endpoint"))

        val firstAddressCidr = rawAddress
            .split(',')
            .map { it.trim() }
            .firstOrNull { it.contains('.') }
            ?: rawAddress.split(',').first().trim()
        val virtualIpv4 = firstAddressCidr.substringBefore('/').ifBlank { "10.66.66.2" }

        val firstDns = rawDns
            .split(',')
            .map { it.trim() }
            .firstOrNull { it.contains('.') }
            ?: "1.1.1.1"

        return Result.success(
            ParsedWireGuardConfig(
                addressCidr = firstAddressCidr,
                virtualIpv4 = virtualIpv4,
                dnsServer = firstDns,
                mtu = mtu,
                host = host,
                port = port,
                allowedIps = allowedIps,
                endpoint = "$host:$port",
                rawConfig = rawText.trim()
            )
        )
    }

    /**
     * Builds the runtime WireGuard config applying excluded apps, optional filter DNS override,
     * and optional safe MTU override.
     */
    fun buildRoutedConfig(
        rawConfig: String,
        excludedPackages: List<String>,
        appPackageName: String,
        overrideDns: String? = null,
        overrideMtu: Int? = null,
        ensureKeepAlive25s: Boolean = false
    ): String {
        val out = mutableListOf<String>()
        var currentSection = ""
        var wroteDns = false
        var wroteMtu = false
        var hasAllowedIps = false
        var hasKeepAlive = false
        val cleanOverrideDns = overrideDns?.trim()?.takeIf { it.isNotBlank() }
        val cleanMtu = overrideMtu?.coerceIn(1280, 1500)
        val filteredExcluded = excludedPackages
            .map { it.trim() }
            .filter { it.isNotBlank() && it != appPackageName }
            .distinct()

        fun flushInterfaceAdditions() {
            if (cleanOverrideDns != null && !wroteDns) {
                out.add("DNS = $cleanOverrideDns")
                wroteDns = true
            }
            if (cleanMtu != null && !wroteMtu) {
                out.add("MTU = $cleanMtu")
                wroteMtu = true
            }
            if (filteredExcluded.isNotEmpty()) {
                out.add("ExcludedApplications = ${filteredExcluded.joinToString(", ")}")
            }
        }

        fun flushPeerAdditions() {
            if (!hasAllowedIps) {
                out.add("AllowedIPs = 0.0.0.0/0, ::/0")
                hasAllowedIps = true
            }
            if (ensureKeepAlive25s && !hasKeepAlive) {
                out.add("PersistentKeepalive = 25")
                hasKeepAlive = true
            }
        }

        for (rawLine in rawConfig.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                if (currentSection == "interface") flushInterfaceAdditions()
                if (currentSection == "peer") flushPeerAdditions()
                currentSection = trimmed.substring(1, trimmed.length - 1).trim().lowercase()
                if (currentSection == "peer") {
                    hasAllowedIps = false
                    hasKeepAlive = false
                }
                out.add(rawLine)
                continue
            }

            val key = trimmed.substringBefore('=').trim().lowercase()
            if (currentSection == "interface") {
                if (key == "excludedapplications" || key == "includedapplications") continue
                if (key == "dns" && cleanOverrideDns != null) {
                    if (!wroteDns) {
                        out.add("DNS = $cleanOverrideDns")
                        wroteDns = true
                    }
                    continue
                }
                if (key == "mtu" && cleanMtu != null) {
                    if (!wroteMtu) {
                        out.add("MTU = $cleanMtu")
                        wroteMtu = true
                    }
                    continue
                }
            } else if (currentSection == "peer") {
                if (key == "allowedips") hasAllowedIps = true
                if (key == "persistentkeepalive") hasKeepAlive = true
            }
            out.add(rawLine)
        }

        if (currentSection == "interface") flushInterfaceAdditions()
        if (currentSection == "peer") flushPeerAdditions()
        return out.joinToString("\n")
    }

    private fun parseEndpoint(endpoint: String): Pair<String, Int>? {
        val trimmed = endpoint.trim()
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1) return null
            val host = trimmed.substring(1, closeIdx)
            val port = trimmed.substring(closeIdx + 1).removePrefix(":").toIntOrNull()
                ?.takeIf { it in 1..65535 } ?: return null
            return host to port
        }
        val lastColon = trimmed.lastIndexOf(':')
        if (lastColon <= 0) return null
        val host = trimmed.substring(0, lastColon).trim()
        val port = trimmed.substring(lastColon + 1).trim().toIntOrNull()
            ?.takeIf { it in 1..65535 } ?: return null
        if (host.isBlank()) return null
        return host to port
    }
}
