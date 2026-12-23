package com.example.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.AegisApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootRestoreReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != ACTION_QUICKBOOT &&
            action != ACTION_HTC_QUICKBOOT &&
            action != ACTION_RESTORE_VPN
        ) {
            return
        }
        val app = context.applicationContext as? AegisApplication ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = app.preferencesRepository.getSnapshot()
                if (prefs.desiredActive) {
                    app.startPreferredVpnMode()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_RESTORE_VPN = "com.example.vpn.ACTION_RESTORE_VPN"
        private const val ACTION_QUICKBOOT = "android.intent.action.QUICKBOOT_POWERON"
        private const val ACTION_HTC_QUICKBOOT = "com.htc.intent.action.QUICKBOOT_POWERON"
    }
}
