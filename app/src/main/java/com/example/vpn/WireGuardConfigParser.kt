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
 * Normalizes, validates, and transforms WireGuard .conf files safely without ever logging PrivateKey.
 * Uses a single unified routing mechanism: ExcludedApplications only (always including LDP VPN itself).
 */
object WireGuardConfigParser {

    fun normalizeRawConfig(rawText: String): String {
        return rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
    }

    fun parse(rawText: String, fileName: String = "WireGuard.conf"): Result<ParsedWireGuardConfig> {
        val cleanRaw = normalizeRawConfig(rawText)
        if (cleanRaw.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cấu hình WireGuard trống ($fileName)"))
        }

        var section = ""
        val iface = mutableMapOf<String, String>()
        val peer = mutableMapOf<String, String>()

        for (rawLine in cleanRaw.lines()) {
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
        val allowedIps = peer["allowedips"].orEmpty()

        if (privateKey.isBlank()) {
            return Result.failure(IllegalArgumentException("Thiếu PrivateKey trong $fileName"))
        }
        if (rawAddress.isBlank() || !isValidAddressList(rawAddress)) {
            return Result.failure(IllegalArgumentException("Address không hợp lệ trong $fileName (vd: 10.66.66.2/32)"))
        }
        if (publicKey.isBlank()) {
            return Result.failure(IllegalArgumentException("Thiếu PublicKey trong [Peer] ($fileName)"))
        }
        if (endpoint.isBlank()) {
            return Result.failure(IllegalArgumentException("Thiếu Endpoint trong [Peer] ($fileName)"))
        }
        val (host, port) = parseEndpoint(endpoint)
            ?: return Result.failure(IllegalArgumentException("Endpoint WireGuard không hợp lệ: $endpoint (cần host:port)"))
        if (allowedIps.isBlank() || !isValidAddressList(allowedIps)) {
            return Result.failure(IllegalArgumentException("Thiếu hoặc sai AllowedIPs trong [Peer] (vd: 0.0.0.0/0, ::/0)"))
        }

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
                rawConfig = cleanRaw
            )
        )
    }

    /**
     * Resolves the unified ExcludedApplications list for DNS & WireGuard modes:
     * - Always includes [ownPackageName] first to prevent packet loops.
     * - Strips blank entries, duplicates, and packages that are no longer installed.
     * - Empty [selectedPackages] is valid (applies VPN to all apps, excludes only [ownPackageName]).
     */
    fun resolveExcludedPackages(
        selectedPackages: Collection<String>,
        ownPackageName: String,
        isInstalled: (String) -> Boolean
    ): List<String> {
        val result = LinkedHashSet<String>()
        if (ownPackageName.isNotBlank()) {
            result.add(ownPackageName.trim())
        }
        for (raw in selectedPackages) {
            val pkg = raw.trim()
            if (pkg.isBlank() || pkg == ownPackageName.trim()) continue
            if (isInstalled(pkg)) {
                result.add(pkg)
            }
        }
        return result.toList()
    }

    /**
     * Builds the runtime WireGuard config using ExcludedApplications ONLY.
     * Always strips any pre-existing IncludedApplications or ExcludedApplications lines from raw .conf
     * and always includes [appPackageName] inside ExcludedApplications to avoid routing loops.
     */
    fun buildRoutedConfig(
        rawConfig: String,
        excludedPackages: List<String> = emptyList(),
        appPackageName: String,
        overrideDns: String? = null,
        overrideMtu: Int? = null,
        ensureKeepAlive25s: Boolean = false
    ): String {
        val cleanRaw = normalizeRawConfig(rawConfig)
        val out = mutableListOf<String>()
        var currentSection = ""
        var wroteDns = false
        var wroteMtu = false
        var hasAllowedIps = false
        var hasKeepAlive = false
        val cleanOverrideDns = overrideDns?.trim()?.takeIf { it.isNotBlank() }
        val cleanMtu = overrideMtu?.coerceIn(1280, 1500)

        val finalExcluded = LinkedHashSet<String>()
        if (appPackageName.isNotBlank()) {
            finalExcluded.add(appPackageName.trim())
        }
        for (raw in excludedPackages) {
            val pkg = raw.trim()
            if (pkg.isNotBlank()) finalExcluded.add(pkg)
        }

        fun flushInterfaceAdditions() {
            if (cleanOverrideDns != null && !wroteDns) {
                out.add("DNS = $cleanOverrideDns")
                wroteDns = true
            }
            if (cleanMtu != null && !wroteMtu) {
                out.add("MTU = $cleanMtu")
                wroteMtu = true
            }
            if (finalExcluded.isNotEmpty()) {
                out.add("ExcludedApplications = ${finalExcluded.joinToString(", ")}")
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

        for (rawLine in cleanRaw.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                if (currentSection == "interface") flushInterfaceAdditions()
                if (currentSection == "peer") flushPeerAdditions()
                currentSection = trimmed.substring(1, trimmed.length - 1).trim().lowercase()
                if (currentSection == "peer") {
                    hasAllowedIps = false
                    hasKeepAlive = false
                }
                out.add(trimmed)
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
            out.add(trimmed)
        }

        if (currentSection == "interface") flushInterfaceAdditions()
        if (currentSection == "peer") flushPeerAdditions()
        return out.joinToString("\n")
    }

    private fun isValidAddressList(raw: String): Boolean {
        val parts = raw.split(',').map { it.trim() }.filter { it.isNotBlank() }
        if (parts.isEmpty()) return false
        return parts.all { cidr ->
            val ip = cidr.substringBefore('/').trim()
            val prefix = if (cidr.contains('/')) cidr.substringAfter('/').trim().toIntOrNull() else null
            val isV4 = ip.contains('.') && ip.split('.').let { octs ->
                octs.size == 4 && octs.all { it.toIntOrNull() in 0..255 }
            }
            val isV6 = ip.contains(':')
            val prefixOk = when {
                prefix == null -> !cidr.contains('/')
                isV4 -> prefix in 0..32
                isV6 -> prefix in 0..128
                else -> false
            }
            (isV4 || isV6) && prefixOk
        }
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
