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
    fun customDnsCapAtFiftyAndMoveBetweenLists() {
        var block = emptySet<String>()
        var allow = emptySet<String>()
        for (i in 1..50) {
            val res = CustomDnsRulesHelper.addToBlocklist(block, allow, "d$i.example.com")
            assertTrue(res.isSuccess)
            val pair = res.getOrThrow()
            block = pair.first
            allow = pair.second
        }
        assertEquals(50, CustomDnsRulesHelper.totalCount(block, allow))

        // 51st distinct domain is rejected
        val overflow = CustomDnsRulesHelper.addToBlocklist(block, allow, "d51.example.com")
        assertTrue(overflow.isFailure)
        assertEquals("LIMIT_REACHED", overflow.exceptionOrNull()?.message)

        // Moving an existing domain from blocklist to allowlist succeeds even at cap
        val moved = CustomDnsRulesHelper.addToAllowlist(block, allow, "d1.example.com")
        assertTrue(moved.isSuccess)
        val (nextBlock, nextAllow) = moved.getOrThrow()
        assertEquals(49, nextBlock.size)
        assertEquals(1, nextAllow.size)
        assertTrue("d1.example.com" in nextAllow)
        assertFalse("d1.example.com" in nextBlock)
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
