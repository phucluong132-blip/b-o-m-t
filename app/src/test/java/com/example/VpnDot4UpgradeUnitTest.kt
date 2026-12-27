package com.example

import com.example.data.preferences.AppPreferences
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.VpnMode
import com.example.system.AppUpdater
import com.example.vpn.BlocklistSource
import com.example.vpn.BlocklistUpdateStatus
import com.example.vpn.DnsFailoverCoordinator
import com.example.vpn.DnsPacketProcessor
import com.example.vpn.DynamicBlocklistManager
import com.example.vpn.DynamicBlocklistSnapshot
import com.example.vpn.LdpNotificationHelper
import com.example.vpn.NetworkKind
import com.example.vpn.ParsedDnsQuery
import com.example.vpn.VpnStateHolder
import com.example.vpn.WireGuardConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VpnDot4UpgradeUnitTest {

    // ---- 1. DNS & LỌC ----

    @Test
    fun dnsFailoverCoordinator_cooldownRetriesPrimaryAfter90Seconds() {
        var clockMs = 10_000L
        val coordinator = DnsFailoverCoordinator(
            failureThreshold = 2,
            retryPrimaryCooldownMs = 90_000L,
            nowElapsedMs = { clockMs }
        )
        val prefs = AppPreferences(
            dnsProtocol = DnsProtocol.DOH,
            dnsProvider = DnsProvider.ADGUARD,
            secondaryDnsProvider = DnsProvider.CLOUDFLARE
        )

        // Two consecutive failures switch to backup
        assertFalse(coordinator.recordPrimaryFailure())
        assertTrue(coordinator.recordPrimaryFailure())
        assertTrue(coordinator.isUsingBackup)

        // Before 90s cooldown, backup is first
        clockMs += 45_000L
        assertFalse(coordinator.shouldRetryPrimaryNow())
        val (_, orderBefore) = coordinator.resolvePlan(prefs, emptyList(), NetworkKind.WIFI)
        assertEquals(DnsProvider.CLOUDFLARE.primaryIp, orderBefore.first().primaryIp)

        // At 90s cooldown, primary is retried first
        clockMs += 45_000L
        assertTrue(coordinator.shouldRetryPrimaryNow())
        val (_, orderRetry) = coordinator.resolvePlan(prefs, emptyList(), NetworkKind.WIFI)
        assertEquals(DnsProvider.ADGUARD.primaryIp, orderRetry.first().primaryIp)

        // Success clears failover state
        coordinator.recordPrimarySuccess()
        assertFalse(coordinator.isUsingBackup)
        assertFalse(coordinator.shouldRetryPrimaryNow())
    }

    @Test
    fun dnsPacketProcessor_qtypeHttpsAndAaaa_buildBlockedResponseAndValidChecksum() {
        listOf(DnsPacketProcessor.QTYPE_HTTPS, DnsPacketProcessor.QTYPE_SVCB, DnsPacketProcessor.QTYPE_AAAA).forEach { qType ->
            val dnsPayload = DnsPacketProcessor.buildQueryPacket(0x4242, "ads.example.com", qType)
            val parsed = ParsedDnsQuery(
                isIpv6 = false,
                srcIp = byteArrayOf(10, 0, 0, 2),
                dstIp = byteArrayOf(1, 1, 1, 1),
                srcPort = 54321,
                dstPort = 53,
                dnsPayload = dnsPayload,
                txId = 0x4242,
                domain = "ads.example.com",
                qType = qType,
                qClass = 1,
                questionEndOffset = dnsPayload.size
            )
            assertTrue(DnsPacketProcessor.isIpv6OrHttpsHintQuery(qType))

            val blockedDns = DnsPacketProcessor.buildBlockedResponse(parsed)
            assertEquals(0x83, blockedDns[3].toInt() and 0xFF) // RCODE = NXDOMAIN (3)

            val udpPacket = DnsPacketProcessor.buildUdpResponsePacket(parsed, blockedDns)
            assertTrue(verifyIpv4HeaderChecksum(udpPacket))
        }
        assertFalse(DnsPacketProcessor.isIpv6OrHttpsHintQuery(DnsPacketProcessor.QTYPE_A))
    }

    @Test
    fun dynamicBlocklist_conditionalHeadersAnd304Evaluation() {
        val tempDir = Files.createTempDirectory("ldp_bl_test").toFile()
        try {
            val cached = File(tempDir, "merged_hashes.bin")
            assertFalse(DynamicBlocklistManager.shouldSendConditionalHeaders(cached, 0, "\"etag-1\"", null))

            cached.writeBytes(ByteArray(16) { it.toByte() })
            assertTrue(DynamicBlocklistManager.shouldSendConditionalHeaders(cached, 2, "\"etag-1\"", null))
            assertTrue(DynamicBlocklistManager.shouldSendConditionalHeaders(cached, 2, null, "Mon, 01 Jan 2026 00:00:00 GMT"))
            assertFalse(DynamicBlocklistManager.shouldSendConditionalHeaders(cached, 2, "", " "))

            assertEquals(
                BlocklistUpdateStatus.NOT_MODIFIED,
                DynamicBlocklistManager.evaluateConditionalResponse(304, hasCachedFile = true, cachedDomainCount = 10)
            )
            assertEquals(
                BlocklistUpdateStatus.ERROR,
                DynamicBlocklistManager.evaluateConditionalResponse(304, hasCachedFile = false, cachedDomainCount = 0)
            )
            assertEquals(
                BlocklistUpdateStatus.UPDATED,
                DynamicBlocklistManager.evaluateConditionalResponse(200, hasCachedFile = true, cachedDomainCount = 10)
            )

            val snap = DynamicBlocklistSnapshot(
                sources = listOf(
                    BlocklistSource("1", "A", "https://a.example/list", enabled = true, lastStatus = BlocklistUpdateStatus.UPDATED),
                    BlocklistSource("2", "B", "https://b.example/list", enabled = true, lastStatus = BlocklistUpdateStatus.NOT_MODIFIED),
                    BlocklistSource("3", "C", "https://c.example/list", enabled = true, lastStatus = BlocklistUpdateStatus.ERROR)
                )
            )
            val summary = snap.buildStatusSummaryVi()
            assertTrue(summary.contains("1 đã cập nhật"))
            assertTrue(summary.contains("1 không đổi"))
            assertTrue(summary.contains("1 lỗi"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // ---- 2. TẬP TRUNG GAME ----

    @Test
    fun gameFocus_dropRateAndNotificationPauseActions() {
        assertEquals(0, VpnStateHolder.computeDropsPerMinute(0, 1000, 61_000))
        assertEquals(0, VpnStateHolder.computeDropsPerMinute(50, 0, 61_000))
        assertEquals(60, VpnStateHolder.computeDropsPerMinute(60, 10_000, 70_000))
        assertEquals(120, VpnStateHolder.computeDropsPerMinute(60, 10_000, 40_000))
        // Safe when clock moves backwards / equals start
        assertTrue(VpnStateHolder.computeDropsPerMinute(10, 50_000, 40_000) >= 0)

        val activeActions = LdpNotificationHelper.buildActionSpecs(
            mode = VpnMode.GAME_FOCUS,
            isDnsPaused = false,
            hasGameTimer = true,
            isGamePaused = false
        )
        assertEquals("Tạm nghỉ 5p", activeActions[0].label)
        assertEquals("+30p", activeActions[1].label)
        assertEquals("Kết thúc", activeActions[2].label)

        val pausedActions = LdpNotificationHelper.buildActionSpecs(
            mode = VpnMode.GAME_FOCUS,
            isDnsPaused = false,
            hasGameTimer = true,
            isGamePaused = true
        )
        assertEquals("Khóa lại ngay", pausedActions[0].label)
        assertEquals("Kết thúc", pausedActions[1].label)
    }

    // ---- 3. WIREGUARD ----

    @Test
    fun wireGuard_ddnsHandshakeFormatSparklineAndSpeedReset() {
        assertTrue(WireGuardConfigParser.isDomainEndpoint("vpn.myddns.org"))
        assertFalse(WireGuardConfigParser.isDomainEndpoint("203.0.113.10"))
        assertFalse(WireGuardConfigParser.isDomainEndpoint("2001:db8::1"))

        assertEquals("Đang chờ", WireGuardConfigParser.formatHandshakeAgeVi(0L, 100_000L))
        assertEquals("Vừa xong", WireGuardConfigParser.formatHandshakeAgeVi(98_000L, 100_000L))
        assertEquals("25s trước", WireGuardConfigParser.formatHandshakeAgeVi(75_000L, 100_000L))
        assertEquals("3p 5s", WireGuardConfigParser.formatHandshakeAgeVi(100_000L, 285_000L))
        assertEquals("Vừa xong", WireGuardConfigParser.formatHandshakeAgeVi(120_000L, 100_000L)) // negative clamped

        assertTrue(WireGuardConfigParser.computeSparklineNormalized(emptyList()).isEmpty())
        val zeros = WireGuardConfigParser.computeSparklineNormalized(listOf(0L, 0L, 0L))
        assertEquals(listOf(0f, 0f, 0f), zeros)

        val norm = WireGuardConfigParser.computeSparklineNormalized(listOf(-5L, 50L, 100L))
        assertEquals(0f, norm[0], 0.001f)
        assertEquals(0.5f, norm[1], 0.001f)
        assertEquals(1f, norm[2], 0.001f)

        // Speed reset safety
        assertEquals(0L, WireGuardConfigParser.computeSpeedBps(prevBytes = 5000, currentBytes = 1000, elapsedMs = 1000))
        assertEquals(0L, WireGuardConfigParser.computeSpeedBps(prevBytes = 1000, currentBytes = 2000, elapsedMs = 0))
        assertEquals(2048L, WireGuardConfigParser.computeSpeedBps(prevBytes = 1024, currentBytes = 3072, elapsedMs = 1000))
    }

    // ---- 4. CẬP NHẬT TRONG APP ----

    @Test
    fun appUpdater_numericBuildComparisonAndParsersAndSha256() {
        val code54 = AppUpdater.extractVersionCode("v3.1", "LDP-VPN-v3.1-b54-signed.apk")
        val code100 = AppUpdater.extractVersionCode("v3.2-b100", "LDP-VPN-v3.2-b100-signed.apk")
        assertEquals(54, code54)
        assertEquals(100, code100)

        val validSha = "a".repeat(64)
        val releaseJson = """
            {
              "tag_name": "v3.2-b100",
              "html_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v3.2-b100",
              "body": "Fix crash\nSHA256: $validSha",
              "assets": [
                {
                  "name": "LDP-VPN-v3.2-b100-signed.apk",
                  "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v3.2-b100/LDP-VPN-v3.2-b100-signed.apk",
                  "size": 12345678
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdater.parseGitHubReleaseJson(releaseJson).getOrNull()
        assertNotNull(parsed)
        assertEquals(100, parsed!!.versionCode)
        assertEquals("3.2", parsed.versionName)
        assertEquals(validSha, parsed.expectedSha256)
        assertTrue(AppUpdater.isNewerRelease(parsed, currentVersionCode = 54, currentVersionName = "3.1"))
        assertFalse(AppUpdater.isNewerRelease(parsed, currentVersionCode = 100, currentVersionName = "3.2"))
        assertFalse(AppUpdater.isNewerRelease(parsed, currentVersionCode = 105, currentVersionName = "3.1"))

        val appsJson = """
            {
              "apps": [
                {
                  "id": "ldp-vpn",
                  "name": "LDP VPN",
                  "versionName": "4.0",
                  "versionCode": 200,
                  "apkUrl": "https://github.com/phucluong132-blip/b-o-m-t/releases/download/v4.0/LDP-VPN-v4.0-b200-signed.apk",
                  "sha256": "$validSha"
                }
              ]
            }
        """.trimIndent()
        val fallback = AppUpdater.parseAppsJsonFallback(appsJson).getOrNull()
        assertNotNull(fallback)
        assertEquals(200, fallback!!.versionCode)
        assertEquals("4.0", fallback.versionName)
        assertTrue(AppUpdater.isNewerRelease(fallback, currentVersionCode = 54, currentVersionName = "3.1"))

        assertTrue(AppUpdater.verifySha256Hex(validSha.uppercase(), validSha))
        assertFalse(AppUpdater.verifySha256Hex("b".repeat(64), validSha))
        assertFalse(AppUpdater.verifySha256Hex("short", validSha))
    }

    @Test
    fun appUpdater_directApkFilterMagicHeaderIntegrityAndFileProvider() {
        // Direct .apk URL filtering (reject HTML / non-HTTPS / tag pages)
        assertTrue(AppUpdater.isDirectApkUrl("https://github.com/phucluong132-blip/b-o-m-t/releases/download/v3.2/LDP-VPN-v3.2-b100-signed.apk"))
        assertTrue(AppUpdater.isDirectApkUrl("https://objects.githubusercontent.com/pkg/LDP-VPN-v3.2-b100-signed.apk?token=abc"))
        assertFalse(AppUpdater.isDirectApkUrl("https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v3.2-b100"))
        assertFalse(AppUpdater.isDirectApkUrl("https://github.com/phucluong132-blip/b-o-m-t/releases/latest"))
        assertFalse(AppUpdater.isDirectApkUrl("http://example.com/app.apk"))
        assertFalse(AppUpdater.isDirectApkUrl(null))

        // Reject HTML asset URL inside GitHub JSON parser
        val htmlAssetJson = """
            {
              "tag_name": "v3.5-b120",
              "html_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v3.5-b120",
              "assets": [
                {
                  "name": "LDP-VPN-v3.5-b120-signed.apk",
                  "browser_download_url": "https://github.com/phucluong132-blip/b-o-m-t/releases/tag/v3.5-b120"
                }
              ]
            }
        """.trimIndent()
        val parsedHtmlAsset = AppUpdater.parseGitHubReleaseJson(htmlAssetJson).getOrNull()
        assertNotNull(parsedHtmlAsset)
        assertEquals(null, parsedHtmlAsset!!.apkDownloadUrl)

        // PK\x03\x04 magic bytes check
        assertTrue(AppUpdater.hasValidApkMagicHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14)))
        assertFalse(AppUpdater.hasValidApkMagicHeader("<!DOCTYPE html>".toByteArray()))
        assertFalse(AppUpdater.hasValidApkMagicHeader(byteArrayOf(0x50, 0x4B)))

        // End-to-end file integrity check
        val tempDir = Files.createTempDirectory("ldp_apk_test").toFile()
        try {
            val validFile = File(tempDir, "valid.apk")
            val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4, 5)
            validFile.writeBytes(payload)
            val realSha = AppUpdater.computeFileSha256Hex(validFile)

            assertTrue(
                AppUpdater.verifyDownloadedFileIntegrity(validFile, payload.size.toLong(), realSha)
                    is com.example.system.ApkIntegrityCheck.Valid
            )
            assertTrue(
                AppUpdater.verifyDownloadedFileIntegrity(validFile, payload.size.toLong() + 10L, realSha)
                    is com.example.system.ApkIntegrityCheck.Invalid
            )
            assertTrue(
                AppUpdater.verifyDownloadedFileIntegrity(validFile, payload.size.toLong(), "0".repeat(64))
                    is com.example.system.ApkIntegrityCheck.Invalid
            )

            val htmlFile = File(tempDir, "error.apk")
            htmlFile.writeText("<html><body>404 Not Found</body></html>")
            assertTrue(
                AppUpdater.verifyDownloadedFileIntegrity(htmlFile, 0L, null)
                    is com.example.system.ApkIntegrityCheck.Invalid
            )
        } finally {
            tempDir.deleteRecursively()
        }

        // FileProvider authority & safe filename
        assertEquals("com.aistudio.aegisguard.vxkptm.fileprovider", AppUpdater.fileProviderAuthority("com.aistudio.aegisguard.vxkptm"))
        assertEquals("updates", AppUpdater.UPDATES_CACHE_DIR)
        assertEquals("LDP-VPN-v3.2-b100-signed.apk", AppUpdater.sanitizeApkFileName("../dir/LDP-VPN-v3.2-b100-signed.apk?x=1"))
    }

    private fun verifyIpv4HeaderChecksum(packet: ByteArray): Boolean {
        if (packet.size < 20) return false
        val ihl = (packet[0].toInt() and 0x0F) * 4
        var sum = 0
        var i = 0
        while (i < ihl) {
            val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum and 0xFFFF) == 0xFFFF
    }
}
