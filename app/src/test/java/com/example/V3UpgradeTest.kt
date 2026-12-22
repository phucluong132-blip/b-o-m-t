package com.example

import com.example.data.local.RuleCategory
import com.example.data.local.VpnProtocol
import com.example.location.MockLocationJumpPlanner
import com.example.vpn.CustomDnsRulesHelper
import com.example.vpn.DnsRamCache
import com.example.vpn.HotspotProxyServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.random.Random

class V3UpgradeTest {

    @Test
    fun builtInFilterBlocksAdsAndSubdomains() {
        assertEquals(
            RuleCategory.AD,
            CustomDnsRulesHelper.shouldBlockBuiltIn("doubleclick.net", blockAdsAndTrackers = true, blockGamblingPhishing = false)
        )
        assertEquals(
            RuleCategory.AD,
            CustomDnsRulesHelper.shouldBlockBuiltIn("ads.sub.doubleclick.net", blockAdsAndTrackers = true, blockGamblingPhishing = false)
        )
        assertNull(
            CustomDnsRulesHelper.shouldBlockBuiltIn("ads.sub.doubleclick.net", blockAdsAndTrackers = false, blockGamblingPhishing = false)
        )
    }

    @Test
    fun builtInFilterBlocksGamblingAndPhishingAndAllowlistWins() {
        assertEquals(
            RuleCategory.GAMBLING,
            CustomDnsRulesHelper.shouldBlockBuiltIn("m.1xbet.com", blockAdsAndTrackers = false, blockGamblingPhishing = true)
        )
        assertEquals(
            RuleCategory.GAMBLING,
            CustomDnsRulesHelper.shouldBlockBuiltIn("promo.sunwin.vin", blockAdsAndTrackers = false, blockGamblingPhishing = true)
        )
        // Custom allowlist overrides built-in filter
        assertNull(
            CustomDnsRulesHelper.shouldBlockDomain(
                domain = "m.1xbet.com",
                customBlocklist = emptySet(),
                customAllowlist = setOf("1xbet.com"),
                blockAdsAndTrackers = true,
                blockGamblingPhishing = true
            )
        )
        assertEquals(
            RuleCategory.CUSTOM_BLOCK,
            CustomDnsRulesHelper.shouldBlockDomain(
                domain = "sub.blocked.example",
                customBlocklist = setOf("blocked.example"),
                customAllowlist = emptySet(),
                blockAdsAndTrackers = false,
                blockGamblingPhishing = false
            )
        )
    }

    @Test
    fun dnsRamCacheCapsAt200ExpiresAndPatchesTransactionId() {
        DnsRamCache.clear()
        val query = ByteArray(20).apply {
            this[0] = 0x12
            this[1] = 0x34
            this[2] = 0x01
        }
        val response = ByteArray(20).apply {
            this[0] = 0xAA.toByte()
            this[1] = 0xBB.toByte()
            this[2] = 0x81.toByte()
            this[3] = 0x80.toByte()
        }
        for (i in 0 until 230) {
            DnsRamCache.put("d$i.example:1", response, response.size, ttlMillis = 60_000L, nowMillis = 1000L)
        }
        assertEquals(DnsRamCache.MAX_ENTRIES, DnsRamCache.size())

        val out = ByteArray(64)
        val len = DnsRamCache.getInto("d229.example:1", query, out, nowMillis = 2000L)
        assertEquals(response.size, len)
        assertEquals(0x12.toByte(), out[0])
        assertEquals(0x34.toByte(), out[1])

        // Soft-stale entry within STALE_GRACE_MS still returns immediately for SWR and flags needsRevalidate
        val staleLookup = DnsRamCache.getWithStatusInto("d229.example:1", query, out, nowMillis = 70_000L)
        assertEquals(response.size, staleLookup.length)
        assertTrue(staleLookup.isStale)
        assertTrue(staleLookup.needsRevalidate)

        // Hard-expired entry past ttl + STALE_GRACE_MS returns -1
        val expiredLen = DnsRamCache.getInto("d229.example:1", query, out, nowMillis = 125_000L)
        assertEquals(-1, expiredLen)
        DnsRamCache.clear()
    }

    @Test
    fun hotspotProxyParsesHttpAndConnectTargets() {
        val connect = HotspotProxyServer.parseRequestTarget(
            requestLine = "CONNECT ads.doubleclick.net:443 HTTP/1.1",
            fullHeaders = "CONNECT ads.doubleclick.net:443 HTTP/1.1\r\nHost: ads.doubleclick.net:443\r\n\r\n"
        )
        assertNotNull(connect)
        assertEquals("ads.doubleclick.net", connect!!.host)
        assertEquals(443, connect.port)
        assertTrue(connect.isConnectTunnel)

        val http = HotspotProxyServer.parseRequestTarget(
            requestLine = "GET http://Example.COM:8080/test HTTP/1.1",
            fullHeaders = "GET http://Example.COM:8080/test HTTP/1.1\r\nHost: Example.COM:8080\r\n\r\n"
        )
        assertNotNull(http)
        assertEquals("example.com", http!!.host)
        assertEquals(8080, http.port)

        val forbidden = HotspotProxyServer.buildForbiddenResponse("ads.doubleclick.net").toString(Charsets.UTF_8)
        assertTrue(forbidden.startsWith("HTTP/1.1 403 Forbidden"))
    }

    @Test
    fun mockLocationJumpPlannerStaysWithinRadiusAndCyclesOrShuffles() {
        val baseLat = 21.028511
        val baseLng = 105.854444
        val radiusMeters = 2000
        val rng = Random(42)
        repeat(25) {
            val (lat, lng) = MockLocationJumpPlanner.computeRandomPoint(baseLat, baseLng, radiusMeters, rng)
            val dy = (lat - baseLat) * 111_320.0
            val dx = (lng - baseLng) * 111_320.0 * cos(Math.toRadians(baseLat))
            val dist = hypot(dx, dy)
            assertTrue("Expected distance <= $radiusMeters but got $dist", dist <= radiusMeters + 5.0)
        }

        // Sequential wrap-around
        assertEquals(1, MockLocationJumpPlanner.pickNextSavedIndex(0, 3, shuffle = false))
        assertEquals(2, MockLocationJumpPlanner.pickNextSavedIndex(1, 3, shuffle = false))
        assertEquals(0, MockLocationJumpPlanner.pickNextSavedIndex(2, 3, shuffle = false))

        // Shuffle avoids repeating current index when size >= 2
        val shuffled = MockLocationJumpPlanner.pickNextSavedIndex(1, 3, shuffle = true, random = rng)
        assertNotEquals(1, shuffled)
        assertTrue(shuffled in 0..2)

        // Single/empty list returns 0 safely
        assertEquals(0, MockLocationJumpPlanner.pickNextSavedIndex(0, 1, shuffle = true))
    }

    @Test
    fun proxyProtocolsExist() {
        assertEquals("HTTP Proxy", VpnProtocol.HTTP_PROXY.displayName)
        assertEquals("SOCKS5 Proxy", VpnProtocol.SOCKS5_PROXY.displayName)
    }
}
