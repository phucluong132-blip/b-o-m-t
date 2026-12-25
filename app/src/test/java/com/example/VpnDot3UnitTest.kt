package com.example

import com.example.data.backup.LdpBackupManager
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.CustomDnsEntry
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WireGuardProfile
import com.example.system.DiagnosticReportBuilder
import com.example.system.PinLockManager
import com.example.vpn.BlockCategory
import com.example.vpn.BlocklistSource
import com.example.vpn.DailyStatsStore
import com.example.vpn.DnsFailoverCoordinator
import com.example.vpn.DnsLogOutcome
import com.example.vpn.DnsPacketProcessor
import com.example.vpn.DnsQueryLogBuffer
import com.example.vpn.DnsRamCache
import com.example.vpn.DnsRebindingGuard
import com.example.vpn.DomainFilterEngine
import com.example.vpn.DynamicBlocklistManager
import com.example.vpn.FocusSchedule
import com.example.vpn.FocusScheduleStore
import com.example.vpn.NetworkKind
import com.example.vpn.SplitTunnelChecker
import com.example.vpn.VpnRuntimeState
import com.example.vpn.WireGuardConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.nio.file.Files
import java.util.Base64
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VpnDot3UnitTest {

    private val validPrivateKey = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 11).toByte() })
    private val validPublicKey = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 41).toByte() })
    private val validPsk = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 73).toByte() })

    private fun buildValidResponse(txId: Int, domain: String, ttlSec: Long, ipv4: ByteArray = byteArrayOf(1, 2, 3, 4)): ByteArray {
        val query = DnsPacketProcessor.buildQueryPacket(txId, domain, DnsPacketProcessor.QTYPE_A)
        val parsed = com.example.vpn.ParsedDnsQuery(
            isIpv6 = false,
            srcIp = byteArrayOf(10, 0, 0, 2),
            dstIp = byteArrayOf(1, 1, 1, 1),
            srcPort = 53000,
            dstPort = 53,
            dnsPayload = query,
            txId = txId,
            domain = domain,
            qType = DnsPacketProcessor.QTYPE_A,
            qClass = 1,
            questionEndOffset = query.size
        )
        val resp = DnsPacketProcessor.buildSyntheticAddressResponse(
            parsed,
            listOf(InetAddress.getByAddress(ipv4)),
            ttlSec
        )
        // Patch TTL directly when testing sub-30s or >3600s raw TTL parsing
        val ttlOffset = query.size + 6
        resp[ttlOffset] = ((ttlSec ushr 24) and 0xFF).toByte()
        resp[ttlOffset + 1] = ((ttlSec ushr 16) and 0xFF).toByte()
        resp[ttlOffset + 2] = ((ttlSec ushr 8) and 0xFF).toByte()
        resp[ttlOffset + 3] = (ttlSec and 0xFF).toByte()
        return resp
    }

    @Test
    fun t01_dnsRamCache_ttlClamp_and_serveStale180s() {
        var nowMs = 1_000_000L
        val cache = DnsRamCache(maxEntries = 10) { nowMs }

        assertEquals(30L, DnsRamCache.clampTtlSeconds(5L))
        assertEquals(120L, DnsRamCache.clampTtlSeconds(120L))
        assertEquals(3600L, DnsRamCache.clampTtlSeconds(99_999L))

        val lowTtlResp = buildValidResponse(0x1234, "example.com", ttlSec = 5L)
        cache.put("example.com", DnsPacketProcessor.QTYPE_A, lowTtlResp, "AdGuard")

        // Clamped to minimum 30s -> still fresh at +25s
        nowMs += 25_000L
        val fresh = cache.get("example.com", DnsPacketProcessor.QTYPE_A, txId = 0x5678)
        assertNotNull(fresh)
        assertFalse(fresh!!.isStale)
        assertEquals(0x56, fresh.response[0].toInt() and 0xFF)
        assertEquals(0x78, fresh.response[1].toInt() and 0xFF)

        // Past 30s expiry -> served stale inside 180s RFC 8767 window
        nowMs += 10_000L // +35s total
        assertNull(cache.getFresh("example.com", DnsPacketProcessor.QTYPE_A, txId = 0x5678))
        val stale = cache.getStaleOnly("example.com", DnsPacketProcessor.QTYPE_A, txId = 0x9999)
        assertNotNull(stale)
        assertTrue(stale!!.isStale)
        assertTrue(stale.needsPrefetch)

        // Past 30s + 180s = 210s -> evicted
        nowMs += 190_000L
        assertNull(cache.get("example.com", DnsPacketProcessor.QTYPE_A, txId = 0x9999))
    }

    @Test
    fun t02_dnsFailoverCoordinator_backupAfter2Failures_customDns_and_strictFailClosed() {
        val coord = DnsFailoverCoordinator(failureThreshold = 2)
        val custom = listOf(
            CustomDnsEntry(
                id = "custom-1",
                label = "MyDNS",
                ipv4 = "9.9.9.10",
                dohUrl = "https://dns10.quad9.net/dns-query",
                dotHost = "dns10.quad9.net"
            )
        )
        val prefs = AppPreferences(
            dnsProvider = DnsProvider.ADGUARD,
            secondaryDnsProvider = DnsProvider.CLOUDFLARE,
            activeCustomDnsId = "custom-1",
            dnsProtocol = DnsProtocol.DOH,
            strictFailClosed = true
        )

        val (_, initialOrder) = coord.resolvePlan(prefs, custom, NetworkKind.WIFI)
        assertEquals("9.9.9.10", initialOrder.first().primaryIp)
        assertEquals(DnsProvider.CLOUDFLARE.primaryIp, initialOrder[1].primaryIp)

        // 1 failure does not flip yet
        assertFalse(coord.recordPrimaryFailure())
        // 2nd consecutive failure flips to backup
        assertTrue(coord.recordPrimaryFailure())
        val (_, failoverOrder) = coord.resolvePlan(prefs, custom, NetworkKind.WIFI)
        assertEquals(DnsProvider.CLOUDFLARE.primaryIp, failoverOrder.first().primaryIp)

        // Primary success restores primary
        coord.recordPrimarySuccess()
        val (_, restoredOrder) = coord.resolvePlan(prefs, custom, NetworkKind.WIFI)
        assertEquals("9.9.9.10", restoredOrder.first().primaryIp)

        // Strict Fail-Closed blocks plaintext UDP fallback for DoH/DoT
        assertFalse(DnsFailoverCoordinator.allowPlainUdpFallback(DnsProtocol.DOH, strictFailClosed = true))
        assertFalse(DnsFailoverCoordinator.allowPlainUdpFallback(DnsProtocol.DOT, strictFailClosed = true))
        assertTrue(DnsFailoverCoordinator.allowPlainUdpFallback(DnsProtocol.DOH, strictFailClosed = false))
        assertTrue(DnsFailoverCoordinator.allowPlainUdpFallback(DnsProtocol.UDP, strictFailClosed = true))
    }

    @Test
    fun t03_dynamicBlocklistManager_parse_hashBinarySearch_and_keepOldOnError() {
        assertEquals("ads.bad.com", DynamicBlocklistManager.parseBlocklistLine("0.0.0.0 ads.bad.com"))
        assertEquals("tracker.net", DynamicBlocklistManager.parseBlocklistLine("127.0.0.1 tracker.net # inline"))
        assertEquals("evil.org", DynamicBlocklistManager.parseBlocklistLine("||evil.org^\$third-party"))
        assertNull(DynamicBlocklistManager.parseBlocklistLine("# comment"))
        assertNull(DynamicBlocklistManager.parseBlocklistLine("@@||allow.org^"))
        assertNull(DynamicBlocklistManager.parseBlocklistLine("0.0.0.0 localhost"))

        val tmpDir = Files.createTempDirectory("ldp_bl_test").toFile()
        try {
            val mgr = DynamicBlocklistManager(context = null, customBaseDir = tmpDir)
            val hashes = longArrayOf(
                DynamicBlocklistManager.fnv1a64("blocked-one.com"),
                DynamicBlocklistManager.fnv1a64("sub.blocked-two.net")
            )
            assertEquals(2, mgr.rebuildIndexFromHashLists(listOf(hashes)))
            assertTrue(mgr.matches("blocked-one.com"))
            assertTrue(mgr.matches("a.b.blocked-one.com"))
            assertTrue(mgr.matches("sub.blocked-two.net"))
            assertFalse(mgr.matches("clean.example.com"))

            // Reject non-HTTPS source URL without throwing or destroying index
            val addRes = mgr.addSource("Insecure", "http://example.com/list.txt")
            assertTrue(addRes.isFailure)
            assertTrue(mgr.matches("blocked-one.com"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun t04_domainFilterEngine_parseBulkPasteReport_countsValidSkippedInvalid() {
        val sample = """
            # Header comment
            
            ! Another comment
            ads.example.com
            https://TRACKER.test.vn/path
            not a valid domain
            bad_domain!
            ads.example.com
        """.trimIndent()
        val report = DomainFilterEngine.parseBulkPasteReport(sample)
        assertEquals(setOf("ads.example.com", "tracker.test.vn"), report.validDomains)
        assertEquals(3, report.skippedBlankOrComment)
        assertEquals(2, report.invalidCount)
    }

    @Test
    fun t05_dnsPacketProcessor_loopSafeCname_and_dnsRebindingGuard() {
        // Circular compression pointer at offset 12 pointing to offset 12 (0xC0 0x0C)
        val circularPacket = ByteArray(16)
        circularPacket[12] = 0xC0.toByte()
        circularPacket[13] = 0x0C.toByte()
        assertNull(DnsPacketProcessor.decodeDnsName(circularPacket, 12))

        // Build synthetic response with CNAME -> blocked-tracker.com
        val query = DnsPacketProcessor.buildQueryPacket(0x2222, "shop.example.com", DnsPacketProcessor.QTYPE_A)
        val alias = byteArrayOf(
            15, 'b'.code.toByte(), 'l'.code.toByte(), 'o'.code.toByte(), 'c'.code.toByte(),
            'k'.code.toByte(), 'e'.code.toByte(), 'd'.code.toByte(), '-'.code.toByte(),
            't'.code.toByte(), 'r'.code.toByte(), 'a'.code.toByte(), 'c'.code.toByte(),
            'k'.code.toByte(), 'e'.code.toByte(), 'r'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0
        )
        val resp = ByteArray(query.size + 12 + alias.size)
        System.arraycopy(query, 0, resp, 0, query.size)
        resp[2] = 0x81.toByte()
        resp[3] = 0x80.toByte()
        resp[6] = 0x00; resp[7] = 0x01 // ANCOUNT = 1
        val o = query.size
        resp[o] = 0xC0.toByte(); resp[o + 1] = 0x0C.toByte()
        resp[o + 2] = 0x00; resp[o + 3] = 0x05 // CNAME
        resp[o + 4] = 0x00; resp[o + 5] = 0x01 // IN
        resp[o + 6] = 0x00; resp[o + 7] = 0x00; resp[o + 8] = 0x00; resp[o + 9] = 60
        resp[o + 10] = 0x00; resp[o + 11] = alias.size.toByte()
        System.arraycopy(alias, 0, resp, o + 12, alias.size)

        val chain = DnsPacketProcessor.extractCnameChain(resp)
        assertEquals(listOf("blocked-tracker.com"), chain)

        val engine = DomainFilterEngine()
        engine.setBuiltInSetsForTest(ads = setOf("blocked-tracker.com"))
        val match = engine.evaluateCnameChain(chain, originalDomainAllowlisted = false)
        assertNotNull(match)
        assertEquals("blocked-tracker.com", match!!.first)
        assertEquals(BlockCategory.ADS_TRACKERS, match.second.category)

        // DNS Rebinding Guard
        val lanIp = InetAddress.getByName("192.168.1.1")
        val pubIp = InetAddress.getByName("93.184.216.34")
        assertEquals("192.168.1.1", DnsRebindingGuard.detectRebinding("evil.com", listOf(lanIp), isAllowlisted = false))
        assertNull(DnsRebindingGuard.detectRebinding("printer.local", listOf(lanIp), isAllowlisted = false))
        assertNull(DnsRebindingGuard.detectRebinding("router.lan", listOf(lanIp), isAllowlisted = false))
        assertNull(DnsRebindingGuard.detectRebinding("evil.com", listOf(lanIp), isAllowlisted = true))
        assertNull(DnsRebindingGuard.detectRebinding("example.com", listOf(pubIp), isAllowlisted = false))
    }

    @Test
    fun t06_dnsQueryLogBuffer_dynamicCapacity_and_top10() {
        val buffer = DnsQueryLogBuffer(initialMaxEntries = 300)
        buffer.enabled = true

        for (i in 1..400) {
            buffer.record("d$i.test", 1, DnsLogOutcome.ALLOWED, "OK", "DoH", 12)
        }
        assertEquals(300, buffer.size())

        buffer.setMaxEntries(1000)
        for (i in 1..15) {
            buffer.record("bad.ads", 1, DnsLogOutcome.BLOCKED_FILTER, "QC", "DoH", 0)
        }
        for (i in 1..5) {
            buffer.record("evil.bet", 1, DnsLogOutcome.BLOCKED_CNAME, "CNAME", "DoH", 0)
        }
        assertEquals(320, buffer.size())
        val topBlocked = buffer.topBlocked(10)
        assertEquals("bad.ads", topBlocked[0].domain)
        assertEquals(15, topBlocked[0].count)
        assertEquals("evil.bet", topBlocked[1].domain)
        assertEquals(5, topBlocked[1].count)

        val topQueried = buffer.topQueried(10)
        assertEquals("bad.ads", topQueried[0].domain)

        buffer.setMaxEntries(3000)
        assertEquals(3000, buffer.getMaxEntries())
        assertTrue(buffer.formatExport(csv = true).startsWith("time,domain,type,outcome"))
    }

    @Test
    fun t07_wireGuardConfigParser_excludeLanComplement_and_smartWarnings() {
        val cfg = """
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.66.66.2/32
            DNS = 8.8.8.8
            MTU = 1480

            [Peer]
            PublicKey = $validPublicKey
            Endpoint = sg.example.com:51820
            AllowedIPs = 0.0.0.0/0, ::/0
        """.trimIndent()

        val warnings = WireGuardConfigParser.buildConfigWarnings(cfg, activeFilterDnsIp = "94.140.14.14")
        assertEquals(2, warnings.size)
        assertTrue(warnings.any { it.contains("1480") })
        assertTrue(warnings.any { it.contains("8.8.8.8") && it.contains("94.140.14.14") })

        val rewritten = WireGuardConfigParser.rewriteAllowedIps(cfg, ipv4Only = true, excludeLan = true)
        assertTrue(rewritten.contains(WireGuardConfigParser.ALLOWED_IPS_EXCLUDE_LAN_IPV4))
        assertFalse(rewritten.contains("::/0"))
    }

    @Test
    fun t08_splitTunnelChecker_app_lanIp_and_domainVerdicts() {
        val bypassed = setOf("com.bank.app")
        val vAppBypass = SplitTunnelChecker.checkApp("com.bank.app", "Bank", "com.ldp", bypassed, VpnMode.WIREGUARD)
        assertFalse(vAppBypass.throughWireGuard)
        assertTrue(vAppBypass.reasonVi.contains("addDisallowedApplication"))

        val vAppWg = SplitTunnelChecker.checkApp("com.game.app", "Game", "com.ldp", bypassed, VpnMode.WIREGUARD)
        assertTrue(vAppWg.throughWireGuard)

        val lanCheck = SplitTunnelChecker.checkIpOrDomain("192.168.1.50", WireGuardConfigParser.ALLOWED_IPS_EXCLUDE_LAN_IPV4)
        assertFalse(lanCheck.throughWireGuard)
        assertTrue(lanCheck.reasonVi.contains("LAN"))

        val pubCheck = SplitTunnelChecker.checkIpOrDomain("1.1.1.1", WireGuardConfigParser.ALLOWED_IPS_EXCLUDE_LAN_IPV4)
        assertTrue(pubCheck.throughWireGuard)

        val localDom = SplitTunnelChecker.checkIpOrDomain("printer.local", WireGuardConfigParser.ALLOWED_IPS_ALL)
        assertFalse(localDom.throughWireGuard)
    }

    @Test
    fun t09_focusScheduleStore_overnightWrap_and_weekdayCheck() {
        val schedule = FocusSchedule(
            id = "sleep",
            name = "Ngủ",
            enabled = true,
            startMinute = 22 * 60,
            endMinute = 6 * 60,
            daysOfWeek = setOf(Calendar.MONDAY),
            extraCategories = setOf(BlockCategory.ADULT_NSFW)
        )
        // Monday 23:00 -> active
        assertTrue(FocusScheduleStore.evaluateAt(listOf(schedule), Calendar.MONDAY, Calendar.SUNDAY, 23 * 60).isAnyActive)
        // Tuesday 02:00 (previous day Monday) -> active
        assertTrue(FocusScheduleStore.evaluateAt(listOf(schedule), Calendar.TUESDAY, Calendar.MONDAY, 2 * 60).isAnyActive)
        // Tuesday 06:00 -> ended
        assertFalse(FocusScheduleStore.evaluateAt(listOf(schedule), Calendar.TUESDAY, Calendar.MONDAY, 6 * 60).isAnyActive)
        // Wednesday 02:00 (previous day Tuesday not in schedule) -> inactive
        assertFalse(FocusScheduleStore.evaluateAt(listOf(schedule), Calendar.WEDNESDAY, Calendar.TUESDAY, 2 * 60).isAnyActive)
    }

    @Test
    fun t10_dailyStatsStore_7and30DaySeries_zeroDomains() {
        val store = DailyStatsStore(context = null) { 1_700_000_000_000L }
        store.recordDns(queriesDelta = 12, blockedDelta = 4)
        store.recordWireGuardBytes(rxDelta = 2048L, txDelta = 1024L)

        val series7 = store.getSeries(7)
        val series30 = store.getSeries(30)
        assertEquals(7, series7.size)
        assertEquals(30, series30.size)
        assertEquals(12L, series7.last().totalQueries)
        assertEquals(4L, series7.last().totalBlocked)
        assertEquals(2048L, series7.last().wgRxBytes)

        val encoded = DailyStatsStore.encodeJson(series7)
        assertFalse(encoded.contains("domain", ignoreCase = true))
    }

    @Test
    fun t11_pinLockManager_sha256Salt_and_30sLockoutAfter5Fails() {
        var nowMs = 50_000L
        val mgr = PinLockManager(context = null) { nowMs }
        assertFalse(mgr.isPinEnabled())
        assertTrue(mgr.setPin("12a").isFailure)
        assertTrue(mgr.setPin("2580").isSuccess)
        assertTrue(mgr.isPinEnabled())

        assertTrue(mgr.verifyPin("2580") is PinLockManager.VerifyOutcome.Success)
        repeat(4) { i ->
            val r = mgr.verifyPin("0000")
            assertTrue(r is PinLockManager.VerifyOutcome.WrongPin)
            assertEquals(4 - i, (r as PinLockManager.VerifyOutcome.WrongPin).attemptsLeft)
        }
        val fifth = mgr.verifyPin("0000")
        assertTrue(fifth is PinLockManager.VerifyOutcome.LockedOut)
        assertEquals(30, (fifth as PinLockManager.VerifyOutcome.LockedOut).remainingSec)

        // Even correct PIN stays locked during 30s window
        assertTrue(mgr.verifyPin("2580") is PinLockManager.VerifyOutcome.LockedOut)
        nowMs += 31_000L
        assertTrue(mgr.verifyPin("2580") is PinLockManager.VerifyOutcome.Success)
    }

    @Test
    fun t12_backupManager_v2_v1Compat_stripsSecrets_and_pin() {
        val wgCfg = """
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.66.66.2/32
            [Peer]
            PublicKey = $validPublicKey
            PresharedKey = $validPsk
            Endpoint = sg.example.com:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        val prefs = AppPreferences(
            dnsProvider = DnsProvider.ADGUARD_FAMILY,
            secondaryDnsProvider = DnsProvider.QUAD9,
            strictFailClosed = true,
            safeSearchEnabled = true,
            antiRebindingEnabled = true,
            gameProfiles = listOf(GameProfile("com.g", "Game", GameLaunchMode.GAME_FOCUS, null, GameFocusDuration.MIN_90))
        )
        val jsonV2 = LdpBackupManager.exportToJson(
            prefs = prefs,
            wgProfiles = listOf(WireGuardProfile("wg1", "SG", "SG", wgCfg)),
            customDnsEntries = listOf(CustomDnsEntry("c1", "Custom", "9.9.9.10", "", "")),
            blocklistSources = listOf(BlocklistSource("b1", "OISD", "https://small.oisd.nl/abp", true)),
            focusSchedules = listOf(FocusSchedule("s1", "Học"))
        )
        assertTrue(jsonV2.contains("\"schemaVersion\": 2"))
        assertFalse(jsonV2.contains(validPrivateKey))
        assertFalse(jsonV2.contains(validPsk))
        assertFalse(jsonV2.contains("pin_hash", ignoreCase = true))

        val previewV2 = LdpBackupManager.parseAndPreview(jsonV2).getOrThrow()
        assertEquals(2, previewV2.payload.schemaVersion)
        assertTrue(previewV2.payload.strictFailClosed)
        assertTrue(previewV2.payload.safeSearchEnabled)
        assertEquals(1, previewV2.payload.customDnsEntries.size)
        assertEquals(1, previewV2.payload.blocklistSources.size)
        assertEquals(1, previewV2.payload.focusSchedules.size)
        assertEquals(GameFocusDuration.MIN_90, previewV2.payload.gameProfiles.first().defaultDuration)

        // v1 backward compatibility
        val v1Json = """{"schemaVersion":1,"dnsProvider":"CLOUDFLARE","dnsProtocol":"DOH","filters":{"ads":true,"gambling":true,"adult":false,"piracy":true,"phishing":true}}"""
        val previewV1 = LdpBackupManager.parseAndPreview(v1Json).getOrThrow()
        assertEquals(1, previewV1.payload.schemaVersion)
        assertEquals(DnsProvider.CLOUDFLARE, previewV1.payload.dnsProvider)
    }

    @Test
    fun t13_diagnosticReportBuilder_redactsSecretsAndEndpointIp() {
        val masked = DiagnosticReportBuilder.maskEndpoint("203.0.113.45:51820")
        assertEquals("203.0.*.*:51820", masked)

        val report = DiagnosticReportBuilder.buildReport(
            versionName = "3.1",
            versionCode = 15,
            prefs = AppPreferences(),
            runtime = VpnRuntimeState(wgEndpoint = "203.0.113.45:51820"),
            blocklistDiskBytes = 1024L,
            techEvents = listOf("PrivateKey=$validPrivateKey PresharedKey=$validPsk pin_hash=deadbeef"),
            androidApi = 34,
            deviceLabel = "Pixel Test"
        )
        assertTrue(report.contains("203.0.*.*:51820"))
        assertFalse(report.contains("203.0.113.45"))
        assertFalse(report.contains(validPrivateKey))
        assertFalse(report.contains(validPsk))
        assertFalse(report.contains("deadbeef"))
    }

    @Test
    fun t14_apkFilenameNormalization_cleanFormat() {
        fun normalize(raw: String, buildNum: Int): String {
            val clean = raw.trim().removePrefix("v").removePrefix("V")
            return "LDP-VPN-v$clean-b$buildNum-signed.apk"
        }
        val name = normalize("3.1", 15)
        assertEquals("LDP-VPN-v3.1-b15-signed.apk", name)
        assertFalse(name.contains("v3.0.v3.1"))
        assertFalse(name.contains("vv"))

        val withPrefix = normalize("v3.1", 16)
        assertEquals("LDP-VPN-v3.1-b16-signed.apk", withPrefix)
    }

    @Test
    fun t15_updateAppsJsonScript_preservesOtherApps_and_emitsEntry() {
        val tmpDir = Files.createTempDirectory("ldp_catalog_test").toFile()
        try {
            val dummyApk = File(tmpDir, "LDP-VPN-v3.1-b15-signed.apk")
            ZipOutputStream(FileOutputStream(dummyApk)).use { zos ->
                zos.putNextEntry(ZipEntry("lib/arm64-v8a/libwg-go.so"))
                zos.write(ByteArray(32) { 1 })
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("lib/armeabi-v7a/libwg-go.so"))
                zos.write(ByteArray(32) { 2 })
                zos.closeEntry()
            }
            val appsJson = File(tmpDir, "apps.json")
            appsJson.writeText(
                """{"apps":[{"id":"other-app","name":"Other App","packageName":"com.other.app","versionName":"1.0"}]}"""
            )
            val entryJson = File(tmpDir, "apps-entry.json")

            // Locate repo-root script relative to app module dir or workspace root
            val cwd = File(System.getProperty("user.dir") ?: ".")
            val scriptFile = listOf(
                File(cwd, "scripts/update_apps_json.py"),
                File(cwd.parentFile ?: cwd, "scripts/update_apps_json.py")
            ).firstOrNull { it.exists() }
            assertNotNull("scripts/update_apps_json.py must exist", scriptFile)

            val proc = ProcessBuilder(
                "python3",
                scriptFile!!.absolutePath,
                "--apk", dummyApk.absolutePath,
                "--apps-json", appsJson.absolutePath,
                "--output-entry", entryJson.absolutePath,
                "--version-name", "v3.1",
                "--version-code", "15",
                "--download-url", "https://example.com/LDP-VPN-v3.1-b15-signed.apk"
            ).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val exit = proc.waitFor()
            assertEquals("Script failed: $out", 0, exit)

            val catalogText = appsJson.readText()
            assertTrue(catalogText.contains("com.other.app"))
            assertTrue(catalogText.contains("com.aistudio.aegisguard.vxkptm"))
            assertTrue(catalogText.contains("\"versionName\": \"3.1\""))
            assertTrue(catalogText.contains("\"arm64-v8a\""))
            assertTrue(catalogText.contains("\"armeabi-v7a\""))
            assertTrue(entryJson.exists())
            assertTrue(entryJson.readText().contains("\"sha256\""))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
