package com.example.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.AegisApplication

class BootRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == ACTION_RESUME_QUICK_PAUSE) {
            val pendingResult = goAsync()
            val app = context.applicationContext as? AegisApplication
            if (app == null) {
                pendingResult.finish()
                return
            }
            app.resumeQuickPauseAsync {
                pendingResult.finish()
            }
            return
        }

        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == ACTION_QUICKBOOT_POWERON ||
            action == ACTION_HTC_QUICKBOOT_POWERON ||
            action == ACTION_RESTORE_VPN
        ) {
            val pendingResult = goAsync()
            val app = context.applicationContext as? AegisApplication
            if (app == null) {
                pendingResult.finish()
                return
            }
            if (action == ACTION_RESTORE_VPN) {
                ServiceRecoveryWorker.schedule(context)
                app.restoreDesiredVpnAsync {
                    app.restoreDesiredMockLocationAsync {
                        pendingResult.finish()
                    }
                }
            } else {
                app.restoreOnBootIfEnabledAsync {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_RESTORE_VPN = "com.example.vpn.ACTION_RESTORE_VPN"
        const val ACTION_RESUME_QUICK_PAUSE = "com.example.vpn.ACTION_RESUME_QUICK_PAUSE"
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val ACTION_HTC_QUICKBOOT_POWERON = "com.htc.intent.action.QUICKBOOT_POWERON"
    }
}
