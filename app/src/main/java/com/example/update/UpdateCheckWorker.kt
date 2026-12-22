package com.example.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.AegisApplication
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Lightweight periodic background worker that checks the GitHub release channel every 12 hours
 * when connected to the internet and posts a single notification per new version tag with a
 * "Download now" action backed by the system DownloadManager.
 */
class UpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val app = applicationContext as? AegisApplication
            val prefsRepo = app?.preferencesRepository ?: UserPreferencesRepository(applicationContext)
            val updateManager = app?.appUpdateManager ?: AppUpdateManager(applicationContext)

            val prefs = runCatching { prefsRepo.preferencesFlow.first() }.getOrNull()
            val lastNotified = prefs?.lastNotifiedUpdateVersion.orEmpty()
            val isVi = (prefs?.language ?: AppLanguage.VI) == AppLanguage.VI

            when (
                val check = updateManager.checkLatestRelease(
                    repoInput = AppUpdateManager.DEFAULT_UPDATE_REPO,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE
                )
            ) {
                is ReleaseCheckResult.Available -> {
                    val release = check.release
                    if (shouldNotifyForRelease(release.tagName, release.versionName, lastNotified)) {
                        val posted = postUpdateNotification(
                            context = applicationContext,
                            release = release,
                            isVi = isVi
                        )
                        if (posted) {
                            runCatching {
                                prefsRepo.setLastNotifiedUpdateVersion(
                                    release.tagName.trim().ifBlank { release.versionName.trim() }
                                )
                            }
                        }
                    }
                    Result.success()
                }
                is ReleaseCheckResult.UpToDate,
                is ReleaseCheckResult.NoReleaseFound,
                is ReleaseCheckResult.NoApkAssetInReleases,
                is ReleaseCheckResult.RepositoryNotFound -> Result.success()
                is ReleaseCheckResult.Failure -> {
                    if (runAttemptCount < 2) Result.retry() else Result.success()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Periodic update check failed", t)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    private fun postUpdateNotification(
        context: Context,
        release: AppReleaseInfo,
        isVi: Boolean
    ): Boolean {
        if (!canPostNotifications(context)) return false
        return runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    if (isVi) "Cập nhật ứng dụng" else "App Updates",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = if (isVi) {
                        "Thông báo khi có phiên bản LDP VPN mới"
                    } else {
                        "Alerts when a new LDP VPN release is available"
                    }
                    setShowBadge(true)
                }
                nm.createNotificationChannel(channel)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_ABOUT, true)
            }
            val openPending = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val downloadIntent = Intent(context, UpdateDownloadActionReceiver::class.java).apply {
                action = UpdateDownloadActionReceiver.ACTION_DOWNLOAD_UPDATE
                putExtra(UpdateDownloadActionReceiver.EXTRA_TAG_NAME, release.tagName)
                putExtra(UpdateDownloadActionReceiver.EXTRA_VERSION_NAME, release.versionName)
                putExtra(UpdateDownloadActionReceiver.EXTRA_RELEASE_NAME, release.releaseName)
                putExtra(UpdateDownloadActionReceiver.EXTRA_APK_NAME, release.apkName)
                putExtra(UpdateDownloadActionReceiver.EXTRA_APK_DOWNLOAD_URL, release.apkDownloadUrl)
                putExtra(UpdateDownloadActionReceiver.EXTRA_APK_SIZE_BYTES, release.apkSizeBytes)
            }
            val downloadPending = PendingIntent.getBroadcast(
                context,
                NOTIFICATION_ID + 1,
                downloadIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val versionLabel = release.tagName.trim().ifBlank { "v${release.versionName}" }
            val title = if (isVi) {
                "Có bản cập nhật mới: $versionLabel"
            } else {
                "New update available: $versionLabel"
            }
            val body = if (isVi) {
                "Chạm để xem chi tiết hoặc bấm Tải ngay để tải nền."
            } else {
                "Tap for details or press Download now to fetch in background."
            }
            val actionLabel = if (isVi) "Tải ngay" else "Download now"

            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(0, actionLabel, downloadPending)
                .build()

            nm.notify(NOTIFICATION_ID, notification)
            true
        }.getOrElse { err ->
            Log.w(TAG, "Unable to post update notification", err)
            false
        }
    }

    companion object {
        private const val TAG = "UpdateCheckWorker"
        const val UNIQUE_WORK_NAME = "velo_periodic_update_check"
        const val NOTIFICATION_CHANNEL_ID = "velo_app_updates"
        const val NOTIFICATION_ID = 2042
        const val EXTRA_OPEN_ABOUT = "extra_open_about_update"
        private const val REPEAT_INTERVAL_HOURS = 12L
        private const val FLEX_INTERVAL_HOURS = 1L

        fun schedule(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
                    REPEAT_INTERVAL_HOURS,
                    TimeUnit.HOURS,
                    FLEX_INTERVAL_HOURS,
                    TimeUnit.HOURS
                )
                    .setConstraints(constraints)
                    .build()

                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }.onFailure { err ->
                Log.w(TAG, "Unable to schedule periodic update check", err)
            }
        }

        fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        fun shouldNotifyForRelease(
            remoteTag: String,
            remoteVersion: String,
            lastNotified: String
        ): Boolean {
            val candidate = remoteTag.trim().ifBlank { remoteVersion.trim() }
            if (candidate.isBlank()) return false
            val saved = lastNotified.trim()
            if (saved.isBlank()) return true
            if (saved.equals(candidate, ignoreCase = true)) return false
            val normalizedCandidate = AppUpdateManager.stripVersionPrefix(candidate)
            val normalizedSaved = AppUpdateManager.stripVersionPrefix(saved)
            if (normalizedCandidate.isNotBlank() && normalizedCandidate == normalizedSaved) {
                return false
            }
            return true
        }
    }
}
