package com.example

import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.preferences.UserSecurityPreferences
import com.example.vpn.DnsPacketProcessor
import com.example.vpn.DomainFilterEngine
import com.example.vpn.WireGuardConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class VpnEngineUnitTest {

    @Test
    fun wireGuardConfigParser_parsesValidConfAndRejectsInvalidConf() {
        val validConf = """
            [Interface]
            PrivateKey = cHJpdmF0ZWtleXNhbXBsZTEyMzQ1Njc4OTAxMjM0NTY=
            Address = 10.77.0.2/24, fd77::2/64
            DNS = 9.9.9.9, 1.1.1.1
            MTU = 1420

            [Peer]
            PublicKey = cHVibGlja2V5c2FtcGxlMTIzNDU2Nzg5MDEyMzQ1Njc=
            Endpoint = vpn.example.com:51820
            AllowedIPs = 0.0.0.0/0, ::/0
        """.trimIndent()

        val parsed = WireGuardConfigParser.parse(validConf, "sg-node.conf")
        assertTrue(parsed.isSuccess)
        val cfg = parsed.getOrThrow()
        assertEquals("vpn.example.com", cfg.host)
        assertEquals(51820, cfg.port)
        assertEquals("10.77.0.2", cfg.virtualIpv4)
        assertEquals("9.9.9.9", cfg.dnsServer)
        assertEquals(1420, cfg.mtu)

        val profile = WireGuardConfigParser.toServerProfile(cfg, "sg-node.conf")
        assertEquals("sg-node", profile.name)
        assertFalse(profile.isLocalDnsOnly)
        assertTrue(profile.isCustom)

        val invalidConf = "[Interface]\nAddress = 10.0.0.2/24"
        assertTrue(WireGuardConfigParser.parse(invalidConf, "bad.conf").isFailure)
    }

    @Test
    fun wireGuardProtonConf_parsesInAppAndOfficialWireGuardConfigParser() {
        val protonConf = """
            [Interface]
            # Bouncing = 1
            # NAT-PMP (Cổng chuyển tiếp) = off
            # VPN Accelerator = on
            PrivateKey = EKdPVahuL1VGrVZ9v9UsP9pBtO0w2r79ds5VdXxavnc=
            Address = 10.2.0.2/32, 2a07:b944::2:2/128
            DNS = 10.2.0.1, 2a07:b944::2:1

            [Peer]
            # CA-FREE#34
            PublicKey = iKGECV5NZgXQ8mDSvupfeStGXBHDiO8VOOLs5U7KpGc=
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 195.242.214.210:51820

            # Uncomment the following line (delete the # symbol) to connect to Proton VPN using IPv6.
            # Endpoint = [2a0d:5600:19:42::10]:51820
            PersistentKeepalive = 25
        """.trimIndent()

        val parsed = WireGuardConfigParser.parse(protonConf, "WireGuard")
        assertTrue(parsed.isSuccess)
        val cfg = parsed.getOrThrow()
        assertEquals("195.242.214.210", cfg.host)
        assertEquals(51820, cfg.port)
        assertEquals("10.2.0.2", cfg.virtualIpv4)
        assertEquals("10.2.0.1", cfg.dnsServer)
        assertEquals("CA-FREE#34", cfg.peerComment)

        val profile = WireGuardConfigParser.toServerProfile(cfg, "WireGuard")
        assertEquals("CA-FREE#34", profile.name)
        assertEquals("CA", profile.countryCode)

        val routed = com.example.vpn.WireGuardTunnelManager.buildRoutedConfigText(
            rawConfig = cfg.rawConfig,
            splitMode = com.example.data.preferences.SplitTunnelMode.EXCLUDE_SELECTED,
            splitPackages = listOf("com.android.chrome"),
            appPackageName = "com.aistudio.aegisguard.vxkptm"
        )
        assertTrue(routed.contains("ExcludedApplications = com.android.chrome"))
        assertTrue(routed.contains("AllowedIPs = 0.0.0.0/0, ::/0"))

        val officialConfig = com.wireguard.config.Config.parse(
            java.io.ByteArrayInputStream(routed.toByteArray(Charsets.UTF_8))
        )
        assertEquals(1, officialConfig.peers.size)
        assertEquals("195.242.214.210:51820", officialConfig.peers[0].endpoint.get().toString())

        val usConf = """
            [Interface]
            PrivateKey = KHGMoWiWp+i+PywvYNFWngtOmyl1ZrZBpA+mEOSp82A=
            Address = 10.2.0.2/32, 2a07:b944::2:2/128
            DNS = 10.2.0.1, 2a07:b944::2:1

            [Peer]
            # US-FREE#1
            PublicKey = gucaLaM/mgJQbHVvnZNtW+1L4Mi7E2mtTMrhS0K4miU=
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 146.70.230.146:51820
            PersistentKeepalive = 25
        """.trimIndent()
        val usParsed = WireGuardConfigParser.parse(usConf, "US-FREE#1 (Proton VPN)").getOrThrow()
        val usProfile = WireGuardConfigParser.toServerProfile(usParsed, "US-FREE#1 (Proton VPN)")
        assertEquals("US", usProfile.countryCode)
        assertEquals("146.70.230.146", usProfile.host)
        assertEquals(51820, usProfile.port)
    }

    @Test
    fun autoIpRotation_roundRobinCyclesOnlyImportedWireGuardConfigs() {
        val localShield = com.example.data.local.VpnServerProfile(
            id = 1L,
            name = "Aegis Local Privacy Shield",
            regionLabel = "Local",
            countryCode = "LOCAL",
            host = "1.1.1.1",
            port = 443,
            protocol = "LOCAL_SHIELD",
            publicKey = "DoH",
            dnsServer = "1.1.1.1",
            virtualIp = "10.88.0.2",
            latencyMs = 10,
            isCustom = false,
            isSelected = false,
            isLocalDnsOnly = true,
            rawConfig = ""
        )
        val wg1 = localShield.copy(id = 2L, name = "CA-FREE#34", isLocalDnsOnly = false, rawConfig = "[Interface]\nPrivateKey=a")
        val wg2 = localShield.copy(id = 3L, name = "CA-FREE#31", isLocalDnsOnly = false, rawConfig = "[Interface]\nPrivateKey=b")
        val wg3 = localShield.copy(id = 4L, name = "CA-FREE#30", isLocalDnsOnly = false, rawConfig = "[Interface]\nPrivateKey=c")
        val wg4 = localShield.copy(id = 5L, name = "CA-FREE#33", isLocalDnsOnly = false, rawConfig = "[Interface]\nPrivateKey=d")
        val wg5 = localShield.copy(id = 6L, name = "US-FREE#1", isLocalDnsOnly = false, rawConfig = "[Interface]\nPrivateKey=e")
        val wg6 = localShield.copy(id = 7L, name = "US-FREE#4", isLocalDnsOnly = false, rawConfig = "[Interface]\nPrivateKey=f")

        // Shuffled order simulates any UI/DB emission order; Round-Robin must follow deterministic id order
        val shuffled = listOf(wg4, wg1, localShield, wg6, wg2, wg5, wg3)

        // From Local Shield -> jumps to first WireGuard config (id 2)
        assertEquals(2L, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(shuffled, 1L)?.id)
        // Cycles all 6 nodes 2 -> 3 -> 4 -> 5 -> 6 -> 7 -> 2
        assertEquals(3L, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(shuffled, 2L)?.id)
        assertEquals(4L, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(shuffled, 3L)?.id)
        assertEquals(5L, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(shuffled, 4L)?.id)
        assertEquals(6L, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(shuffled, 5L)?.id)
        assertEquals(7L, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(shuffled, 6L)?.id)
        assertEquals(2L, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(shuffled, 7L)?.id)
        // Only Local Shield -> returns null
        assertEquals(null, com.example.ui.viewmodel.AegisViewModel.pickNextWireGuardProfile(listOf(localShield), 1L))
    }

    @Test
    fun allSixBundledAssetConfs_parseCleanlyInAppAndOfficialConfig() {
        val assetNames = listOf(
            "wg-CA-FREE-34.conf",
            "wg-CA-FREE-31.conf",
            "wg-CA-FREE-30.conf",
            "wg-CA-FREE-33.conf",
            "wg-US-FREE-1.conf",
            "wg-US-FREE-4.conf"
        )
        val assetsDir = java.io.File("src/main/assets")
        for (name in assetNames) {
            val file = java.io.File(assetsDir, name)
            assertTrue("Missing asset $name", file.exists())
            val raw = file.readText()
            val parsed = WireGuardConfigParser.parse(raw, name)
            assertTrue("Failed parsing $name", parsed.isSuccess)
            val routed = com.example.vpn.WireGuardTunnelManager.buildRoutedConfigText(
                rawConfig = parsed.getOrThrow().rawConfig,
                splitMode = com.example.data.preferences.SplitTunnelMode.EXCLUDE_SELECTED,
                splitPackages = emptyList(),
                appPackageName = "com.aistudio.aegisguard.vxkptm"
            )
            val official = com.wireguard.config.Config.parse(
                java.io.ByteArrayInputStream(routed.toByteArray(Charsets.UTF_8))
            )
            assertEquals(1, official.peers.size)
        }
    }

    @Test
    fun domainFilterEngine_blocksSubdomainsAndRespectsAllowlist() {
        val engine = DomainFilterEngine()
        val rules = listOf(
            FilterRuleEntity(1, "doubleclick.net", RuleCategory.AD.name, true),
            FilterRuleEntity(2, "analytics.tiktok.com", RuleCategory.TRACKER.name, true),
            FilterRuleEntity(3, "evil-phishing.xyz", RuleCategory.MALWARE.name, true),
            FilterRuleEntity(4, "ads.doubleclick.net", RuleCategory.ALLOWLIST.name, true)
        )
        engine.updateRules(rules, UserSecurityPreferences(adBlockEnabled = true, trackerBlockEnabled = true, malwareBlockEnabled = true))

        val adMatch = engine.evaluate("sub.doubleclick.net")
        assertTrue(adMatch.isBlocked)
        assertEquals(RuleCategory.AD, adMatch.matchedCategory)

        // Allowlist overrides parent block rule
        val allowOverride = engine.evaluate("ads.doubleclick.net")
        assertFalse(allowOverride.isBlocked)

        val trackerMatch = engine.evaluate("analytics.tiktok.com")
        assertTrue(trackerMatch.isBlocked)
        assertEquals(RuleCategory.TRACKER, trackerMatch.matchedCategory)

        // Disabling adBlock toggle disables AD rules while keeping MALWARE active
        engine.updateRules(rules, UserSecurityPreferences(adBlockEnabled = false, trackerBlockEnabled = true, malwareBlockEnabled = true))
        assertFalse(engine.evaluate("sub.doubleclick.net").isBlocked)
        assertTrue(engine.evaluate("evil-phishing.xyz").isBlocked)
    }

    @Test
    fun dnsPacketProcessor_parsesIpv4UdpQueryAndBuildsNxDomainResponse() {
        val dnsQuery = byteArrayOf(
            0x12, 0x34, // Transaction ID
            0x01, 0x00, // Standard query, RD=1
            0x00, 0x01, // QDCOUNT=1
            0x00, 0x00, // ANCOUNT=0
            0x00, 0x00, // NSCOUNT=0
            0x00, 0x00, // ARCOUNT=0
            // QNAME: doubleclick.net
            11, 'd'.code.toByte(), 'o'.code.toByte(), 'u'.code.toByte(), 'b'.code.toByte(),
            'l'.code.toByte(), 'e'.code.toByte(), 'c'.code.toByte(), 'l'.code.toByte(),
            'i'.code.toByte(), 'c'.code.toByte(), 'k'.code.toByte(),
            3, 'n'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(),
            0x00,
            0x00, 0x01, // QTYPE A
            0x00, 0x01  // QCLASS IN
        )

        val totalLen = 20 + 8 + dnsQuery.size
        val packet = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(packet)
        buf.put(0x45.toByte())
        buf.put(0x00.toByte())
        buf.putShort(totalLen.toShort())
        buf.putShort(0)
        buf.putShort(0)
        buf.put(64.toByte())
        buf.put(17.toByte()) // UDP
        buf.putShort(0)
        buf.put(byteArrayOf(10, 88, 0, 2)) // src
        buf.put(byteArrayOf(10, 88, 0, 1)) // dst
        buf.putShort(51234.toShort()) // srcPort
        buf.putShort(53.toShort()) // dstPort
        buf.putShort((8 + dnsQuery.size).toShort())
        buf.putShort(0)
        buf.put(dnsQuery)

        val parsed = DnsPacketProcessor.parseIpv4UdpDns(packet, packet.size)
        assertNotNull(parsed)
        assertEquals("doubleclick.net", parsed?.queryDomain)

        val nxPayload = DnsPacketProcessor.buildNxDomainDnsPayload(parsed!!.dnsPayload)
        assertEquals(0x83.toByte(), nxPayload[3]) // RA=1, RCODE=3 (NXDOMAIN)

        val responseIpPacket = DnsPacketProcessor.buildIpv4UdpResponse(parsed, nxPayload)
        assertEquals(totalLen, responseIpPacket.size)
        // Destination IP in response should match original source IP 10.88.0.2
        assertEquals(10.toByte(), responseIpPacket[16])
        assertEquals(88.toByte(), responseIpPacket[17])
        assertEquals(0.toByte(), responseIpPacket[18])
        assertEquals(2.toByte(), responseIpPacket[19])
    }

    @Test
    fun wireGuardTunnel_overridesDnsWithAdGuardWhenFilteringEnabled() {
        val protonConf = """
            [Interface]
            PrivateKey = EKdPVahuL1VGrVZ9v9UsP9pBtO0w2r79ds5VdXxavnc=
            Address = 10.2.0.2/32, 2a07:b944::2:2/128
            DNS = 10.2.0.1, 2a07:b944::2:1

            [Peer]
            PublicKey = iKGECV5NZgXQ8mDSvupfeStGXBHDiO8VOOLs5U7KpGc=
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 195.242.214.210:51820
        """.trimIndent()

        val adDns = com.example.vpn.WireGuardTunnelManager.resolveAdBlockDns(
            adBlockEnabled = true,
            trackerBlockEnabled = true,
            malwareBlockEnabled = true,
            preferredDnsProvider = com.example.data.preferences.DnsProvider.ADGUARD
        )
        assertEquals("94.140.14.14, 94.140.15.15", adDns)

        val routed = com.example.vpn.WireGuardTunnelManager.buildRoutedConfigText(
            rawConfig = protonConf,
            splitMode = com.example.data.preferences.SplitTunnelMode.EXCLUDE_SELECTED,
            splitPackages = emptyList(),
            appPackageName = "com.aistudio.aegisguard.vxkptm",
            adBlockDnsServers = adDns
        )
        assertTrue(routed.contains("DNS = 94.140.14.14, 94.140.15.15"))
        assertFalse(routed.contains("10.2.0.1"))

        val official = com.wireguard.config.Config.parse(
            java.io.ByteArrayInputStream(routed.toByteArray(Charsets.UTF_8))
        )
        val dnsHostStrings = official.`interface`.dnsServers.map { it.hostAddress }
        assertTrue(dnsHostStrings.contains("94.140.14.14"))
        assertTrue(dnsHostStrings.contains("94.140.15.15"))
        assertFalse(dnsHostStrings.contains("10.2.0.1"))
    }

    @Test
    fun defaultSecuritySeed_containsExpandedVietnamAndGlobalBlocklist() {
        val rules = com.example.data.local.DefaultSecuritySeed.defaultFilterRules()
        assertTrue("Expected at least 180 default rules, got ${rules.size}", rules.size >= 180)
        val domains = rules.map { it.domain }.toSet()
        assertTrue(domains.contains("admicro.vn"))
        assertTrue(domains.contains("eclick.vn"))
        assertTrue(domains.contains("vietcombank-xacthuc.xyz"))
        assertTrue(domains.contains("doubleclick.net"))
        assertFalse("Should not break Facebook core graph API", domains.contains("graph.facebook.com"))
    }

    @Test
    fun networkAuditEngine_validatesIpLiteralsSafely() {
        assertTrue(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("195.242.214.210"))
        assertTrue(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("2606:4700:4700::1111"))
        assertFalse(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("<html>error</html>"))
        assertFalse(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("999.1.1.1"))
        assertFalse(com.example.vpn.NetworkAuditEngine.isValidIpLiteral(""))
    }
}
