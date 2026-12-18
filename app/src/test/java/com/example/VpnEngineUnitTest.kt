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
    fun wireGuardSampleConf_parsesInAppAndOfficialWireGuardConfigParser() {
        val sampleCaConf = """
            [Interface]
            # VPN Accelerator = on
            PrivateKey = cHJpdmF0ZWtleXNhbXBsZTEyMzQ1Njc4OTAxMjM0NTY=
            Address = 10.2.0.2/32, fd00:2::2/128
            DNS = 10.2.0.1, fd00:2::1

            [Peer]
            # CA-NODE#01
            PublicKey = cHVibGlja2V5c2FtcGxlMTIzNDU2Nzg5MDEyMzQ1Njc=
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 198.51.100.10:51820

            # Commented optional IPv6 endpoint
            # Endpoint = [2001:db8:19:42::10]:51820
            PersistentKeepalive = 25
        """.trimIndent()

        val parsed = WireGuardConfigParser.parse(sampleCaConf, "WireGuard")
        assertTrue(parsed.isSuccess)
        val cfg = parsed.getOrThrow()
        assertEquals("198.51.100.10", cfg.host)
        assertEquals(51820, cfg.port)
        assertEquals("10.2.0.2", cfg.virtualIpv4)
        assertEquals("10.2.0.1", cfg.dnsServer)
        assertEquals("CA-NODE#01", cfg.peerComment)

        val profile = WireGuardConfigParser.toServerProfile(cfg, "WireGuard")
        assertEquals("CA-NODE#01", profile.name)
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
        assertEquals("198.51.100.10:51820", officialConfig.peers[0].endpoint.get().toString())

        val usConf = """
            [Interface]
            PrivateKey = c2FtcGxla2V5dHdvMTIzNDU2Nzg5MDEyMzQ1Njc4OTA=
            Address = 10.2.0.2/32, fd00:2::2/128
            DNS = 10.2.0.1, fd00:2::1

            [Peer]
            # US-NODE#01
            PublicKey = c2FtcGxlcHViS2V5VHdvMTIzNDU2Nzg5MDEyMzQ1Njc=
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 203.0.113.10:51820
            PersistentKeepalive = 25
        """.trimIndent()
        val usParsed = WireGuardConfigParser.parse(usConf, "US-NODE#01.conf").getOrThrow()
        val usProfile = WireGuardConfigParser.toServerProfile(usParsed, "US-NODE#01.conf")
        assertEquals("US", usProfile.countryCode)
        assertEquals("203.0.113.10", usProfile.host)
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
    fun defaultSecuritySeed_defaultsToLocalDnsShieldOnlyWithNoPrivateKeys() {
        val defaults = com.example.data.local.DefaultSecuritySeed.defaultProfiles()
        assertEquals(1, defaults.size)
        val shield = defaults.single()
        assertEquals("LOCAL_SHIELD", shield.protocol)
        assertTrue(shield.isLocalDnsOnly)
        assertTrue(shield.isSelected)
        assertEquals("", shield.rawConfig)
        assertEquals("", shield.authUsername)
        assertEquals("", shield.authPassword)
        assertFalse(UserSecurityPreferences().hasCompletedOnboarding)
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
        val sampleConf = """
            [Interface]
            PrivateKey = cHJpdmF0ZWtleXNhbXBsZTEyMzQ1Njc4OTAxMjM0NTY=
            Address = 10.2.0.2/32, fd00:2::2/128
            DNS = 10.2.0.1, fd00:2::1

            [Peer]
            PublicKey = cHVibGlja2V5c2FtcGxlMTIzNDU2Nzg5MDEyMzQ1Njc=
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 198.51.100.10:51820
        """.trimIndent()

        val adDns = com.example.vpn.WireGuardTunnelManager.resolveAdBlockDns(
            adBlockEnabled = true,
            trackerBlockEnabled = true,
            malwareBlockEnabled = true,
            preferredDnsProvider = com.example.data.preferences.DnsProvider.ADGUARD
        )
        assertEquals("94.140.14.14, 94.140.15.15", adDns)

        val routed = com.example.vpn.WireGuardTunnelManager.buildRoutedConfigText(
            rawConfig = sampleConf,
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
        assertTrue(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("198.51.100.10"))
        assertTrue(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("2606:4700:4700::1111"))
        assertFalse(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("<html>error</html>"))
        assertFalse(com.example.vpn.NetworkAuditEngine.isValidIpLiteral("999.1.1.1"))
        assertFalse(com.example.vpn.NetworkAuditEngine.isValidIpLiteral(""))
    }

    @Test
    fun domainFilterEngine_respectsSocialAndGamblingPresetBlocklists() {
        val rules = com.example.data.local.DefaultSecuritySeed.defaultFilterRules()
        val engine = DomainFilterEngine()
        engine.updateRules(
            rules,
            UserSecurityPreferences(socialBlockEnabled = true, gamblingBlockEnabled = true)
        )
        val socialHit = engine.evaluate("analytics.tiktok.com")
        assertTrue(socialHit.isBlocked)
        assertEquals(RuleCategory.SOCIAL_TRACKER, socialHit.matchedCategory)

        val gamblingHit = engine.evaluate("bet365.com")
        assertTrue(gamblingHit.isBlocked)
        assertEquals(RuleCategory.GAMBLING, gamblingHit.matchedCategory)

        engine.updateRules(
            rules,
            UserSecurityPreferences(socialBlockEnabled = false, gamblingBlockEnabled = true)
        )
        assertFalse(engine.evaluate("analytics.tiktok.com").isBlocked)
        assertTrue(engine.evaluate("bet365.com").isBlocked)

        engine.updateRules(
            rules,
            UserSecurityPreferences(socialBlockEnabled = true, gamblingBlockEnabled = false)
        )
        assertTrue(engine.evaluate("pixel.facebook.com").isBlocked)
        assertFalse(engine.evaluate("bet365.com").isBlocked)
    }

    @Test
    fun dnsProvider_includesGooglePublicDnsAndAdGuard() {
        val google = com.example.data.preferences.DnsProvider.GOOGLE
        assertEquals("8.8.8.8", google.ipAddress)
        assertEquals("8.8.4.4", google.secondaryIp)
        assertTrue(google.dohUrl.startsWith("https://"))
        assertTrue(com.example.data.preferences.DnsProvider.entries.contains(google))
    }

    @Test
    fun vpnStateHolder_tracksQuickPauseSpeedDataSavedAndAppAttribution() {
        val holder = com.example.vpn.VpnStateHolder()
        holder.setConnected("10.88.0.1")
        holder.updateSpeedStats(12_800L, 4_096L)
        holder.recordBlocked(isAd = true, appPackageName = "com.zhiliaoapp.musically")
        holder.recordBlocked(isAd = false, appPackageName = "com.zhiliaoapp.musically")

        val active = holder.state.value
        assertEquals(12_800L, active.rxSpeedBytesPerSec)
        assertEquals(4_096L, active.txSpeedBytesPerSec)
        assertEquals(2, active.sessionAppTrackerCounts["com.zhiliaoapp.musically"])
        assertEquals(55_000L + 28_000L, active.estimatedDataSavedBytes)

        holder.setQuickPaused(300)
        val paused = holder.state.value
        assertTrue(paused.isQuickPaused)
        assertEquals(300, paused.quickPauseRemainingSeconds)
        assertEquals(0L, paused.rxSpeedBytesPerSec)

        holder.clearQuickPause()
        assertFalse(holder.state.value.isQuickPaused)
        assertEquals(0, holder.state.value.quickPauseRemainingSeconds)
    }

    @Test
    fun gameBooster_overridesSplitTunnelingWithGameAndPlayServicesAndRestoresOriginal() {
        val storedUserApps = listOf("com.android.chrome", "com.zing.zalo")
        val boostedPrefs = UserSecurityPreferences(
            splitTunnelMode = com.example.data.preferences.SplitTunnelMode.INCLUDE_ONLY_SELECTED,
            dnsProvider = com.example.data.preferences.DnsProvider.CLOUDFLARE,
            gameBoosterEnabled = true,
            gameBoosterPackage = "com.garena.game.kgvn",
            gameBoosterAppName = "Lien Quan Mobile",
            gameBoosterBackupSplitMode = com.example.data.preferences.SplitTunnelMode.EXCLUDE_SELECTED,
            gameBoosterBackupDnsProvider = com.example.data.preferences.DnsProvider.ADGUARD
        )

        val effectiveMode = com.example.data.repository.SecurityDataRepository.resolveEffectiveSplitMode(boostedPrefs)
        val effectivePkgs = com.example.data.repository.SecurityDataRepository.resolveEffectiveSplitPackages(
            boostedPrefs,
            storedUserApps
        )

        assertEquals(com.example.data.preferences.SplitTunnelMode.EXCLUDE_SELECTED, effectiveMode)
        assertTrue(effectivePkgs.contains("com.garena.game.kgvn"))
        assertTrue(effectivePkgs.contains("com.google.android.gms"))
        assertFalse(effectivePkgs.contains("com.android.chrome"))
        assertFalse(effectivePkgs.contains("com.zing.zalo"))

        val gamingDns = com.example.vpn.WireGuardTunnelManager.resolveAdBlockDns(
            adBlockEnabled = true,
            trackerBlockEnabled = true,
            malwareBlockEnabled = true,
            preferredDnsProvider = com.example.data.preferences.DnsProvider.CLOUDFLARE,
            gameBoosterEnabled = true
        )
        assertEquals("1.1.1.1, 1.0.0.1", gamingDns)

        val restoredPrefs = UserSecurityPreferences(
            splitTunnelMode = com.example.data.preferences.SplitTunnelMode.EXCLUDE_SELECTED,
            dnsProvider = com.example.data.preferences.DnsProvider.ADGUARD,
            gameBoosterEnabled = false
        )
        assertEquals(
            com.example.data.preferences.SplitTunnelMode.EXCLUDE_SELECTED,
            com.example.data.repository.SecurityDataRepository.resolveEffectiveSplitMode(restoredPrefs)
        )
        assertEquals(
            storedUserApps,
            com.example.data.repository.SecurityDataRepository.resolveEffectiveSplitPackages(
                restoredPrefs,
                storedUserApps
            )
        )
    }

    @Test
    fun gameBooster_computesJitterDetectsGamesAndUpdatesRuntimeState() {
        assertEquals(4, com.example.vpn.NetworkAuditEngine.computeJitterMs(listOf(20, 25, 22)))
        assertEquals(-1, com.example.vpn.NetworkAuditEngine.computeJitterMs(emptyList()))
        assertTrue(
            com.example.data.repository.SecurityDataRepository.isLikelyGameApp(
                "com.garena.game.kgvn",
                null
            )
        )
        assertFalse(
            com.example.data.repository.SecurityDataRepository.isLikelyGameApp(
                "com.android.chrome",
                null
            )
        )

        val holder = com.example.vpn.VpnStateHolder()
        holder.setGameBoosterState(
            active = true,
            gamePackage = "com.garena.game.kgvn",
            gameName = "Lien Quan Mobile",
            pingMs = 19,
            jitterMs = 3,
            pingReductionMs = 14,
            dnsLabel = "1.1.1.1"
        )
        assertTrue(holder.state.value.isGameBoosterActive)
        assertEquals("Lien Quan Mobile", holder.state.value.boostedGameName)
        assertEquals(19, holder.state.value.gamePingMs)
        assertEquals(3, holder.state.value.gameJitterMs)
        assertEquals(14, holder.state.value.gamePingReductionMs)

        holder.clearGameBoosterState()
        assertFalse(holder.state.value.isGameBoosterActive)
        assertEquals("", holder.state.value.boostedGamePackage)
    }

    @Test
    fun dnsPacketProcessor_stripsTrailingEdns0OptRecordOnNxDomain() {
        val queryWithEdns0 = byteArrayOf(
            0x43, 0x21, // Transaction ID
            0x01, 0x00, // Standard query, RD=1
            0x00, 0x01, // QDCOUNT=1
            0x00, 0x00, // ANCOUNT=0
            0x00, 0x00, // NSCOUNT=0
            0x00, 0x01, // ARCOUNT=1 (EDNS0 OPT)
            // QNAME: admicro.vn (7 + 1 + 2 + 1 + 1 = 12 bytes)
            7, 'a'.code.toByte(), 'd'.code.toByte(), 'm'.code.toByte(), 'i'.code.toByte(),
            'c'.code.toByte(), 'r'.code.toByte(), 'o'.code.toByte(),
            2, 'v'.code.toByte(), 'n'.code.toByte(),
            0x00,
            0x00, 0x01, // QTYPE A
            0x00, 0x01, // QCLASS IN
            // EDNS0 OPT pseudo-record (11 bytes)
            0x00, 0x00, 0x29, 0x10, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
        )

        val nx = DnsPacketProcessor.buildNxDomainDnsPayload(queryWithEdns0)
        // Header (12) + QNAME "admicro.vn" (12) + QTYPE/QCLASS (4) = 28 bytes (OPT record stripped)
        assertEquals(28, nx.size)
        assertEquals(0x43.toByte(), nx[0])
        assertEquals(0x21.toByte(), nx[1])
        assertEquals(0x83.toByte(), nx[3]) // RA=1, RCODE=3 (NXDOMAIN)
        assertEquals(0.toByte(), nx[10]) // ARCOUNT high = 0
        assertEquals(0.toByte(), nx[11]) // ARCOUNT low = 0
        assertEquals("admicro.vn", DnsPacketProcessor.extractQueryDomain(nx))
    }

    @Test
    fun dnsPacketProcessor_parsesIpv6UdpDnsAndBuildsChecksummedResponse() {
        val dnsQuery = byteArrayOf(
            0x55, 0x66, // Transaction ID
            0x01, 0x00, // RD=1
            0x00, 0x01, // QDCOUNT=1
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            6, 'k'.code.toByte(), 'u'.code.toByte(), 'b'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(), '7'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00,
            0x00, 0x1C, // QTYPE AAAA
            0x00, 0x01  // QCLASS IN
        )
        val srcIpv6 = byteArrayOf(
            0xFD.toByte(), 0x00, 0x00, 0x88.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x02
        )
        val dstIpv6 = byteArrayOf(
            0xFD.toByte(), 0x00, 0x00, 0x88.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x01
        )
        val udpLen = 8 + dnsQuery.size
        val packet = ByteArray(40 + udpLen)
        val buf = ByteBuffer.wrap(packet)
        buf.put(0x60.toByte())
        buf.put(0x00.toByte())
        buf.putShort(0)
        buf.putShort(udpLen.toShort())
        buf.put(17.toByte()) // UDP
        buf.put(64.toByte())
        buf.put(srcIpv6)
        buf.put(dstIpv6)
        buf.putShort(44321.toShort())
        buf.putShort(53.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0)
        buf.put(dnsQuery)

        val parsed = DnsPacketProcessor.parseDnsUdpPacket(packet, packet.size)
        assertNotNull(parsed)
        assertTrue(parsed!!.isIpv6)
        assertEquals("kubet7.com", parsed.queryDomain)

        val nx = DnsPacketProcessor.buildNxDomainDnsPayload(parsed.dnsPayload)
        val replyPacket = DnsPacketProcessor.buildDnsUdpResponse(parsed, nx)
        assertEquals(40 + 8 + nx.size, replyPacket.size)
        assertEquals(6, (replyPacket[0].toInt() ushr 4) and 0x0F)
        assertEquals(17, replyPacket[6].toInt() and 0xFF)
        // Destination IP in response equals source IP of query (fd00:88::2)
        assertEquals(0x02.toByte(), replyPacket[39])
        // Source IP in response equals destination IP of query (fd00:88::1)
        assertEquals(0x01.toByte(), replyPacket[23])
        // IPv6 UDP checksum must never be 0
        val checksum = ((replyPacket[46].toInt() and 0xFF) shl 8) or (replyPacket[47].toInt() and 0xFF)
        assertTrue(checksum != 0)
    }

    @Test
    fun domainFilterEngine_allFiveShieldCategoriesLiveToggleAndSubdomainMatching() {
        val rules = com.example.data.local.DefaultSecuritySeed.defaultFilterRules()
        for (cat in listOf(
            RuleCategory.AD,
            RuleCategory.TRACKER,
            RuleCategory.MALWARE,
            RuleCategory.SOCIAL_TRACKER,
            RuleCategory.GAMBLING
        )) {
            assertTrue("Category $cat must have seeded domains", rules.any { it.category == cat.name })
        }

        val engine = DomainFilterEngine()
        val testTargets = mapOf(
            RuleCategory.AD to "sub.doubleclick.net",
            RuleCategory.TRACKER to "events.app-measurement.com",
            RuleCategory.MALWARE to "sub.malware-test.velovpn.local",
            RuleCategory.SOCIAL_TRACKER to "trk.analytics.tiktok.com",
            RuleCategory.GAMBLING to "m.bet365.com"
        )

        // All 5 OFF -> none blocked
        engine.updateRules(
            rules,
            UserSecurityPreferences(
                adBlockEnabled = false,
                trackerBlockEnabled = false,
                malwareBlockEnabled = false,
                socialBlockEnabled = false,
                gamblingBlockEnabled = false
            )
        )
        testTargets.values.forEach { domain ->
            assertFalse("$domain must not be blocked when all switches off", engine.evaluate(domain).isBlocked)
        }

        // Turn ON each switch independently -> blocks ONLY its category + subdomains
        for ((activeCat, activeDomain) in testTargets) {
            val prefs = UserSecurityPreferences(
                adBlockEnabled = activeCat == RuleCategory.AD,
                trackerBlockEnabled = activeCat == RuleCategory.TRACKER,
                malwareBlockEnabled = activeCat == RuleCategory.MALWARE,
                socialBlockEnabled = activeCat == RuleCategory.SOCIAL_TRACKER,
                gamblingBlockEnabled = activeCat == RuleCategory.GAMBLING
            )
            engine.updateRules(rules, prefs)
            val activeDecision = engine.evaluate(activeDomain)
            assertTrue("Expected $activeDomain to be blocked for $activeCat", activeDecision.isBlocked)
            assertEquals(activeCat, activeDecision.matchedCategory)
            for ((otherCat, otherDomain) in testTargets) {
                if (otherCat != activeCat) {
                    assertFalse("Expected $otherDomain not blocked when only $activeCat is on", engine.evaluate(otherDomain).isBlocked)
                }
            }
        }

        // Social or Gambling alone activates filtering DNS on WireGuard/OpenVPN too
        assertNotNull(
            com.example.vpn.WireGuardTunnelManager.resolveAdBlockDns(
                adBlockEnabled = false,
                trackerBlockEnabled = false,
                malwareBlockEnabled = false,
                preferredDnsProvider = com.example.data.preferences.DnsProvider.ADGUARD,
                socialBlockEnabled = true,
                gamblingBlockEnabled = false
            )
        )
    }

    @Test
    fun vpnStateHolder_capsInMemoryDnsLogRingBufferAndTrackedAppsAt80() {
        val holder = com.example.vpn.VpnStateHolder()
        repeat(125) { i ->
            holder.recordDnsLogInMemory(
                domain = "host$i.example.com",
                categoryName = if (i % 2 == 0) "AD" else "ALLOWED",
                blocked = (i % 2 == 0),
                appPackageName = "com.pkg.app$i",
                timestampMillis = 1000L + i
            )
            holder.recordBlocked(isAd = true, appPackageName = "com.pkg.app$i")
        }

        val logs = holder.recentDnsLogsSnapshot()
        assertEquals(com.example.vpn.VpnStateHolder.MAX_DNS_LOG_ENTRIES, logs.size)
        assertEquals("host45.example.com", logs.first().domain)
        assertEquals("host124.example.com", logs.last().domain)
        assertTrue(holder.state.value.sessionAppTrackerCounts.size <= com.example.vpn.VpnStateHolder.MAX_TRACKED_APP_COUNTS)

        holder.clearRecentDnsLogs()
        assertTrue(holder.recentDnsLogsSnapshot().isEmpty())
    }

    @Test
    fun dnsPacketProcessor_intoMethodsWriteExactBytesIntoPreallocatedBuffers() {
        val dnsQuery = byteArrayOf(
            0x77, 0x88.toByte(),
            0x01, 0x00,
            0x00, 0x01,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            6, 't'.code.toByte(), 'r'.code.toByte(), 'a'.code.toByte(), 'c'.code.toByte(), 'k'.code.toByte(), 's'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00,
            0x00, 0x01,
            0x00, 0x01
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
        buf.put(17.toByte())
        buf.putShort(0)
        buf.put(byteArrayOf(10, 88, 0, 2))
        buf.put(byteArrayOf(10, 88, 0, 1))
        buf.putShort(41000.toShort())
        buf.putShort(53.toShort())
        buf.putShort((8 + dnsQuery.size).toShort())
        buf.putShort(0)
        buf.put(dnsQuery)

        val parsed = DnsPacketProcessor.parseDnsUdpPacket(packet, packet.size)!!
        val scratch = ByteArray(4096)
        val nxLen = DnsPacketProcessor.buildNxDomainDnsPayloadInto(parsed.dnsPayload, scratch)
        val expectedNx = DnsPacketProcessor.buildNxDomainDnsPayload(parsed.dnsPayload)
        assertEquals(expectedNx.size, nxLen)
        assertEquals(expectedNx.toList(), scratch.copyOf(nxLen).toList())

        val outPacket = ByteArray(4096)
        val pktLen = DnsPacketProcessor.buildDnsUdpResponseInto(parsed, scratch, nxLen, outPacket)
        val expectedPacket = DnsPacketProcessor.buildDnsUdpResponse(parsed, expectedNx)
        assertEquals(expectedPacket.size, pktLen)
        assertEquals(expectedPacket.toList(), outPacket.copyOf(pktLen).toList())
    }
}
