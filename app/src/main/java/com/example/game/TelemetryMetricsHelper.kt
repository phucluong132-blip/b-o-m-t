package com.example.game

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

enum class ThermalSource {
    THERMAL_ZONE,
    BATTERY,
    UNAVAILABLE
}

data class RamTelemetryStats(
    val isValid: Boolean,
    val totalBytes: Long,
    val availBytes: Long,
    val usedBytes: Long,
    val totalMb: Long,
    val availMb: Long,
    val usedMb: Long,
    val totalGb: Float,
    val availGb: Float,
    val usedGb: Float,
    val usagePercent: Int,
    val usedTenthsGb: Int,
    val totalTenthsGb: Int,
    val nominalGb: Int = 0
)

data class TemperatureReading(
    val celsius: Float,
    val tenths: Int,
    val source: ThermalSource
)

/**
 * Shared, allocation-conscious helpers for genuine device hardware telemetry:
 * - RAM via fresh ActivityManager.getMemoryInfo() (`used = total - avail`)
 * - Thermal Zone sysfs (`15°C..95°C`) with explicit fallback to BatteryManager.EXTRA_TEMPERATURE / 10.0f
 * - Honest Display.refreshRate Hz (no fabricated game FPS)
 * - Accurate elapsedRealtime() ping calculation helper
 */
object TelemetryMetricsHelper {

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val BYTES_PER_GB = 1024L * 1024L * 1024L
    private const val MIN_VALID_THERMAL_C = 15.0f
    private const val MAX_VALID_THERMAL_C = 95.0f
    private const val MAX_VALID_BATTERY_TENTHS = 950

    const val TEMP_SOURCE_NONE = 0
    const val TEMP_SOURCE_THERMAL_ZONE = 1
    const val TEMP_SOURCE_BATTERY = 2

    private val PREFERRED_THERMAL_TYPE_TOKENS = arrayOf(
        "cpu", "soc", "ap", "tsens", "mtktscpu", "qcom", "exynos", "skin", "tboard", "gpu"
    )

    private val thermalDiscoveryLock = Any()

    @Volatile
    private var thermalDiscoveryDone = false

    @Volatile
    private var cachedThermalTempFile: File? = null

    fun computeRamStats(
        totalBytesRaw: Long,
        availBytesRaw: Long,
        memInfoValid: Boolean = true
    ): RamTelemetryStats {
        if (!memInfoValid || totalBytesRaw <= 0L) {
            return INVALID_RAM_STATS
        }
        val availBytes = availBytesRaw.coerceIn(0L, totalBytesRaw)
        val usedBytes = (totalBytesRaw - availBytes).coerceAtLeast(0L)
        val totalMb = (totalBytesRaw / BYTES_PER_MB).coerceAtLeast(1L)
        val availMb = (availBytes / BYTES_PER_MB).coerceIn(0L, totalMb)
        val usedMb = (usedBytes / BYTES_PER_MB).coerceIn(0L, totalMb)
        val gbDiv = BYTES_PER_GB.toFloat()
        val usagePct = ((usedBytes * 100L + (totalBytesRaw / 2L)) / totalBytesRaw)
            .toInt()
            .coerceIn(0, 100)
        val usedTenths = ((usedBytes * 10L + (BYTES_PER_GB / 2L)) / BYTES_PER_GB)
            .toInt()
            .coerceAtLeast(0)
        val totalTenths = ((totalBytesRaw * 10L + (BYTES_PER_GB / 2L)) / BYTES_PER_GB)
            .toInt()
            .coerceAtLeast(1)

        return RamTelemetryStats(
            isValid = true,
            totalBytes = totalBytesRaw,
            availBytes = availBytes,
            usedBytes = usedBytes,
            totalMb = totalMb,
            availMb = availMb,
            usedMb = usedMb,
            totalGb = totalBytesRaw.toFloat() / gbDiv,
            availGb = availBytes.toFloat() / gbDiv,
            usedGb = usedBytes.toFloat() / gbDiv,
            usagePercent = usagePct,
            usedTenthsGb = usedTenths,
            totalTenthsGb = totalTenths,
            nominalGb = resolveNominalRamGb(totalBytesRaw)
        )
    }

