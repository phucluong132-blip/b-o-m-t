package com.example

import com.example.data.local.VpnProtocol
import com.example.ui.viewmodel.AegisViewModel
import com.example.vpn.Ikev2AuthType
import com.example.vpn.Ikev2ConfigCodec
import com.example.vpn.OpenVpnConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenVpnAndIkev2Test {

    @Test
    fun openVpnParser_parsesUdpAndAuthUserPass() {
        val ovpn = """
            client
            dev tun
            proto udp
            remote jp-edge.example.net 1194
            cipher AES-256-GCM
            dhcp-option DNS 8.8.8.8
            auth-user-pass
            <ca>
            -----BEGIN CERTIFICATE-----
            MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8A
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()

        assertTrue(OpenVpnConfigParser.isLikelyOpenVpnConfig(ovpn))
        val res = OpenVpnConfigParser.parse(ovpn, "jp-node.ovpn")
        assertTrue(res.isSuccess)
        val parsed = res.getOrThrow()
        assertEquals("jp-edge.example.net", parsed.host)
        assertEquals(1194, parsed.port)
        assertEquals("UDP", parsed.transportProto)
        assertEquals("AES-256-GCM", parsed.cipher)
        assertEquals("8.8.8.8", parsed.dnsServer)
        assertTrue(parsed.requiresUserPassPrompt)
        assertFalse(parsed.hasInlineAuthUserPass)

        val profile = OpenVpnConfigParser.toServerProfile(parsed, "jp-node.ovpn", "alice", "s3cr3t")
        assertEquals(VpnProtocol.OPENVPN.name, profile.protocol)
        assertEquals("jp-node", profile.name)
        assertEquals("JP", profile.countryCode)
        assertEquals("alice", profile.authUsername)
        assertEquals("s3cr3t", profile.authPassword)
        assertFalse(profile.isLocalDnsOnly)
    }

    @Test
    fun openVpnParser_buildRuntimeConfig_injectsInlineAuthAndOverridesDns() {
        val ovpn = """
            client
            dev tun
            remote vpn.example.org 443 tcp
            dhcp-option DNS 8.8.8.8
            auth-user-pass
            up /etc/openvpn/update-resolv-conf
            script-security 2
        """.trimIndent()

        val runtime = OpenVpnConfigParser.buildRuntimeConfig(
            rawConfig = ovpn,
            username = "bob",
            password = "passWord!",
            adBlockDnsServers = "94.140.14.14, 94.140.15.15"
        )

        assertFalse(runtime.contains("dhcp-option DNS 8.8.8.8"))
        assertTrue(runtime.contains("dhcp-option DNS 94.140.14.14"))
        assertTrue(runtime.contains("dhcp-option DNS 94.140.15.15"))
        assertFalse(runtime.contains("script-security"))
        assertFalse(runtime.contains("up /etc/openvpn"))
        assertTrue(runtime.contains("<auth-user-pass>\nbob\npassWord!\n</auth-user-pass>"))
    }

    @Test
    fun openVpnParser_rejectsWireGuardConfAndMissingRemote() {
        val wg = """
            [Interface]
            PrivateKey = cHJpdmF0ZWtleXNhbXBsZTEyMzQ1Njc4OTAxMjM0NTY=
            [Peer]
            PublicKey = cHVibGlja2V5c2FtcGxlMTIzNDU2Nzg5MDEyMzQ1Njc=
            Endpoint = 1.2.3.4:51820
        """.trimIndent()

        assertFalse(OpenVpnConfigParser.isLikelyOpenVpnConfig(wg))
        assertTrue(OpenVpnConfigParser.parse(wg, "wg.ovpn").isFailure)
        assertTrue(OpenVpnConfigParser.parse("client\ndev tun", "empty.ovpn").isFailure)
    }

    @Test
    fun ikev2Codec_validatesAndRoundTripsEapAndPsk() {
        val eapResult = Ikev2ConfigCodec.validateAndBuild(
            serverAddr = "https://vpn.corp.example/path",
            identity = "",
            authType = Ikev2AuthType.USERNAME_PASSWORD,
            username = "user01",
            passwordOrPsk = "pw123",
            caCertPem = "",
            mtu = 1380
        )
        assertTrue(eapResult.isSuccess)
        val eapProfile = Ikev2ConfigCodec.toServerProfile("Corp IKEv2", eapResult.getOrThrow())
        assertEquals(VpnProtocol.IKEV2.name, eapProfile.protocol)
        assertEquals("vpn.corp.example", eapProfile.host)
        assertEquals(500, eapProfile.port)

        val decoded = Ikev2ConfigCodec.decode(eapProfile)
        assertNotNull(decoded)
        assertEquals("vpn.corp.example", decoded?.serverAddr)
        assertEquals("vpn.corp.example", decoded?.identity)
        assertEquals(Ikev2AuthType.USERNAME_PASSWORD, decoded?.authType)
        assertEquals("user01", decoded?.username)
        assertEquals("pw123", decoded?.passwordOrPsk)
        assertEquals(1380, decoded?.mtu)

        val pskResult = Ikev2ConfigCodec.validateAndBuild(
            serverAddr = "198.51.100.10",
            identity = "gw.internal",
            authType = Ikev2AuthType.PSK,
            username = "",
            passwordOrPsk = "shared-secret-key"
        )
        assertTrue(pskResult.isSuccess)
        val pskProfile = Ikev2ConfigCodec.toServerProfile("PSK Node", pskResult.getOrThrow())
        val decodedPsk = Ikev2ConfigCodec.decode(pskProfile)
        assertEquals(Ikev2AuthType.PSK, decodedPsk?.authType)
        assertEquals("gw.internal", decodedPsk?.identity)
        assertEquals("shared-secret-key", decodedPsk?.passwordOrPsk)
    }

    @Test
    fun ikev2Codec_rejectsInvalidInputsAndBadPem() {
        assertTrue(
            Ikev2ConfigCodec.validateAndBuild(
                serverAddr = "",
                identity = "",
                authType = Ikev2AuthType.PSK,
                username = "",
                passwordOrPsk = "abc"
            ).isFailure
        )
        assertTrue(
            Ikev2ConfigCodec.validateAndBuild(
                serverAddr = "vpn.example.com",
                identity = "vpn.example.com",
                authType = Ikev2AuthType.USERNAME_PASSWORD,
                username = "",
                passwordOrPsk = "pw"
            ).isFailure
        )
        assertTrue(
            Ikev2ConfigCodec.validateAndBuild(
                serverAddr = "vpn.example.com",
                identity = "vpn.example.com",
                authType = Ikev2AuthType.USERNAME_PASSWORD,
                username = "user",
                passwordOrPsk = "pw",
                caCertPem = "NOT A VALID CERTIFICATE"
            ).isFailure
        )
        assertNull(Ikev2ConfigCodec.parseX509Certificate("invalid"))
    }

    @Test
    fun autoRotationPool_includesWireGuardOpenVpnAndIkev2() {
        val local = Ikev2ConfigCodec.toServerProfile(
            "Local",
            Ikev2ConfigCodec.validateAndBuild("1.1.1.1", "", Ikev2AuthType.PSK, "", "k").getOrThrow()
        ).copy(id = 1, isLocalDnsOnly = true, protocol = VpnProtocol.LOCAL_SHIELD.name, rawConfig = "")

        val ovpnParsed = OpenVpnConfigParser.parse("client\nremote ovpn.example.com 1194 udp").getOrThrow()
        val ovpn = OpenVpnConfigParser.toServerProfile(ovpnParsed, "SG.ovpn").copy(id = 2)
        val ikev2 = Ikev2ConfigCodec.toServerProfile(
            "US IKEv2",
            Ikev2ConfigCodec.validateAndBuild("ike.example.com", "", Ikev2AuthType.PSK, "", "k").getOrThrow()
        ).copy(id = 3)

        val pool = listOf(local, ovpn, ikev2)
        assertEquals(2L, AegisViewModel.pickNextRemoteProfile(pool, 1L)?.id)
        assertEquals(3L, AegisViewModel.pickNextRemoteProfile(pool, 2L)?.id)
        assertEquals(2L, AegisViewModel.pickNextRemoteProfile(pool, 3L)?.id)
    }
}
