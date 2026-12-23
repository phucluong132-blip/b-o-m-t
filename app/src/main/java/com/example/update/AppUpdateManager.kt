package com.example.update

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val buildCode: Int?,
    val releaseName: String,
    val releaseNotes: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed interface ReleaseCheckResult {
    data class Available(val release: AppReleaseInfo) : ReleaseCheckResult
    data class UpToDate(val currentLabel: String) : ReleaseCheckResult
    data class Failure(val reason: String, val fallbackUrl: String) : ReleaseCheckResult
}

sealed interface InstallLaunchResult {
    data object LaunchedInstaller : InstallLaunchResult
    data object OpenedUnknownSourcesSettings : InstallLaunchResult
    data class Error(val message: String) : InstallLaunchResult
}

/**
 * Lightweight GitHub Releases update checker & FileProvider APK installer helper.
 * - Compares build code extracted from tag_name (`vX.Y.Z-b<build>`) or APK filename against VERSION_CODE.
 * - Prioritizes `-signed.apk` assets.
 * - Uses FileProvider + FLAG_GRANT_READ_URI_PERMISSION (safe on Android 7.0+).
 * - Checks canRequestPackageInstalls() ONLY on API 26+.
 * - Intentionally does NOT declare REQUEST_INSTALL_PACKAGES (Google Play Creator Program compliance)
 *   and always provides a direct GitHub Releases browser fallback.
 */
