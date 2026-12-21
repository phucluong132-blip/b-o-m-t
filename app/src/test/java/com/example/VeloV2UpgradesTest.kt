package com.example

import com.example.data.preferences.AegisBackupCodec
import com.example.data.preferences.AegisBackupPayload
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameSessionSummary
import com.example.data.preferences.PerGameProfile
import com.example.data.preferences.PublicWifiProtectionMode
import com.example.data.preferences.SecurityQuickMode
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserPreferencesRepository
import com.example.location.MockLocationPreset
import com.example.location.MockLocationPresets
import com.example.system.DiagnosticsSnapshot
import com.example.ui.screens.GameSessionFilter
import com.example.ui.screens.filterAndSortGameSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeloV2UpgradesTest {

    @Test
    fun backupCodec_roundTripsFullConfigAndRejectsInvalidJson() {
        val original = AegisBackupPayload(
            language = AppLanguage.EN,
            themeMode = AppThemeMode.DARK,
            publicWifiMode = PublicWifiProtectionMode.AUTO_PROTECT,
            adBlockEnabled = true,
            trackerBlockEnabled = true,
            malwareBlockEnabled = true,
            socialBlockEnabled = false,
            gamblingBlockEnabled = true,
            splitTunnelMode = SplitTunnelMode.INCLUDE_ONLY_SELECTED,
            dnsProvider = DnsProvider.CLOUDFLARE,
            killSwitchAlertEnabled = true,
            ipv6LeakProtection = true,
            autoReconnectEnabled = true,
            autoIpRotationEnabled = false,
            autoIpRotationIntervalMinutes = 3,
            snoozeDurationMinutes = 15,
            gameTurboCompatMode = true,
            activeQuickMode = SecurityQuickMode.GAMING,
            customGamePackages = setOf("com.garena.game.kgvn"),
            gameWhitelistPackages = setOf("com.zing.zalo"),
            perGameProfiles = mapOf(
                "com.garena.game.kgvn" to PerGameProfile(
                    packageName = "com.garena.game.kgvn",
                    autoHud = false,
                    keepScreenOn = true,
                    rotationLock = true
                )
            ),
            splitTunnelPackages = listOf("com.zing.zalo", "com.facebook.orca"),
            mockLocationLat = "10.776889",
            mockLocationLng = "106.700806",
            mockLocationFavorites = listOf(
                MockLocationPreset(
                    id = "fav_1",
                    label = "Office",
                    latitude = 10.776889,
                    longitude = 106.700806,
                    note = "District 1",
                    isDefault = true
                )
            )
        )

        val encoded = AegisBackupCodec.encode(original)
        val decodedResult = AegisBackupCodec.decode(encoded)
        assertTrue(decodedResult.isSuccess)
        val decoded = decodedResult.getOrThrow()

        assertEquals(AppLanguage.EN, decoded.language)
        assertEquals(AppThemeMode.DARK, decoded.themeMode)
        assertEquals(DnsProvider.CLOUDFLARE, decoded.dnsProvider)
        assertEquals(SecurityQuickMode.GAMING, decoded.activeQuickMode)
        assertTrue(decoded.gameTurboCompatMode)
        assertEquals(setOf("com.garena.game.kgvn"), decoded.customGamePackages)
        assertEquals(listOf("com.zing.zalo", "com.facebook.orca"), decoded.splitTunnelPackages)
        assertEquals(true, decoded.perGameProfiles["com.garena.game.kgvn"]?.keepScreenOn)
        assertEquals(1, decoded.mockLocationFavorites.size)
        assertEquals("District 1", decoded.mockLocationFavorites[0].note)
        assertTrue(decoded.mockLocationFavorites[0].isDefault)

        assertTrue(AegisBackupCodec.decode("{invalid").isFailure)
        assertTrue(AegisBackupCodec.decode("""{"foo":"bar"}""").isFailure)
    }

    @Test
    fun mockFavorites_preservesNoteDefaultAndSupportsLegacyJson() {
        val list = listOf(
            MockLocationPreset("a", "Home", 21.02, 105.85, note = "Gate 2", isDefault = true),
            MockLocationPreset("b", "Park", 21.03, 105.86, note = "", isDefault = false)
        )
        val encoded = UserPreferencesRepository.encodeMockFavorites(list)
        val decoded = UserPreferencesRepository.decodeMockFavorites(encoded)
        assertEquals("Gate 2", decoded[0].note)
        assertTrue(decoded[0].isDefault)
        assertFalse(decoded[1].isDefault)

        val pinned = MockLocationPresets.setDefaultPreset(decoded, "b")
        assertFalse(pinned[0].isDefault)
        assertTrue(pinned[1].isDefault)
        assertEquals("b", MockLocationPresets.findDefault(pinned)?.id)

        val cleared = MockLocationPresets.setDefaultPreset(pinned, null)
        assertNull(MockLocationPresets.findDefault(cleared))

        val legacy = UserPreferencesRepository.decodeMockFavorites(
            """[{"id":"old","label":"Legacy","lat":16.05,"lng":108.20}]"""
        )
        assertEquals(1, legacy.size)
        assertEquals("", legacy[0].note)
        assertFalse(legacy[0].isDefault)
    }

    @Test
    fun gameSessions_filterAndSortByPeakTempAndPing() {
        val sessions = listOf(
            GameSessionSummary("g1", "Alpha", 1L, 2L, 600L, 90, 80, maxTempCelsius = 38.5f, avgPingMs = 95),
            GameSessionSummary("g2", "Beta", 3L, 4L, 900L, 80, 65, maxTempCelsius = 44.2f, avgPingMs = 38),
            GameSessionSummary("g3", "Gamma", 5L, 6L, 300L, 65, 60, maxTempCelsius = 40.0f, avgPingMs = 140)
        )

        assertEquals(listOf("Alpha", "Beta", "Gamma"), filterAndSortGameSessions(sessions, GameSessionFilter.ALL).map { it.gameName })
        assertEquals("Beta", filterAndSortGameSessions(sessions, GameSessionFilter.HIGHEST_TEMP).first().gameName)
        assertEquals("Gamma", filterAndSortGameSessions(sessions, GameSessionFilter.HIGHEST_PING).first().gameName)
    }

    @Test
    fun diagnosticsAndQuickMode_helpersBehaveSafely() {
        val snap = DiagnosticsSnapshot(
            vpnOrKillSwitchReady = true,
            mockLocationSelected = false,
            batteryOptimizationIgnored = true,
            notificationsGranted = true
        )
        assertEquals(3, snap.passedCount)

        assertEquals(SecurityQuickMode.MAX_SECURITY, SecurityQuickMode.fromName("MAX_SECURITY"))
        assertEquals(SecurityQuickMode.NONE, SecurityQuickMode.fromName("UNKNOWN"))
        assertNotNull(BuildConfig.VERSION_NAME)
        assertEquals("3.0.v3.1", BuildConfig.VERSION_NAME)
        assertTrue(BuildConfig.VERSION_CODE >= 3)
    }
}
