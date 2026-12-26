package com.example.system

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.provider.Settings

data class PrivateDnsStatusSnapshot(
    val isSupported: Boolean = false,
    val systemPrivateDnsActive: Boolean = false,
    val systemPrivateDnsHost: String = ""
) {
    val isStrictMode: Boolean get() = systemPrivateDnsActive && systemPrivateDnsHost.isNotBlank()
    val isAutoMode: Boolean get() = systemPrivateDnsActive && systemPrivateDnsHost.isBlank()
}

/**
 * Safely checks Android 9+ (API 28+) Private DNS status on the underlying non-VPN network
 * so we can warn the user when system Private DNS may bypass or conflict with local DNS filtering.
 */
object PrivateDnsAuditHelper {
    fun evaluateStatus(
        context: Context,
        underlyingNetwork: Network? = null
    ): PrivateDnsStatusSnapshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return PrivateDnsStatusSnapshot(isSupported = false)
        }
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val targetNetwork = underlyingNetwork ?: cm?.activeNetwork
        val linkProps = runCatching {
            targetNetwork?.let { cm?.getLinkProperties(it) }
        }.getOrNull()

        return PrivateDnsStatusSnapshot(
            isSupported = true,
            systemPrivateDnsActive = linkProps?.isPrivateDnsActive == true,
            systemPrivateDnsHost = linkProps?.privateDnsServerName.orEmpty().trim()
        )
    }

    fun openNetworkSettings(context: Context) {
        val primary = buildNetworkSettingsIntent()
        if (runCatching { context.startActivity(primary) }.isFailure) {
            runCatching { context.startActivity(buildFallbackSettingsIntent()) }
        }
    }

    fun openVpnSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Intent(Settings.ACTION_VPN_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            buildNetworkSettingsIntent()
        }
        if (runCatching { context.startActivity(intent) }.isFailure) {
            runCatching { context.startActivity(buildFallbackSettingsIntent()) }
        }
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
