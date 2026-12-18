package com.example

import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.SecurityDataRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeloFeaturesTest {

    @Test
    fun gameBooster_bypassesTunForGameAndPlayServicesViaExcludeSelected() {
        val prefs = UserSecurityPreferences(
            splitTunnelMode = SplitTunnelMode.FIREWALL_BLOCK_SELECTED,
            gameBoosterEnabled = true,
            gameBoosterPackage = "com.dts.freefireth",
            gameWhitelistPackages = setOf("com.zing.zalo")
        )
        assertEquals(
            SplitTunnelMode.EXCLUDE_SELECTED,
            SecurityDataRepository.resolveEffectiveSplitMode(prefs)
        )
        val bypassPackages = SecurityDataRepository.resolveEffectiveSplitPackages(
            prefs = prefs,
            storedSplitPackages = listOf("com.android.chrome")
        )
        assertTrue(bypassPackages.contains("com.dts.freefireth"))
        assertTrue(bypassPackages.contains("com.google.android.gms"))
        assertTrue(bypassPackages.contains("com.zing.zalo"))
        assertTrue(!bypassPackages.contains("com.android.chrome"))
    }

    @Test
    fun dnsProviders_includeDefaultAndStandardDohResolvers() {
        assertTrue(DnsProvider.DEFAULT.dohUrl.isBlank())
        assertTrue(DnsProvider.CLOUDFLARE.dohUrl.startsWith("https://"))
        assertTrue(DnsProvider.ADGUARD.dohUrl.startsWith("https://"))
        assertTrue(DnsProvider.GOOGLE.dohUrl.startsWith("https://"))
    }

    @Test
    fun vpnStateHolder_tracksAndResetsGameNetworkFirewallAndWifiLock() {
        val stateHolder = com.example.vpn.VpnStateHolder()
        val defaults = UserSecurityPreferences()
        assertEquals(false, defaults.gameNetworkFirewallEnabled)
        assertEquals(false, stateHolder.state.value.isGameNetworkFirewallActive)
        assertEquals(false, stateHolder.state.value.isWifiLowLatencyLocked)

        stateHolder.setGameNetworkFirewallState(
            active = true,
            wifiLocked = true,
            blockedPackets = 42L
        )
        assertTrue(stateHolder.state.value.isGameNetworkFirewallActive)
        assertTrue(stateHolder.state.value.isWifiLowLatencyLocked)
        assertEquals(42L, stateHolder.state.value.gameFirewallBlockedPackets)

        stateHolder.clearGameBoosterState()
        assertEquals(false, stateHolder.state.value.isGameNetworkFirewallActive)
        assertEquals(false, stateHolder.state.value.isWifiLowLatencyLocked)
        assertEquals(0L, stateHolder.state.value.gameFirewallBlockedPackets)
    }

    @Test
    fun firewallAndGameWhitelist_includeCustomChatAppsAndFirewallEnum() {
        val modes = com.example.data.preferences.SplitTunnelMode.entries
        assertTrue(modes.contains(com.example.data.preferences.SplitTunnelMode.FIREWALL_BLOCK_SELECTED))

        val whitelist = com.example.data.repository.SecurityDataRepository.buildGameFocusWhitelist(
            gamePackage = "com.dts.freefireth",
            extraWhitelistPackages = setOf("com.zing.zalo", "com.facebook.orca")
        )
        assertTrue(whitelist.contains("com.dts.freefireth"))
        assertTrue(whitelist.contains("com.zing.zalo"))
        assertTrue(whitelist.contains("com.facebook.orca"))
        assertTrue(whitelist.contains("com.google.android.gms"))

        val ipInfo = com.example.vpn.PublicIpInfo(
            ip = "203.0.113.10",
            country = "Vietnam",
            countryCode = "VN",
            isp = "VNPT"
        )
        assertEquals("VNPT", ipInfo.isp)
        val report = com.example.vpn.NetworkAuditReport(
            overallScore = 95,
            publicIp = "203.0.113.10 (Vietnam)",
            transportLabel = "Wi-Fi + VPN",
            dnsServers = listOf("94.140.14.14"),
            vpnActive = true,
            items = emptyList(),
            publicIpInfo = ipInfo
        )
        assertEquals("VNPT", report.isp)
    }

    @Test
    fun gameBoosterSystemController_enforcesRealPermissionGuardsAndReadsRamTelemetry() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val controller = com.example.game.GameBoosterSystemController(context)

        // When WRITE_SETTINGS is granted in Robolectric, locking landscape writes system settings and restores cleanly
        assertTrue(controller.hasWriteSettingsPermission())
        assertTrue(controller.applyRotationLock(lockLandscape = true, activity = null))
        assertEquals(
            0,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.ACCELEROMETER_ROTATION,
                1
            )
        )
        assertEquals(
            android.view.Surface.ROTATION_90,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.USER_ROTATION,
                android.view.Surface.ROTATION_0
            )
        )
        assertTrue(controller.applyRotationLock(lockLandscape = false, activity = null))
        assertEquals(
            1,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.ACCELEROMETER_ROTATION,
                0
            )
        )

        // Without Notification Policy access, DND must return false (no fake toggle)
        assertEquals(false, controller.hasDndPermission())
        assertEquals(false, controller.setDndEnabled(enable = true))

        val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val gb = 1024L * 1024L * 1024L
        org.robolectric.Shadows.shadowOf(am).setMemoryInfo(
            android.app.ActivityManager.MemoryInfo().apply {
                totalMem = 4L * gb
                availMem = 1536L * 1024L * 1024L
            }
        )

        val telemetry = controller.readSystemTelemetry()
        assertEquals(4096L, telemetry.ramTotalMb)
        assertEquals(1536L, telemetry.ramAvailMb)
        assertEquals(2560L, telemetry.ramUsedMb)
        assertEquals(63, telemetry.ramUsagePercent)
    }
}
