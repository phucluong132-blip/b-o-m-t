package com.example.system

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings

data class PrivateDnsStatusSnapshot(
    val isSupported: Boolean = false,
    val systemPrivateDnsActive: Boolean = false,
    val systemPrivateDnsHost: String = ""
)

/**
 * Safely checks Android 9+ (API 28+) Private DNS status so we can warn the user
 * when system Private DNS may bypass or conflict with local DNS filtering.
 */
object PrivateDnsAuditHelper {
    fun evaluateStatus(context: Context): PrivateDnsStatusSnapshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return PrivateDnsStatusSnapshot(isSupported = false)
        }
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val linkProps = runCatching {
            cm?.activeNetwork?.let { cm.getLinkProperties(it) }
        }.getOrNull()

        return PrivateDnsStatusSnapshot(
            isSupported = true,
            systemPrivateDnsActive = linkProps?.isPrivateDnsActive == true,
            systemPrivateDnsHost = linkProps?.privateDnsServerName.orEmpty().trim()
        )
    }

    fun buildNetworkSettingsIntent(): Intent {
        return Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildFallbackSettingsIntent(): Intent {
        return Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
