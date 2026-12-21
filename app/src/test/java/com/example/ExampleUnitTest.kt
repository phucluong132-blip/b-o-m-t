package com.example

import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.update.AppUpdateManager
import com.example.vpn.WireGuardTunnelManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun resolveAdBlockDns_usesAdGuardOrMullvadAndDisablesOnlyWhenAllShieldsOff() {
        assertEquals(
            WireGuardTunnelManager.ADGUARD_FILTER_DNS,
            WireGuardTunnelManager.resolveAdBlockDns(
                adBlockEnabled = true,
                trackerBlockEnabled = false,
                malwareBlockEnabled = false,
                preferredDnsProvider = DnsProvider.ADGUARD
            )
        )
        assertEquals(
            WireGuardTunnelManager.MULLVAD_ADBLOCK_DNS,
            WireGuardTunnelManager.resolveAdBlockDns(
                adBlockEnabled = false,
                trackerBlockEnabled = true,
                malwareBlockEnabled = false,
                preferredDnsProvider = DnsProvider.MULLVAD
            )
        )
        assertEquals(
            WireGuardTunnelManager.ADGUARD_FILTER_DNS,
            WireGuardTunnelManager.resolveAdBlockDns(
                adBlockEnabled = false,
                trackerBlockEnabled = false,
                malwareBlockEnabled = true,
                preferredDnsProvider = DnsProvider.CLOUDFLARE
            )
        )
        assertEquals(
            "${DnsProvider.CLOUDFLARE.ipAddress}, ${DnsProvider.CLOUDFLARE.secondaryIp}",
            WireGuardTunnelManager.resolveAdBlockDns(
                adBlockEnabled = false,
                trackerBlockEnabled = false,
                malwareBlockEnabled = false,
                preferredDnsProvider = DnsProvider.ADGUARD
            )
        )
    }

    @Test
    fun buildRoutedConfigText_handlesIncludeAndExcludeSplitTunnelingModes() {
        val sampleConf = """
            [Interface]
            PrivateKey = cHJpdmF0ZWtleXNhbXBsZTEyMzQ1Njc4OTAxMjM0NTY=
            Address = 10.2.0.2/32
            DNS = 10.2.0.1
            ExcludedApplications = com.old.app

            [Peer]
            PublicKey = cHVibGlja2V5c2FtcGxlMTIzNDU2Nzg5MDEyMzQ1Njc=
            Endpoint = 198.51.100.10:51820
            AllowedIPs = 192.168.1.0/24
        """.trimIndent()

        val included = WireGuardTunnelManager.buildRoutedConfigText(
            rawConfig = sampleConf,
            splitMode = SplitTunnelMode.INCLUDE_ONLY_SELECTED,
            splitPackages = listOf("com.android.chrome", "com.aistudio.aegisguard.vxkptm", "com.android.chrome"),
            appPackageName = "com.aistudio.aegisguard.vxkptm",
            adBlockDnsServers = WireGuardTunnelManager.MULLVAD_ADBLOCK_DNS
        )

        assertFalse(included.contains("ExcludedApplications"))
        assertTrue(included.contains("IncludedApplications = com.android.chrome"))
        assertTrue(included.contains("DNS = ${WireGuardTunnelManager.MULLVAD_ADBLOCK_DNS}"))
        assertTrue(included.contains("AllowedIPs = 0.0.0.0/0"))
        assertFalse(included.contains("10.2.0.1"))
    }

    @Test
    fun defaultUpdateRepo_pointsToOfficialGithubRepo() {
        assertEquals("phucluong132-blip/b-o-m-t", AppUpdateManager.DEFAULT_UPDATE_REPO)
    }

    @Test
    fun defaultSecurityPreferences_enableBackgroundWatchdogAutoReconnectAndLockUpdateRepo() {
        val defaults = UserSecurityPreferences()
        assertTrue(defaults.autoReconnectEnabled)
        assertFalse(defaults.hasCompletedOnboarding)
        assertEquals(AppUpdateManager.DEFAULT_UPDATE_REPO, defaults.updateRepo)
    }

    @Test
    fun telemetryMetricsHelper_computesExactRamUsedAndHandlesInvalidMemInfo() {
        val gb = 1024L * 1024L * 1024L
        val valid = com.example.game.TelemetryMetricsHelper.computeRamStats(
            totalBytesRaw = 4L * gb,
            availBytesRaw = 1L * gb,
            memInfoValid = true
        )
        assertTrue(valid.isValid)
        assertEquals(3L * gb, valid.usedBytes)
        assertEquals(75, valid.usagePercent)
        assertEquals(30, valid.usedTenthsGb)
        assertEquals(40, valid.totalTenthsGb)

        val invalid = com.example.game.TelemetryMetricsHelper.computeRamStats(
            totalBytesRaw = 0L,
            availBytesRaw = 0L,
            memInfoValid = false
        )
        assertFalse(invalid.isValid)
        assertEquals(-1, invalid.usagePercent)
    }

    @Test
    fun telemetryMetricsHelper_validatesThermalZone15To95AndFallsBackToBatteryTenths() {
        assertEquals(
            38.5f,
            com.example.game.TelemetryMetricsHelper.parseThermalZoneTempCelsius("38500")!!,
            0.01f
        )
        assertEquals(
            42.5f,
            com.example.game.TelemetryMetricsHelper.parseThermalZoneTempCelsius("425")!!,
            0.01f
        )
        assertNull(com.example.game.TelemetryMetricsHelper.parseThermalZoneTempCelsius("10000"))
        assertNull(com.example.game.TelemetryMetricsHelper.parseThermalZoneTempCelsius("98000"))
        assertNull(com.example.game.TelemetryMetricsHelper.parseThermalZoneTempCelsius("-5000"))

        val thermalPreferred = com.example.game.TelemetryMetricsHelper.resolveBestTemperature(
            batteryExtraTempTenths = 355,
            thermalZoneCelsiusOverride = 44.2f,
            readSystemThermalZone = false
        )
        assertEquals(com.example.game.ThermalSource.THERMAL_ZONE, thermalPreferred.source)
        assertEquals(44.2f, thermalPreferred.celsius, 0.01f)
        assertEquals(442, thermalPreferred.tenths)

        val batteryFallback = com.example.game.TelemetryMetricsHelper.resolveBestTemperature(
            batteryExtraTempTenths = 355,
            thermalZoneCelsiusOverride = 12.0f,
            readSystemThermalZone = false
        )
        assertEquals(com.example.game.ThermalSource.BATTERY, batteryFallback.source)
        assertEquals(35.5f, batteryFallback.celsius, 0.01f)
        assertEquals(355, batteryFallback.tenths)

        val unavailable = com.example.game.TelemetryMetricsHelper.resolveBestTemperature(
            batteryExtraTempTenths = 0,
            thermalZoneCelsiusOverride = null,
            readSystemThermalZone = false
        )
        assertEquals(com.example.game.ThermalSource.UNAVAILABLE, unavailable.source)
        assertEquals(-1, unavailable.tenths)
    }

    @Test
    fun telemetryMetricsHelper_formatsElapsedRealtimePingMs() {
        assertEquals(28, com.example.game.TelemetryMetricsHelper.formatElapsedPingMs(1000L, 1028L))
        assertEquals(1, com.example.game.TelemetryMetricsHelper.formatElapsedPingMs(1000L, 1000L))
    }
}
