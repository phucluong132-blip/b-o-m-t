package com.example.vpn

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.AegisApplication
import com.example.location.MockLocationService
import com.example.location.MockMovementMode
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Lightweight periodic watchdog (15 min) that gently restores VPN or Offline Mock Location
 * if the OS killed the background service process while the user still intended it to be active.
 * Keeps zero idle wakeups/threads when nothing is marked active.
 */
class ServiceRecoveryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AegisApplication ?: return Result.success()
        return runCatching {
            val prefs = app.preferencesRepository.preferencesFlow.first()

            val needsVpnRestore = (prefs.vpnDesiredActive && prefs.autoReconnectEnabled) ||
                (prefs.gameNetworkFirewallEnabled && prefs.gameBoosterPackage.isNotBlank())
            if (needsVpnRestore && !app.isAnyTunnelCurrentlyRunning()) {
                Log.i(TAG, "Watchdog restoring desired VPN tunnel")
                app.restoreDesiredVpnIfNeeded()
            }

            if (prefs.mockLocationDesiredActive && !MockLocationService.state.value.isRunning) {
                val lat = prefs.mockLocationLat.toDoubleOrNull()
                val lng = prefs.mockLocationLng.toDoubleOrNull()
                if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                    Log.i(TAG, "Watchdog restoring desired MockLocationService")
                    MockLocationService.start(
                        context = app,
                        latitude = lat,
                        longitude = lng,
                        movementMode = MockMovementMode.fromName(prefs.mockLocationMode),
                        accuracyMeters = prefs.mockLocationAccuracy,
                        intervalSeconds = prefs.mockLocationInterval,
                        showJoystick = false
                    )
                }
            }
            Result.success()
        }.getOrElse { err ->
            Log.w(TAG, "ServiceRecoveryWorker warning", err)
            Result.success()
        }
    }

    companion object {
        private const val TAG = "ServiceRecoveryWorker"
        private const val UNIQUE_WORK_NAME = "velo_service_recovery_watchdog"

        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<ServiceRecoveryWorker>(
                    15, TimeUnit.MINUTES,
                    5, TimeUnit.MINUTES
                ).build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }.onFailure { err ->
                Log.w(TAG, "Unable to schedule ServiceRecoveryWorker", err)
            }
        }
    }
}
