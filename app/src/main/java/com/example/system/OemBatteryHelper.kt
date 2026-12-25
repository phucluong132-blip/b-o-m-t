package com.example.system

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri
import java.util.Locale

enum class OemVendor {
    XIAOMI,
    SAMSUNG,
    OPPO_REALME,
    VIVO,
    HUAWEI_HONOR,
    GENERIC
}

data class OemBatteryGuide(
    val vendor: OemVendor,
    val vendorName: String,
    val title: String,
    val batteryStep: String,
    val autoStartStep: String,
    val recentsLockStep: String,
    val batteryButtonLabel: String,
    val autoStartButtonLabel: String
)

object OemBatteryHelper {

    fun detectVendor(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty()
    ): OemVendor {
        val id = "$manufacturer $brand".lowercase(Locale.ROOT)
        return when {
            id.contains("xiaomi") ||
                id.contains("redmi") ||
                id.contains("poco") ||
                id.contains("blackshark") -> OemVendor.XIAOMI
            id.contains("samsung") -> OemVendor.SAMSUNG
            id.contains("oppo") ||
                id.contains("realme") ||
                id.contains("oneplus") -> OemVendor.OPPO_REALME
            id.contains("vivo") || id.contains("iqoo") -> OemVendor.VIVO
            id.contains("huawei") || id.contains("honor") -> OemVendor.HUAWEI_HONOR
            else -> OemVendor.GENERIC
        }
    }

