package com.example.update

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.AegisApplication
import com.example.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles the "Download now" action button from the periodic update notification.
 * Delegates the actual download to Android's system DownloadManager so it continues
 * uninterrupted even when the app is closed or evicted from memory.
 */
class UpdateDownloadActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_DOWNLOAD_UPDATE) return

        val appContext = context.applicationContext
        runCatching {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(UpdateCheckWorker.NOTIFICATION_ID)
        }

        val tagName = intent.getStringExtra(EXTRA_TAG_NAME).orEmpty().trim()
        val versionName = intent.getStringExtra(EXTRA_VERSION_NAME).orEmpty().trim()
            .ifBlank { AppUpdateManager.stripVersionPrefix(tagName) }
        val releaseName = intent.getStringExtra(EXTRA_RELEASE_NAME).orEmpty().ifBlank { tagName }
        val apkName = intent.getStringExtra(EXTRA_APK_NAME).orEmpty()
        val apkUrl = intent.getStringExtra(EXTRA_APK_DOWNLOAD_URL).orEmpty().trim()
        val apkSize = intent.getLongExtra(EXTRA_APK_SIZE_BYTES, 0L).coerceAtLeast(0L)

        if (tagName.isBlank() && apkUrl.isBlank()) return

        val release = AppReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            releaseName = releaseName,
            releaseNotes = "",
            apkName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize
        )

        val app = appContext as? AegisApplication
        val updateManager = app?.appUpdateManager ?: AppUpdateManager(appContext)
        val result = updateManager.startUpdateDownload(release)

        if (result is UpdateDownloadStartResult.Enqueued) {
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val prefsRepo = app?.preferencesRepository ?: UserPreferencesRepository(appContext)
                    prefsRepo.setActiveUpdateDownload(
                        downloadId = result.downloadId,
                        tagName = release.tagName,
                        fileName = result.fileName
                    )
                } catch (t: Throwable) {
                    Log.w(TAG, "Unable to persist enqueued download id", t)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        private const val TAG = "UpdateDownloadReceiver"
        const val ACTION_DOWNLOAD_UPDATE = "com.example.update.ACTION_DOWNLOAD_UPDATE"
        const val EXTRA_TAG_NAME = "extra_tag_name"
        const val EXTRA_VERSION_NAME = "extra_version_name"
        const val EXTRA_RELEASE_NAME = "extra_release_name"
        const val EXTRA_APK_NAME = "extra_apk_name"
        const val EXTRA_APK_DOWNLOAD_URL = "extra_apk_download_url"
        const val EXTRA_APK_SIZE_BYTES = "extra_apk_size_bytes"
    }
}
