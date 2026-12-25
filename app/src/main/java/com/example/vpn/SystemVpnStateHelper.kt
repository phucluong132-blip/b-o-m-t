package com.example.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings

/**
 * Checks the REAL Android system network stack for an active VPN interface (TRANSPORT_VPN),
 * compatible with Android 5.0 (API 21) through Android 16 (API 36), plus safe settings shortcuts.
 */
object SystemVpnStateHelper {

    fun isSystemVpnActive(context: Context): Boolean {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork
                if (active != null && cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
                    return@runCatching true
                }
            }
            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            networks.any { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
    }

    fun openSystemVpnSettings(context: Context): Boolean {
        val intents = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            intents.add(Intent(Settings.ACTION_VPN_SETTINGS))
        }
        intents.add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        intents.add(Intent(Settings.ACTION_SETTINGS))
        return launchWithFallback(context, *intents.toTypedArray())
    }

    fun openDndSettings(context: Context): Boolean {
        val intents = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            intents.add(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
        intents.add(Intent(Settings.ACTION_SOUND_SETTINGS))
        intents.add(Intent(Settings.ACTION_SETTINGS))
        return launchWithFallback(context, *intents.toTypedArray())
    }

    private fun launchWithFallback(context: Context, vararg intents: Intent): Boolean {
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }
}
