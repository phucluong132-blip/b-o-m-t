package com.example.vpn

import java.util.Base64

data class SafeWireGuardSummary(
    val endpoint: String,
    val dns: String,
    val allowedIps: String,
    val mtu: Int?,
    val keepAliveSec: Int?,
    val hasPresharedKey: Boolean
)

data class ParsedWireGuardConfig(
    val addressCidr: String,
    val virtualIpv4: String,
    val dnsServer: String,
    val mtu: Int?,
    val host: String,
    val port: Int,
    val allowedIps: String,
    val endpoint: String,
    val keepAliveSec: Int? = null,
    val hasPresharedKey: Boolean = false,
    val rawConfig: String
) {
    // Redact raw config (contains PrivateKey / PresharedKey) in toString()
    override fun toString(): String {
        return "ParsedWireGuardConfig(endpoint=$endpoint, dns=$dnsServer, mtu=$mtu, allowedIps=$allowedIps)"
    }

    fun toSafeSummary(): SafeWireGuardSummary = SafeWireGuardSummary(
        endpoint = endpoint,
        dns = dnsServer,
        allowedIps = allowedIps,
        mtu = mtu,
        keepAliveSec = keepAliveSec,
        hasPresharedKey = hasPresharedKey
    )
}

/**
 * Normalizes, validates (with 1-based line numbers & Vietnamese messages), and transforms
 * WireGuard .conf files safely without ever logging PrivateKey or PresharedKey.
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
        var sawInterface = false
        var sawPeer = false
        val iface = mutableMapOf<String, Pair<String, Int>>() // key -> (value, 1-based line)
        val peer = mutableMapOf<String, Pair<String, Int>>()

        val lines = cleanRaw.lines()
        for (idx in lines.indices) {
            val lineNum = idx + 1
            val rawLine = lines[idx]
            val cleanLine = rawLine.substringBefore('#').substringBefore(';').trim()
            if (cleanLine.isEmpty()) continue
            if (cleanLine.startsWith("[") && cleanLine.endsWith("]")) {
                section = cleanLine.substring(1, cleanLine.length - 1).trim().lowercase()
                when (section) {
                    "interface" -> sawInterface = true
                    "peer" -> sawPeer = true
                    else -> return Result.failure(
                        IllegalArgumentException("Dòng $lineNum: Mục không hợp lệ '[$section]' (chỉ hỗ trợ [Interface] và [Peer])")
                    )
                }
                continue
            }
            val eqIdx = cleanLine.indexOf('=')
            if (eqIdx <= 0) {
                return Result.failure(
                    IllegalArgumentException("Dòng $lineNum: Thiếu dấu '=' (cần dạng Khóa = Giá trị)")
                )
            }
            val key = cleanLine.substring(0, eqIdx).trim().lowercase()
            val value = cleanLine.substring(eqIdx + 1).trim()
            if (key.isEmpty()) {
                return Result.failure(IllegalArgumentException("Dòng $lineNum: Tên trường trống"))
            }
            when (section) {
                "interface" -> iface[key] = value to lineNum
                "peer" -> peer[key] = value to lineNum
                else -> return Result.failure(
                    IllegalArgumentException("Dòng $lineNum: Dòng cấu hình nằm ngoài mục [Interface] hoặc [Peer]")
                )
            }
        }

        if (!sawInterface) {
            return Result.failure(IllegalArgumentException("Thiếu mục [Interface] trong $fileName"))
        }
        if (!sawPeer) {
            return Result.failure(IllegalArgumentException("Thiếu mục [Peer] trong $fileName"))
        }

        val privateKeyEntry = iface["privatekey"]
            ?: return Result.failure(IllegalArgumentException("Thiếu PrivateKey trong [Interface] ($fileName)"))
        if (!isValidWgBase64Key(privateKeyEntry.first)) {
            return Result.failure(
                IllegalArgumentException("Dòng ${privateKeyEntry.second}: PrivateKey không đúng định dạng Base64 32 byte")
            )
        }

        val addressEntry = iface["address"]
            ?: return Result.failure(IllegalArgumentException("Thiếu Address trong [Interface] ($fileName)"))
        if (addressEntry.first.isBlank() || !isValidAddressList(addressEntry.first)) {
            return Result.failure(
                IllegalArgumentException("Dòng ${addressEntry.second}: Address không hợp lệ (vd: 10.66.66.2/32)")
            )
        }

        var parsedMtu: Int? = null
        iface["mtu"]?.let { (mtuRaw, lineNum) ->
            val mtuInt = mtuRaw.toIntOrNull()
            if (mtuInt == null || mtuInt !in 1280..1500) {
                return Result.failure(
                    IllegalArgumentException("Dòng $lineNum: MTU phải là số trong khoảng 1280–1500")
                )
            }
            parsedMtu = mtuInt
        }

        val publicKeyEntry = peer["publickey"]
            ?: return Result.failure(IllegalArgumentException("Thiếu PublicKey trong [Peer] ($fileName)"))
        if (!isValidWgBase64Key(publicKeyEntry.first)) {
            return Result.failure(
                IllegalArgumentException("Dòng ${publicKeyEntry.second}: PublicKey không đúng định dạng Base64 32 byte")
            )
        }

        var hasPsk = false
        peer["presharedkey"]?.let { (psk, lineNum) ->
            if (psk.isNotBlank()) {
                if (!isValidWgBase64Key(psk)) {
                    return Result.failure(
                        IllegalArgumentException("Dòng $lineNum: PresharedKey không đúng định dạng Base64 32 byte")
                    )
                }
                hasPsk = true
            }
        }

        val endpointEntry = peer["endpoint"]
            ?: return Result.failure(IllegalArgumentException("Thiếu Endpoint trong [Peer] ($fileName)"))
        val (host, port) = parseEndpoint(endpointEntry.first)
            ?: return Result.failure(
                IllegalArgumentException("Dòng ${endpointEntry.second}: Endpoint không hợp lệ (cần host:port, vd: 1.2.3.4:51820)")
            )

        val allowedIpsEntry = peer["allowedips"]
            ?: return Result.failure(IllegalArgumentException("Thiếu AllowedIPs trong [Peer] ($fileName)"))
        if (allowedIpsEntry.first.isBlank() || !isValidAddressList(allowedIpsEntry.first)) {
            return Result.failure(
                IllegalArgumentException("Dòng ${allowedIpsEntry.second}: AllowedIPs không hợp lệ (vd: 0.0.0.0/0, ::/0)")
            )
        }

        var parsedKeepAlive: Int? = null
        peer["persistentkeepalive"]?.let { (kaRaw, lineNum) ->
            val ka = kaRaw.toIntOrNull()
            if (ka == null || ka !in 0..65535) {
                return Result.failure(
                    IllegalArgumentException("Dòng $lineNum: PersistentKeepalive phải từ 0 đến 65535 giây")
                )
            }
            parsedKeepAlive = ka
        }

        val rawAddress = addressEntry.first
        val firstAddressCidr = rawAddress
            .split(',')
            .map { it.trim() }
            .firstOrNull { it.contains('.') }
            ?: rawAddress.split(',').first().trim()
        val virtualIpv4 = firstAddressCidr.substringBefore('/').ifBlank { "10.66.66.2" }

        val rawDns = iface["dns"]?.first.orEmpty()
        val firstDns = rawDns
            .split(',')
            .map { it.trim() }
            .firstOrNull { it.contains('.') }
            ?: rawDns.split(',').firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
            ?: "1.1.1.1"

        return Result.success(
            ParsedWireGuardConfig(
                addressCidr = firstAddressCidr,
                virtualIpv4 = virtualIpv4,
                dnsServer = firstDns,
                mtu = parsedMtu,
                host = host,
                port = port,
                allowedIps = allowedIpsEntry.first,
                endpoint = "$host:$port",
                keepAliveSec = parsedKeepAlive,
                hasPresharedKey = hasPsk,
                rawConfig = cleanRaw
            )
        )
    }

    /** Returns safe non-secret summary or null if invalid. Never leaks PrivateKey / PresharedKey. */
    fun extractSafeSummary(rawConfig: String): SafeWireGuardSummary? =
        parse(rawConfig).getOrNull()?.toSafeSummary()

    /** Computes throughput in bytes/second from delta counters. Returns 0 when counters reset or dt <= 0. */
    fun computeSpeedBps(prevBytes: Long, currentBytes: Long, elapsedMs: Long): Long {
        if (elapsedMs <= 0L || currentBytes < prevBytes) return 0L
        val delta = currentBytes - prevBytes
        val raw = (delta.toDouble() * 1000.0) / elapsedMs.toDouble()
        return if (raw.isFinite() && raw >= 0.0) raw.toLong() else 0L
    }

    /** Returns true if [host] is a domain name (DDNS) rather than an IPv4/IPv6 literal. */
    fun isDomainEndpoint(host: String): Boolean {
        val h = host.trim().trim('[', ']')
        if (h.isEmpty()) return false
        if (h.contains(':')) return false // IPv6 literal
        val parts = h.split('.')
        val isIpv4 = parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }
        return !isIpv4
    }

    /** Formats handshake age in concise Vietnamese; never returns negative durations. */
    fun formatHandshakeAgeVi(latestHandshakeMs: Long, nowMs: Long): String {
        if (latestHandshakeMs <= 0L) return "Đang chờ"
        val ageSec = ((nowMs - latestHandshakeMs) / 1000L).coerceAtLeast(0L)
        return when {
            ageSec < 5L -> "Vừa xong"
            ageSec < 60L -> "${ageSec}s trước"
            ageSec < 3600L -> "${ageSec / 60L}p ${ageSec % 60L}s"
            else -> ">${ageSec / 3600L}g trước"
        }
    }

    /** Normalizes throughput samples into [0f, 1f] safely (no NaN, no negative, no div-by-zero). */
    fun computeSparklineNormalized(samples: List<Long>): List<Float> {
        if (samples.isEmpty()) return emptyList()
        val safe = samples.map { it.coerceAtLeast(0L) }
        val maxVal = safe.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        return safe.map { v ->
            val ratio = (v.toFloat() / maxVal.toFloat())
            if (ratio.isFinite()) ratio.coerceIn(0f, 1f) else 0f
        }
    }

    /** Pure Base64 32-byte WireGuard key check (uses java.util.Base64 via coreLibraryDesugaring on API 21+). */
    fun isValidWgBase64Key(rawKey: String): Boolean {
        val k = rawKey.trim()
        if (k.length != 44 || !k.endsWith("=")) return false
        return try {
            val decoded = Base64.getDecoder().decode(k)
            decoded.size == 32
        } catch (_: Throwable) {
            false
        }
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
            val isV6 = isValidIpv6Literal(ip)
            val prefixOk = when {
                prefix == null -> !cidr.contains('/')
                isV4 -> prefix in 0..32
                isV6 -> prefix in 0..128
                else -> false
            }
            (isV4 || isV6) && prefixOk
        }
    }

    private fun isValidIpv6Literal(ip: String): Boolean {
        if (!ip.contains(':') || ip.contains(":::")) return false
        if (ip.indexOf("::") != ip.lastIndexOf("::")) return false
        val hasCompression = ip.contains("::")
        val halves = if (hasCompression) ip.split("::") else listOf(ip)
        if (halves.size > 2) return false
        val groups = halves.flatMap { half ->
            if (half.isEmpty()) emptyList() else half.split(':')
        }
        if (hasCompression) {
            if (groups.size > 7) return false
        } else if (groups.size != 8) {
            return false
        }
        return groups.all { g ->
            g.length in 1..4 && g.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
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

    const val ALLOWED_IPS_ALL = "0.0.0.0/0, ::/0"
    const val ALLOWED_IPS_IPV4_ONLY = "0.0.0.0/0"
    // Exact complement of RFC1918 LAN (10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16) in IPv4 space
    const val ALLOWED_IPS_EXCLUDE_LAN_IPV4 =
        "0.0.0.0/5, 8.0.0.0/7, 11.0.0.0/8, 12.0.0.0/6, 16.0.0.0/4, 32.0.0.0/3, " +
            "64.0.0.0/2, 128.0.0.0/3, 160.0.0.0/5, 168.0.0.0/6, 172.0.0.0/12, " +
            "172.32.0.0/11, 172.64.0.0/10, 172.128.0.0/9, 173.0.0.0/8, 174.0.0.0/7, " +
            "176.0.0.0/4, 192.0.0.0/9, 192.128.0.0/11, 192.160.0.0/13, 192.169.0.0/16, " +
            "192.170.0.0/15, 192.172.0.0/14, 192.176.0.0/12, 192.192.0.0/10, " +
            "193.0.0.0/8, 194.0.0.0/7, 196.0.0.0/6, 200.0.0.0/5, 208.0.0.0/4, 224.0.0.0/3"

    fun computeAllowedIpsValue(ipv4Only: Boolean, excludeLan: Boolean): String = when {
        excludeLan && ipv4Only -> ALLOWED_IPS_EXCLUDE_LAN_IPV4
        excludeLan -> "$ALLOWED_IPS_EXCLUDE_LAN_IPV4, ::/0"
        ipv4Only -> ALLOWED_IPS_IPV4_ONLY
        else -> ALLOWED_IPS_ALL
    }

    /** Safely rewrites AllowedIPs inside the [Peer] section without exposing/altering keys. */
    fun rewriteAllowedIps(rawConfig: String, ipv4Only: Boolean, excludeLan: Boolean): String {
        val clean = normalizeRawConfig(rawConfig)
        if (clean.isEmpty()) return rawConfig
        val target = computeAllowedIpsValue(ipv4Only, excludeLan)
        val out = mutableListOf<String>()
        var inPeer = false
        var wrote = false
        for (line in clean.lines()) {
            val t = line.trim()
            if (t.startsWith("[") && t.endsWith("]")) {
                if (inPeer && !wrote) {
                    out.add("AllowedIPs = $target")
                    wrote = true
                }
                inPeer = t.equals("[Peer]", ignoreCase = true)
                out.add(t)
                continue
            }
            if (inPeer && t.substringBefore('=').trim().equals("allowedips", ignoreCase = true)) {
                if (!wrote) {
                    out.add("AllowedIPs = $target")
                    wrote = true
                }
                continue
            }
            out.add(t)
        }
        if (inPeer && !wrote) {
            out.add("AllowedIPs = $target")
        }
        return out.joinToString("\n")
    }

    /** Generates helpful smart warnings for MTU > 1420 and DNS mismatch vs active filter setting. */
    fun buildConfigWarnings(rawConfig: String, activeFilterDnsIp: String? = null): List<String> {
        val parsed = parse(rawConfig).getOrNull() ?: return emptyList()
        val warnings = mutableListOf<String>()
        val mtu = parsed.mtu
        if (mtu != null && mtu > 1420) {
            warnings.add("MTU = $mtu cao hơn mức khuyến nghị 1280–1420 trên mạng 4G/5G (dễ phân mảnh/rớt gói).")
        }
        val cleanFilterIp = activeFilterDnsIp?.trim()?.takeIf { it.isNotBlank() }
        if (cleanFilterIp != null && parsed.dnsServer != cleanFilterIp) {
            warnings.add("DNS trong hồ sơ (${parsed.dnsServer}) khác với DNS lọc hiện tại ($cleanFilterIp).")
        }
        return warnings
    }

    data class QuickProbeResult(
        val formatValid: Boolean,
        val endpointResolved: Boolean,
        val resolvedHostHint: String,
        val messageVi: String
    )

    /**
     * Performs a lightweight format check + DNS/endpoint reachability probe (0 key logging, cancellable via thread interrupt).
     */
    fun quickProbe(rawConfig: String): QuickProbeResult {
        val parsed = parse(rawConfig).getOrElse { err ->
            return QuickProbeResult(
                formatValid = false,
                endpointResolved = false,
                resolvedHostHint = "",
                messageVi = err.message ?: "Cấu hình không hợp lệ"
            )
        }
        return try {
            val addr = java.net.InetAddress.getByName(parsed.host)
            val ip = addr.hostAddress.orEmpty()
            var sock: java.net.DatagramSocket? = null
            try {
                sock = java.net.DatagramSocket()
                sock.soTimeout = 1000
                // Zero-byte UDP packet check validates route/address resolution quickly without sending keys
                val probe = ByteArray(1)
                sock.send(java.net.DatagramPacket(probe, probe.size, addr, parsed.port))
            } catch (_: Throwable) {
                // UDP send might be blocked locally on some sandboxes; resolution already succeeded
            } finally {
                runCatching { sock?.close() }
            }
            val masked = com.example.system.DiagnosticReportBuilder.maskEndpoint("$ip:${parsed.port}")
            QuickProbeResult(
                formatValid = true,
                endpointResolved = true,
                resolvedHostHint = masked,
                messageVi = "Định dạng & khóa 32 byte hợp lệ • Endpoint phân giải được ($masked)."
            )
        } catch (_: Throwable) {
            QuickProbeResult(
                formatValid = true,
                endpointResolved = false,
                resolvedHostHint = parsed.host,
                messageVi = "Định dạng hợp lệ nhưng không phân giải được Endpoint '${parsed.host}'."
            )
        }
    }
}
