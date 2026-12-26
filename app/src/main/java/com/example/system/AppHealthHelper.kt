package com.example.system

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.provider.Settings
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class AppHealthSnapshot(
    val filesDirBytes: Long,
    val cacheDirBytes: Long,
    val blocklistDiskBytes: Long,
    val jvmUsedMb: Int,
    val nativeHeapMb: Int,
    val dnsCacheEntries: Int,
    val networkCallbackActive: Boolean,
    val wireGuardVersion: String,
    val apkCertSha256: String
)

/**
 * Reads honest local storage, RAM heap, reduced-motion preference, Lockdown VPN detection,
 * and installed APK signing certificate SHA-256 (zero network calls, zero extra permissions).
 */
object AppHealthHelper {

    const val WIREGUARD_LIB_VERSION = "1.0.20250531"

    fun captureSnapshot(
        context: Context,
        blocklistDiskBytes: Long,
        dnsCacheEntries: Int,
        networkCallbackActive: Boolean
    ): AppHealthSnapshot {
        val filesBytes = computeDirSize(context.filesDir)
        val cacheBytes = computeDirSize(context.cacheDir)
        val rt = Runtime.getRuntime()
        val jvmUsed = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).toInt().coerceAtLeast(1)
        val nativeMb = (Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)).toInt().coerceAtLeast(0)
        return AppHealthSnapshot(
            filesDirBytes = filesBytes,
            cacheDirBytes = cacheBytes,
            blocklistDiskBytes = blocklistDiskBytes,
            jvmUsedMb = jvmUsed,
            nativeHeapMb = nativeMb,
            dnsCacheEntries = dnsCacheEntries,
            networkCallbackActive = networkCallbackActive,
            wireGuardVersion = WIREGUARD_LIB_VERSION,
            apkCertSha256 = readInstalledApkSha256(context)
        )
    }

    fun computeDirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    fun isReducedMotionEnabled(context: Context): Boolean = runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f
    }.getOrDefault(false)

    /**
     * Best-effort check for Always-On VPN Lockdown mode (no extra permissions, wrapped in try/catch).
     * When enabled, Android blocks even apps in addDisallowedApplication() when VPN is down or bypassed.
     */
    fun isLockdownVpnEnabled(context: Context): Boolean = runCatching {
        val valInt = Settings.Secure.getInt(context.contentResolver, "always_on_vpn_lockdown", 0)
        valInt == 1
    }.getOrDefault(false)

    fun readInstalledApkSha256(context: Context): String = runCatching {
        val pm = context.packageManager
        val pkgName = context.packageName
        val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
            val si = pkgInfo.signingInfo ?: return@runCatching "Không đọc được"
            val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            sigs?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val pkgInfo = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        } ?: return@runCatching "Không đọc được"

        val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrDefault("Không đọc được")

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
