package com.example.vpn

import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile

data class ParsedOpenVpnConfig(
    val host: String,
    val port: Int,
    val transportProto: String,
    val cipher: String,
    val dnsServer: String,
    val requiresUserPassPrompt: Boolean,
    val hasInlineAuthUserPass: Boolean,
    val rawConfig: String
)

object OpenVpnConfigParser {

    fun isLikelyOpenVpnConfig(rawText: String): Boolean {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return false
        if (trimmed.contains("[Interface]", ignoreCase = true) &&
            trimmed.contains("[Peer]", ignoreCase = true)
        ) {
            return false
        }
        val lower = trimmed.lowercase()
        return lower.lines().any { line ->
            val clean = line.substringBefore('#').substringBefore(';').trim()
            clean.startsWith("remote ") || clean == "client" || clean.startsWith("dev ")
        }
    }

    fun parse(rawText: String, fileName: String = "OpenVPN"): Result<ParsedOpenVpnConfig> {
        val normalizedText = rawText.replace("\r\n", "\n").trim()
        if (normalizedText.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty OpenVPN config: $fileName"))
        }
        if (normalizedText.contains("[Interface]", ignoreCase = true) &&
            normalizedText.contains("[Peer]", ignoreCase = true)
        ) {
            return Result.failure(IllegalArgumentException("File looks like WireGuard .conf, not OpenVPN .ovpn"))
        }

        var remoteHost = ""
        var remotePort = 1194
        var remoteProto = ""
        var globalProto = "udp"
        var cipher = "AES-256-GCM"
        var dnsServer = "1.1.1.1"
        var hasBareAuthUserPass = false
        var hasInlineAuthBlock = false
        var inInlineTag = false
        var currentInlineTag = ""
        var inlineAuthLineCount = 0

        for (rawLine in normalizedText.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            if (inInlineTag) {
                if (trimmed.equals("</$currentInlineTag>", ignoreCase = true)) {
                    inInlineTag = false
                    currentInlineTag = ""
                } else if (currentInlineTag.equals("auth-user-pass", ignoreCase = true)) {
                    inlineAuthLineCount++
                }
                continue
            }

            if (trimmed.startsWith("<") && trimmed.endsWith(">") && !trimmed.startsWith("</")) {
                currentInlineTag = trimmed.substring(1, trimmed.length - 1).trim().lowercase()
                inInlineTag = true
                if (currentInlineTag == "auth-user-pass") {
                    inlineAuthLineCount = 0
                }
                continue
            }

            val clean = rawLine.substringBefore('#').substringBefore(';').trim()
            if (clean.isEmpty()) continue

            val tokens = clean.split(Regex("\\s+"))
            if (tokens.isEmpty()) continue
            when (tokens[0].lowercase()) {
                "remote" -> {
                    if (remoteHost.isBlank() && tokens.size >= 2) {
                        remoteHost = tokens[1].trim()
                        tokens.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..65535 }?.let {
                            remotePort = it
                        }
                        tokens.getOrNull(3)?.lowercase()?.let { p ->
                            if (p.startsWith("tcp") || p.startsWith("udp")) {
                                remoteProto = p
                            }
                        }
                    }
                }
                "proto" -> {
                    tokens.getOrNull(1)?.lowercase()?.let { p ->
                        if (p.startsWith("tcp") || p.startsWith("udp")) {
                            globalProto = p
                        }
                    }
                }
                "port" -> {
                    tokens.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..65535 }?.let {
                        remotePort = it
                    }
                }
                "cipher", "data-ciphers" -> {
                    tokens.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
                        cipher = it.substringBefore(':')
                    }
                }
                "dhcp-option" -> {
                    if (tokens.size >= 3 && tokens[1].equals("DNS", ignoreCase = true)) {
                        dnsServer = tokens[2].trim()
                    }
                }
                "auth-user-pass" -> {
                    hasBareAuthUserPass = true
                }
            }
        }

        if (inlineAuthLineCount >= 2) {
            hasInlineAuthBlock = true
        }

        if (remoteHost.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Missing 'remote <host> [port]' directive in $fileName")
            )
        }

        val finalProto = (remoteProto.ifBlank { globalProto }).uppercase()
        return Result.success(
            ParsedOpenVpnConfig(
                host = remoteHost,
                port = remotePort,
                transportProto = finalProto,
                cipher = cipher,
                dnsServer = dnsServer,
                requiresUserPassPrompt = hasBareAuthUserPass && !hasInlineAuthBlock,
                hasInlineAuthUserPass = hasInlineAuthBlock,
                rawConfig = normalizedText
            )
        )
    }

    fun toServerProfile(
        parsed: ParsedOpenVpnConfig,
        displayName: String,
        username: String = "",
        password: String = ""
    ): VpnServerProfile {
        val stripped = displayName
            .removeSuffix(".ovpn")
            .removeSuffix(".OVPN")
            .removeSuffix(".conf")
            .trim()
        val cleanName = if (stripped.isBlank() || stripped.equals("OpenVPN", ignoreCase = true)) {
            "OpenVPN ${parsed.host}"
        } else {
            stripped
        }

        val badgeCode = Regex("^(?:ovpn[-_]|vpn[-_])?([A-Za-z]{2})(?:[-_#.\\s]|$)")
            .find(cleanName)
            ?.groupValues?.getOrNull(1)
            ?.uppercase()
            ?.takeIf { it != "OV" && it != "OP" }
            ?: "OVPN"

        return VpnServerProfile(
            name = cleanName,
            regionLabel = "OpenVPN ${parsed.transportProto} • ${parsed.host}:${parsed.port}",
            countryCode = badgeCode,
            host = parsed.host,
            port = parsed.port,
            protocol = VpnProtocol.OPENVPN.name,
            publicKey = parsed.cipher,
            dnsServer = parsed.dnsServer,
            virtualIp = "TUN Dynamic",
            latencyMs = 0,
            isCustom = true,
            isSelected = true,
            isLocalDnsOnly = false,
            addressCidr = "OpenVPN TUN",
            mtu = 1500,
            allowedIps = "0.0.0.0/0",
            rawConfig = parsed.rawConfig,
            authUsername = username.trim(),
            authPassword = password
        )
    }

    fun buildRuntimeConfig(
        rawConfig: String,
        username: String,
        password: String,
        adBlockDnsServers: String?
    ): String {
        val cleanedLines = mutableListOf<String>()
        var skippingAuthBlock = false
        val overrideDns = !adBlockDnsServers.isNullOrBlank()

        for (line in rawConfig.replace("\r\n", "\n").lines()) {
            val trimmed = line.trim()
            if (skippingAuthBlock) {
                if (trimmed.equals("</auth-user-pass>", ignoreCase = true)) {
                    skippingAuthBlock = false
                }
                continue
            }

            if (username.isNotBlank() && trimmed.equals("<auth-user-pass>", ignoreCase = true)) {
                skippingAuthBlock = true
                continue
            }

            val cleanCmd = line.substringBefore('#').substringBefore(';').trim()
            val firstToken = cleanCmd.split(Regex("\\s+")).firstOrNull().orEmpty().lowercase()

            if (username.isNotBlank() && firstToken == "auth-user-pass") {
                // Replace external auth-user-pass file directive with inline block below
                continue
            }

            if (overrideDns && firstToken == "dhcp-option" &&
                cleanCmd.contains("DNS", ignoreCase = true)
            ) {
                continue
            }

            // Remove directives incompatible with OpenVPN3 Android TUN
            if (firstToken == "up" || firstToken == "down" || firstToken == "script-security") {
                continue
            }

            cleanedLines.add(line)
        }

        if (overrideDns) {
            val dnsList = adBlockDnsServers.split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() }
            for (dns in dnsList) {
                cleanedLines.add("dhcp-option DNS $dns")
            }
        }

        if (username.isNotBlank()) {
            cleanedLines.add("<auth-user-pass>")
            cleanedLines.add(username.trim())
            cleanedLines.add(password)
            cleanedLines.add("</auth-user-pass>")
        }

        return cleanedLines.joinToString("\n")
    }
}
