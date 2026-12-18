package com.example.game

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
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
    val ramNominalGb: Int = 0,
    val ramUsagePercent: Int = 0,
    val storageUsedGb: Float = 0f,
    val storageAvailGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val storageUsagePercent: Int = 0,
    val batteryPercent: Int = 0,
    val batteryTempCelsius: Float = 0f,
    val temperatureSource: ThermalSource = ThermalSource.UNAVAILABLE,
    val batteryVoltageMv: Int = 0,
    val batteryChargeState: BatteryChargeState = BatteryChargeState.DISCHARGING,
    val screenResolution: String = "",
    val refreshRateHz: Int = -1,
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

    private data class StaticHardwareSpecs(
        val deviceDisplayName: String,
        val manufacturer: String,
        val model: String,
        val deviceCode: String,
        val androidVersion: String,
        val sdkInt: Int,
        val securityPatch: String,
        val buildId: String,
        val socName: String,
        val cpuCores: Int,
        val primaryAbi: String,
        val supportedAbis: String,
        val screenResolution: String,
        val refreshRateHz: Int,
        val densityDpi: Int
    )

    private val appContext = context.applicationContext
    private val activityManager: ActivityManager? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    }
    private val connectivityManager: ConnectivityManager? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }
    private val batteryChangedFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private val memInfoLock = Any()
    private val reusableMemInfo = ActivityManager.MemoryInfo()
    private val statLock = Any()
    private val dataDirPath: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Environment.getDataDirectory().path
    }
    private var reusableStatFs: StatFs? = null

    private val staticSpecs: StaticHardwareSpecs by lazy(LazyThreadSafetyMode.PUBLICATION) {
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
        val abis = Build.SUPPORTED_ABIS?.filter { it.isNotBlank() }.orEmpty()
        val dm = appContext.resources.displayMetrics
        StaticHardwareSpecs(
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
            socName = resolveSocName(),
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            primaryAbi = abis.firstOrNull().orEmpty(),
            supportedAbis = abis.joinToString(", "),
            screenResolution = "${dm.widthPixels} × ${dm.heightPixels}",
            refreshRateHz = resolveRefreshRateHz(),
            densityDpi = dm.densityDpi
        )
    }

    fun readSnapshot(
        vpnState: VpnRuntimeState = VpnRuntimeState(),
        dnsProvider: DnsProvider = DnsProvider.DEFAULT
    ): DeviceTelemetrySnapshot {
        val specs = staticSpecs

        // RAM via fresh ActivityManager.getMemoryInfo(memInfo): used = total - avail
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
        val gbDiv = 1024f * 1024f * 1024f

        // Internal Storage via reusable StatFs
        var storageTotalGb = 0f
        var storageAvailGb = 0f
        var storageUsedGb = 0f
        var storagePct = 0
        synchronized(statLock) {
            runCatching {
                val stat = reusableStatFs?.also { it.restat(dataDirPath) }
                    ?: StatFs(dataDirPath).also { reusableStatFs = it }
                val blockSize = stat.blockSizeLong.coerceAtLeast(1L)
                val totalStorageBytes = (stat.blockCountLong * blockSize).coerceAtLeast(1L)
                val availStorageBytes = (stat.availableBlocksLong * blockSize).coerceIn(0L, totalStorageBytes)
                val usedStorageBytes = (totalStorageBytes - availStorageBytes).coerceAtLeast(0L)
                storageTotalGb = totalStorageBytes.toFloat() / gbDiv
                storageAvailGb = availStorageBytes.toFloat() / gbDiv
                storageUsedGb = usedStorageBytes.toFloat() / gbDiv
                storagePct = ((usedStorageBytes * 100.0) / totalStorageBytes).roundToInt().coerceIn(0, 100)
            }
        }

        // Battery via sticky broadcast using preallocated filter + Thermal Zone check
        var batPct = 0
        var batteryExtraTempTenths = -1
        var batVoltageMv = 0
        var chargeState = BatteryChargeState.DISCHARGING
        runCatching {
            val sticky = appContext.registerReceiver(null, batteryChangedFilter)
            if (sticky != null) {
                val lvl = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (lvl >= 0 && scale > 0) {
                    batPct = ((lvl * 100f) / scale).roundToInt().coerceIn(0, 100)
                }
                batteryExtraTempTenths = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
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
        val tempReading = TelemetryMetricsHelper.resolveBestTemperature(
            batteryExtraTempTenths = batteryExtraTempTenths
        )
        val liveRefreshHz = TelemetryMetricsHelper.resolveDisplayRefreshRateHz(appContext).let {
            if (it > 0) it else specs.refreshRateHz
        }

        // Live network state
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
            VeloShieldStateKind.GAME_FIREWALL -> "Game Network Boost"
            VeloShieldStateKind.REMOTE_TUNNEL ->
                "${vpnState.activeProfileName.ifBlank { "Velo Shield" }} (${vpnState.activeProtocol})"
            VeloShieldStateKind.LOCAL_SHIELD_ACTIVE -> "Velo Shield Active"
            VeloShieldStateKind.CONNECTING -> "Connecting"
            VeloShieldStateKind.OFF -> "OFF"
        }

        return DeviceTelemetrySnapshot(
            deviceDisplayName = specs.deviceDisplayName,
            manufacturer = specs.manufacturer,
            model = specs.model,
            deviceCode = specs.deviceCode,
            androidVersion = specs.androidVersion,
            sdkInt = specs.sdkInt,
            securityPatch = specs.securityPatch,
            buildId = specs.buildId,
            socName = specs.socName,
            cpuCores = specs.cpuCores,
            primaryAbi = specs.primaryAbi,
            supportedAbis = specs.supportedAbis,
            ramUsedGb = ramStats.usedGb,
            ramAvailGb = ramStats.availGb,
            ramTotalGb = ramStats.totalGb,
            ramNominalGb = ramStats.nominalGb,
            ramUsagePercent = ramStats.usagePercent.coerceAtLeast(0),
            storageUsedGb = storageUsedGb,
            storageAvailGb = storageAvailGb,
            storageTotalGb = storageTotalGb,
            storageUsagePercent = storagePct,
            batteryPercent = batPct,
            batteryTempCelsius = tempReading.celsius,
            temperatureSource = tempReading.source,
            batteryVoltageMv = batVoltageMv,
            batteryChargeState = chargeState,
            screenResolution = specs.screenResolution,
            refreshRateHz = liveRefreshHz,
            densityDpi = specs.densityDpi,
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

    private fun resolveRefreshRateHz(): Int {
        return TelemetryMetricsHelper.resolveDisplayRefreshRateHz(appContext)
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
        val cm = connectivityManager ?: return OFFLINE_NET_INFO
        val active = cm.activeNetwork ?: return OFFLINE_NET_INFO
        val caps = cm.getNetworkCapabilities(active) ?: return OFFLINE_NET_INFO
        val link = runCatching { cm.getLinkProperties(active) }.getOrNull()

        val isVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        var physicalKind = detectPhysicalTransport(caps)
        if (physicalKind == NetworkTransportKind.OTHER && isVpn) {
            @Suppress("DEPRECATION")
            val allNets = cm.allNetworks
            for (i in allNets.indices) {
                val netCaps = runCatching { cm.getNetworkCapabilities(allNets[i]) }.getOrNull() ?: continue
                if (!netCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    netCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                ) {
                    physicalKind = detectPhysicalTransport(netCaps)
                    break
                }
            }
        }
        if (!hasInternet && !isVpn) {
            physicalKind = NetworkTransportKind.OFFLINE
        }

        val rawDns = link?.dnsServers
        val dnsList = if (rawDns.isNullOrEmpty()) {
            emptyList()
        } else {
            val out = ArrayList<String>(3)
            for (i in rawDns.indices) {
                val host = rawDns[i].hostAddress?.substringBefore('%') ?: continue
                if (host.isNotBlank() && !out.contains(host)) {
                    out.add(host)
                    if (out.size == 3) break
                }
            }
            out
        }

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

    companion object {
        private val OFFLINE_NET_INFO = LiveNetworkInfo(
            transportKind = NetworkTransportKind.OFFLINE,
            isValidated = false,
            isMetered = false,
            isVpnActive = false,
            interfaceName = "",
            dnsServers = emptyList()
        )
    }
}
