package com.example

import com.example.data.backup.LdpBackupManager
import com.example.data.preferences.CustomDnsStore
import com.example.ui.components.computeLensTapIndex
import com.example.ui.components.computeLensTargetIndex
import com.example.vpn.AegisVpnService
import com.example.vpn.BlockCategory
import com.example.vpn.DnsPacketProcessor
import com.example.vpn.DnsSelfTestRunner
import com.example.vpn.DomainFilterEngine
import com.example.vpn.DynamicBlocklistManager
import com.example.vpn.VpnStateHolder
import com.example.vpn.WireGuardConfigParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VpnAuditUnitTest {

    @Test
    fun binaryPacket_nxDomainResponse_hasValidChecksumSwappedPortsAndRcode3() {
        val txId = 0x1A2B
        val srcPort = 54321
        val raw = DnsSelfTestRunner.buildIpv4UdpDnsQueryPacket(
            txId = txId,
            domain = "ads.doubleclick.net",
            srcIp = byteArrayOf(10, 0, 0, 2),
            dstIp = byteArrayOf(94, 140.toByte(), 14, 14),
            srcPort = srcPort,
            dstPort = 53
        )
        assertTrue("Query IPv4 checksum must be valid", DnsPacketProcessor.verifyIpv4HeaderChecksum(raw))

        val parsed = DnsPacketProcessor.parseUdpDnsQuery(raw, raw.size)
        assertNotNull("Must parse real IPv4+UDP+DNS query", parsed)
        parsed!!
        assertEquals("ads.doubleclick.net", parsed.domain)

        val nxDns = DnsPacketProcessor.buildNxDomainResponse(parsed)
        val qrFlag = (nxDns[2].toInt() and 0x80) != 0
        val rcode = nxDns[3].toInt() and 0x0F
        val replyTxId = ((nxDns[0].toInt() and 0xFF) shl 8) or (nxDns[1].toInt() and 0xFF)
        assertTrue("QR flag must be 1 (response)", qrFlag)
        assertEquals("TX ID must match query", txId, replyTxId)
        assertEquals("RCODE must be 3 (NXDOMAIN)", 3, rcode)

        val replyPacket = DnsPacketProcessor.buildUdpResponsePacket(parsed, nxDns)
        assertTrue("Reply IPv4 checksum must be valid", DnsPacketProcessor.verifyIpv4HeaderChecksum(replyPacket))
        val replySrcPort = ((replyPacket[20].toInt() and 0xFF) shl 8) or (replyPacket[21].toInt() and 0xFF)
        val replyDstPort = ((replyPacket[22].toInt() and 0xFF) shl 8) or (replyPacket[23].toInt() and 0xFF)
        assertEquals("UDP srcPort must be swapped to 53", 53, replySrcPort)
        assertEquals("UDP dstPort must be swapped to original client port", srcPort, replyDstPort)
    }

    @Test
    fun realAssets_allFiveCategoriesBlockAndSubdomainsAndAllowlistWork() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val engine = DomainFilterEngine()
        engine.loadAssetsIfNeeded(ctx)

        assertTrue("ads_trackers must be loaded", engine.adsCount > 500)
        assertTrue("gambling must be loaded", engine.gamblingCount > 1500)
        assertTrue("adult_nsfw must be loaded", engine.adultCount > 300)
        assertTrue("piracy_spam must be loaded", engine.piracyCount > 300)
        assertTrue("phishing_malware must be loaded", engine.phishingCount > 500)

        engine.updateRules(
            blockAds = true,
            blockGambling = true,
            blockAdult = true,
            blockPiracy = true,
            blockPhishing = true,
            whitelist = emptySet(),
            blacklist = emptySet()
        )

        val report = DnsSelfTestRunner.run(engine = engine, receivedDnsPackets = 7L)
        assertEquals(6, report.totalCount)
        assertEquals(
            "All 5 categories + clean example.com must pass: ${report.items}",
            6,
            report.passedCount
        )
        assertEquals(7L, report.receivedDnsPackets)

        // Subdomain dot-boundary check across real loaded domains
        val adSample = engine.sampleDomainFor(BlockCategory.ADS_TRACKERS)!!
        assertEquals(BlockCategory.ADS_TRACKERS, engine.evaluate("sub.$adSample"))
        assertEquals(BlockCategory.NONE, engine.evaluate("not$adSample"))

        // Allowlist overrides built-in blocklist immediately
        engine.updateRules(
            blockAds = true,
            blockGambling = true,
            blockAdult = true,
            blockPiracy = true,
            blockPhishing = true,
            whitelist = setOf(adSample),
            blacklist = emptySet()
        )
        assertEquals(BlockCategory.NONE, engine.evaluate(adSample))
        assertEquals(BlockCategory.NONE, engine.evaluate("sub.$adSample"))
    }

    @Test
    fun dnsRoutesAreSlash32_andGameFocusRoutesAreFullTunnelWithEmptyBypassGuard() {
        val dnsIps = AegisVpnService.buildDnsFilterRouteIps("94.140.14.14", "94.140.15.15")
        assertEquals(listOf("94.140.14.14", "94.140.15.15"), dnsIps)

        val dedupedDns = AegisVpnService.buildDnsFilterRouteIps("94.140.14.14", "94.140.14.14")
        assertEquals(listOf("94.140.14.14"), dedupedDns)

        val gfRoutes = AegisVpnService.buildGameFocusRoutes()
        assertEquals(listOf("0.0.0.0" to 0, "::" to 0), gfRoutes)

        val emptyPlan = AegisVpnService.resolveGameFocusBypass(
            userBypassPackages = emptySet(),
            sessionGamePackage = null,
            ownPackageName = "com.aistudio.aegisguard.vxkptm",
            isInstalled = { true }
        )
        assertFalse("Empty bypass list must refuse to establish GAME_FOCUS", emptyPlan.allowedToEstablish)
        assertNotNull(emptyPlan.errorMessage)

        val validPlan = AegisVpnService.resolveGameFocusBypass(
            userBypassPackages = setOf("com.garena.game.kgvn"),
            sessionGamePackage = null,
            ownPackageName = "com.aistudio.aegisguard.vxkptm",
            isInstalled = { true }
        )
        assertTrue(validPlan.allowedToEstablish)
        assertTrue(validPlan.disallowedPackages.contains("com.garena.game.kgvn"))
        assertTrue(validPlan.disallowedPackages.contains("com.aistudio.aegisguard.vxkptm"))
    }

    @Test
    fun stateHolder_tracksReceivedDnsDroppedBgAndZeroPacketWarning() {
        val holder = VpnStateHolder()
        holder.setDnsFilterConnected("94.140.14.14", "AdGuard Family", com.example.vpn.DnsTransport.DOH, 0)
        holder.recordDnsPacketReceived()
        holder.recordDnsPacketReceived()
        assertEquals(2L, holder.state.value.receivedDnsPackets)

        holder.setZeroDnsPacketWarning(true)
        assertTrue(holder.state.value.zeroDnsPacketWarning)
        holder.recordDnsPacketReceived()
        assertFalse("Receiving a DNS packet clears zeroDnsPacketWarning", holder.state.value.zeroDnsPacketWarning)

        holder.recordBackgroundPacketDropped()
        holder.recordBackgroundPacketDropped()
        assertEquals(2L, holder.state.value.droppedBackgroundPackets)
    }

    @Test
    fun wireGuardParser_rejectsEmptyAndInvalidKeyWithVietnameseErrors() {
        val emptyRes = WireGuardConfigParser.parse("")
        assertTrue(emptyRes.isFailure)
        assertFalse(emptyRes.exceptionOrNull()?.message.isNullOrBlank())

        val badKeyRes = WireGuardConfigParser.parse(
            """
            [Interface]
            PrivateKey = NOT_A_VALID_BASE64_KEY
            Address = 10.7.0.2/32
            [Peer]
            PublicKey = ALSO_INVALID
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0
            """.trimIndent()
        )
        assertTrue(badKeyRes.isFailure)
        assertFalse(badKeyRes.exceptionOrNull()?.message.isNullOrBlank())
    }

    @Test
    fun customDnsStore_matchesDohHost_defeatsSubstringSpoofing() {
        assertTrue(CustomDnsStore.matchesDohHost("https://dns.google/dns-query", "dns.google"))
        assertTrue(CustomDnsStore.matchesDohHost("https://DNS.GOOGLE:443/dns-query", "dns.google"))
        assertFalse(CustomDnsStore.matchesDohHost("https://evil-dns.google/dns-query", "dns.google"))
        assertFalse(CustomDnsStore.matchesDohHost("https://sub.dns.google/dns-query", "dns.google"))
        assertFalse(CustomDnsStore.matchesDohHost("https://evil.example/dns.google", "dns.google"))
        assertFalse(CustomDnsStore.matchesDohHost("not a url", "dns.google"))
    }

    @Test
    fun dnsPacketProcessor_rejectsEmptyRootOnlyQuery() {
        val dns = ByteArray(17)
        dns[0] = 0x12; dns[1] = 0x34 // TX ID
        dns[2] = 0x01; dns[3] = 0x00 // standard query
        dns[4] = 0x00; dns[5] = 0x01 // QDCOUNT = 1
        dns[12] = 0x00 // root-only empty label
        dns[13] = 0x00; dns[14] = 0x01 // QTYPE A
        dns[15] = 0x00; dns[16] = 0x01 // QCLASS IN

        val ipHeaderLen = 20
        val udpLen = 8 + dns.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)
        packet[0] = 0x45.toByte()
        packet[2] = ((totalLen ushr 8) and 0xFF).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        packet[9] = 17.toByte() // UDP
        // dst port 53
        packet[22] = 0x00
        packet[23] = 53.toByte()
        packet[24] = ((udpLen ushr 8) and 0xFF).toByte()
        packet[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dns, 0, packet, 28, dns.size)

        assertNull("Empty root-only DNS query must be rejected", DnsPacketProcessor.parseUdpDnsQuery(packet, packet.size))
    }

    @Test
    fun dynamicBlocklist_addSource_rejectsControlCharacters() {
        val ctx = RuntimeEnvironment.getApplication()
        val mgr = DynamicBlocklistManager(ctx)
        assertTrue(mgr.addSource("BadCR", "https://example.com/list\r.txt").isFailure)
        assertTrue(mgr.addSource("BadLF", "https://example.com/list\n.txt").isFailure)
        assertTrue(mgr.addSource("BadTab", "https://example.com/list\t.txt").isFailure)
    }

    @Test
    fun wireGuardParser_rejectsInvalidIpv6LiteralsAndAcceptsValidOnes() {
        val validKey = "cGFzc3dvcmQxMjM0NTY3ODkwMTIzNDU2Nzg5MDEyMzQ="
        val invalidV6 = WireGuardConfigParser.parse(
            """
            [Interface]
            PrivateKey = $validKey
            Address = 10.7.0.2/32, not:an:ip/128
            [Peer]
            PublicKey = $validKey
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0, ::/0
            """.trimIndent()
        )
        assertTrue("Invalid IPv6 literal must be rejected", invalidV6.isFailure)

        val validV6 = WireGuardConfigParser.parse(
            """
            [Interface]
            PrivateKey = $validKey
            Address = 10.7.0.2/32, fd00::2/128
            [Peer]
            PublicKey = $validKey
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0, ::/0
            """.trimIndent()
        )
        assertTrue("Valid IPv6 literal must be accepted", validV6.isSuccess)
    }

    @Test
    fun dnsFilterRouteIps_includesDistinctBackupIpAndDeduplicates() {
        val routes = AegisVpnService.buildDnsFilterRouteIps(
            primaryIp = "94.140.14.15",
            secondaryIp = "94.140.15.16",
            backupIp = "1.1.1.1"
        )
        assertEquals(listOf("94.140.14.15", "94.140.15.16", "1.1.1.1"), routes)

        val deduped = AegisVpnService.buildDnsFilterRouteIps(
            primaryIp = "94.140.14.15",
            secondaryIp = "94.140.15.16",
            backupIp = "94.140.14.15"
        )
        assertEquals(listOf("94.140.14.15", "94.140.15.16"), deduped)
    }

    @Test
    fun wireGuardSpeed_isNonNegativeAndSafeOnZeroElapsedMs() {
        assertEquals(0L, WireGuardConfigParser.computeSpeedBps(prevBytes = 500L, currentBytes = 1000L, elapsedMs = 0L))
        assertEquals(0L, WireGuardConfigParser.computeSpeedBps(prevBytes = 500L, currentBytes = 1000L, elapsedMs = -100L))
        assertEquals(0L, WireGuardConfigParser.computeSpeedBps(prevBytes = 2000L, currentBytes = 1000L, elapsedMs = 2000L))
        assertEquals(1024L, WireGuardConfigParser.computeSpeedBps(prevBytes = 1024L, currentBytes = 3072L, elapsedMs = 2000L))
    }

    @Test
    fun lensNavHelpers_guardZeroWidthNaNAndClampBounds() {
        // Zero / negative / NaN widths never produce NaN or crash
        assertEquals(0, computeLensTargetIndex(position = 0f, velocityPx = 1000f, itemWidthPx = 0f, lastIndex = 2))
        assertEquals(1, computeLensTargetIndex(position = 1f, velocityPx = Float.NaN, itemWidthPx = 100f, lastIndex = 2))
        assertEquals(0, computeLensTargetIndex(position = Float.NaN, velocityPx = 0f, itemWidthPx = 100f, lastIndex = 2))
        assertEquals(0, computeLensTargetIndex(position = 0f, velocityPx = 0f, itemWidthPx = -50f, lastIndex = 2))
        // Velocity snap & bounds clamping
        assertEquals(2, computeLensTargetIndex(position = 1.1f, velocityPx = 4000f, itemWidthPx = 100f, lastIndex = 2))
        assertEquals(0, computeLensTargetIndex(position = 0.2f, velocityPx = -4000f, itemWidthPx = 100f, lastIndex = 2))
        assertEquals(0, computeLensTargetIndex(position = 1f, velocityPx = 0f, itemWidthPx = 100f, lastIndex = 0))
        // Tap math guards
        assertEquals(0, computeLensTapIndex(offsetX = 50f, itemWidthPx = 0f, lastIndex = 2))
        assertEquals(0, computeLensTapIndex(offsetX = Float.NaN, itemWidthPx = 100f, lastIndex = 2))
        assertEquals(2, computeLensTapIndex(offsetX = 999f, itemWidthPx = 100f, lastIndex = 2))
        assertEquals(1, computeLensTapIndex(offsetX = 150f, itemWidthPx = 100f, lastIndex = 2))
    }

    @Test
    fun backupManager_rejectsOversizedPayload() {
        val huge = "x".repeat(LdpBackupManager.MAX_BACKUP_CHARS + 1)
        val res = LdpBackupManager.parseAndPreview(huge)
        assertTrue("Oversized backup payload must be rejected before JSONObject parsing", res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("2 MB") == true)
    }

    @Test
    fun liquidEffectLevel_andDropletPhysicsHelpers_areBoundedAndNanSafe() {
        assertEquals(
            com.example.data.preferences.LiquidEffectLevel.BALANCED,
            com.example.data.preferences.LiquidEffectLevel.fromStored(null)
        )
        assertEquals(
            com.example.data.preferences.LiquidEffectLevel.BALANCED,
            com.example.data.preferences.LiquidEffectLevel.fromStored("UNKNOWN")
        )
        assertEquals(
            com.example.data.preferences.LiquidEffectLevel.MINIMAL,
            com.example.data.preferences.LiquidEffectLevel.fromStored("MINIMAL")
        )
        assertEquals(
            com.example.data.preferences.LiquidEffectLevel.VIVID,
            com.example.data.preferences.LiquidEffectLevel.fromStored("VIVID")
        )

        assertEquals(1f to 1f, com.example.ui.components.computeDropletSquash(Float.NaN))
        assertEquals(1f to 1f, com.example.ui.components.computeDropletSquash(0f))
        val (fastX, fastY) = com.example.ui.components.computeDropletSquash(9999f, maxStretch = 0.18f)
        assertTrue("Fast horizontal drag must elongate X ($fastX)", fastX > 1.15f && fastX <= 1.19f)
        assertTrue("Fast horizontal drag must gently squash Y ($fastY)", fastY in 0.89f..0.96f)

        assertEquals(0f, com.example.ui.components.computeMetaballNeckFactor(Float.NaN), 0.001f)
        assertEquals(0f, com.example.ui.components.computeMetaballNeckFactor(0f), 0.001f)
        assertEquals(0f, com.example.ui.components.computeMetaballNeckFactor(1f), 0.001f)
        assertTrue(com.example.ui.components.computeMetaballNeckFactor(0.5f) > 0.99f)
    }
}

