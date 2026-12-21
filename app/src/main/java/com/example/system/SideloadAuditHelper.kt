package com.example.system

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SideloadAppEntry(
    val packageName: String,
    val appLabel: String,
    val installerPackage: String?
)

/**
 * Lightweight on-demand audit of user-installed non-system apps whose installer
 * is not Google Play Store ("com.android.vending"). Runs strictly on Dispatchers.IO
 * without retaining bitmaps or icons in memory.
 */
object SideloadAuditHelper {
    const val PLAY_STORE_INSTALLER = "com.android.vending"

    fun isSideloadedInstaller(installerPackage: String?): Boolean {
        val clean = installerPackage?.trim().orEmpty()
        return clean != PLAY_STORE_INSTALLER
    }

    fun formatInstallerDisplayName(installerPackage: String?, isVi: Boolean): String {
        val clean = installerPackage?.trim().orEmpty()
        return when {
            clean.isEmpty() -> if (isVi) "Không rõ nguồn (APK)" else "Unknown source (APK)"
            clean == "com.google.android.packageinstaller" ||
                clean == "com.android.packageinstaller" ->
                if (isVi) "Trình cài đặt tệp APK" else "Package Installer (APK)"
            clean == "com.miui.packageinstaller" ->
                if (isVi) "Trình cài đặt MIUI/HyperOS" else "MIUI/HyperOS Installer"
            clean == "com.sec.android.app.samsungapps" -> "Galaxy Store"
            clean == "com.amazon.venezia" -> "Amazon Appstore"
            clean == "org.fdroid.fdroid" -> "F-Droid"
            else -> clean
        }
    }

    suspend fun scanSideloadedApps(context: Context): List<SideloadAppEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.applicationContext.packageManager
            val selfPkg = context.packageName
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledApplications(0)
                }
            }.getOrDefault(emptyList())

            val results = ArrayList<SideloadAppEntry>()
            for (appInfo in installed) {
                val pkg = appInfo.packageName
                if (pkg.isBlank() || pkg == selfPkg) continue
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (isSystem || isUpdatedSystem) continue

                val installer = resolveInstallerPackage(pm, pkg)
                if (!isSideloadedInstaller(installer)) continue

                val label = runCatching {
                    pm.getApplicationLabel(appInfo).toString()
                }.getOrDefault(pkg).ifBlank { pkg }

                results.add(
                    SideloadAppEntry(
                        packageName = pkg,
                        appLabel = label,
                        installerPackage = installer
                    )
                )
            }
            results.sortBy { it.appLabel.lowercase() }
            results
        }

    private fun resolveInstallerPackage(pm: PackageManager, packageName: String): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
        }.getOrNull()
    }

    fun buildAppDetailsIntent(packageName: String): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
