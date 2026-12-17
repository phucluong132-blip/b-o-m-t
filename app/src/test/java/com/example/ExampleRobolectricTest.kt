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
        val snapshot = com.example.game.DeviceTelemetryReader(context).readSnapshot()
        assertTrue(snapshot.deviceDisplayName.isNotBlank())
        assertTrue(snapshot.sdkInt >= 28)
        assertTrue(snapshot.cpuCores >= 1)
        assertTrue(snapshot.screenResolution.contains("×"))

        assertTrue(com.example.ui.strings.ViStrings.navAbout.isNotBlank())
        assertTrue(com.example.ui.strings.EnStrings.navAbout.isNotBlank())
        assertTrue(com.example.ui.strings.ViStrings.aboutDeviceSectionTitle.isNotBlank())
        assertTrue(com.example.ui.strings.EnStrings.aboutDeviceSectionTitle.isNotBlank())
    }
}
