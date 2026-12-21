package com.example.system

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings
import com.example.data.preferences.DnsProvider

data class PrivateDnsStatusSnapshot(
    val systemPrivateDnsActive: Boolean = false,
    val systemPrivateDnsHost: String = "",
    val appDohActive: Boolean = false,
    val appDohProviderLabel: String = ""
) {
    val isEncrypted: Boolean
        get() = systemPrivateDnsActive || appDohActive
}

/**
 * Checks whether system Private DNS (DoT) or Velo VPN encrypted DoH is currently protecting DNS queries.
 */
object PrivateDnsAuditHelper {
    fun evaluateStatus(
        context: Context,
        activeProvider: DnsProvider,
        isVpnConnected: Boolean
    ): PrivateDnsStatusSnapshot {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val linkProps = runCatching {
            cm?.activeNetwork?.let { cm.getLinkProperties(it) }
        }.getOrNull()

        val sysActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProps?.isPrivateDnsActive == true
        } else {
            false
        }
        val sysHost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProps?.privateDnsServerName.orEmpty().trim()
        } else {
            ""
        }

        val appDohOn = isVpnConnected && activeProvider != DnsProvider.DEFAULT
        return PrivateDnsStatusSnapshot(
            systemPrivateDnsActive = sysActive,
            systemPrivateDnsHost = sysHost,
            appDohActive = appDohOn,
            appDohProviderLabel = activeProvider.label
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
