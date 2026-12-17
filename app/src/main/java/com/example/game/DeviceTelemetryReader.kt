package com.example.game

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.Display
import android.view.WindowManager
import com.example.data.preferences.DnsProvider
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnRuntimeState
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

enum class BatteryChargeState {
    CHARGING_USB,
    CHARGING_AC,
    CHARGING_WIRELESS,
    FULL,
    DISCHARGING
}

enum class NetworkTransportKind {
    WIFI,
    CELLULAR,
    ETHERNET,
    OTHER,
    OFFLINE
}

enum class VeloShieldStateKind {
    GAME_FIREWALL,
    REMOTE_TUNNEL,
    LOCAL_SHIELD_ACTIVE,
    CONNECTING,
    OFF
}

data class DeviceTelemetrySnapshot(
    val deviceDisplayName: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val deviceCode: String = "",
    val androidVersion: String = "",
    val sdkInt: Int = 0,
    val securityPatch: String = "",
    val buildId: String = "",
    val socName: String = "",
    val cpuCores: Int = 0,
    val primaryAbi: String = "",
    val supportedAbis: String = "",
    val ramUsedGb: Float = 0f,
    val ramAvailGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val ramUsagePercent: Int = 0,
    val storageUsedGb: Float = 0f,
    val storageAvailGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val storageUsagePercent: Int = 0,
    val batteryPercent: Int = 0,
    val batteryTempCelsius: Float = 0f,
    val batteryVoltageMv: Int = 0,
    val batteryChargeState: BatteryChargeState = BatteryChargeState.DISCHARGING,
    val screenResolution: String = "",
    val refreshRateHz: Int = 60,
    val densityDpi: Int = 0,
    val transportKind: NetworkTransportKind = NetworkTransportKind.OFFLINE,
    val isNetworkValidated: Boolean = false,
    val isMeteredNetwork: Boolean = false,
    val isVpnTransportActive: Boolean = false,
    val interfaceName: String = "",
    val activeDnsServers: List<String> = emptyList(),
    val shieldStateKind: VeloShieldStateKind = VeloShieldStateKind.OFF,
    val veloShieldStatusLabel: String = "",
    val configuredDnsLabel: String = ""
)

/**
 * Reads full hardware, OS, battery, storage, and live network telemetry using standard
 * zero-permission Android system APIs (compatible with Android 9 / API 28 through Android 16 / API 36).
 */
class DeviceTelemetryReader(context: Context) {

    private val appContext = context.applicationContext

    fun readSnapshot(
        vpnState: VpnRuntimeState = VpnRuntimeState(),
        dnsProvider: DnsProvider = DnsProvider.DEFAULT
    ): DeviceTelemetrySnapshot {
        val rawMfg = Build.MANUFACTURER.orEmpty().trim()
        val mfg = rawMfg.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
        }
        val model = Build.MODEL.orEmpty().trim()
        val deviceDisplay = when {
            model.isBlank() && mfg.isBlank() -> "Android Device"
            model.startsWith(mfg, ignoreCase = true) -> model
            mfg.isBlank() -> model
            else -> "$mfg $model"
        }

        val socName = resolveSocName()
        val abis = Build.SUPPORTED_ABIS?.filter { it.isNotBlank() }.orEmpty()