    fun vendorDisplayName(
        vendor: OemVendor,
        manufacturer: String = Build.MANUFACTURER.orEmpty()
    ): String = when (vendor) {
        OemVendor.XIAOMI -> "Xiaomi / Redmi / POCO"
        OemVendor.SAMSUNG -> "Samsung One UI"
        OemVendor.OPPO_REALME -> "Oppo / Realme / OnePlus"
        OemVendor.VIVO -> "Vivo / iQOO"
        OemVendor.HUAWEI_HONOR -> "Huawei / Honor"
        OemVendor.GENERIC -> manufacturer.trim().replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        }.ifBlank { "Android" }
    }

    fun getGuide(
        vendor: OemVendor = detectVendor(),
        isVi: Boolean = true,
        manufacturer: String = Build.MANUFACTURER.orEmpty()
    ): OemBatteryGuide {
        val name = vendorDisplayName(vendor, manufacturer)
        return if (isVi) {
            when (vendor) {
                OemVendor.XIAOMI -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Giữ chạy nền trên HyperOS / MIUI",
                    batteryStep = "1. Pin → Không hạn chế (No restrictions).",
                    autoStartStep = "2. Bật Tự khởi chạy nền (Background autostart).",
                    recentsLockStep = "3. Mở Đa nhiệm, nhấn giữ LDP VPN → chọn biểu tượng ổ khóa.",
                    batteryButtonLabel = "Không hạn chế pin",
                    autoStartButtonLabel = "Mở Tự khởi chạy"
                )
                OemVendor.SAMSUNG -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Giữ chạy nền trên Samsung One UI",
                    batteryStep = "1. Pin → chọn Không giới hạn (Unrestricted).",
                    autoStartStep = "2. Chăm sóc thiết bị → Giới hạn sử dụng nền → thêm vào Ứng dụng không bao giờ ngủ.",
                    recentsLockStep = "3. Mở Đa nhiệm → chạm icon LDP VPN → Giữ mở (Keep open).",
                    batteryButtonLabel = "Không giới hạn pin",
                    autoStartButtonLabel = "Mở Cài đặt pin hãng"
                )
                OemVendor.OPPO_REALME -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Giữ chạy nền trên ColorOS / Realme UI",
                    batteryStep = "1. Mức sử dụng pin → bật Cho phép hoạt động nền & Cho phép tự khởi chạy.",
                    autoStartStep = "2. Tắt Tự động đóng ứng dụng khi không dùng.",
                    recentsLockStep = "3. Mở Đa nhiệm → dấu ⋮ trên thẻ LDP VPN → Khóa.",
                    batteryButtonLabel = "Không hạn chế pin",
                    autoStartButtonLabel = "Mở Tự khởi chạy"
                )
                OemVendor.VIVO -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Giữ chạy nền trên FuntouchOS / OriginOS",
                    batteryStep = "1. Pin → Mức tiêu thụ pin nền cao → bật cho LDP VPN.",
                    autoStartStep = "2. Quyền → Tự khởi chạy → cho phép LDP VPN.",
                    recentsLockStep = "3. Mở Đa nhiệm → kéo xuống thẻ LDP VPN để Khóa.",
                    batteryButtonLabel = "Không hạn chế pin",
                    autoStartButtonLabel = "Mở Tự khởi chạy"
                )
                OemVendor.HUAWEI_HONOR -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Giữ chạy nền trên EMUI / MagicOS",
                    batteryStep = "1. Pin → Khởi chạy ứng dụng → chuyển sang Quản lý thủ công.",
                    autoStartStep = "2. Bật đủ Tự khởi chạy, Khởi chạy phụ và Chạy nền.",
                    recentsLockStep = "3. Mở Đa nhiệm → kéo xuống thẻ LDP VPN để Khóa.",
                    batteryButtonLabel = "Không hạn chế pin",
                    autoStartButtonLabel = "Mở Khởi chạy nền"
                )
                OemVendor.GENERIC -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Giữ LDP VPN chạy nền ổn định",
                    batteryStep = "1. Chọn Không tối ưu hóa pin / Không giới hạn cho LDP VPN.",
                    autoStartStep = "2. Cho phép ứng dụng hoạt động nền trong Cài đặt ứng dụng.",
                    recentsLockStep = "3. Khóa ứng dụng trong màn hình Đa nhiệm nếu máy có tùy chọn này.",
                    batteryButtonLabel = "Không hạn chế pin",
                    autoStartButtonLabel = "Mở Cài đặt ứng dụng"
                )
            }
        } else {
            when (vendor) {
                OemVendor.XIAOMI -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Keep Alive on HyperOS / MIUI",
                    batteryStep = "1. Battery saver → select No restrictions.",
                    autoStartStep = "2. Enable Background autostart for LDP VPN.",
                    recentsLockStep = "3. In Recents, long-press LDP VPN and tap the Lock icon.",
                    batteryButtonLabel = "Unrestricted Battery",
                    autoStartButtonLabel = "Open Autostart"
                )
                OemVendor.SAMSUNG -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Keep Alive on Samsung One UI",
                    batteryStep = "1. Battery → select Unrestricted.",
                    autoStartStep = "2. Device Care → Background usage limits → add to Never sleeping apps.",
                    recentsLockStep = "3. In Recents, tap the LDP VPN icon → Keep open.",
                    batteryButtonLabel = "Unrestricted Battery",
                    autoStartButtonLabel = "Open Device Care"
                )
                OemVendor.OPPO_REALME -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Keep Alive on ColorOS / Realme UI",
                    batteryStep = "1. Battery usage → allow Background activity & Auto-launch.",
                    autoStartStep = "2. Disable auto-freeze / optimize when unused.",
                    recentsLockStep = "3. In Recents, tap ⋮ on LDP VPN card → Lock.",
                    batteryButtonLabel = "Unrestricted Battery",
                    autoStartButtonLabel = "Open Auto-launch"
                )
                OemVendor.VIVO -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Keep Alive on FuntouchOS / OriginOS",
                    batteryStep = "1. Battery → allow High background power consumption.",
                    autoStartStep = "2. Permissions → Autostart → enable LDP VPN.",
                    recentsLockStep = "3. In Recents, swipe down on LDP VPN card to Lock.",
                    batteryButtonLabel = "Unrestricted Battery",
                    autoStartButtonLabel = "Open Autostart"
                )
                OemVendor.HUAWEI_HONOR -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Keep Alive on EMUI / MagicOS",
                    batteryStep = "1. Battery → App launch → switch to Manage manually.",
                    autoStartStep = "2. Enable Auto-launch, Secondary launch, and Run in background.",
                    recentsLockStep = "3. In Recents, pull down on LDP VPN card to Lock.",
                    batteryButtonLabel = "Unrestricted Battery",
                    autoStartButtonLabel = "Open App Launch"
                )
                OemVendor.GENERIC -> OemBatteryGuide(
                    vendor = vendor,
                    vendorName = name,
                    title = "Keep LDP VPN Running Reliably",
                    batteryStep = "1. Set Battery usage to Unrestricted / Not optimized.",
                    autoStartStep = "2. Allow background activity in App settings.",
                    recentsLockStep = "3. Lock LDP VPN in Recents if your launcher supports it.",
                    batteryButtonLabel = "Unrestricted Battery",
                    autoStartButtonLabel = "Open App Settings"
                )
            }
        }
    }

    const val ALWAYS_ON_VPN_NOTE_VI =
        "Lưu ý: Nếu bật \"VPN luôn bật\" (Always-on VPN) trong Cài đặt hệ thống, hãy tránh bật tùy chọn \"Chặn kết nối không qua VPN\" khi dùng chế độ Tập trung Game để không làm kẹt mạng."

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun batteryStatusLabelVi(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return "Không áp dụng trên Android cũ"
        }
        return if (isIgnoringBatteryOptimizations(context)) {
            "Đã tắt tối ưu pin (Không hạn chế)"
        } else {
            "Đang bị tối ưu pin (Có thể bị ngắt nền)"
        }
    }

    @SuppressLint("BatteryLife")
    fun buildBatteryOptimizationIntent(context: Context, isIgnoring: Boolean): Intent {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${context.packageName}".toUri()
            )
        }
        val packageUri = "package:${context.packageName}".toUri()
        return if (!isIgnoring) {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
        } else {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            openAppDetailsSettings(context)
            return
        }
        val isIgnoring = isIgnoringBatteryOptimizations(context)
        val direct = buildBatteryOptimizationIntent(context, isIgnoring).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(direct) }.isSuccess) return
        val listFallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(listFallback) }.isSuccess) return
        openAppDetailsSettings(context)
    }

    fun autoStartCandidatesForVendor(vendor: OemVendor): List<ComponentName> {
        val xiaomi = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.powercenter.PowerSettings")
        )
        val samsung = listOf(
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            ComponentName("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            ComponentName("com.samsung.android.sm_cn", "com.samsung.android.sm.ui.battery.BatteryActivity")
        )
        val oppo = listOf(
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
        )
        val vivo = listOf(
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")
        )
        val huawei = listOf(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity")
        )
        return when (vendor) {
            OemVendor.XIAOMI -> xiaomi
            OemVendor.SAMSUNG -> samsung
            OemVendor.OPPO_REALME -> oppo
            OemVendor.VIVO -> vivo
            OemVendor.HUAWEI_HONOR -> huawei
            OemVendor.GENERIC -> xiaomi + samsung + oppo + vivo + huawei
        }
    }

    fun openOemAutoStartSettings(context: Context, vendor: OemVendor = detectVendor()) {
        val pm = context.packageManager
        val candidates = autoStartCandidatesForVendor(vendor)
        for (component in candidates) {
            val intent = Intent().apply {
                this.component = component
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L)) }.getOrNull()
            } else {
                @Suppress("DEPRECATION")
                runCatching { pm.resolveActivity(intent, 0) }.getOrNull()
            }
            if (resolved != null && runCatching { context.startActivity(intent) }.isSuccess) {
                return
            }
        }
        openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context) {
        val appDetails = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "package:${context.packageName}".toUri()
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(appDetails) }
    }
}
