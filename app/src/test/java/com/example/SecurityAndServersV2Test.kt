package com.example

import android.net.wifi.WifiInfo
import com.example.data.local.RuleCategory
import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.UserSecurityPreferences
import com.example.system.NetworkTransportType
import com.example.system.WifiSecurityAuditHelper
import com.example.system.WifiSecurityLevel
import com.example.ui.screens.ServerFilterChip
import com.example.ui.screens.ServersFilterHelper
import com.example.vpn.CustomDnsRulesHelper
import com.example.vpn.DomainFilterEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecurityAndServersV2Test {

    @Test
    fun customDnsNormalizeAndValidate() {
        assertEquals("ads.example.com", CustomDnsRulesHelper.normalizeDomain("https://ADS.Example.com:8443/path?x=1"))
        assertEquals("tracker.net", CustomDnsRulesHelper.normalizeDomain("*.tracker.net."))
        assertNull(CustomDnsRulesHelper.normalizeDomain(""))
        assertNull(CustomDnsRulesHelper.normalizeDomain("localhost"))
        assertNull(CustomDnsRulesHelper.normalizeDomain("bad domain.com"))
    }

    @Test
    fun customDnsCapAtThreeHundredAndMoveBetweenLists() {
        var block = emptySet<String>()
        var allow = emptySet<String>()
        for (i in 1..300) {
            val res = CustomDnsRulesHelper.addToBlocklist(block, allow, "d$i.example.com")
            assertTrue(res.isSuccess)
            val pair = res.getOrThrow()
            block = pair.first
            allow = pair.second
        }
        assertEquals(300, CustomDnsRulesHelper.totalCount(block, allow))

        // 301st distinct domain is rejected
        val overflow = CustomDnsRulesHelper.addToBlocklist(block, allow, "d301.example.com")
        assertTrue(overflow.isFailure)
        assertEquals("LIMIT_REACHED", overflow.exceptionOrNull()?.message)

        // Moving an existing domain from blocklist to allowlist succeeds even at cap
        val moved = CustomDnsRulesHelper.addToAllowlist(block, allow, "d1.example.com")
        assertTrue(moved.isSuccess)
        val (nextBlock, nextAllow) = moved.getOrThrow()
        assertEquals(299, nextBlock.size)
        assertEquals(1, nextAllow.size)
        assertTrue("d1.example.com" in nextAllow)
        assertFalse("d1.example.com" in nextBlock)
    }

    @Test
    fun customDnsBatchMultiLinePasteAndWildcardSubdomains() {
        val raw = """
            https://Ads.Example.com/banner?a=1
            http://TRACKER.foo.net:443/, *.sub.bar.org.
            localhost
            ads.example.com
        """.trimIndent()
        val batchRes = CustomDnsRulesHelper.addMultipleToBlocklist(emptySet(), emptySet(), raw)
        assertTrue(batchRes.isSuccess)
        val batch = batchRes.getOrThrow()
        assertEquals(3, batch.addedCount)
        assertEquals(1, batch.invalidCount)
        assertTrue(CustomDnsRulesHelper.matchesDomainOrSubdomain("a.b.example.com", batch.blocklist).not())
        assertTrue(CustomDnsRulesHelper.matchesDomainOrSubdomain("pixel.ads.example.com", batch.blocklist))
        assertTrue(CustomDnsRulesHelper.matchesDomainOrSubdomain("deep.sub.bar.org", batch.blocklist))
    }

    @Test
    fun customDnsIpv4Validation() {
        assertTrue(CustomDnsRulesHelper.isValidIpv4("1.1.1.2"))
        assertTrue(CustomDnsRulesHelper.isValidIpv4("208.67.222.222"))
        assertTrue(CustomDnsRulesHelper.isValidIpv4("94.140.14.14"))
        assertFalse(CustomDnsRulesHelper.isValidIpv4(""))
        assertFalse(CustomDnsRulesHelper.isValidIpv4("0.0.0.0"))
        assertFalse(CustomDnsRulesHelper.isValidIpv4("255.255.255.255"))
        assertFalse(CustomDnsRulesHelper.isValidIpv4("999.1.1.1"))
        assertFalse(CustomDnsRulesHelper.isValidIpv4("1.2.3"))
        assertFalse(CustomDnsRulesHelper.isValidIpv4("01.2.3.4"))
        assertFalse(CustomDnsRulesHelper.isValidIpv4("dns.google"))
    }

    @Test
    fun customDnsDiagnoseDomainIdentifiesSource() {
        val allow = setOf("safe.doubleclick.net")
        val block = setOf("myblock.example")

        val allowRes = CustomDnsRulesHelper.diagnoseDomain(
            "https://safe.doubleclick.net/ok", block, allow, true, true
        )
        assertFalse(allowRes.isBlocked)
        assertEquals(CustomDnsRulesHelper.DomainCheckSource.CUSTOM_ALLOWLIST, allowRes.source)

        val customBlockRes = CustomDnsRulesHelper.diagnoseDomain(
            "api.myblock.example", block, allow, false, false
        )
        assertTrue(customBlockRes.isBlocked)
        assertEquals(CustomDnsRulesHelper.DomainCheckSource.CUSTOM_BLOCKLIST, customBlockRes.source)
        assertEquals("myblock.example", customBlockRes.matchedRule)

        val adsRes = CustomDnsRulesHelper.diagnoseDomain(
            "stats.doubleclick.net", block, allow, true, true
        )
        assertTrue(adsRes.isBlocked)
        assertEquals(CustomDnsRulesHelper.DomainCheckSource.BUILTIN_ADS_TRACKERS, adsRes.source)

        val gamblingRes = CustomDnsRulesHelper.diagnoseDomain(
            "m.1xbet.com", block, allow, true, true
        )
        assertTrue(gamblingRes.isBlocked)
        assertEquals(CustomDnsRulesHelper.DomainCheckSource.BUILTIN_GAMBLING_PHISHING, gamblingRes.source)

        val allowedRes = CustomDnsRulesHelper.diagnoseDomain(
            "example.org", block, allow, true, true
        )
        assertFalse(allowedRes.isBlocked)
        assertEquals(CustomDnsRulesHelper.DomainCheckSource.ALLOWED, allowedRes.source)
    }

    @Test
    fun dnsBlockedPayloadReturnsZeroIpForAAndAaaaAndNxDomainOtherwise() {
        fun buildQuery(domain: String, qtype: Int): ByteArray {
            val out = ArrayList<Byte>()
            out.add(0x12); out.add(0x34) // ID
            out.add(0x01); out.add(0x00) // RD=1
            out.add(0x00); out.add(0x01) // QDCOUNT=1
            repeat(6) { out.add(0x00) }  // AN/NS/AR=0
            for (label in domain.split('.')) {
                out.add(label.length.toByte())
                for (c in label) out.add(c.code.toByte())
            }
            out.add(0x00)
            out.add(((qtype ushr 8) and 0xFF).toByte())
            out.add((qtype and 0xFF).toByte())
            out.add(0x00); out.add(0x01) // IN
            return out.toByteArray()
        }

        val qA = buildQuery("ads.example.com", 1)
        val rA = com.example.vpn.DnsPacketProcessor.buildBlockedDnsPayload(qA)
        assertEquals(0x80.toByte(), rA[3]) // NOERROR + RA=1
        assertEquals(1, rA[7].toInt() and 0xFF) // ANCOUNT=1
        assertEquals(4, rA[rA.size - 5].toInt() and 0xFF) // RDLENGTH=4
        assertTrue(rA.takeLast(4).all { it == 0.toByte() }) // 0.0.0.0

        val qAaaa = buildQuery("ads.example.com", 28)
        val rAaaa = com.example.vpn.DnsPacketProcessor.buildBlockedDnsPayload(qAaaa)
        assertEquals(0x80.toByte(), rAaaa[3]) // NOERROR + RA=1
        assertEquals(1, rAaaa[7].toInt() and 0xFF) // ANCOUNT=1
        assertEquals(16, rAaaa[rAaaa.size - 17].toInt() and 0xFF) // RDLENGTH=16
        assertTrue(rAaaa.takeLast(16).all { it == 0.toByte() }) // ::

        val qTxt = buildQuery("ads.example.com", 16)
        val rTxt = com.example.vpn.DnsPacketProcessor.buildBlockedDnsPayload(qTxt)
        assertEquals(0x83.toByte(), rTxt[3]) // NXDOMAIN + RA=1
        assertEquals(0, rTxt[7].toInt() and 0xFF) // ANCOUNT=0
    }

    @Test
    fun domainFilterEngineAppliesCustomDnsAllowOverBlock() {
        val engine = DomainFilterEngine()
        val prefs = UserSecurityPreferences(
            customDnsBlocklist = setOf("blocked.test", "override.test"),
            customDnsAllowlist = setOf("override.test")
        )
        engine.updateRules(emptyList(), prefs)

        val blockedDecision = engine.evaluate("sub.blocked.test")
        assertTrue(blockedDecision.isBlocked)
        assertEquals(RuleCategory.CUSTOM_BLOCK, blockedDecision.matchedCategory)

        val allowedDecision = engine.evaluate("api.override.test")
        assertFalse(allowedDecision.isBlocked)
    }

    @Test
    fun wifiSecurityAuditClassifiesOpenWpa3AndUnexpectedDns() {
        val openWifi = WifiSecurityAuditHelper.classify(
            transportType = NetworkTransportType.WIFI,
            networkName = "CafeFree",
            wifiSecurityType = WifiInfo.SECURITY_TYPE_OPEN,
            activeDnsServers = listOf("1.1.1.1"),
            isVpnActive = false
        )
        assertEquals(WifiSecurityLevel.OPEN_DANGEROUS, openWifi.securityLevel)
        assertTrue(openWifi.needsVpnProtection)

        val wpa3Trusted = WifiSecurityAuditHelper.classify(
            transportType = NetworkTransportType.WIFI,
            networkName = "Home5G",
            wifiSecurityType = WifiInfo.SECURITY_TYPE_SAE,
            activeDnsServers = listOf("1.1.1.1"),
            isVpnActive = false
        )
        assertEquals(WifiSecurityLevel.WPA3, wpa3Trusted.securityLevel)
        assertFalse(wpa3Trusted.needsVpnProtection)

        val wpa2StrangeDns = WifiSecurityAuditHelper.classify(
            transportType = NetworkTransportType.WIFI,
            networkName = "Office",
            wifiSecurityType = WifiInfo.SECURITY_TYPE_PSK,
            activeDnsServers = listOf("203.0.113.55"),
            isVpnActive = false
        )
        assertEquals(WifiSecurityLevel.WPA2, wpa2StrangeDns.securityLevel)
        assertTrue(wpa2StrangeDns.hasUnexpectedDns)
        assertTrue(wpa2StrangeDns.needsVpnProtection)

        val vpnProtected = WifiSecurityAuditHelper.classify(
            transportType = NetworkTransportType.WIFI,
            networkName = "CafeFree",
            wifiSecurityType = WifiInfo.SECURITY_TYPE_OPEN,
            activeDnsServers = listOf("203.0.113.55"),
            isVpnActive = true
        )
        assertFalse(vpnProtected.needsVpnProtection)
    }

    @Test
    fun serversFilterSortsFavoritesAndPingAndPicksFastest() {
        val list = listOf(
            VpnServerProfile(1L, "Local DNS", "Local", "VN", "1.1.1.1", 53, VpnProtocol.LOCAL_SHIELD.name, latencyMs = 45, isLocalDnsOnly = true),
            VpnServerProfile(2L, "SG WireGuard", "Singapore", "SG", "10.0.0.1", 51820, VpnProtocol.WIREGUARD.name, latencyMs = 80),
            VpnServerProfile(3L, "JP OpenVPN", "Japan", "JP", "10.0.0.2", 1194, VpnProtocol.OPENVPN.name, latencyMs = 28),
            VpnServerProfile(4L, "US IKEv2", "USA", "US", "10.0.0.3", 500, VpnProtocol.IKEV2.name, latencyMs = -1)
        )

        val favAndPing = ServersFilterHelper.filterAndSort(
            servers = list,
            query = "",
            chip = ServerFilterChip.ALL,
            favoriteIds = setOf("2"),
            sortByPing = true
        )
        // Favorite (id=2) comes first even with higher latency, then lowest ping (3=28ms, 1=45ms), then timeout (4=-1)
        assertEquals(listOf(2L, 3L, 1L, 4L), favAndPing.map { it.id })

        val wgOnly = ServersFilterHelper.filterAndSort(
            servers = list,
            query = "sg",
            chip = ServerFilterChip.WIREGUARD,
            favoriteIds = emptySet(),
            sortByPing = false
        )
        assertEquals(listOf(2L), wgOnly.map { it.id })

        assertEquals(3L, ServersFilterHelper.pickFastestServer(list)?.id)
    }
}
