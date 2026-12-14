package com.example.vpn

import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64

enum class Ikev2AuthType {
    USERNAME_PASSWORD,
    PSK
}

data class Ikev2Config(
    val serverAddr: String,
    val identity: String,
    val authType: Ikev2AuthType,
    val username: String = "",
    val passwordOrPsk: String = "",
    val caCertPem: String = "",
    val mtu: Int = 1400
)

object Ikev2ConfigCodec {

    fun validateAndBuild(
        serverAddr: String,
        identity: String,
        authType: Ikev2AuthType,
        username: String,
        passwordOrPsk: String,
        caCertPem: String = "",
        mtu: Int = 1400
    ): Result<Ikev2Config> {
        val cleanHost = serverAddr.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .trim()
        if (cleanHost.isBlank() || cleanHost.contains(' ')) {
            return Result.failure(IllegalArgumentException("Invalid IKEv2 server address"))
        }

        val cleanIdentity = identity.trim().ifBlank { cleanHost }
        val cleanUser = username.trim()
        if (authType == Ikev2AuthType.USERNAME_PASSWORD && (cleanUser.isBlank() || passwordOrPsk.isBlank())) {
            return Result.failure(IllegalArgumentException("Username and password are required for EAP-MSCHAPv2"))
        }
        if (authType == Ikev2AuthType.PSK && passwordOrPsk.isBlank()) {
            return Result.failure(IllegalArgumentException("Pre-Shared Key (PSK) is required"))
        }

        val cleanCa = caCertPem.trim()
        if (cleanCa.isNotBlank()) {
            val parsedCert = parseX509Certificate(cleanCa)
            if (parsedCert == null) {
                return Result.failure(IllegalArgumentException("Invalid X.509 PEM root CA certificate"))
            }
        }

        return Result.success(
            Ikev2Config(
                serverAddr = cleanHost,
                identity = cleanIdentity,
                authType = authType,
                username = cleanUser,
                passwordOrPsk = passwordOrPsk,
                caCertPem = cleanCa,
                mtu = mtu.coerceIn(1280, 1500)
            )
        )
    }

    fun encode(config: Ikev2Config): String {
        val caB64 = if (config.caCertPem.isNotBlank()) {
            Base64.getEncoder().encodeToString(config.caCertPem.toByteArray(StandardCharsets.UTF_8))
        } else {
            ""
        }
        return buildString {
            appendLine("AEGIS_IKEV2_V1")
            appendLine("server=${config.serverAddr}")
            appendLine("identity=${config.identity}")
            appendLine("authType=${config.authType.name}")
            appendLine("mtu=${config.mtu}")
            if (caB64.isNotBlank()) {
                appendLine("caCertB64=$caB64")
            }
        }.trim()
    }

    fun decode(profile: VpnServerProfile): Ikev2Config? {
        if (profile.protocol != VpnProtocol.IKEV2.name) return null
        val map = mutableMapOf<String, String>()
        for (line in profile.rawConfig.lines()) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        val server = map["server"].orEmpty().ifBlank { profile.host }
        if (server.isBlank()) return null
        val identity = map["identity"].orEmpty().ifBlank { server }
        val authType = map["authType"]?.let {
            runCatching { Ikev2AuthType.valueOf(it) }.getOrNull()
        } ?: Ikev2AuthType.USERNAME_PASSWORD
        val mtu = map["mtu"]?.toIntOrNull()?.coerceIn(1280, 1500) ?: profile.mtu.coerceIn(1280, 1500)
        val caCertPem = map["caCertB64"]?.takeIf { it.isNotBlank() }?.let { b64 ->
            runCatching {
                String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8)
            }.getOrDefault("")
        }.orEmpty()

        return Ikev2Config(
            serverAddr = server,
            identity = identity,
            authType = authType,
            username = profile.authUsername,
            passwordOrPsk = profile.authPassword,
            caCertPem = caCertPem,
            mtu = mtu
        )
    }

    fun parseX509Certificate(pemText: String): X509Certificate? {
        val trimmed = pemText.trim()
        if (trimmed.isBlank()) return null
        return runCatching {
            val factory = CertificateFactory.getInstance("X.509")
            ByteArrayInputStream(trimmed.toByteArray(StandardCharsets.UTF_8)).use { input ->
                factory.generateCertificate(input) as? X509Certificate
            }
        }.getOrNull()
    }

    fun toServerProfile(displayName: String, config: Ikev2Config): VpnServerProfile {
        val cleanName = displayName.trim().ifBlank { "IKEv2 ${config.serverAddr}" }
        val authLabel = when (config.authType) {
            Ikev2AuthType.USERNAME_PASSWORD -> "EAP-MSCHAPv2"
            Ikev2AuthType.PSK -> "IPsec PSK"
        }
        return VpnServerProfile(
            name = cleanName,
            regionLabel = "IKEv2 $authLabel • ${config.serverAddr}",
            countryCode = "IKEv2",
            host = config.serverAddr,
            port = 500,
            protocol = VpnProtocol.IKEV2.name,
            publicKey = authLabel,
            dnsServer = "System / IKEv2",
            virtualIp = "IPsec Dynamic",
            latencyMs = 0,
            isCustom = true,
            isSelected = true,
            isLocalDnsOnly = false,
            addressCidr = "IKEv2/IPsec",
            mtu = config.mtu,
            allowedIps = "0.0.0.0/0",
            rawConfig = encode(config),
            authUsername = config.username,
            authPassword = config.passwordOrPsk
        )
    }
}
