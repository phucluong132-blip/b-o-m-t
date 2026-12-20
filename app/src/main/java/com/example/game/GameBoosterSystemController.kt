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
    val temperatureSource: ThermalSource = ThermalSource.UNAVAILABLE,
    val screenRefreshHz: Int = -1,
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
    val orientationLocked: Boolean,
    val brightnessLocked: Boolean = false
)

class GameBoosterSystemController(
    context: Context
) {
    class FastHudMetrics(
        @JvmField var ramValid: Boolean = false,
        @JvmField var ramUsagePercent: Int = 0,
        @JvmField var ramUsedTenthsGb: Int = 0,
        @JvmField var ramTotalTenthsGb: Int = 0,
        @JvmField var ramAvailMb: Long = 0L,
        @JvmField var batteryLevel: Int = 0,
        @JvmField var batteryTempTenths: Int = -1,
        @JvmField var tempSourceCode: Int = TelemetryMetricsHelper.TEMP_SOURCE_NONE,
        @JvmField var isCharging: Boolean = false
    )

    private val appContext: Context = context.applicationContext
    private val activityManager: ActivityManager? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    }
    private val memInfoLock = Any()
    private val reusableMemInfo = ActivityManager.MemoryInfo()
    private val batteryChangedFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

    @Volatile
    private var previousInterruptionFilter: Int? = null

    @Volatile
    private var previousAccelerometerRotation: Int? = null

    @Volatile
    private var previousUserRotation: Int? = null

    @Volatile
    private var previousBrightnessMode: Int? = null

    @Volatile
    private var previousBrightnessValue: Int? = null

    @Volatile
    private var cachedBatteryLevel: Int = -1

    @Volatile
    private var cachedBatteryTempTenths: Int = -1

    @Volatile
    private var cachedIsCharging: Boolean = false

    private val receiverLock = Any()
    private val batteryReceiverOwners = mutableSetOf<String>()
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
        val rawTempTenths = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        cachedBatteryTempTenths = TelemetryMetricsHelper.parseBatteryTempTenths(rawTempTenths)
        val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        cachedIsCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun refreshBatteryFromStickyIntent() {
        runCatching {
            val sticky = appContext.registerReceiver(null, batteryChangedFilter)
            if (sticky != null) parseBatteryIntent(sticky)
        }
    }

    fun registerBatteryReceiver(owner: String = "default") {
        synchronized(receiverLock) {
            batteryReceiverOwners.add(owner)
            if (batteryReceiverRegistered) return
            runCatching {
                val sticky = ContextCompat.registerReceiver(
                    appContext,
                    batteryReceiver,
                    batteryChangedFilter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                if (sticky != null) parseBatteryIntent(sticky)
                batteryReceiverRegistered = true
            }
        }
    }

    fun unregisterBatteryReceiver(owner: String = "default") {
        synchronized(receiverLock) {
            batteryReceiverOwners.remove(owner)
            if (batteryReceiverOwners.isNotEmpty() || !batteryReceiverRegistered) return
            runCatching { appContext.unregisterReceiver(batteryReceiver) }
            batteryReceiverRegistered = false
        }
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
        val am = activityManager ?: return 0L
        synchronized(memInfoLock) {
            runCatching { am.getMemoryInfo(reusableMemInfo) }
            return reusableMemInfo.availMem.coerceAtLeast(0L)
        }
    }

    fun readAvailMemoryMb(): Long = readAvailMemoryBytes() / (1024L * 1024L)

    fun readBatteryLevelSnapshot(): Int {
        refreshBatteryFromStickyIntent()
        return cachedBatteryLevel
    }

    /** Zero-allocation telemetry read for Game HUD overlay ticks. */
    fun readFastHudMetrics(out: FastHudMetrics) {
        synchronized(memInfoLock) {
            val (pct, usedTenths, totalTenths) = TelemetryMetricsHelper.readFreshRamPercent(
                activityManager,
                reusableMemInfo
            )
            out.ramValid = pct >= 0 && totalTenths > 0
            out.ramUsagePercent = pct.coerceAtLeast(0)
            out.ramUsedTenthsGb = usedTenths
            out.ramTotalTenthsGb = totalTenths
            out.ramAvailMb = if (out.ramValid) {
                (reusableMemInfo.availMem.coerceAtLeast(0L) / (1024L * 1024L))
            } else {
                0L
            }
        }

        // Always re-read sticky ACTION_BATTERY_CHANGED so EXTRA_TEMPERATURE and level stay current
        refreshBatteryFromStickyIntent()
        val tempReading = TelemetryMetricsHelper.resolveBestTemperature(cachedBatteryTempTenths)

        out.batteryLevel = cachedBatteryLevel.coerceAtLeast(0)
        out.batteryTempTenths = tempReading.tenths
        out.tempSourceCode = TelemetryMetricsHelper.toSourceCode(tempReading.source)
        out.isCharging = cachedIsCharging
    }

    fun readSystemTelemetry(): GameSystemTelemetry {
        val ramStats = synchronized(memInfoLock) {
            reusableMemInfo.totalMem = 0L
            reusableMemInfo.availMem = 0L
            val ok = activityManager?.let { am ->
                runCatching { am.getMemoryInfo(reusableMemInfo) }.isSuccess
            } ?: false
            TelemetryMetricsHelper.computeRamStats(
                totalBytesRaw = reusableMemInfo.totalMem,
                availBytesRaw = reusableMemInfo.availMem,
                memInfoValid = ok
            )
        }

        refreshBatteryFromStickyIntent()
        val batteryPct = cachedBatteryLevel.coerceAtLeast(0)
        val tempReading = TelemetryMetricsHelper.resolveBestTemperature(cachedBatteryTempTenths)
        val isCharging = cachedIsCharging
        val refreshHz = TelemetryMetricsHelper.resolveDisplayRefreshRateHz(appContext)

        return GameSystemTelemetry(
            ramUsedMb = ramStats.usedMb,
            ramTotalMb = ramStats.totalMb,
            ramAvailMb = ramStats.availMb,
            ramUsedGb = ramStats.usedGb,
            ramTotalGb = ramStats.totalGb,
            ramUsagePercent = ramStats.usagePercent.coerceAtLeast(0),
            batteryLevel = batteryPct,
            batteryTempCelsius = tempReading.celsius,
            temperatureSource = tempReading.source,
            screenRefreshHz = refreshHz,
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
            activity.runOnUiThread {
                runCatching {
                    activity.requestedOrientation = if (lockLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }
            }
        }
        return sysWritten
    }

    fun applyBrightnessLock(lockBrightness: Boolean, targetBrightness: Int? = null): Boolean {
        if (!hasWriteSettingsPermission()) {
            return false
        }
        return runCatching {
            val resolver = appContext.contentResolver
            if (lockBrightness) {
                if (previousBrightnessMode == null) {
                    previousBrightnessMode = Settings.System.getInt(
                        resolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    )
                }
                if (previousBrightnessValue == null) {
                    previousBrightnessValue = Settings.System.getInt(
                        resolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        128
                    )
                }
                val modeOk = Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                val level = (targetBrightness?.takeIf { it in 1..255 }
                    ?: previousBrightnessValue?.coerceIn(10, 255)
                    ?: 128)
                val valOk = Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    level
                )
                modeOk && valOk
            } else {
                val prevMode = previousBrightnessMode
                    ?: Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                val prevVal = previousBrightnessValue ?: 128
                Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    prevVal.coerceIn(1, 255)
                )
                val modeOk = Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    prevMode
                )
                previousBrightnessMode = null
                previousBrightnessValue = null
                modeOk
            }
        }.getOrDefault(false)
    }

    fun performSystemBoost(
        enableDnd: Boolean,
        lockLandscape: Boolean,
        activity: Activity?,
        lockBrightness: Boolean = false,
        targetBrightness: Int? = null
    ): GameBoostExecutionResult {
        val ramFreedMb = cleanRam()
        val afterAvail = readSystemTelemetry().ramAvailMb
        val dndOk = if (enableDnd) setDndEnabled(true) else false
        val rotOk = if (lockLandscape) applyRotationLock(true, activity) else false
        val brightOk = if (lockBrightness) applyBrightnessLock(true, targetBrightness) else false
        return GameBoostExecutionResult(
            ramFreedMb = ramFreedMb,
            availRamAfterMb = afterAvail,
            dndActivated = dndOk,
            orientationLocked = rotOk,
            brightnessLocked = brightOk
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
        if ((previousBrightnessMode != null || previousBrightnessValue != null) && hasWriteSettingsPermission()) {
            applyBrightnessLock(false, null)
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

class HudAlertTracker(
    private val thermalCooldownMs: Long = 5 * 60_000L,
    private val lowRamCooldownMs: Long = 3 * 60_000L,
    private val lowRamThresholdMb: Long = 450L
) {
    var consecutiveThermalHits: Int = 0
        private set
    var lastThermalAlertMs: Long = 0L
        private set
    var consecutiveLowRamHits: Int = 0
        private set
    var lastLowRamAlertMs: Long = 0L
        private set

    fun onThermalSample(tempCelsius: Float, thresholdC: Int, nowMs: Long): Boolean {
        if (tempCelsius <= 0f || thresholdC <= 0) {
            consecutiveThermalHits = 0
            return false
        }
        if (tempCelsius > thresholdC.toFloat()) {
            consecutiveThermalHits++
            if (consecutiveThermalHits >= 2 &&
                (lastThermalAlertMs == 0L || nowMs - lastThermalAlertMs >= thermalCooldownMs)
            ) {
                lastThermalAlertMs = nowMs
                return true
            }
        } else {
            consecutiveThermalHits = 0
        }
        return false
    }

    fun onLowRamSample(availRamMb: Long, ramValid: Boolean, nowMs: Long): Boolean {
        if (!ramValid || availRamMb <= 0L) {
            consecutiveLowRamHits = 0
            return false
        }
        if (availRamMb < lowRamThresholdMb) {
            consecutiveLowRamHits++
            if (consecutiveLowRamHits >= 2 &&
                (lastLowRamAlertMs == 0L || nowMs - lastLowRamAlertMs >= lowRamCooldownMs)
            ) {
                lastLowRamAlertMs = nowMs
                return true
            }
        } else {
            consecutiveLowRamHits = 0
        }
        return false
    }

    fun reset() {
        consecutiveThermalHits = 0
        consecutiveLowRamHits = 0
    }
}