        // RAM via ActivityManager
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) {
            runCatching { am.getMemoryInfo(memInfo) }
        }
        val totalRamBytes = memInfo.totalMem.coerceAtLeast(1L)
        val availRamBytes = memInfo.availMem.coerceIn(0L, totalRamBytes)
        val usedRamBytes = (totalRamBytes - availRamBytes).coerceAtLeast(0L)
        val gbDiv = 1024f * 1024f * 1024f
        val ramPct = ((usedRamBytes * 100.0) / totalRamBytes).roundToInt().coerceIn(0, 100)

        // Internal Storage via StatFs
        var storageTotalGb = 0f
        var storageAvailGb = 0f
        var storageUsedGb = 0f
        var storagePct = 0
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val blockSize = stat.blockSizeLong.coerceAtLeast(1L)
            val totalStorageBytes = (stat.blockCountLong * blockSize).coerceAtLeast(1L)
            val availStorageBytes = (stat.availableBlocksLong * blockSize).coerceIn(0L, totalStorageBytes)
            val usedStorageBytes = (totalStorageBytes - availStorageBytes).coerceAtLeast(0L)
            storageTotalGb = totalStorageBytes.toFloat() / gbDiv
            storageAvailGb = availStorageBytes.toFloat() / gbDiv
            storageUsedGb = usedStorageBytes.toFloat() / gbDiv
            storagePct = ((usedStorageBytes * 100.0) / totalStorageBytes).roundToInt().coerceIn(0, 100)
        }

        // Battery via sticky broadcast
        var batPct = 0
        var batTempC = 0f
        var batVoltageMv = 0
        var chargeState = BatteryChargeState.DISCHARGING
        runCatching {
            val sticky = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                val lvl = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (lvl >= 0 && scale > 0) {
                    batPct = ((lvl * 100f) / scale).roundToInt().coerceIn(0, 100)
                }
                val tenths = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
                if (tenths > 0) batTempC = tenths / 10f
                batVoltageMv = sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0).coerceAtLeast(0)
                val status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                chargeState = when {
                    status == BatteryManager.BATTERY_STATUS_FULL -> BatteryChargeState.FULL
                    plugged == BatteryManager.BATTERY_PLUGGED_AC -> BatteryChargeState.CHARGING_AC
                    plugged == BatteryManager.BATTERY_PLUGGED_USB -> BatteryChargeState.CHARGING_USB
                    plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> BatteryChargeState.CHARGING_WIRELESS
                    status == BatteryManager.BATTERY_STATUS_CHARGING -> BatteryChargeState.CHARGING_AC
                    else -> BatteryChargeState.DISCHARGING
                }
            }
        }

        // Screen specs
        val dm = appContext.resources.displayMetrics
        val resolution = "${dm.widthPixels} × ${dm.heightPixels}"
        val refreshHz = resolveRefreshRateHz()

        // Network state
        val netInfo = readLiveNetworkState()

        val shieldKind = when {
            vpnState.isGameNetworkFirewallActive -> VeloShieldStateKind.GAME_FIREWALL
            vpnState.connectionState == VpnConnectionState.CONNECTED && vpnState.activeProtocol.isNotBlank() && !vpnState.isLocalDnsOnly ->
                VeloShieldStateKind.REMOTE_TUNNEL
            vpnState.connectionState == VpnConnectionState.CONNECTED -> VeloShieldStateKind.LOCAL_SHIELD_ACTIVE
            vpnState.connectionState == VpnConnectionState.CONNECTING -> VeloShieldStateKind.CONNECTING
            else -> VeloShieldStateKind.OFF
        }

        val shieldLabel = when (shieldKind) {
            VeloShieldStateKind.GAME_FIREWALL -> "Game Firewall (10.0.0.2)"
            VeloShieldStateKind.REMOTE_TUNNEL ->
                "${vpnState.activeProfileName.ifBlank { "Velo Shield" }} (${vpnState.activeProtocol})"
            VeloShieldStateKind.LOCAL_SHIELD_ACTIVE -> "Velo Shield Active"
            VeloShieldStateKind.CONNECTING -> "Connecting"
            VeloShieldStateKind.OFF -> "OFF"
        }

        return DeviceTelemetrySnapshot(
            deviceDisplayName = deviceDisplay,
            manufacturer = mfg,
            model = model,
            deviceCode = Build.DEVICE.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Build.VERSION.SECURITY_PATCH.orEmpty()
            } else {
                ""
            },
            buildId = Build.ID.orEmpty(),
            socName = socName,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            primaryAbi = abis.firstOrNull().orEmpty(),
            supportedAbis = abis.joinToString(", "),
            ramUsedGb = usedRamBytes.toFloat() / gbDiv,
            ramAvailGb = availRamBytes.toFloat() / gbDiv,
            ramTotalGb = totalRamBytes.toFloat() / gbDiv,
            ramUsagePercent = ramPct,
            storageUsedGb = storageUsedGb,
            storageAvailGb = storageAvailGb,
            storageTotalGb = storageTotalGb,
            storageUsagePercent = storagePct,
            batteryPercent = batPct,
            batteryTempCelsius = batTempC,
            batteryVoltageMv = batVoltageMv,
            batteryChargeState = chargeState,
            screenResolution = resolution,
            refreshRateHz = refreshHz,
            densityDpi = dm.densityDpi,
            transportKind = netInfo.transportKind,
            isNetworkValidated = netInfo.isValidated,
            isMeteredNetwork = netInfo.isMetered,
            isVpnTransportActive = netInfo.isVpnActive,
            interfaceName = netInfo.interfaceName,
            activeDnsServers = netInfo.dnsServers,
            shieldStateKind = shieldKind,
            veloShieldStatusLabel = shieldLabel,
            configuredDnsLabel = dnsProvider.ipAddress
        )
    }

    private fun resolveSocName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val socModel = Build.SOC_MODEL.takeIf {
                !it.isNullOrBlank() && !it.equals(Build.UNKNOWN, ignoreCase = true)
            }
            val socMfg = Build.SOC_MANUFACTURER.takeIf {
                !it.isNullOrBlank() && !it.equals(Build.UNKNOWN, ignoreCase = true)
            }
            if (socModel != null) {
                return if (socMfg != null && !socModel.contains(socMfg, ignoreCase = true)) {
                    "$socMfg $socModel"
                } else {
                    socModel
                }
            }
        }
        val cpuHardware = runCatching {
            File("/proc/cpuinfo").takeIf { it.canRead() }?.useLines { lines ->
                lines.firstOrNull { it.startsWith("Hardware", ignoreCase = true) }
                    ?.substringAfter(":")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()

        return cpuHardware
            ?: Build.HARDWARE.takeIf { !it.isNullOrBlank() && !it.equals(Build.UNKNOWN, ignoreCase = true) }
            ?: Build.BOARD.orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun resolveRefreshRateHz(): Int {
        val dm = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val rate = runCatching {
            dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
                ?: wm?.defaultDisplay?.refreshRate
        }.getOrNull() ?: 60f
        return rate.roundToInt().coerceIn(60, 240)
    }

    private data class LiveNetworkInfo(
        val transportKind: NetworkTransportKind,
        val isValidated: Boolean,
        val isMetered: Boolean,
        val isVpnActive: Boolean,
        val interfaceName: String,
        val dnsServers: List<String>
    )

    private fun readLiveNetworkState(): LiveNetworkInfo {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return LiveNetworkInfo(NetworkTransportKind.OFFLINE, false, false, false, "", emptyList())

        val active = cm.activeNetwork
            ?: return LiveNetworkInfo(NetworkTransportKind.OFFLINE, false, false, false, "", emptyList())
        val caps = cm.getNetworkCapabilities(active)
            ?: return LiveNetworkInfo(NetworkTransportKind.OFFLINE, false, false, false, "", emptyList())
        val link = runCatching { cm.getLinkProperties(active) }.getOrNull()

        val isVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        // When VPN is active, activeNetwork often exposes both physical+VPN or only VPN; inspect allNetworks if needed
        var physicalKind = detectPhysicalTransport(caps)
        if (physicalKind == NetworkTransportKind.OTHER && isVpn) {
            @Suppress("DEPRECATION")
            val physicalCaps = cm.allNetworks.asSequence()
                .mapNotNull { runCatching { cm.getNetworkCapabilities(it) }.getOrNull() }
                .firstOrNull {
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                        it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            if (physicalCaps != null) {
                physicalKind = detectPhysicalTransport(physicalCaps)
            }
        }
        if (!hasInternet && !isVpn) {
            physicalKind = NetworkTransportKind.OFFLINE
        }

        val dnsList = link?.dnsServers
            ?.mapNotNull { it.hostAddress?.substringBefore("%") }
            ?.distinct()
            ?.take(3)
            .orEmpty()

        return LiveNetworkInfo(
            transportKind = physicalKind,
            isValidated = isValidated,
            isMetered = isMetered,
            isVpnActive = isVpn,
            interfaceName = link?.interfaceName.orEmpty(),
            dnsServers = dnsList
        )
    }

    private fun detectPhysicalTransport(caps: NetworkCapabilities): NetworkTransportKind {
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportKind.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportKind.ETHERNET
            else -> NetworkTransportKind.OTHER
        }
    }
}
