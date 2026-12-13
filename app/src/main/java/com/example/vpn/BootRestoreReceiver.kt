package com.example.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.AegisApplication

class BootRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == ACTION_RESTORE_VPN
        ) {
            val pendingResult = goAsync()
            val app = context.applicationContext as? AegisApplication
            if (app == null) {
                pendingResult.finish()
                return
            }
            app.restoreDesiredVpnAsync {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_RESTORE_VPN = "com.example.vpn.ACTION_RESTORE_VPN"
    }
}
