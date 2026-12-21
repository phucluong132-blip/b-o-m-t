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
                val hasFine = androidx.core.content.ContextCompat.checkSelfPermission(
                    app,
                    android.Manifest.permission.ACCESS_FINE_LOCATION
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val hasCoarse = androidx.core.content.ContextCompat.checkSelfPermission(
                    app,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (hasFine || hasCoarse) {
                    val lat = prefs.mockLocationLat.replace('\u2212', '-').replace('\u2013', '-').trim().replace(',', '.').toDoubleOrNull()
                    val lng = prefs.mockLocationLng.replace('\u2212', '-').replace('\u2013', '-').trim().replace(',', '.').toDoubleOrNull()
                    if (lat != null && lng != null && lat.isFinite() && lng.isFinite() &&
                        lat in -90.0..90.0 && lng in -180.0..180.0
                    ) {
                        Log.i(TAG, "Watchdog restoring desired MockLocationService")
                        MockLocationService.start(
                            context = app,
                            latitude = lat,
                            longitude = lng,
                            mode = prefs.mockLocationMode,
                            intervalSeconds = prefs.mockJumpIntervalSeconds,
                            radiusMeters = prefs.mockJumpRadiusMeters,
                            shuffleSavedList = prefs.mockShuffleSavedList,
                            favorites = prefs.mockLocationFavorites
                        )
                    }
                } else {
                    Log.w(TAG, "Skipping MockLocationService restore: location permission missing")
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
