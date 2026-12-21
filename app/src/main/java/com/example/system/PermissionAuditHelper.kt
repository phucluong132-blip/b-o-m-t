package com.example.system

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SensitiveAppEntry(
    val packageName: String,
    val appLabel: String,
    val permissions: List<String>
)

/**
 * Background scanner listing user-installed (non-system) apps granted sensitive permissions:
 * fine location, microphone, or camera. Does not retain Drawable icons to minimize RAM on 4GB devices.
 */
object PermissionAuditHelper {
    val TRACKED_PERMISSIONS = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.CAMERA
    )

    suspend fun scanUserInstalledApps(context: Context): List<SensitiveAppEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val selfPkg = context.packageName
                val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getInstalledPackages(
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
                }

                val results = ArrayList<SensitiveAppEntry>(24)
                for (pkgInfo in packages) {
                    val pkg = pkgInfo.packageName
                    if (pkg.isNullOrEmpty() || pkg == selfPkg) continue
                    val appInfo = pkgInfo.applicationInfo ?: continue
                    val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                    if (isSystem) continue

                    val reqPerms = pkgInfo.requestedPermissions ?: continue
                    val reqFlags = pkgInfo.requestedPermissionsFlags ?: continue
                    val granted = ArrayList<String>(3)
                    val limit = minOf(reqPerms.size, reqFlags.size)
                    for (i in 0 until limit) {
                        val perm = reqPerms[i] ?: continue
                        val isGranted = (reqFlags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                        if (isGranted && perm in TRACKED_PERMISSIONS) {
                            granted.add(perm)
                        }
                    }
                    if (granted.isEmpty()) continue
                    val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: pkg
                    results.add(
                        SensitiveAppEntry(
                            packageName = pkg,
                            appLabel = label,
                            permissions = granted
                        )
                    )
                }
                results.sortedWith(
                    compareByDescending<SensitiveAppEntry> { it.permissions.size }
                        .thenBy { it.appLabel.lowercase() }
                )
            }.getOrDefault(emptyList())
        }

    fun buildAppDetailsIntent(packageName: String): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
