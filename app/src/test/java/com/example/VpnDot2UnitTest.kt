package com.example

import com.example.data.backup.LdpBackupManager
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.QuickPreset
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WireGuardProfile
import com.example.data.preferences.WireGuardProfilesState
import com.example.data.preferences.WireGuardProfileStore
import com.example.system.OemBatteryHelper
import com.example.system.OemVendor
import com.example.ui.viewmodel.AegisViewModel
import com.example.ui.viewmodel.AppFilterChip
import com.example.ui.viewmodel.InstalledAppItem
import com.example.vpn.AegisVpnService
import com.example.vpn.BlockCategory
import com.example.vpn.LdpNotificationHelper
import com.example.vpn.PauseTimerController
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
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VpnDot2UnitTest {

    private val validPrivateKey = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 7).toByte() })
    private val validPublicKey = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 33).toByte() })
    private val validPsk = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 91).toByte() })

    private fun sampleValidWgConfig(): String = """
        [Interface]
        PrivateKey = $validPrivateKey
        Address = 10.66.66.2/32
        DNS = 1.1.1.1
        MTU = 1420

        [Peer]
        PublicKey = $validPublicKey
        PresharedKey = $validPsk
        Endpoint = sg.example.com:51820
        AllowedIPs = 0.0.0.0/0, ::/0
    """.trimIndent()

    @Test
    fun wireGuardParser_lineErrors_safeSummary_speed_and_legacyMigration() {
        // Invalid Base64 key reports exact 1-based line number
        val badKeyCfg = """
            [Interface]
            PrivateKey = not_valid_32_byte_key
            Address = 10.66.66.2/32
            [Peer]
            PublicKey = $validPublicKey
            Endpoint = sg.example.com:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        val err = WireGuardConfigParser.parse(badKeyCfg, "bad.conf").exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected Vietnamese 1-based line error, got: $err", err.contains("Dòng 2"))

        // Safe summary strips PrivateKey & PresharedKey
        val summary = WireGuardConfigParser.extractSafeSummary(sampleValidWgConfig())
        assertNotNull(summary)
        assertEquals("sg.example.com:51820", summary!!.endpoint)
        assertTrue(summary.hasPresharedKey)
        assertFalse(summary.toString().contains(validPrivateKey))
        assertFalse(summary.toString().contains(validPsk))

        // Speed computation
        assertEquals(500L, WireGuardConfigParser.computeSpeedBps(prevBytes = 1000L, currentBytes = 2000L, elapsedMs = 2000L))
        assertEquals(0L, WireGuardConfigParser.computeSpeedBps(prevBytes = 2000L, currentBytes = 1000L, elapsedMs = 2000L))

        // Legacy single-profile migration
        val migrated = WireGuardProfileStore.migrateFromLegacySingle(
            existing = WireGuardProfilesState(),
            legacyName = "Legacy.conf",
            legacyConfigText = sampleValidWgConfig(),
            nowMs = 12345L,
            idProvider = { "wg-legacy-1" }
        )
        assertEquals(1, migrated.profiles.size)
        assertEquals("wg-legacy-1", migrated.activeProfileId)
        assertEquals("Legacy.conf", migrated.activeProfile?.name)
        assertFalse(migrated.profiles.first().toString().contains(validPrivateKey))

        // Encode/decode multi-profile round-trip
        val encoded = WireGuardProfileStore.encodeProfilesJson(migrated.profiles)
        val decoded = WireGuardProfileStore.decodeProfilesJson(encoded, "wg-legacy-1")
        assertEquals(1, decoded.profiles.size)
        assertEquals("wg-legacy-1", decoded.activeProfileId)
    }

    @Test
    fun notificationHelper_channels_actions_cooldown_and_dangerousCategoryGate() {
        assertEquals("ldp_vpn_status", LdpNotificationHelper.CHANNEL_VPN_STATUS)
        assertEquals("ldp_vpn_alerts", LdpNotificationHelper.CHANNEL_ALERTS)
        assertEquals("ldp_vpn_dangerous", LdpNotificationHelper.CHANNEL_DANGEROUS_BLOCKS)

        // DNS active vs paused actions
        val dnsActive = LdpNotificationHelper.buildActionSpecs(VpnMode.DNS_FILTER, isDnsPaused = false, hasGameTimer = false)
        assertEquals(listOf(AegisVpnService.ACTION_PAUSE_DNS_15M, AegisVpnService.ACTION_STOP), dnsActive.map { it.action })

        val dnsPaused = LdpNotificationHelper.buildActionSpecs(VpnMode.DNS_FILTER, isDnsPaused = true, hasGameTimer = false)
        assertEquals(listOf(AegisVpnService.ACTION_RESUME_DNS, AegisVpnService.ACTION_STOP), dnsPaused.map { it.action })

        // Game Focus with/without timer (now includes Tạm nghỉ 5p)
        val gameNoTimer = LdpNotificationHelper.buildActionSpecs(VpnMode.GAME_FOCUS, isDnsPaused = false, hasGameTimer = false)
        assertEquals(listOf(AegisVpnService.ACTION_PAUSE_GAME_5M, AegisVpnService.ACTION_STOP), gameNoTimer.map { it.action })

        val gameWithTimer = LdpNotificationHelper.buildActionSpecs(VpnMode.GAME_FOCUS, isDnsPaused = false, hasGameTimer = true)
        assertEquals(listOf(AegisVpnService.ACTION_PAUSE_GAME_5M, AegisVpnService.ACTION_EXTEND_GAME_30M, AegisVpnService.ACTION_STOP), gameWithTimer.map { it.action })

        // WireGuard actions
        val wgActions = LdpNotificationHelper.buildActionSpecs(VpnMode.WIREGUARD, isDnsPaused = false, hasGameTimer = false)
        assertEquals(listOf(AegisVpnService.ACTION_RECONNECT_WG, AegisVpnService.ACTION_STOP), wgActions.map { it.action })

        // 5-minute cooldown check
        assertTrue(LdpNotificationHelper.canSendAlert(0L, 10_000L))
        assertFalse(LdpNotificationHelper.canSendAlert(10_000L, 10_000L + 299_999L))
        assertTrue(LdpNotificationHelper.canSendAlert(10_000L, 10_000L + 300_000L))

        // Dangerous alert gate: ONLY Phishing & Gambling, NEVER Ads/Adult/Piracy/Custom
        assertTrue(LdpNotificationHelper.isEligibleForDangerousAlert(BlockCategory.PHISHING_MALWARE))
        assertTrue(LdpNotificationHelper.isEligibleForDangerousAlert(BlockCategory.GAMBLING))
        assertFalse(LdpNotificationHelper.isEligibleForDangerousAlert(BlockCategory.ADS_TRACKERS))
        assertFalse(LdpNotificationHelper.isEligibleForDangerousAlert(BlockCategory.ADULT_NSFW))
        assertFalse(LdpNotificationHelper.isEligibleForDangerousAlert(BlockCategory.PIRACY_SPAM))
        assertFalse(LdpNotificationHelper.isEligibleForDangerousAlert(BlockCategory.CUSTOM))
        assertFalse(LdpNotificationHelper.isEligibleForDangerousAlert(BlockCategory.NONE))
    }

    @Test
    fun pauseTimerController_5_15_30_extend_warning_resume_and_nonNegative() {
        var clockMs = 10_000L
        val timer = PauseTimerController { clockMs }

        assertFalse(timer.isActive)
        assertEquals(0, timer.remainingSeconds())

        timer.startMinutes(5)
        assertTrue(timer.isActive)
        assertEquals(300, timer.remainingSeconds())
        assertEquals("05:00", PauseTimerController.formatMmSs(timer.remainingSeconds()))
        assertFalse(timer.consumeFiveMinuteWarning()) // started <= 5 min, no redundant warning

        // 15-min timer dropping to 3 min fires 5-min warning once
        timer.startMinutes(15)
        clockMs += 12 * 60_000L
        assertEquals(180, timer.remainingSeconds())
        assertTrue(timer.consumeFiveMinuteWarning())
        assertFalse(timer.consumeFiveMinuteWarning()) // fired only once

        // Extend +30 min
        timer.extendMinutes(30)
        assertEquals(1980, timer.remainingSeconds())

        // Past expiry -> never negative
        clockMs += 5_000_000L
        assertTrue(timer.isExpired())
        assertEquals(0, timer.remainingSeconds())

        // Cancel cleanly
        timer.cancel()
        assertFalse(timer.isActive)
        assertEquals(0, timer.remainingSeconds())
    }

    @Test
    fun appFiltering_pinsBypassedToTop_gameFilter_and_quickPresets() {
        val apps = listOf(
            InstalledAppItem("com.z.normal", "Zalo", isSystemApp = false, isGame = false),
            InstalledAppItem("com.a.game", "Arena", isSystemApp = false, isGame = true),
            InstalledAppItem("com.m.sys", "Settings", isSystemApp = true, isGame = false),
            InstalledAppItem("com.b.bank", "Alpha", isSystemApp = false, isGame = false)
        )
        val bypassed = setOf("com.z.normal")

        // ALL pins bypassed app to top and hides unselected system apps
        val allList = AegisViewModel.filterAndSortApps(apps, bypassed, AppFilterChip.ALL, "")
        assertEquals(listOf("com.z.normal", "com.b.bank", "com.a.game"), allList.map { it.packageName })

        // GAME shows only system-flagged games
        val gameList = AegisViewModel.filterAndSortApps(apps, bypassed, AppFilterChip.GAME, "")
        assertEquals(listOf("com.a.game"), gameList.map { it.packageName })

        // BYPASSED shows only bypassed
        val bypassedList = AegisViewModel.filterAndSortApps(apps, bypassed, AppFilterChip.BYPASSED, "")
        assertEquals(listOf("com.z.normal"), bypassedList.map { it.packageName })

        // SYSTEM shows only system apps
        val sysList = AegisViewModel.filterAndSortApps(apps, bypassed, AppFilterChip.SYSTEM, "")
        assertEquals(listOf("com.m.sys"), sysList.map { it.packageName })

        // Quick Preset matching
        val daily = AppPreferences(
            dnsProvider = DnsProvider.ADGUARD,
            dnsProtocol = DnsProtocol.DOH,
            blockAdsTrackers = true,
            blockGambling = true,
            blockAdultNsfw = false,
            blockPiracySpam = true,
            blockPhishingMalware = true
        )
        assertEquals(QuickPreset.DAILY, UserPreferencesRepository.matchingPreset(daily))

        val family = daily.copy(dnsProvider = DnsProvider.ADGUARD_FAMILY, blockAdultNsfw = true)
        assertEquals(QuickPreset.FAMILY, UserPreferencesRepository.matchingPreset(family))

        val gaming = AppPreferences(
            dnsProvider = DnsProvider.CLOUDFLARE,
            dnsProtocol = DnsProtocol.UDP,
            blockAdsTrackers = false,
            blockGambling = true,
            blockAdultNsfw = false,
            blockPiracySpam = false,
            blockPhishingMalware = true
        )
        assertEquals(QuickPreset.GAMING, UserPreferencesRepository.matchingPreset(gaming))

        val priv = AppPreferences(
            dnsProvider = DnsProvider.QUAD9,
            dnsProtocol = DnsProtocol.DOT,
            blockAdsTrackers = true,
            blockGambling = true,
            blockAdultNsfw = true,
            blockPiracySpam = true,
            blockPhishingMalware = true
        )
        assertEquals(QuickPreset.PRIVATE, UserPreferencesRepository.matchingPreset(priv))
        assertNull(UserPreferencesRepository.matchingPreset(priv.copy(blockPhishingMalware = false)))
    }

    @Test
    fun backupManager_excludesSecrets_and_rejectsInvalidJson() {
        val prefs = AppPreferences(
            dnsProvider = DnsProvider.ADGUARD_FAMILY,
            dnsProtocol = DnsProtocol.DOT,
            customWhitelist = setOf("safe.vn"),
            customBlacklist = setOf("bad.vn"),
            vpnBypassApps = setOf("com.example.game"),
            gameProfiles = listOf(GameProfile("com.example.game", "MyGame", GameLaunchMode.WIREGUARD, "wg-1"))
        )
        val wgProfiles = listOf(
            WireGuardProfile(id = "wg-1", name = "SG", regionTag = "SG", configText = sampleValidWgConfig())
        )

        val json = LdpBackupManager.exportToJson(prefs, wgProfiles)
        // STRICT SECURITY: no PrivateKey, PresharedKey, or raw key material
        assertFalse(json.contains("PrivateKey", ignoreCase = true))
        assertFalse(json.contains("PresharedKey", ignoreCase = true))
        assertFalse(json.contains(validPrivateKey))
        assertFalse(json.contains(validPsk))

        val preview = LdpBackupManager.parseAndPreview(json).getOrThrow()
        assertEquals(DnsProvider.ADGUARD_FAMILY, preview.payload.dnsProvider)
        assertEquals(DnsProtocol.DOT, preview.payload.dnsProtocol)
        assertEquals(1, preview.payload.gameProfiles.size)
        assertEquals("wg-1", preview.payload.gameProfiles.first().wgProfileId)
        assertEquals(1, preview.payload.wgMetadataOnly.size)
        assertEquals("sg.example.com:51820", preview.payload.wgMetadataOnly.first().endpoint)

        // Reject corrupt / wrong schema
        assertTrue(LdpBackupManager.parseAndPreview("{broken json").isFailure)
        assertTrue(LdpBackupManager.parseAndPreview("""{"schemaVersion":99,"dnsProvider":"GOOGLE","filters":{}}""").isFailure)
        assertTrue(LdpBackupManager.parseAndPreview("""{"schemaVersion":1}""").isFailure)
    }

    @Test
    fun oemBatteryHelper_detectsAllMajorVendors() {
        assertEquals(OemVendor.XIAOMI, OemBatteryHelper.detectVendor("Xiaomi", "Redmi"))
        assertEquals(OemVendor.SAMSUNG, OemBatteryHelper.detectVendor("Samsung", "samsung"))
        assertEquals(OemVendor.OPPO_REALME, OemBatteryHelper.detectVendor("OPPO", "realme"))
        assertEquals(OemVendor.OPPO_REALME, OemBatteryHelper.detectVendor("OnePlus", "OnePlus"))
        assertEquals(OemVendor.VIVO, OemBatteryHelper.detectVendor("vivo", "iQOO"))
        assertEquals(OemVendor.HUAWEI_HONOR, OemBatteryHelper.detectVendor("HUAWEI", "HONOR"))
        assertEquals(OemVendor.GENERIC, OemBatteryHelper.detectVendor("Google", "Pixel"))
    }
}
