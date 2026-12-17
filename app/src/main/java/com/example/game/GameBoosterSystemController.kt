package com.example.game

import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.view.Surface
import android.content.BroadcastReceiver
import androidx.core.content.ContextCompat

data class GameSystemTelemetry(
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val ramAvailMb: Long = 0L,
    val ramUsedGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val ramUsagePercent: Int = 0,
    val batteryLevel: Int = 0,
    val batteryTempCelsius: Float = 0f,
    val isCharging: Boolean = false,
    val isDndActive: Boolean = false,
    val hasDndPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasWriteSettingsPermission: Boolean = false
)

data class GameBoostExecutionResult(
    val ramFreedMb: Long,
    val availRamAfterMb: Long,
    val dndActivated: Boolean,
    val orientationLocked: Boolean
)

class GameBoosterSystemController(
    context: Context
) {
    private val appContext: Context = context.applicationContext

    @Volatile
    private var previousInterruptionFilter: Int? = null

    @Volatile
    private var previousAccelerometerRotation: Int? = null

    @Volatile
    private var previousUserRotation: Int? = null

    @Volatile
    private var cachedBatteryLevel: Int = -1

    @Volatile
    private var cachedBatteryTempC: Float = -1f

    @Volatile
    private var cachedIsCharging: Boolean = false

    @Volatile
    private var batteryReceiverRegistered: Boolean = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent != null) {
                parseBatteryIntent(intent)
            }
        }
    }

    private fun parseBatteryIntent(batteryIntent: Intent) {
        val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) {
            cachedBatteryLevel = ((level * 100f) / scale).toInt().coerceIn(0, 100)
        }
        val tempTenths = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        if (tempTenths > 0) {
            cachedBatteryTempC = tempTenths / 10f
        }
        val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        cachedIsCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    fun registerBatteryReceiver() {
        if (batteryReceiverRegistered) return
        runCatching {
            val sticky = ContextCompat.registerReceiver(
                appContext,
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            if (sticky != null) parseBatteryIntent(sticky)
            batteryReceiverRegistered = true
        }
    }

    fun unregisterBatteryReceiver() {
        if (!batteryReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(batteryReceiver) }
        batteryReceiverRegistered = false
    }

    fun hasDndPermission(): Boolean {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return runCatching { nm.isNotificationPolicyAccessGranted }.getOrDefault(false)
    }

    fun hasOverlayPermission(): Boolean {
        return runCatching { Settings.canDrawOverlays(appContext) }.getOrDefault(false)
    }

    fun hasWriteSettingsPermission(): Boolean {
        return runCatching { Settings.System.canWrite(appContext) }.getOrDefault(false)
    }

    fun isDndCurrentlyActive(): Boolean {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return runCatching {
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(false)
    }

    private fun readAvailMemoryBytes(): Long {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am.getMemoryInfo(memInfo) }
        return memInfo.availMem.coerceAtLeast(0L)
    }

    fun readSystemTelemetry(): GameSystemTelemetry {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) {
            runCatching { am.getMemoryInfo(memInfo) }
        }
        val totalBytes = memInfo.totalMem.coerceAtLeast(1L)
        val availBytes = memInfo.availMem.coerceIn(0L, totalBytes)
        val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)

        val totalMb = (totalBytes / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (availBytes / (1024L * 1024L)).coerceIn(0L, totalMb)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)
        val totalGb = totalBytes.toFloat() / (1024f * 1024f * 1024f)
        val usedGb = usedBytes.toFloat() / (1024f * 1024f * 1024f)
        val ramPct = kotlin.math.round((usedBytes * 100.0) / totalBytes).toInt().coerceIn(0, 100)

        if (!batteryReceiverRegistered || cachedBatteryLevel < 0 || cachedBatteryTempC <= 0f) {
            runCatching {
                val sticky = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                if (sticky != null) parseBatteryIntent(sticky)
            }
        }

        val batteryPct = cachedBatteryLevel.coerceAtLeast(0)
        val batteryTempC = if (cachedBatteryTempC > 0f) cachedBatteryTempC else 0f
        val isCharging = cachedIsCharging

        return GameSystemTelemetry(
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            ramAvailMb = availMb,
            ramUsedGb = usedGb,
            ramTotalGb = totalGb,
            ramUsagePercent = ramPct,
            batteryLevel = batteryPct,
            batteryTempCelsius = batteryTempC,
            isCharging = isCharging,
            isDndActive = isDndCurrentlyActive(),
            hasDndPermission = hasDndPermission(),
            hasOverlayPermission = hasOverlayPermission(),
            hasWriteSettingsPermission = hasWriteSettingsPermission()
        )
    }

    fun cleanRam(): Long {
        val beforeBytes = readAvailMemoryBytes()
        runCatching {
            Runtime.getRuntime().gc()
            System.gc()
        }
        val afterBytes = readAvailMemoryBytes()
        return ((afterBytes - beforeBytes) / (1024L * 1024L)).coerceAtLeast(0L)
    }

    fun setDndEnabled(enable: Boolean): Boolean {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        if (!hasDndPermission()) return false
        return runCatching {
            if (enable) {
                if (previousInterruptionFilter == null) {
                    previousInterruptionFilter = nm.currentInterruptionFilter
                }
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            } else {
                val restoreFilter = previousInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(restoreFilter)
                previousInterruptionFilter = null
            }
            true
        }.getOrDefault(false)
    }

    fun toggleDndQuick(): Boolean {
        val next = !isDndCurrentlyActive()
        setDndEnabled(next)
        return isDndCurrentlyActive()
    }

    fun applyRotationLock(lockLandscape: Boolean, activity: Activity?): Boolean {
        if (!hasWriteSettingsPermission()) {
            return false
        }
        val sysWritten = runCatching {
            if (lockLandscape) {
                if (previousAccelerometerRotation == null) {
                    previousAccelerometerRotation = Settings.System.getInt(
                        appContext.contentResolver,
                        Settings.System.ACCELEROMETER_ROTATION,
                        1
                    )
                }
                if (previousUserRotation == null) {
                    previousUserRotation = Settings.System.getInt(
                        appContext.contentResolver,
                        Settings.System.USER_ROTATION,
                        Surface.ROTATION_0
                    )
                }
                val accOk = Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.ACCELEROMETER_ROTATION,
                    0
                )
                val rotOk = Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.USER_ROTATION,
                    Surface.ROTATION_90
                )
                accOk && rotOk
            } else {
                val prevAcc = previousAccelerometerRotation ?: 1
                val prevUserRot = previousUserRotation ?: Surface.ROTATION_0
                Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.USER_ROTATION,
                    prevUserRot
                )
                val accOk = Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.ACCELEROMETER_ROTATION,
                    prevAcc
                )
                previousAccelerometerRotation = null
                previousUserRotation = null
                accOk
            }
        }.getOrDefault(false)

        if (sysWritten && activity != null) {
            runCatching {
                activity.requestedOrientation = if (lockLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
        return sysWritten
    }

    fun performSystemBoost(
        enableDnd: Boolean,
        lockLandscape: Boolean,
        activity: Activity?
    ): GameBoostExecutionResult {
        val ramFreedMb = cleanRam()
        val afterAvail = readSystemTelemetry().ramAvailMb
        val dndOk = if (enableDnd) setDndEnabled(true) else false
        val rotOk = if (lockLandscape) applyRotationLock(true, activity) else false
        return GameBoostExecutionResult(
            ramFreedMb = ramFreedMb,
            availRamAfterMb = afterAvail,
            dndActivated = dndOk,
            orientationLocked = rotOk
        )
    }

    fun restoreSystemOptimizations(activity: Activity? = null) {
        if (previousInterruptionFilter != null && hasDndPermission()) {
            setDndEnabled(false)
        }
        if ((previousAccelerometerRotation != null || previousUserRotation != null) && hasWriteSettingsPermission()) {
            applyRotationLock(false, activity)
        } else if (activity != null) {
            runCatching { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    companion object {
        fun buildOverlayPermissionIntent(context: Context): Intent {
            return Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")
            )
        }

        fun buildDndPermissionIntent(): Intent {
            return Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        }

        fun buildWriteSettingsIntent(context: Context): Intent {
            return Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                android.net.Uri.parse("package:${context.packageName}")
            )
        }
    }
}