    fun resolveNominalRamGb(totalBytesRaw: Long): Int {
        if (totalBytesRaw <= 0L) return 0
        val gb = totalBytesRaw.toDouble() / BYTES_PER_GB.toDouble()
        return when {
            gb <= 1.25 -> 1
            gb <= 2.25 -> 2
            gb <= 3.20 -> 3
            gb <= 4.30 -> 4
            gb <= 6.30 -> 6
            gb <= 8.40 -> 8
            gb <= 12.50 -> 12
            gb <= 16.60 -> 16
            else -> kotlin.math.ceil(gb).toInt()
        }
    }

    fun readFreshRamPercent(
        am: ActivityManager?,
        memInfo: ActivityManager.MemoryInfo
    ): Triple<Int, Int, Int> {
        if (am == null) return Triple(-1, 0, 0)
        memInfo.totalMem = 0L
        memInfo.availMem = 0L
        val ok = runCatching { am.getMemoryInfo(memInfo) }.isSuccess
        if (!ok || memInfo.totalMem <= 0L) {
            return Triple(-1, 0, 0)
        }
        val totalBytes = memInfo.totalMem
        val availBytes = memInfo.availMem.coerceIn(0L, totalBytes)
        val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)
        val pct = ((usedBytes * 100L + (totalBytes / 2L)) / totalBytes).toInt().coerceIn(0, 100)
        val usedTenths = ((usedBytes * 10L + (BYTES_PER_GB / 2L)) / BYTES_PER_GB).toInt().coerceAtLeast(0)
        val totalTenths = ((totalBytes * 10L + (BYTES_PER_GB / 2L)) / BYTES_PER_GB).toInt().coerceAtLeast(1)
        return Triple(pct, usedTenths, totalTenths)
    }

    /**
     * Parses raw thermal sysfs temp text (millidegrees, decidegrees, or °C) and
     * strictly validates the result is within a realistic 15°C..95°C window.
     */
    fun parseThermalZoneTempCelsius(rawText: String?): Float? {
        val raw = rawText?.trim()?.toDoubleOrNull() ?: return null
        if (!raw.isFinite() || raw <= 0.0) return null
        val celsius = when {
            raw >= 1000.0 -> (raw / 1000.0).toFloat()
            raw >= 100.0 -> (raw / 10.0).toFloat()
            else -> raw.toFloat()
        }
        return if (celsius in MIN_VALID_THERMAL_C..MAX_VALID_THERMAL_C) celsius else null
    }

    fun parseBatteryTempTenths(rawExtraTemperature: Int): Int {
        return if (rawExtraTemperature in 1..MAX_VALID_BATTERY_TENTHS) {
            rawExtraTemperature
        } else {
            -1
        }
    }

    fun resolveBestTemperature(
        batteryExtraTempTenths: Int,
        thermalZoneCelsiusOverride: Float? = null,
        readSystemThermalZone: Boolean = true
    ): TemperatureReading {
        val thermalC = thermalZoneCelsiusOverride?.takeIf { it in MIN_VALID_THERMAL_C..MAX_VALID_THERMAL_C }
            ?: if (readSystemThermalZone) readValidThermalZoneCelsius() else null

        if (thermalC != null) {
            val tenths = (thermalC * 10.0f).roundToInt().coerceIn(150, 950)
            return TemperatureReading(
                celsius = tenths / 10.0f,
                tenths = tenths,
                source = ThermalSource.THERMAL_ZONE
            )
        }

        val validBatteryTenths = parseBatteryTempTenths(batteryExtraTempTenths)
        if (validBatteryTenths > 0) {
            return TemperatureReading(
                celsius = validBatteryTenths / 10.0f,
                tenths = validBatteryTenths,
                source = ThermalSource.BATTERY
            )
        }

        return TemperatureReading(
            celsius = 0f,
            tenths = -1,
            source = ThermalSource.UNAVAILABLE
        )
    }

    fun readValidThermalZoneCelsius(): Float? {
        val file = getOrDiscoverThermalZoneFile() ?: return null
        val text = runCatching {
            if (file.canRead()) file.readText() else null
        }.getOrNull()
        return parseThermalZoneTempCelsius(text)
    }

    private fun getOrDiscoverThermalZoneFile(): File? {
        if (thermalDiscoveryDone) {
            return cachedThermalTempFile
        }
        synchronized(thermalDiscoveryLock) {
            if (thermalDiscoveryDone) {
                return cachedThermalTempFile
            }
            cachedThermalTempFile = scanBestThermalZoneFile()
            thermalDiscoveryDone = true
            return cachedThermalTempFile
        }
    }

    private fun scanBestThermalZoneFile(): File? {
        val thermalDir = File("/sys/class/thermal")
        val zones = runCatching {
            thermalDir.listFiles { f -> f.isDirectory && f.name.startsWith("thermal_zone") }
        }.getOrNull() ?: return null

        var bestPreferred: File? = null
        var bestFallback: File? = null
        for (zone in zones) {
            val tempFile = File(zone, "temp")
            val parsed = runCatching {
                if (tempFile.canRead()) parseThermalZoneTempCelsius(tempFile.readText()) else null
            }.getOrNull() ?: continue

            if (parsed !in MIN_VALID_THERMAL_C..MAX_VALID_THERMAL_C) continue
            val zoneType = runCatching {
                val typeFile = File(zone, "type")
                if (typeFile.canRead()) typeFile.readText().trim().lowercase(Locale.US) else ""
            }.getOrDefault("")

            val isPreferred = PREFERRED_THERMAL_TYPE_TOKENS.any { token -> zoneType.contains(token) }
            if (isPreferred) {
                bestPreferred = tempFile
                break
            } else if (bestFallback == null) {
                bestFallback = tempFile
            }
        }
        return bestPreferred ?: bestFallback
    }

    @Suppress("DEPRECATION")
    fun resolveDisplayRefreshRateHz(context: Context): Int {
        val rate = runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val displayFromDm = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
            if (displayFromDm != null && displayFromDm.isFinite() && displayFromDm > 1f) {
                displayFromDm
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.defaultDisplay?.refreshRate
            } else {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.defaultDisplay?.refreshRate
            }
        }.getOrNull() ?: return -1

        return if (rate.isFinite() && rate > 1f) {
            rate.roundToInt()
        } else {
            -1
        }
    }

    fun formatElapsedPingMs(startElapsedMs: Long, endElapsedMs: Long = SystemClock.elapsedRealtime()): Int {
        val diff = endElapsedMs - startElapsedMs
        return if (diff <= 0L) 1 else diff.coerceAtMost(60_000L).toInt()
    }

    fun toSourceCode(source: ThermalSource): Int = when (source) {
        ThermalSource.THERMAL_ZONE -> TEMP_SOURCE_THERMAL_ZONE
        ThermalSource.BATTERY -> TEMP_SOURCE_BATTERY
        ThermalSource.UNAVAILABLE -> TEMP_SOURCE_NONE
    }

    fun fromSourceCode(code: Int): ThermalSource = when (code) {
        TEMP_SOURCE_THERMAL_ZONE -> ThermalSource.THERMAL_ZONE
        TEMP_SOURCE_BATTERY -> ThermalSource.BATTERY
        else -> ThermalSource.UNAVAILABLE
    }

    private val INVALID_RAM_STATS = RamTelemetryStats(
        isValid = false,
        totalBytes = 0L,
        availBytes = 0L,
        usedBytes = 0L,
        totalMb = 0L,
        availMb = 0L,
        usedMb = 0L,
        totalGb = 0f,
        availGb = 0f,
        usedGb = 0f,
        usagePercent = -1,
        usedTenthsGb = 0,
        totalTenthsGb = 0,
        nominalGb = 0
    )
}
