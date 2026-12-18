package com.example.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.system.OsConstants
import android.util.LruCache
import java.net.InetAddress
import java.net.InetSocketAddress

data class AppAttribution(
    val packageName: String,
    val appLabel: String
)

object AppAttributionHelper {
    private val labelCache = LruCache<String, String>(80)

    fun clearCache() {
        synchronized(labelCache) {
            labelCache.evictAll()
        }
    }

    fun resolveForDnsPacket(
        context: Context,
        parsed: ParsedDnsUdpPacket
    ): AppAttribution {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uidResult = resolveViaConnectivityManager(context, parsed)
            if (uidResult != null) return uidResult
        }
        return inferFromInstalledAppByDomain(context, parsed.queryDomain)
            ?: AppAttribution("", "")
    }

    private fun resolveViaConnectivityManager(
        context: Context,
        parsed: ParsedDnsUdpPacket
    ): AppAttribution? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return null
            val local = InetSocketAddress(InetAddress.getByAddress(parsed.sourceIp), parsed.sourcePort)
            val remote = InetSocketAddress(InetAddress.getByAddress(parsed.destIp), parsed.destPort)
            val uid = cm.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
            if (uid == Process.INVALID_UID || uid <= 0) return null

            val pm = context.packageManager
            val packages = pm.getPackagesForUid(uid) ?: return null
            val pkg = packages.firstOrNull { it != context.packageName } ?: return null
            val label = resolveAppLabel(pm, pkg)
            AppAttribution(pkg, label)
        }.getOrNull()
    }

    fun inferFromInstalledAppByDomain(context: Context, domain: String): AppAttribution? {
        val lower = domain.lowercase()
        val pm = context.packageManager
        val candidates = when {
            lower.contains("tiktok") || lower.contains("pangolin") || lower.contains("pangle") ->
                listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
            lower.contains("facebook") || lower.contains("fbcdn") ->
                listOf("com.facebook.katana", "com.facebook.orca", "com.facebook.lite")
            lower.contains("instagram") ->
                listOf("com.instagram.android")
            lower.contains("youtube") ->
                listOf("com.google.android.youtube")
            lower.contains("zalo") || lower.contains("zadn.vn") || lower.contains("adtima") ->
                listOf("com.zing.zalo")
            lower.contains("shopee") ->
                listOf("com.shopee.vn")
            lower.contains("lazada") ->
                listOf("com.lazada.android")
            lower.contains("xiaomi") || lower.contains("miui") ->
                listOf("com.miui.securitycenter", "com.mi.android.globalpersonalassistant")
            lower.contains("snapchat") ->
                listOf("com.snapchat.android")
            lower.contains("twitter") ->
                listOf("com.twitter.android")
            else -> emptyList()
        }

        for (pkg in candidates) {
            if (isPackageInstalled(pm, pkg)) {
                return AppAttribution(pkg, resolveAppLabel(pm, pkg))
            }
        }

        val fallbackBrowser = listOf("com.android.chrome", "org.mozilla.firefox", "com.brave.browser")
        for (pkg in fallbackBrowser) {
            if (isPackageInstalled(pm, pkg)) {
                return AppAttribution(pkg, resolveAppLabel(pm, pkg))
            }
        }
        return null
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun resolveAppLabel(pm: PackageManager, packageName: String): String {
        synchronized(labelCache) {
            labelCache.get(packageName)?.let { return it }
        }
        val resolved = runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString().ifBlank { packageName }
        }.getOrDefault(packageName)
        synchronized(labelCache) {
            labelCache.put(packageName, resolved)
        }
        return resolved
    }
}
