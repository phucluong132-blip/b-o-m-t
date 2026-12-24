package com.example

import com.example.data.preferences.DnsProvider
import com.example.data.preferences.VpnMode
import com.example.vpn.AegisVpnService
import com.example.vpn.BlockCategory
import com.example.vpn.DnsPacketProcessor
import com.example.vpn.DnsRamCache
import com.example.vpn.DnsTransport
import com.example.vpn.DomainFilterEngine
import com.example.vpn.FastDnsProbe
import com.example.vpn.NetworkKind
import com.example.vpn.VpnStateHolder
import com.example.vpn.VpnStatus
import com.example.vpn.WireGuardConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class VpnEngineUnitTest {

    @Test
    fun dnsRamCache_lruEviction_swrPrefetch_txIdRewrite() {
        var now = 1_000_000L
        val cache = DnsRamCache(maxEntries = 2, nowMsProvider = { now })

        val resp1 = buildFakeAResponse(txId = 0x1111, ttlSec = 60, rcode = 0)
        val resp2 = buildFakeAResponse(txId = 0x2222, ttlSec = 60, rcode = 0)
        val resp3 = buildFakeAResponse(txId = 0x3333, ttlSec = 60, rcode = 0)

        cache.put("a.com", 1, resp1)
        cache.put("b.com", 1, resp2)
        // Touch a.com so b.com becomes LRU
        val hitA = cache.get("a.com", 1, txId = 0xABCD)
        assertNotNull(hitA)
        assertFalse(hitA!!.isStale)
        assertFalse(hitA.needsPrefetch)
        assertEquals(0xAB.toByte(), hitA.response[0])
        assertEquals(0xCD.toByte(), hitA.response[1])

        // Insert c.com -> evicts b.com
        cache.put("c.com", 1, resp3)
        assertNull(cache.get("b.com", 1, 0x0001))
        assertNotNull(cache.get("a.com", 1, 0x0001))

        // Advance to 85% of TTL -> triggers SWR prefetch
        now += 51_000L
        val prefetchHit = cache.get("a.com", 1, 0x0002)
        assertNotNull(prefetchHit)
        assertTrue(prefetchHit!!.needsPrefetch)
        assertFalse(prefetchHit.isStale)

        // Advance past TTL inside stale window -> still serves stale + needsPrefetch
        now += 20_000L
        val staleHit = cache.get("a.com", 1, 0x0003)
        assertNotNull(staleHit)
        assertTrue(staleHit!!.isStale)
        assertTrue(staleHit.needsPrefetch)

        // Reject SERVFAIL (rcode = 2) and truncated (TC = 1)
        val servfail = buildFakeAResponse(txId = 0x4444, ttlSec = 60, rcode = 2)
        val truncated = buildFakeAResponse(txId = 0x5555, ttlSec = 60, rcode = 0, truncated = true)
        cache.put("bad1.com", 1, servfail)
        cache.put("bad2.com", 1, truncated)
        assertNull(cache.get("bad1.com", 1, 0x4444))
        assertNull(cache.get("bad2.com", 1, 0x5555))
    }

    @Test
    fun dnsPacketProcessor_strictValidation_and_nxDomain() {
        val queryPayload = FastDnsProbe.buildProbeQueryPacket(0x1234, "ads.example.com")
        val ipv4Udp = wrapIpv4Udp(queryPayload, "10.88.0.1", "10.88.0.2", 51234, 53)
        val parsed = DnsPacketProcessor.parseUdpDnsQuery(ipv4Udp, ipv4Udp.size)
        assertNotNull(parsed)
        assertEquals("ads.example.com", parsed!!.domain)
        assertEquals(0x1234, parsed.txId)

        val nx = DnsPacketProcessor.buildNxDomainResponse(parsed)
        assertTrue(DnsPacketProcessor.isValidDnsResponse(nx, 0x1234))
        assertFalse(DnsPacketProcessor.isValidDnsResponse(nx, 0x9999))
        assertEquals(3, nx[3].toInt() and 0x0F) // RCODE = NXDOMAIN

        // Original query (QR=0) must fail response validation
        assertFalse(DnsPacketProcessor.isValidDnsResponse(queryPayload, 0x1234))

        // Source IP & port validation
        assertTrue(DnsPacketProcessor.isValidUdpSource(InetAddress.getByName("1.1.1.1"), 53, "1.1.1.1", 53))
        assertFalse(DnsPacketProcessor.isValidUdpSource(InetAddress.getByName("8.8.8.8"), 53, "1.1.1.1", 53))
        assertFalse(DnsPacketProcessor.isValidUdpSource(InetAddress.getByName("1.1.1.1"), 5353, "1.1.1.1", 53))
    }

    @Test
    fun domainFilterEngine_categories_dotBoundary_and_whitelistOverride() {
        val engine = DomainFilterEngine()
        engine.setBuiltInSetsForTest(
            ads = setOf("ads.com"),
            gambling = setOf("bet88.com"),
            phishing = setOf("scam-bank.xyz")
        )
        engine.updateRules(
            blockAds = true,
            blockGambling = true,
            blockPhishing = true,
            whitelist = setOf("safe.ads.com"),
            blacklist = setOf("custom-block.net")
        )

        assertEquals(BlockCategory.ADS_TRACKERS, engine.evaluate("track.ads.com"))
        // Dot-boundary safety: "notads.com" must NOT match "ads.com"
        assertEquals(BlockCategory.NONE, engine.evaluate("notads.com"))
        // Whitelist overrides built-in blocklist
        assertEquals(BlockCategory.NONE, engine.evaluate("sub.safe.ads.com"))
        assertEquals(BlockCategory.GAMBLING, engine.evaluate("m.bet88.com"))
        assertEquals(BlockCategory.PHISHING_MALWARE, engine.evaluate("https://login.scam-bank.xyz/path"))
        assertEquals(BlockCategory.CUSTOM, engine.evaluate("custom-block.net"))

        // Toggle off gambling independently
        engine.updateRules(
            blockAds = true,
            blockGambling = false,
            blockPhishing = true,
            whitelist = emptySet(),
            blacklist = emptySet()
        )
        assertEquals(BlockCategory.NONE, engine.evaluate("bet88.com"))
        assertEquals(BlockCategory.ADS_TRACKERS, engine.evaluate("ads.com"))

        // Multi-line + hosts format parsing
        val parsed = DomainFilterEngine.parseMultiLineDomains(
            """
            # comment
            https://foo.example.com/abc
            0.0.0.0 bar.test
            *.wild.org
            """.trimIndent()
        )
        assertEquals(setOf("foo.example.com", "bar.test", "wild.org"), parsed)
    }

    @Test
    fun fastDnsProbe_perNetworkMemory_and_qualityStats() {
        FastDnsProbe.clearRememberedFor()
        FastDnsProbe.rememberFastest(NetworkKind.WIFI, "94.140.14.14")
        FastDnsProbe.rememberFastest(NetworkKind.CELLULAR, "1.1.1.1")

        val wifiOrder = FastDnsProbe.orderedCandidateIps(DnsProvider.GOOGLE, NetworkKind.WIFI, raceEnabled = true)
        val cellOrder = FastDnsProbe.orderedCandidateIps(DnsProvider.GOOGLE, NetworkKind.CELLULAR, raceEnabled = true)
        assertEquals("94.140.14.14", wifiOrder.first())
        assertEquals("1.1.1.1", cellOrder.first())

        val okStats = FastDnsProbe.computeQualityStats("1.1.1.1", 4, listOf(20, 30, 26))
        assertTrue(okStats.responded)
        assertEquals(25, okStats.avgLatencyMs)
        assertEquals(7, okStats.jitterMs)
        assertEquals(25, okStats.packetLossPercent)

        val failStats = FastDnsProbe.computeQualityStats("1.1.1.1", 4, emptyList())
        assertFalse(failStats.responded)
        assertNull(failStats.avgLatencyMs)
        assertEquals(100, failStats.packetLossPercent)
    }

    @Test
    fun wireGuardParser_redactsPrivateKey_and_appliesOverrides() {
        val sampleConf = """
            [Interface]
            PrivateKey = SUPER_SECRET_PRIVATE_KEY_DO_NOT_LOG=
            Address = 10.66.66.2/32
            DNS = 1.1.1.1
            MTU = 1420

            [Peer]
            PublicKey = PEER_PUBLIC_KEY=
            Endpoint = vpn.example.com:51820
            AllowedIPs = 0.0.0.0/0, ::/0
        """.trimIndent()

        val parsed = WireGuardConfigParser.parse(sampleConf, "home.conf").getOrThrow()
        assertEquals("vpn.example.com:51820", parsed.endpoint)
        assertFalse(parsed.toString().contains("SUPER_SECRET_PRIVATE_KEY"))

        val routed = WireGuardConfigParser.buildRoutedConfig(
            rawConfig = parsed.rawConfig,
            excludedPackages = listOf("com.game.app", "com.example"),
            appPackageName = "com.example",
            overrideDns = "94.140.14.14, 94.140.15.15",
            overrideMtu = 1280
        )
        assertTrue(routed.contains("DNS = 94.140.14.14, 94.140.15.15"))
        assertTrue(routed.contains("MTU = 1280"))
        assertTrue(routed.contains("ExcludedApplications = com.game.app"))
        assertFalse(routed.contains("ExcludedApplications = com.example"))
    }

    @Test
    fun gameFocus_emptyOrUninstalledOrSelfOnly_returnsEmptyAndBlocksTunnel() {
        val ownPkg = "com.aistudio.aegisguard.vxkptm"
        assertTrue(
            AegisVpnService.resolveGameFocusAllowedPackages(emptySet(), ownPkg) { true }.isEmpty()
        )
        assertTrue(
            AegisVpnService.resolveGameFocusAllowedPackages(setOf(ownPkg, "   "), ownPkg) { true }.isEmpty()
        )
        assertTrue(
            AegisVpnService.resolveGameFocusAllowedPackages(setOf("com.gone.app"), ownPkg) { false }.isEmpty()
        )
        val filtered = AegisVpnService.resolveGameFocusAllowedPackages(
            selectedPackages = setOf(ownPkg, "com.social.bg", "com.gone.app", "com.social.bg"),
            ownPackageName = ownPkg,
            isInstalled = { it == "com.social.bg" }
        )
        assertEquals(listOf("com.social.bg"), filtered)
    }

    @Test
    fun wireGuardParser_keepAlive25s_addedOnlyWhenAbsent() {
        val withoutKeepAlive = """
            [Interface]
            PrivateKey = SECRET_KEY=
            Address = 10.66.66.2/32
            DNS = 1.1.1.1

            [Peer]
            PublicKey = PEER_KEY=
            Endpoint = vpn.example.com:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val injected = WireGuardConfigParser.buildRoutedConfig(
            rawConfig = withoutKeepAlive,
            excludedPackages = emptyList(),
            appPackageName = "com.example",
            overrideDns = null,
            overrideMtu = null,
            ensureKeepAlive25s = true
        )
        assertTrue(injected.contains("PersistentKeepalive = 25"))

        val withExisting = """
            [Interface]
            PrivateKey = SECRET_KEY=
            Address = 10.66.66.2/32

            [Peer]
            PublicKey = PEER_KEY=
            Endpoint = vpn.example.com:51820
            AllowedIPs = 0.0.0.0/0
            PersistentKeepalive = 15
        """.trimIndent()
        val preserved = WireGuardConfigParser.buildRoutedConfig(
            rawConfig = withExisting,
            excludedPackages = emptyList(),
            appPackageName = "com.example",
            overrideDns = null,
            overrideMtu = null,
            ensureKeepAlive25s = true
        )
        assertTrue(preserved.contains("PersistentKeepalive = 15"))
        assertFalse(preserved.contains("PersistentKeepalive = 25"))
    }

    @Test
    fun vpnStateHolder_startSwitchStop_resetsCleanly() {
        val holder = VpnStateHolder()
        assertFalse(holder.state.value.isActive)
        assertEquals(VpnStatus.DISCONNECTED, holder.state.value.status)

        holder.setWireGuardConnected("1.2.3.4:51820", "1.1.1.1")
        assertTrue(holder.state.value.isActive)
        assertEquals(VpnMode.WIREGUARD, holder.state.value.activeMode)

        // Switching to DNS resets WireGuard endpoint & bytes
        holder.setDnsFilterConnected("94.140.14.14", "AdGuard DNS", DnsTransport.DOH)
        assertEquals(VpnMode.DNS_FILTER, holder.state.value.activeMode)
        assertEquals("", holder.state.value.wgEndpoint)
        assertEquals(DnsTransport.DOH, holder.state.value.activeTransport)

        // Stopping clears active state completely
        holder.setDisconnected()
        assertFalse(holder.state.value.isActive)
        assertEquals(VpnStatus.DISCONNECTED, holder.state.value.status)
        assertNull(holder.state.value.activeMode)
        assertEquals(DnsTransport.NONE, holder.state.value.activeTransport)
        assertEquals("", holder.state.value.wgEndpoint)
    }

    private fun buildFakeAResponse(
        txId: Int,
        ttlSec: Int,
        rcode: Int,
        truncated: Boolean = false
    ): ByteArray {
        // Minimal header + 1 question ("a.com" A IN) + 1 A answer
        val out = ByteArray(12 + 11 + 16)
        out[0] = ((txId ushr 8) and 0xFF).toByte()
        out[1] = (txId and 0xFF).toByte()
        out[2] = (0x81 or (if (truncated) 0x02 else 0x00)).toByte()
        out[3] = (0x80 or (rcode and 0x0F)).toByte()
        out[4] = 0; out[5] = 1 // QDCOUNT
        out[6] = 0; out[7] = 1 // ANCOUNT
        // Question: 1 'a' 3 "com" 0
        out[12] = 1; out[13] = 'a'.code.toByte()
        out[14] = 3; out[15] = 'c'.code.toByte(); out[16] = 'o'.code.toByte(); out[17] = 'm'.code.toByte()
        out[18] = 0
        out[19] = 0; out[20] = 1 // QTYPE = A
        out[21] = 0; out[22] = 1 // QCLASS = IN
        // Answer pointer to offset 12
        out[23] = 0xC0.toByte(); out[24] = 12
        out[25] = 0; out[26] = 1 // TYPE = A
        out[27] = 0; out[28] = 1 // CLASS = IN
        out[29] = ((ttlSec ushr 24) and 0xFF).toByte()
        out[30] = ((ttlSec ushr 16) and 0xFF).toByte()
        out[31] = ((ttlSec ushr 8) and 0xFF).toByte()
        out[32] = (ttlSec and 0xFF).toByte()
        out[33] = 0; out[34] = 4 // RDLENGTH
        out[35] = 1; out[36] = 2; out[37] = 3; out[38] = 4
        return out
    }

    private fun wrapIpv4Udp(
        payload: ByteArray,
        srcIp: String,
        dstIp: String,
        srcPort: Int,
        dstPort: Int
    ): ByteArray {
        val udpLen = 8 + payload.size
        val total = 20 + udpLen
        val buf = ByteArray(total)
        buf[0] = 0x45.toByte()
        buf[2] = ((total ushr 8) and 0xFF).toByte()
        buf[3] = (total and 0xFF).toByte()
        buf[9] = 17.toByte() // UDP
        System.arraycopy(InetAddress.getByName(srcIp).address, 0, buf, 12, 4)
        System.arraycopy(InetAddress.getByName(dstIp).address, 0, buf, 16, 4)
        buf[20] = ((srcPort ushr 8) and 0xFF).toByte()
        buf[21] = (srcPort and 0xFF).toByte()
        buf[22] = ((dstPort ushr 8) and 0xFF).toByte()
        buf[23] = (dstPort and 0xFF).toByte()
        buf[24] = ((udpLen ushr 8) and 0xFF).toByte()
        buf[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(payload, 0, buf, 28, payload.size)
        return buf
    }
}