class AppUpdateManager(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkLatestRelease(
        repoSlug: String = DEFAULT_UPDATE_REPO,
        currentVersionCode: Int,
        currentVersionName: String
    ): ReleaseCheckResult = withContext(Dispatchers.IO) {
        val fallbackUrl = "https://github.com/$repoSlug/releases"
        try {
            val apiUrl = "https://api.github.com/repos/$repoSlug/releases?per_page=10"
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LDPVPN-Android/$currentVersionName")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = if (resp.code == 403 || resp.code == 429) {
                        "GitHub tạm giới hạn lượt kiểm tra (HTTP ${resp.code}). Vui lòng mở trang phát hành."
                    } else {
                        "Không kiểm tra được bản cập nhật (HTTP ${resp.code})."
                    }
                    return@withContext ReleaseCheckResult.Failure(msg, fallbackUrl)
                }
                val body = resp.body?.string().orEmpty()
                val latest = parseBestReleaseFromJsonArray(body)
                    ?: return@withContext ReleaseCheckResult.Failure(
                        "Chưa tìm thấy bản APK hợp lệ trên GitHub Releases.",
                        fallbackUrl
                    )

                val isNewer = isReleaseNewer(
                    release = latest,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName
                )
                if (isNewer) {
                    ReleaseCheckResult.Available(latest)
                } else {
                    ReleaseCheckResult.UpToDate("$currentVersionName (b$currentVersionCode)")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ReleaseCheckResult.Failure(
                "Lỗi mạng khi kiểm tra cập nhật: ${t.localizedMessage ?: "Không có kết nối"}",
                fallbackUrl
            )
        }
    }

    fun openReleasesPage(url: String = "https://github.com/$DEFAULT_UPDATE_REPO/releases"): Result<Unit> {
        return runCatching {
            val safeUrl = if (url.startsWith("https://", ignoreCase = true)) {
                url
            } else {
                "https://github.com/$DEFAULT_UPDATE_REPO/releases"
            }
            val intent = Intent(Intent.ACTION_VIEW, safeUrl.toUri()).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun enqueueApkDownload(release: AppReleaseInfo): Result<Pair<Long, String>> {
        val url = release.apkDownloadUrl.trim()
        if (!url.startsWith("https://", ignoreCase = true) || !url.substringBefore('?').endsWith(".apk", true)) {
            return Result.failure(IllegalArgumentException("Liên kết APK không hợp lệ."))
        }
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return Result.failure(IllegalStateException("Trình tải hệ thống không khả dụng."))

        val fileName = sanitizeApkFileName(release.apkName.ifBlank { "LDPVPN-${release.tagName}.apk" })
        return runCatching {
            val req = DownloadManager.Request(url.toUri()).apply {
                setTitle("LDP VPN ${release.tagName}")
                setDescription(fileName)
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedNetworkTypes(
                    DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE
                )
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            val id = dm.enqueue(req)
            id to fileName
        }
    }

    /**
     * Launches the system package installer for a downloaded APK using FileProvider
     * with FLAG_GRANT_READ_URI_PERMISSION (safe Android 7.0+).
     */
    fun launchApkInstaller(apkFile: File): InstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return InstallLaunchResult.Error("Không tìm thấy tệp APK đã tải. Hãy tải thủ công từ GitHub.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val allowed = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            if (!allowed) {
                val opened = runCatching {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        "package:${context.packageName}".toUri()
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(settingsIntent)
                }.isSuccess
                return if (opened) {
                    InstallLaunchResult.OpenedUnknownSourcesSettings
                } else {
                    InstallLaunchResult.Error(
                        "Thiết bị chưa cho phép cài ứng dụng không rõ nguồn. Hãy cấp quyền hoặc tải thủ công trên GitHub."
                    )
                }
            }
        }

        return try {
            val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            } else {
                Uri.fromFile(apkFile)
            }
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LaunchedInstaller
        } catch (_: SecurityException) {
            InstallLaunchResult.Error(
                "Không có quyền mở trình cài đặt (hoặc thiếu quyền nguồn không xác định). Hãy mở trang tải thủ công trên GitHub."
            )
        } catch (_: ActivityNotFoundException) {
            InstallLaunchResult.Error(
                "Thiết bị không có trình cài đặt APK mặc định. Hãy mở trang tải thủ công trên GitHub."
            )
        } catch (t: Throwable) {
            InstallLaunchResult.Error(
                "Không thể cài APK (${t.localizedMessage ?: "lỗi không xác định"}). Nếu khác chữ ký (signature mismatch), hãy gỡ bản cũ trước hoặc tải thủ công trên GitHub."
            )
        }
    }

    companion object {
        const val DEFAULT_UPDATE_REPO = "phucluong132-blip/b-o-m-t"
        const val RELEASES_URL = "https://github.com/$DEFAULT_UPDATE_REPO/releases"
        private val BUILD_CODE_REGEX = Regex("-b(\\d+)", RegexOption.IGNORE_CASE)

        fun extractBuildCode(tagName: String, apkName: String = ""): Int? {
            BUILD_CODE_REGEX.find(tagName)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            BUILD_CODE_REGEX.find(apkName)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            return null
        }

        fun stripVersionPrefix(raw: String): String {
            return raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore("-b")
                .substringBefore("-B")
                .trim()
        }

        fun isReleaseNewer(
            release: AppReleaseInfo,
            currentVersionCode: Int,
            currentVersionName: String
        ): Boolean {
            if (release.buildCode != null) {
                return release.buildCode > currentVersionCode
            }
            return compareVersionSegments(release.versionName, currentVersionName) > 0
        }

        private fun compareVersionSegments(a: String, b: String): Int {
            val pa = a.split('.').mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
            val pb = b.split('.').mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
            val maxLen = maxOf(pa.size, pb.size)
            for (i in 0 until maxLen) {
                val av = pa.getOrElse(i) { 0 }
                val bv = pb.getOrElse(i) { 0 }
                if (av != bv) return av.compareTo(bv)
            }
            return 0
        }

        fun parseBestReleaseFromJsonArray(jsonText: String): AppReleaseInfo? {
            val arr = org.json.JSONArray(jsonText)
            val candidates = mutableListOf<AppReleaseInfo>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                parseReleaseObject(obj)?.let { candidates.add(it) }
            }
            return candidates.maxWithOrNull { a, b ->
                when {
                    a.buildCode != null && b.buildCode != null -> a.buildCode.compareTo(b.buildCode)
                    else -> compareVersionSegments(a.versionName, b.versionName)
                }
            }
        }

        fun parseReleaseObject(obj: org.json.JSONObject): AppReleaseInfo? {
            val tag = obj.optString("tag_name").trim()
            if (tag.isBlank()) return null
            val assets = obj.optJSONArray("assets") ?: return null
            val htmlUrl = obj.optString("html_url").ifBlank { "$RELEASES_URL/tag/$tag" }

            var bestName = ""
            var bestUrl = ""
            var bestSize = 0L
            var foundSigned = false

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                val url = asset.optString("browser_download_url").trim()
                if (!name.endsWith(".apk", ignoreCase = true) || !url.startsWith("https://", ignoreCase = true)) {
                    continue
                }
                val isSigned = name.contains("-signed.apk", ignoreCase = true)
                if (bestUrl.isEmpty() || (isSigned && !foundSigned)) {
                    bestName = name
                    bestUrl = url
                    bestSize = asset.optLong("size", 0L)
                    foundSigned = isSigned
                }
            }
            if (bestUrl.isEmpty()) return null

            val buildCode = extractBuildCode(tag, bestName)
            return AppReleaseInfo(
                tagName = tag,
                versionName = stripVersionPrefix(tag),
                buildCode = buildCode,
                releaseName = obj.optString("name").ifBlank { tag },
                releaseNotes = obj.optString("body").trim(),
                apkName = bestName,
                apkDownloadUrl = bestUrl,
                apkSizeBytes = bestSize,
                htmlUrl = htmlUrl
            )
        }

        private fun sanitizeApkFileName(name: String): String {
            val clean = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            return if (clean.endsWith(".apk", ignoreCase = true)) clean else "$clean.apk"
        }
    }
}
