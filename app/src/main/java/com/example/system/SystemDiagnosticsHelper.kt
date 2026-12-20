package com.example.system

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

data class DiagnosticsSnapshot(
    val vpnOrKillSwitchReady: Boolean = false,
    val mockLocationSelected: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val notificationsGranted: Boolean = false,
    val checkedAtMillis: Long = 0L
) {
    val passedCount: Int
        get() = listOf(
            vpnOrKillSwitchReady,
            mockLocationSelected,
            batteryOptimizationIgnored,
            notificationsGranted
        ).count { it }
}

object SystemDiagnosticsHelper {

    fun collect(
        context: Context,
        isVpnConnected: Boolean,
        killSwitchAlertEnabled: Boolean,
        ipv6ProtectionEnabled: Boolean,
        isIgnoringBatteryOptimizations: Boolean
    ): DiagnosticsSnapshot {
        val mockSelected = isMockLocationAppSelected(context)
        val notifOk = areNotificationsAllowed(context)
        val vpnOk = isVpnConnected || (killSwitchAlertEnabled && ipv6ProtectionEnabled)
        return DiagnosticsSnapshot(
            vpnOrKillSwitchReady = vpnOk,
            mockLocationSelected = mockSelected,
            batteryOptimizationIgnored = isIgnoringBatteryOptimizations,
            notificationsGranted = notifOk,
            checkedAtMillis = System.currentTimeMillis()
        )
    }

    fun isMockLocationAppSelected(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun areNotificationsAllowed(context: Context): Boolean {
        val runtimeOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return runtimeOk && runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    fun buildNotificationSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
