package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.vpn.AegisVpnService
import com.example.vpn.BootRestoreReceiver
import com.example.vpn.VeloQuickSettingsTileService
import com.example.vpn.VpnKeepAliveService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @Test
    fun appContext_exposesVeloVpnNameAndVpnManifestServices() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Velo VPN", context.getString(R.string.app_name))

        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SERVICES or PackageManager.GET_PERMISSIONS
        )
        val serviceNames = packageInfo.services?.map { it.name }.orEmpty().toSet()
        assertTrue(serviceNames.contains(AegisVpnService::class.java.name))
        assertTrue(serviceNames.contains(VpnKeepAliveService::class.java.name))
        assertTrue(serviceNames.contains(VeloQuickSettingsTileService::class.java.name))
        assertTrue(serviceNames.contains(com.example.game.GameHudOverlayService::class.java.name))
        assertTrue(serviceNames.contains(com.example.game.GameNetworkVpnService::class.java.name))
        val gameVpnServiceInfo = packageInfo.services?.firstOrNull {
            it.name == com.example.game.GameNetworkVpnService::class.java.name
        }
        assertEquals(android.Manifest.permission.BIND_VPN_SERVICE, gameVpnServiceInfo?.permission)
        assertTrue(serviceNames.contains("com.wireguard.android.backend.GoBackend\$VpnService"))
        assertTrue(serviceNames.contains("com.tim.openvpn.service.OpenVPNService"))

        val requestedPermissions = packageInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(requestedPermissions.contains(android.Manifest.permission.INTERNET))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.WAKE_LOCK))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.RECEIVE_BOOT_COMPLETED))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.FOREGROUND_SERVICE))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.QUERY_ALL_PACKAGES))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.ACCESS_NOTIFICATION_POLICY))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.SYSTEM_ALERT_WINDOW))
        assertTrue(requestedPermissions.contains(android.Manifest.permission.WRITE_SETTINGS))

        val restoreReceivers = context.packageManager.queryBroadcastReceivers(
            Intent(BootRestoreReceiver.ACTION_RESTORE_VPN).setPackage(context.packageName),
            0
        )
        assertTrue(restoreReceivers.any { it.activityInfo.name == BootRestoreReceiver::class.java.name })

        val quickBootReceivers = context.packageManager.queryBroadcastReceivers(
            Intent("android.intent.action.QUICKBOOT_POWERON").setPackage(context.packageName),
            0
        )
        assertTrue(quickBootReceivers.any { it.activityInfo.name == BootRestoreReceiver::class.java.name })
    }

    @Test
    fun deviceTelemetryReader_readsDeviceSpecsAndAboutStringsWithoutErrors() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reader = com.example.game.DeviceTelemetryReader(context)
        val snapshot = reader.readSnapshot()
        val secondSnapshot = reader.readSnapshot()
        assertTrue(snapshot.deviceDisplayName.isNotBlank())
        assertEquals(snapshot.deviceDisplayName, secondSnapshot.deviceDisplayName)
        assertEquals(snapshot.screenResolution, secondSnapshot.screenResolution)
        assertEquals(snapshot.cpuCores, secondSnapshot.cpuCores)
        assertTrue(snapshot.sdkInt >= 28)
        assertTrue(snapshot.cpuCores >= 1)
        assertTrue(snapshot.screenResolution.contains("×"))

        val controller = com.example.game.GameBoosterSystemController(context)
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(android.os.BatteryManager.EXTRA_LEVEL, 82)
                putExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                putExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 355)
            }
        )
        val fastMetrics = com.example.game.GameBoosterSystemController.FastHudMetrics()
        controller.readFastHudMetrics(fastMetrics)
        assertTrue(fastMetrics.ramUsagePercent in 0..100)
        assertEquals(82, fastMetrics.batteryLevel)
        assertEquals(355, fastMetrics.batteryTempTenths)

        val sysTelemetry = controller.readSystemTelemetry()
        assertEquals(35.5f, sysTelemetry.batteryTempCelsius, 0.05f)
        assertEquals(com.example.game.ThermalSource.BATTERY, sysTelemetry.temperatureSource)

        assertTrue(com.example.ui.strings.ViStrings.navAbout.isNotBlank())
        assertTrue(com.example.ui.strings.EnStrings.navAbout.isNotBlank())
        assertTrue(com.example.ui.strings.ViStrings.aboutDeviceSectionTitle.isNotBlank())
        assertTrue(com.example.ui.strings.EnStrings.aboutDeviceSectionTitle.isNotBlank())
    }

    @Test
    fun telemetryMetricsHelper_roundsUsableRamToNominalHardwareTiers() {
        val gb = 1024L * 1024L * 1024L
        assertEquals(0, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb(0L))
        assertEquals(2, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((1.8 * gb).toLong()))
        assertEquals(3, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((2.8 * gb).toLong()))
        assertEquals(4, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((3.3 * gb).toLong()))
        assertEquals(4, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((3.6 * gb).toLong()))
        assertEquals(4, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((4.1 * gb).toLong()))
        assertEquals(6, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((5.6 * gb).toLong()))
        assertEquals(8, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((7.6 * gb).toLong()))
        assertEquals(12, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((11.5 * gb).toLong()))
        assertEquals(16, com.example.game.TelemetryMetricsHelper.resolveNominalRamGb((15.2 * gb).toLong()))

        val ram36 = com.example.game.TelemetryMetricsHelper.computeRamStats(
            totalBytesRaw = (3.6 * gb).toLong(),
            availBytesRaw = (1.6 * gb).toLong(),
            memInfoValid = true
        )
        assertEquals(4, ram36.nominalGb)
    }
}
