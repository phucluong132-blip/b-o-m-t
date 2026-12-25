package com.example

import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.UserPreferencesRepository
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
import com.example.vpn.WireGuardTunnelManager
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
        val hitA = cache.get("a.com", 1, txId = 0xABCD)
        assertNotNull(hitA)
        assertFalse(hitA!!.isStale)
        assertFalse(hitA.needsPrefetch)
        assertEquals(0xAB.toByte(), hitA.response[0])
        assertEquals(0xCD.toByte(), hitA.response[1])

        cache.put("c.com", 1, resp3)
        assertNull(cache.get("b.com", 1, 0x0001))
        assertNotNull(cache.get("a.com", 1, 0x0001))

        now += 51_000L
        val prefetchHit = cache.get("a.com", 1, 0x0002)
        assertNotNull(prefetchHit)
        assertTrue(prefetchHit!!.needsPrefetch)
        assertFalse(prefetchHit.isStale)

        now += 20_000L
        val staleHit = cache.get("a.com", 1, 0x0003)
        assertNotNull(staleHit)
        assertTrue(staleHit!!.isStale)
        assertTrue(staleHit.needsPrefetch)

        val servfail = buildFakeAResponse(txId = 0x4444, ttlSec = 60, rcode = 2)
        val truncated = buildFakeAResponse(txId = 0x5555, ttlSec = 60, rcode = 0, truncated = true)
        cache.put("bad1.com", 1, servfail)
        cache.put("bad2.com", 1, truncated)
        assertNull(cache.get("bad1.com", 1, 0x4444))
        assertNull(cache.get("bad2.com", 1, 0x5555))
    }

    @Test
    fun dnsPacketProcessor_strictValidation_checksum_nxDomain_and_noData() {
        val queryPayload = FastDnsProbe.buildProbeQueryPacket(0x1234, "ads.example.com")
        val ipv4Udp = wrapIpv4Udp(queryPayload, "10.88.0.1", "10.88.0.2", 51234, 53)
        val parsed = DnsPacketProcessor.parseUdpDnsQuery(ipv4Udp, ipv4Udp.size)
        assertNotNull(parsed)
        assertEquals("ads.example.com", parsed!!.domain)
        assertEquals(0x1234, parsed.txId)

        val nx = DnsPacketProcessor.buildNxDomainResponse(parsed)
        assertTrue(DnsPacketProcessor.isValidDnsResponse(nx, 0x1234))
        assertFalse(DnsPacketProcessor.isValidDnsResponse(nx, 0x9999))
        assertEquals(3, nx[3].toInt() and 0x0F)

        val noData = DnsPacketProcessor.buildNoDataResponse(parsed)
        assertTrue(DnsPacketProcessor.isValidDnsResponse(noData, 0x1234))
        assertEquals(0, noData[3].toInt() and 0x0F)

        // Verify IPv4 UDP checksum is non-zero in built response packet
        val respPkt = DnsPacketProcessor.buildUdpResponsePacket(parsed, nx)
        val udpChecksum = ((respPkt[26].toInt() and 0xFF) shl 8) or (respPkt[27].toInt() and 0xFF)
        assertTrue(udpChecksum != 0)

        assertFalse(DnsPacketProcessor.isValidDnsResponse(queryPayload, 0x1234))
        assertTrue(DnsPacketProcessor.isValidUdpSource(InetAddress.getByName("1.1.1.1"), 53, "1.1.1.1", 53))
        assertFalse(DnsPacketProcessor.isValidUdpSource(InetAddress.getByName("8.8.8.8"), 53, "1.1.1.1", 53))
        assertFalse(DnsPacketProcessor.isValidUdpSource(InetAddress.getByName("1.1.1.1"), 5353, "1.1.1.1", 53))
    }

    @Test
    fun domainFilterEngine_allFiveCategories_dotBoundary_and_whitelistOverride() {
        val engine = DomainFilterEngine()
        engine.setBuiltInSetsForTest(
            ads = setOf("ads.com"),
            gambling = setOf("bet88.com"),
            adult = setOf("adult-site.xxx"),
            piracy = setOf("pirate-stream.to"),
            phishing = setOf("scam-bank.xyz")
        )
        engine.updateRules(
            blockAds = true,
            blockGambling = true,
            blockAdult = true,
            blockPiracy = true,
            blockPhishing = true,
            whitelist = setOf("safe.ads.com"),
            blacklist = setOf("custom-block.net")
        )

        assertEquals(BlockCategory.ADS_TRACKERS, engine.evaluate("track.ads.com"))
        assertEquals(BlockCategory.NONE, engine.evaluate("notads.com"))
        assertEquals(BlockCategory.NONE, engine.evaluate("sub.safe.ads.com"))
        assertEquals(BlockCategory.GAMBLING, engine.evaluate("m.bet88.com"))
        assertEquals(BlockCategory.ADULT_NSFW, engine.evaluate("cdn.adult-site.xxx"))
        assertEquals(BlockCategory.PIRACY_SPAM, engine.evaluate("www.pirate-stream.to"))
        assertEquals(BlockCategory.PHISHING_MALWARE, engine.evaluate("https://login.scam-bank.xyz/path"))
        assertEquals(BlockCategory.CUSTOM, engine.evaluate("custom-block.net"))

        // Toggle off Adult & Piracy independently
        engine.updateRules(
            blockAds = true,
            blockGambling = false,
            blockAdult = false,
            blockPiracy = false,
            blockPhishing = true,
            whitelist = emptySet(),
            blacklist = emptySet()
        )
        assertEquals(BlockCategory.NONE, engine.evaluate("bet88.com"))
        assertEquals(BlockCategory.NONE, engine.evaluate("adult-site.xxx"))
        assertEquals(BlockCategory.NONE, engine.evaluate("pirate-stream.to"))
        assertEquals(BlockCategory.ADS_TRACKERS, engine.evaluate("ads.com"))
        assertEquals(BlockCategory.PHISHING_MALWARE, engine.evaluate("scam-bank.xyz"))

        // BOM + CRLF + hosts format parsing
        val parsed = DomainFilterEngine.parseMultiLineDomains(
            "\uFEFF# comment\r\nhttps://foo.example.com/abc\r\n0.0.0.0 bar.test\r\n*.wild.org"
        )
        assertEquals(setOf("foo.example.com", "bar.test", "wild.org"), parsed)
    }

    @Test
    fun fastDnsProbe_perNetworkMemory_and_qualityVerdict() {
        FastDnsProbe.clearRememberedFor()
        FastDnsProbe.rememberFastest(NetworkKind.WIFI, "94.140.14.15")
        FastDnsProbe.rememberFastest(NetworkKind.CELLULAR, "1.1.1.3")

        val wifiOrder = FastDnsProbe.orderedCandidateIps(DnsProvider.GOOGLE, NetworkKind.WIFI, raceEnabled = true)
        val cellOrder = FastDnsProbe.orderedCandidateIps(DnsProvider.GOOGLE, NetworkKind.CELLULAR, raceEnabled = true)
        assertEquals("94.140.14.15", wifiOrder.first())
        assertEquals("1.1.1.3", cellOrder.first())

        val stableStats = FastDnsProbe.computeQualityStats("1.1.1.1", 6, listOf(22, 25, 24, 23, 26, 24))
        assertTrue(stableStats.responded)
        assertEquals(0, stableStats.packetLossPercent)
        assertEquals("Ổn định để chơi", stableStats.verdictVi)

        val jitterStats = FastDnsProbe.computeQualityStats("1.1.1.1", 6, listOf(15, 80, 20, 75, 18, 82))
        assertEquals("Jitter cao, dễ giật ping", jitterStats.verdictVi)

        val lossStats = FastDnsProbe.computeQualityStats("1.1.1.1", 6, listOf(20, 25, 22))
        assertEquals(50, lossStats.packetLossPercent)
        assertEquals("Rớt gói, nên đổi 4G ↔ Wi-Fi", lossStats.verdictVi)

        val failStats = FastDnsProbe.computeQualityStats("1.1.1.1", 6, emptyList())
        assertFalse(failStats.responded)
        assertNull(failStats.avgLatencyMs)
        assertEquals(100, failStats.packetLossPercent)
        assertEquals("Không phản hồi", failStats.verdictVi)
    }

    @Test
    fun wireGuardParser_bomCrlf_validation_redaction_and_unifiedExclude() {
        val fakePrivateKey = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        val fakePublicKey = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { (it + 40).toByte() })
        val sampleWithBomCrlf = "\uFEFF[Interface]\r\n" +
            "PrivateKey = $fakePrivateKey\r\n" +
            "Address = 10.66.66.2/32\r\n" +
            "DNS = 1.1.1.1\r\n" +
            "MTU = 1420\r\n" +
            "IncludedApplications = com.legacy.included\r\n\r\n" +
            "[Peer]\r\n" +
            "PublicKey = $fakePublicKey\r\n" +
            "Endpoint = vpn.example.com:51820\r\n" +
            "AllowedIPs = 0.0.0.0/0, ::/0\r\n"

        val parsed = WireGuardConfigParser.parse(sampleWithBomCrlf, "home.conf").getOrThrow()
        assertEquals("vpn.example.com:51820", parsed.endpoint)
        assertFalse(parsed.toString().contains(fakePrivateKey))

        // Reject missing AllowedIPs
        val missingAllowed = sampleWithBomCrlf.replace("AllowedIPs = 0.0.0.0/0, ::/0", "")
        assertTrue(WireGuardConfigParser.parse(missingAllowed, "bad.conf").isFailure)

        val ownPkg = "com.aistudio.aegisguard.vxkptm"

        // Empty bypass list is allowed and MUST still include LDP VPN itself in ExcludedApplications
        val emptyBypassCfg = WireGuardConfigParser.buildRoutedConfig(
            rawConfig = parsed.rawConfig,
            excludedPackages = emptyList(),
            appPackageName = ownPkg,
            overrideDns = "94.140.14.15, 94.140.15.16",
            overrideMtu = 1280,
            ensureKeepAlive25s = true
        )
        assertTrue(emptyBypassCfg.contains("DNS = 94.140.14.15, 94.140.15.16"))
        assertTrue(emptyBypassCfg.contains("MTU = 1280"))
        assertTrue(emptyBypassCfg.contains("PersistentKeepalive = 25"))
        assertTrue(emptyBypassCfg.contains("ExcludedApplications = $ownPkg"))
        assertFalse(emptyBypassCfg.contains("IncludedApplications"))

        // With bypassed apps, always keeps ownPkg first and strips any IncludedApplications
        val withBypassCfg = WireGuardConfigParser.buildRoutedConfig(
            rawConfig = parsed.rawConfig,
            excludedPackages = listOf("com.bank.vn", ownPkg),
            appPackageName = ownPkg,
            ensureKeepAlive25s = true
        )
        assertTrue(withBypassCfg.contains("ExcludedApplications = $ownPkg, com.bank.vn"))
        assertFalse(withBypassCfg.contains("IncludedApplications"))
    }

    @Test
    fun unifiedExclude_dnsAndWireGuard_allowsEmpty_alwaysIncludesSelf_filtersUninstalled() {
        val ownPkg = "com.aistudio.aegisguard.vxkptm"

        // Empty selection still excludes LDP VPN itself (applies to all other apps)
        assertEquals(
            listOf(ownPkg),
            WireGuardConfigParser.resolveExcludedPackages(emptySet(), ownPkg) { true }
        )
        // Filters out blanks, duplicates, and uninstalled apps while keeping self first
        val resolved = WireGuardConfigParser.resolveExcludedPackages(
            selectedPackages = listOf("  ", "com.bank.vn", "com.gone.app", ownPkg, "com.bank.vn"),
            ownPackageName = ownPkg,
            isInstalled = { it != "com.gone.app" }
        )
        assertEquals(listOf(ownPkg, "com.bank.vn"), resolved)

        // Legacy WIREGUARD_GAME_ONLY profile entry migrates cleanly to GameLaunchMode.WIREGUARD
        val migrated = UserPreferencesRepository.parseGameProfiles(
            setOf("com.game.vn|WIREGUARD_GAME_ONLY|Game VN")
        )
        assertEquals(1, migrated.size)
        assertEquals(GameLaunchMode.WIREGUARD, migrated.first().launchMode)

        // Handshake warning logic preserved
        assertFalse(WireGuardTunnelManager.shouldWarnHandshake(1000L, 0L, 10_000L))
        assertTrue(WireGuardTunnelManager.shouldWarnHandshake(1000L, 0L, 17_000L))
        assertFalse(WireGuardTunnelManager.shouldWarnHandshake(1000L, 50_000L, 200_000L))
        assertTrue(WireGuardTunnelManager.shouldWarnHandshake(1000L, 50_000L, 240_000L))
    }

    @Test
    fun gameFocus_hardLockOnEmpty_autoBypassesEssentials_and_mergesSessionGame() {
        val ownPkg = "com.aistudio.aegisguard.vxkptm"

        // 1) Empty user bypass + no session game -> MUST refuse establish()
        val emptyPlan = AegisVpnService.resolveGameFocusBypass(
            userBypassPackages = emptySet(),
            sessionGamePackage = null,
            ownPackageName = ownPkg,
            isInstalled = { true }
        )
        assertFalse(emptyPlan.allowedToEstablish)
        assertTrue(emptyPlan.disallowedPackages.isEmpty())
        assertEquals(AegisVpnService.GAME_FOCUS_EMPTY_ERROR, emptyPlan.errorMessage)

        // 2) Only uninstalled or essential system apps selected -> MUST refuse establish()
        val sysOnlyPlan = AegisVpnService.resolveGameFocusBypass(
            userBypassPackages = AegisVpnService.BASE_ESSENTIAL_PACKAGES + setOf(ownPkg, "com.gone.game"),
            sessionGamePackage = null,
            ownPackageName = ownPkg,
            isInstalled = { it != "com.gone.game" }
        )
        assertFalse(sysOnlyPlan.allowedToEstablish)
        assertTrue(sysOnlyPlan.disallowedPackages.isEmpty())

        // 3) Valid user bypass -> includes self + all installed essential packages + user app
        val validPlan = AegisVpnService.resolveGameFocusBypass(
            userBypassPackages = setOf("com.game.ff", "com.gone.app"),
            sessionGamePackage = null,
            ownPackageName = ownPkg,
            isInstalled = { it != "com.gone.app" }
        )
        assertTrue(validPlan.allowedToEstablish)
        assertNull(validPlan.errorMessage)
        assertEquals(listOf("com.game.ff"), validPlan.userSelectedInstalled)
        assertTrue(validPlan.disallowedPackages.contains(ownPkg))
        assertTrue(validPlan.disallowedPackages.contains("android"))
        assertTrue(validPlan.disallowedPackages.contains("com.android.systemui"))
        assertTrue(validPlan.disallowedPackages.contains("com.android.phone"))
        assertTrue(validPlan.disallowedPackages.contains("com.android.providers.telephony"))
        assertTrue(validPlan.disallowedPackages.contains("com.google.android.gms"))
        assertTrue(validPlan.disallowedPackages.contains("com.google.android.gsf"))
        assertTrue(validPlan.disallowedPackages.contains("com.game.ff"))
        assertFalse(validPlan.disallowedPackages.contains("com.gone.app"))

        // 4) Launching from Game Profile with empty user list auto-bypasses the game for that session
        val sessionPlan = AegisVpnService.resolveGameFocusBypass(
            userBypassPackages = emptySet(),
            sessionGamePackage = "com.ea.gp.fifamobile",
            ownPackageName = ownPkg,
            isInstalled = { true }
        )
        assertTrue(sessionPlan.allowedToEstablish)
        assertEquals(listOf("com.ea.gp.fifamobile"), sessionPlan.userSelectedInstalled)
        assertTrue(sessionPlan.disallowedPackages.contains(ownPkg))
        assertTrue(sessionPlan.disallowedPackages.contains("com.ea.gp.fifamobile"))
    }

    @Test
    fun vpnStateHolder_startSwitchStop_and_fiveCategoryCounts() {
        val holder = VpnStateHolder()
        assertFalse(holder.state.value.isActive)
        assertEquals(VpnStatus.DISCONNECTED, holder.state.value.status)

        holder.setWireGuardConnected("1.2.3.4:51820", "1.1.1.1", bypassedCount = 2)
        assertTrue(holder.state.value.isActive)
        assertEquals(2, holder.state.value.bypassedAppsCount)

        holder.setGameFocusConnected(bypassedCount = 1, remainingSec = 1800)
        assertEquals(VpnMode.GAME_FOCUS, holder.state.value.activeMode)
        assertEquals(1, holder.state.value.bypassedAppsCount)
        assertEquals(1800, holder.state.value.gameFocusRemainingSec)

        holder.setDnsFilterConnected("94.140.14.15", "AdGuard Family", DnsTransport.DOH, bypassedCount = 3)
        assertEquals(3, holder.state.value.bypassedAppsCount)
        holder.recordBlocked(BlockCategory.ADS_TRACKERS)
        holder.recordBlocked(BlockCategory.GAMBLING)
        holder.recordBlocked(BlockCategory.ADULT_NSFW)
        holder.recordBlocked(BlockCategory.PIRACY_SPAM)
        holder.recordBlocked(BlockCategory.PHISHING_MALWARE)
        assertEquals(5L, holder.state.value.totalBlocked)
        assertEquals(1L, holder.state.value.blockedAdult)
        assertEquals(1L, holder.state.value.blockedPiracy)

        holder.setDisconnected()
        assertFalse(holder.state.value.isActive)
        assertEquals(VpnStatus.DISCONNECTED, holder.state.value.status)
        assertNull(holder.state.value.activeMode)
        assertEquals(0, holder.state.value.bypassedAppsCount)
        assertEquals(DnsTransport.NONE, holder.state.value.activeTransport)
        assertFalse(holder.state.value.wgHandshakeWarning)
    }

    private fun buildFakeAResponse(
        txId: Int,
        ttlSec: Int,
        rcode: Int,
        truncated: Boolean = false
    ): ByteArray {
        val out = ByteArray(12 + 11 + 16)
        out[0] = ((txId ushr 8) and 0xFF).toByte()
        out[1] = (txId and 0xFF).toByte()
        out[2] = (0x81 or (if (truncated) 0x02 else 0x00)).toByte()
        out[3] = (0x80 or (rcode and 0x0F)).toByte()
        out[4] = 0; out[5] = 1
        out[6] = 0; out[7] = 1
        out[12] = 1; out[13] = 'a'.code.toByte()
        out[14] = 3; out[15] = 'c'.code.toByte(); out[16] = 'o'.code.toByte(); out[17] = 'm'.code.toByte()
        out[18] = 0
        out[19] = 0; out[20] = 1
        out[21] = 0; out[22] = 1
        out[23] = 0xC0.toByte(); out[24] = 12
        out[25] = 0; out[26] = 1
        out[27] = 0; out[28] = 1
        out[29] = ((ttlSec ushr 24) and 0xFF).toByte()
        out[30] = ((ttlSec ushr 16) and 0xFF).toByte()
        out[31] = ((ttlSec ushr 8) and 0xFF).toByte()
        out[32] = (ttlSec and 0xFF).toByte()
        out[33] = 0; out[34] = 4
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
        buf[9] = 17.toByte()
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
