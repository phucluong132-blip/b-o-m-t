package com.example

import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.vpn.BlockCategory
import com.example.vpn.DnsLogFilter
import com.example.vpn.DnsLogOutcome
import com.example.vpn.DnsPacketProcessor
import com.example.vpn.DnsQueryLogBuffer
import com.example.vpn.DnsTransportClient
import com.example.vpn.DomainFilterEngine
import com.example.vpn.FastDnsProbe
import com.example.vpn.Ipv6Status
import com.example.vpn.NetworkDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class VpnUpgradeUnitTest {

    @Test
    fun customRules_strictValidation_dotBoundary_and_priorityOrder() {
        // Strict validation
        assertEquals("example.com", DomainFilterEngine.validateDomainStrict("  HTTPS://Example.COM/path?a=1 ").getOrThrow())
        assertEquals("sub.domain.vn", DomainFilterEngine.validateDomainStrict("*.sub.domain.vn.").getOrThrow())
        assertTrue(DomainFilterEngine.validateDomainStrict("").isFailure)
        assertTrue(DomainFilterEngine.validateDomainStrict("bad domain.com").isFailure)
        assertTrue(DomainFilterEngine.validateDomainStrict("localhost").isFailure)
        assertTrue(DomainFilterEngine.validateDomainStrict("bad..com").isFailure)
        assertTrue(DomainFilterEngine.validateDomainStrict("-bad.com").isFailure)
        assertTrue(DomainFilterEngine.validateDomainStrict("bad-.com").isFailure)
        assertTrue(DomainFilterEngine.validateDomainStrict("inv@lid.com").isFailure)

        // Priority: Allowlist > Custom Blocklist > 5 built-in categories
        val engine = DomainFilterEngine()
        engine.setBuiltInSetsForTest(
            ads = setOf("ads.net"),
            gambling = setOf("bet.org"),
            adult = setOf("xxx.test"),
            piracy = setOf("pirate.to"),
            phishing = setOf("scam.xyz")
        )
        engine.updateRules(
            blockAds = true,
            blockGambling = true,
            blockAdult = true,
            blockPiracy = true,
            blockPhishing = true,
            whitelist = setOf("vip.scam.xyz", "allow.blocked.com"),
            blacklist = setOf("blocked.com", "scam.xyz", "custom.ads.net")
        )

        val allowOverAll = engine.evaluateDetailed("sub.vip.scam.xyz")
        assertEquals(BlockCategory.NONE, allowOverAll.category)
        assertTrue(allowOverAll.isCustomAllow)

        val allowOverCustomBlock = engine.evaluateDetailed("allow.blocked.com")
        assertEquals(BlockCategory.NONE, allowOverCustomBlock.category)
        assertTrue(allowOverCustomBlock.isCustomAllow)

        // Custom blocklist overrides built-in ads category
        val customOverBuiltIn = engine.evaluateDetailed("a.custom.ads.net")
        assertEquals(BlockCategory.CUSTOM, customOverBuiltIn.category)
        assertFalse(customOverBuiltIn.isCustomAllow)

        // Dot boundary: notblocked.com must NOT match blocked.com
        val dotBoundary = engine.evaluateDetailed("notblocked.com")
        assertEquals(BlockCategory.NONE, dotBoundary.category)
        assertFalse(dotBoundary.isCustomAllow)

        // Normal built-in match
        assertEquals(BlockCategory.GAMBLING, engine.evaluateDetailed("m.bet.org").category)
    }

    @Test
    fun dnsQueryLogBuffer_respectsEnabled_300Cap_fifo_filtering_and_clear() {
        val buf = DnsQueryLogBuffer(initialMaxEntries = 300)
        // Disabled by default -> ignores writes
        assertFalse(buf.enabled)
        buf.record("ignored.com", 1, DnsLogOutcome.ALLOWED, "Cloudflare", "DoH", 12)
        assertEquals(0, buf.size())

        buf.enabled = true
        for (i in 1..305) {
            val outcome = when {
                i == 305 -> DnsLogOutcome.ALLOWED_CUSTOM
                i == 304 -> DnsLogOutcome.BLOCKED_CUSTOM
                i % 2 == 0 -> DnsLogOutcome.BLOCKED_FILTER
                else -> DnsLogOutcome.ALLOWED
            }
            buf.record("d$i.example.com", if (i % 2 == 0) 28 else 1, outcome, "detail-$i", "DoT", i)
        }
        assertEquals(300, buf.size())
        val snap = buf.snapshot()
        // Newest first, oldest 5 (d1..d5) evicted FIFO
        assertEquals("d305.example.com", snap.first().domain)
        assertEquals("d6.example.com", snap.last().domain)
        assertFalse(snap.any { it.domain == "d1.example.com" || it.domain == "d5.example.com" })

        val customOnly = DnsQueryLogBuffer.filterEntries(snap, DnsLogFilter.CUSTOM, "")
        assertEquals(2, customOnly.size)
        assertEquals("d305.example.com", customOnly[0].domain)
        assertEquals("d304.example.com", customOnly[1].domain)

        val blockedSearch = DnsQueryLogBuffer.filterEntries(snap, DnsLogFilter.BLOCKED, "d304")
        assertEquals(1, blockedSearch.size)
        assertEquals("d304.example.com", blockedSearch.first().domain)

        val allowedOnly = DnsQueryLogBuffer.filterEntries(snap, DnsLogFilter.ALLOWED, "")
        assertTrue(allowedOnly.all {
            it.outcome == DnsLogOutcome.ALLOWED ||
                it.outcome == DnsLogOutcome.ALLOWED_CUSTOM ||
                it.outcome == DnsLogOutcome.CACHE_HIT
        })

        buf.clear()
        assertEquals(0, buf.size())
        assertTrue(buf.snapshot().isEmpty())
    }

    @Test
    fun dnsFraming_tcBitDetection_and_lengthPrefixedSafetyCaps() {
        val query = FastDnsProbe.buildProbeQueryPacket(0x2345, "one.one.one.one")
        val framed = DnsTransportClient.frameLengthPrefixed(query)
        assertNotNull(framed)
        val expectedLen = query.size
        assertEquals(expectedLen, ((framed!![0].toInt() and 0xFF) shl 8) or (framed[1].toInt() and 0xFF))

        // Reject oversized and too-short messages
        assertNull(DnsTransportClient.frameLengthPrefixed(ByteArray(5)))
        assertNull(DnsTransportClient.frameLengthPrefixed(ByteArray(4097)))

        val reply = buildMinimalDnsReply(txId = 0x2345, truncated = true)
        assertTrue(DnsPacketProcessor.isTruncatedResponse(reply))
        val nonTruncated = buildMinimalDnsReply(txId = 0x2345, truncated = false)
        assertFalse(DnsPacketProcessor.isTruncatedResponse(nonTruncated))

        val framedReply = DnsTransportClient.frameLengthPrefixed(reply)!!
        val readBack = DnsTransportClient.readLengthPrefixed(ByteArrayInputStream(framedReply), 0x2345)
        assertNotNull(readBack)
        assertEquals(reply.size, readBack!!.size)
        // Wrong TX ID rejected
        assertNull(DnsTransportClient.readLengthPrefixed(ByteArrayInputStream(framedReply), 0x9999))
        // Length > 4096 rejected
        val bogusHuge = byteArrayOf(0x10.toByte(), 0x01.toByte()) + ByteArray(20)
        assertNull(DnsTransportClient.readLengthPrefixed(ByteArrayInputStream(bogusHuge), 0x2345))
    }

    @Test
    fun diagnosticsVerdict_and_allSevenProvidersHaveDotHost() {
        assertEquals(7, DnsProvider.entries.size)
        for (p in DnsProvider.entries) {
            assertTrue("Missing dotHost for ${p.name}", p.dotHost.isNotBlank() && p.dotHost.contains('.'))
        }

        val noResp = NetworkDiagnostics.buildDiagnosticVerdict(false, null, null, 100, null, Ipv6Status.IPV4_ONLY)
        assertTrue(noResp.contains("Không phản hồi"))

        val stable = NetworkDiagnostics.buildDiagnosticVerdict(true, 28, 6, 0, DnsProtocol.DOT, Ipv6Status.GOOD)
        assertTrue(stable.contains("ổn định"))
        assertTrue(stable.contains("DoT"))

        val bad = NetworkDiagnostics.buildDiagnosticVerdict(true, 160, 48, 33, DnsProtocol.UDP, Ipv6Status.BROKEN_ROUTE)
        assertTrue(bad.contains("Mất gói cao"))
        assertTrue(bad.contains("Jitter cao"))
        assertTrue(bad.contains("DNS chậm"))
        assertTrue(bad.contains("IPv6"))
    }

    private fun buildMinimalDnsReply(txId: Int, truncated: Boolean): ByteArray {
        val out = ByteArray(12)
        out[0] = ((txId ushr 8) and 0xFF).toByte()
        out[1] = (txId and 0xFF).toByte()
        out[2] = (0x81 or if (truncated) 0x02 else 0x00).toByte()
        out[3] = 0x80.toByte()
        out[5] = 1
        return out
    }
}
