package com.example.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class UpdateReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long = 0L,
    val expectedSha256: String? = null,
    val publishedAt: String = ""
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: UpdateReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val checkedAtMs: Long, val latestVersionLabel: String) : UpdateCheckResult()
    data class Error(val messageVi: String) : UpdateCheckResult()
}

sealed class UpdateDownloadState {
    data object Idle : UpdateDownloadState()
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBps: Long,
        val progress: Float?
    ) : UpdateDownloadState()
    data object Verifying : UpdateDownloadState()
    data class ReadyToInstall(
        val apkFile: File,
        val versionCode: Int,
        val versionName: String,
        val signatureMatches: Boolean,
        val expectedSha256: String?
    ) : UpdateDownloadState()
    data class Error(val messageVi: String) : UpdateDownloadState()
}

sealed class ApkIntegrityCheck {
    data class Valid(val actualSha256: String) : ApkIntegrityCheck()
    data class Invalid(val reasonVi: String) : ApkIntegrityCheck()
}

/**
 * 100% In-App Updater for LDP VPN (ZERO browser redirects, ZERO WorkManager).
 * - Queries GitHub Releases API (`phucluong132-blip/b-o-m-t`), falling back to `apps.json`.
 * - Accepts ONLY direct `.apk` HTTPS URLs (rejects HTML `/releases/tag/...` pages).
 * - Streams APK via OkHttp into `cacheDir/updates/<name>.apk.tmp` with live progress & cancel.
 * - Verifies `PK\x03\x04` magic bytes, `Content-Length`, SHA-256 (when supplied), and APK signature
 *   against the currently installed app before launching system package installer via FileProvider.
 */
class AppUpdater(context: Context? = null) {

    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val activeCallRef = AtomicReference<Call?>(null)

    fun isAutoCheck24hEnabled(): Boolean =
        prefs?.getBoolean(KEY_AUTO_CHECK_24H, false) ?: false

    fun setAutoCheck24hEnabled(enabled: Boolean) {
        prefs?.edit { putBoolean(KEY_AUTO_CHECK_24H, enabled) }
    }

    fun getLastCheckedMs(): Long =
        prefs?.getLong(KEY_LAST_CHECKED_MS, 0L) ?: 0L

    fun shouldRunAutoCheckNow(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isAutoCheck24hEnabled()) return false
        val last = getLastCheckedMs()
        if (last <= 0L) return true
        return (nowMs - last) >= AUTO_CHECK_INTERVAL_MS
    }

    fun getCachedUpdateIfNewer(currentVersionCode: Int, currentVersionName: String): UpdateReleaseInfo? {
        val raw = prefs?.getString(KEY_CACHED_RELEASE_JSON, null) ?: return null
        val info = runCatching { decodeCachedRelease(JSONObject(raw)) }.getOrNull() ?: return null
        return info.takeIf { isNewerRelease(it, currentVersionCode, currentVersionName) }
    }

    private fun saveLastCheck(release: UpdateReleaseInfo?, nowMs: Long) {
        prefs?.edit {
            putLong(KEY_LAST_CHECKED_MS, nowMs)
            if (release != null) {
                putString(KEY_CACHED_RELEASE_JSON, encodeCachedRelease(release).toString())
            } else {
                remove(KEY_CACHED_RELEASE_JSON)
            }
        }
    }

    private fun saveDownloadedMetadata(versionCode: Int, fileName: String) {
        prefs?.edit {
            putInt(KEY_DOWNLOADED_VERSION_CODE, versionCode)
            putString(KEY_DOWNLOADED_APK_NAME, fileName)
        }
    }

    private fun clearDownloadedMetadata() {
        prefs?.edit {
            remove(KEY_DOWNLOADED_VERSION_CODE)
            remove(KEY_DOWNLOADED_APK_NAME)
        }
    }

    fun cancelActiveDownload() {
        runCatching { activeCallRef.getAndSet(null)?.cancel() }
    }

    fun cleanupStaleApks(context: Context, currentVersionCode: Int) {
        val dir = getUpdatesDir(context)
        if (!dir.exists()) return
        val downloadedCode = prefs?.getInt(KEY_DOWNLOADED_VERSION_CODE, 0) ?: 0
        val shouldDeleteAllApks = downloadedCode in 1..currentVersionCode
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".tmp", ignoreCase = true) ||
                (shouldDeleteAllApks && file.name.endsWith(".apk", ignoreCase = true))
            ) {
                runCatching { file.delete() }
            }
        }
        if (shouldDeleteAllApks) {
            clearDownloadedMetadata()
        }
    }

    suspend fun checkForUpdates(
        currentVersionCode: Int,
        currentVersionName: String,
        silentOnError: Boolean = false
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(14, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        try {
            val fromRelease = fetchFromGitHubLatestRelease(client)
            val candidate = if (fromRelease.isSuccess) {
                fromRelease.getOrThrow()
            } else {
                val fromAppsJson = fetchFromAppsJsonFallback(client)
                if (fromAppsJson.isSuccess) {
                    fromAppsJson.getOrThrow()
                } else {
                    val reason = fromRelease.exceptionOrNull()?.message
                        ?: fromAppsJson.exceptionOrNull()?.message
                        ?: "Không thể kết nối máy chủ cập nhật."
                    return@withContext UpdateCheckResult.Error(reason)
                }
            }

            val nowMs = System.currentTimeMillis()
            return@withContext if (isNewerRelease(candidate, currentVersionCode, currentVersionName)) {
                saveLastCheck(candidate, nowMs)
                UpdateCheckResult.UpdateAvailable(candidate)
            } else {
                saveLastCheck(null, nowMs)
                val label = if (candidate.versionCode > 0) {
                    "v${candidate.versionName} (b${candidate.versionCode})"
                } else {
                    candidate.tagName.ifBlank { "v${candidate.versionName}" }
                }
                UpdateCheckResult.UpToDate(checkedAtMs = nowMs, latestVersionLabel = label)
            }
        } finally {
            runCatching { client.connectionPool.evictAll() }
            runCatching { client.dispatcher.executorService.shutdown() }
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: UpdateReleaseInfo,
        onState: (UpdateDownloadState) -> Unit
    ): UpdateDownloadState = withContext(Dispatchers.IO) {
        val url = release.apkDownloadUrl?.trim()
        if (!isDirectApkUrl(url)) {
            val err = UpdateDownloadState.Error("Bản phát hành chưa có tệp cài đặt .apk trực tiếp hợp lệ.")
            onState(err)
            return@withContext err
        }

        val updatesDir = getUpdatesDir(context).apply { mkdirs() }
        val safeName = sanitizeApkFileName(
            release.apkFileName ?: url!!.substringAfterLast('/')
        )
        val tmpFile = File(updatesDir, "$safeName.tmp")
        val finalFile = File(updatesDir, safeName)

        // Remove stale temp file before starting a fresh stream
        runCatching { tmpFile.delete() }

        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        var call: Call? = null
        try {
            val req = Request.Builder()
                .url(url!!)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .header("User-Agent", "LDP-VPN-Android")
                .build()
            call = client.newCall(req)
            activeCallRef.set(call)

            onState(UpdateDownloadState.Downloading(0L, release.apkSizeBytes, 0L, 0f))

            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = when (resp.code) {
                        403, 429 -> "Máy chủ tải tạm giới hạn (HTTP ${resp.code}). Vui lòng thử lại sau."
                        404 -> "Không tìm thấy tệp APK trên máy chủ (HTTP 404)."
                        else -> "Lỗi tải APK (HTTP ${resp.code}). Vui lòng thử lại."
                    }
                    val err = UpdateDownloadState.Error(msg)
                    onState(err)
                    return@withContext err
                }

                val body = resp.body ?: run {
                    val err = UpdateDownloadState.Error("Phản hồi tải về rỗng.")
                    onState(err)
                    return@withContext err
                }

                val serverLength = body.contentLength()
                val expectedTotal = when {
                    serverLength > 0L -> serverLength
                    release.apkSizeBytes > 0L -> release.apkSizeBytes
                    else -> -1L
                }
                if (expectedTotal > MAX_APK_BYTES) {
                    val err = UpdateDownloadState.Error("Tệp APK vượt quá giới hạn an toàn cho phép.")
                    onState(err)
                    return@withContext err
                }

                val buf = ByteArray(16 * 1024)
                var downloaded = 0L
                val startElapsed = SystemClock.elapsedRealtime()
                var lastEmitElapsed = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n == 0) continue
                            downloaded += n
                            if (downloaded > MAX_APK_BYTES) {
                                throw IllegalStateException("Tệp tải về vượt quá giới hạn kích thước cho phép.")
                            }
                            output.write(buf, 0, n)

                            val nowElapsed = SystemClock.elapsedRealtime()
                            if (nowElapsed - lastEmitElapsed >= 120L || (expectedTotal > 0L && downloaded >= expectedTotal)) {
                                lastEmitElapsed = nowElapsed
                                val elapsedSec = ((nowElapsed - startElapsed).coerceAtLeast(1L)) / 1000.0
                                val speed = (downloaded / elapsedSec).toLong().coerceAtLeast(0L)
                                val prog = if (expectedTotal > 0L) {
                                    (downloaded.toFloat() / expectedTotal.toFloat()).coerceIn(0f, 1f)
                                } else null
                                onState(
                                    UpdateDownloadState.Downloading(
                                        downloadedBytes = downloaded,
                                        totalBytes = expectedTotal,
                                        speedBps = speed,
                                        progress = prog
                                    )
                                )
                            }
                        }
                        output.flush()
                    }
                }

                // Transition to integrity verification
                onState(UpdateDownloadState.Verifying)
                currentCoroutineContext().ensureActive()

                val integrity = verifyDownloadedFileIntegrity(
                    file = tmpFile,
                    expectedSizeBytes = if (serverLength > 0L) serverLength else 0L,
                    expectedSha256 = release.expectedSha256
                )
                if (integrity is ApkIntegrityCheck.Invalid) {
                    runCatching { tmpFile.delete() }
                    val err = UpdateDownloadState.Error(integrity.reasonVi)
                    onState(err)
                    return@withContext err
                }

                val verifiedSha = (integrity as ApkIntegrityCheck.Valid).actualSha256

                // Replace old cached APK atomically
                if (finalFile.exists()) {
                    runCatching { finalFile.delete() }
                }
                val moved = tmpFile.renameTo(finalFile)
                if (!moved) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    runCatching { tmpFile.delete() }
                }

                saveDownloadedMetadata(release.versionCode, finalFile.name)

                val signatureMatches = verifyApkSignatureMatchesInstalled(context, finalFile)
                val ready = UpdateDownloadState.ReadyToInstall(
                    apkFile = finalFile,
                    versionCode = release.versionCode,
                    versionName = release.versionName,
                    signatureMatches = signatureMatches,
                    expectedSha256 = release.expectedSha256 ?: verifiedSha
                )
                onState(ready)
                return@withContext ready
            }
        } catch (ce: CancellationException) {
            runCatching { tmpFile.delete() }
            val idle = UpdateDownloadState.Idle
            onState(idle)
            throw ce
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            val msg = if (call?.isCanceled() == true) {
                "Đã hủy tải bản cập nhật."
            } else {
                t.message?.takeIf { it.isNotBlank() && it.length < 160 }
                    ?: "Không thể tải bản cập nhật (${t.javaClass.simpleName})."
            }
            val result = if (call?.isCanceled() == true) {
                UpdateDownloadState.Idle
            } else {
                UpdateDownloadState.Error(msg)
            }
            onState(result)
            return@withContext result
        } finally {
            activeCallRef.compareAndSet(call, null)
            runCatching { client.connectionPool.evictAll() }
            runCatching { client.dispatcher.executorService.shutdown() }
        }
    }

    private fun fetchFromGitHubLatestRelease(client: OkHttpClient): Result<UpdateReleaseInfo> {
        return try {
            val req = Request.Builder()
                .url(RELEASES_LATEST_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LDP-VPN-Android")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = when (resp.code) {
                        403, 429 -> "GitHub tạm giới hạn lượt kiểm tra (HTTP ${resp.code}). Thử lại sau."
                        404 -> "Chưa có bản phát hành chính thức trên kho cập nhật."
                        else -> "Máy chủ cập nhật phản hồi HTTP ${resp.code}."
                    }
                    return Result.failure(IllegalStateException(msg))
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return Result.failure(IllegalStateException("Dữ liệu phát hành rỗng."))
                parseGitHubReleaseJson(body)
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("Không thể kiểm tra cập nhật (${t.javaClass.simpleName})."))
        }
    }

    private fun fetchFromAppsJsonFallback(client: OkHttpClient): Result<UpdateReleaseInfo> {
        return try {
            val req = Request.Builder()
                .url(APPS_JSON_FALLBACK_URL)
                .header("User-Agent", "LDP-VPN-Android")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException("Không tìm thấy apps.json (HTTP ${resp.code})."))
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return Result.failure(IllegalStateException("apps.json rỗng."))
                parseAppsJsonFallback(body)
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("Không thể đọc apps.json (${t.javaClass.simpleName})."))
        }
    }

    companion object {
        private const val PREFS_NAME = "ldp_updater"
        private const val KEY_AUTO_CHECK_24H = "auto_check_24h"
        private const val KEY_LAST_CHECKED_MS = "last_checked_ms"
        private const val KEY_CACHED_RELEASE_JSON = "cached_release_json"
        private const val KEY_DOWNLOADED_VERSION_CODE = "downloaded_version_code"
        private const val KEY_DOWNLOADED_APK_NAME = "downloaded_apk_name"

        const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val UPDATES_CACHE_DIR = "updates"
        const val FILE_PROVIDER_AUTHORITY_SUFFIX = ".fileprovider"
        const val MAX_APK_BYTES = 180L * 1024L * 1024L

        const val REPO_SLUG = "phucluong132-blip/b-o-m-t"
        const val RELEASES_PAGE_URL = "https://github.com/$REPO_SLUG/releases/latest"
        const val RELEASES_LATEST_URL = "https://api.github.com/repos/$REPO_SLUG/releases/latest"
        const val APPS_JSON_FALLBACK_URL = "https://raw.githubusercontent.com/$REPO_SLUG/main/apps.json"

        private val BUILD_NUMBER_REGEX = Regex("""(?:^|[^a-zA-Z0-9])b(\d{1,7})(?:[^a-zA-Z0-9]|$)""", RegexOption.IGNORE_CASE)
        private val VERSION_NAME_REGEX = Regex("""v?(\d+(?:\.\d+){1,3})""", RegexOption.IGNORE_CASE)
        private val SHA256_REGEX = Regex("""\b([a-fA-F0-9]{64})\b""")
        private val APK_ASSET_REGEX = Regex("""^LDP-VPN-v.*-b\d+-signed\.apk$""", RegexOption.IGNORE_CASE)
        private val APK_MAGIC_BYTES = byteArrayOf(0x50, 0x4B, 0x03, 0x04) // "PK\x03\x04"

        fun getUpdatesDir(context: Context): File = File(context.cacheDir, UPDATES_CACHE_DIR)

        fun fileProviderAuthority(packageName: String): String = "$packageName$FILE_PROVIDER_AUTHORITY_SUFFIX"

        fun sanitizeApkFileName(rawName: String): String {
            val cleaned = rawName.substringAfterLast('/')
                .substringBefore('?')
                .substringBefore('#')
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "ldp-vpn-update.apk" }
            return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
        }

        /**
         * Strictly accepts direct HTTPS `.apk` download URLs only; rejects HTML pages such as `/releases/tag/...`.
         */
        fun isDirectApkUrl(rawUrl: String?): Boolean {
            val trimmed = rawUrl?.trim() ?: return false
            if (!trimmed.startsWith("https://", ignoreCase = true)) return false
            val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
            if (withoutQuery.contains("/releases/tag/", ignoreCase = true)) return false
            return withoutQuery.endsWith(".apk", ignoreCase = true)
        }

        /**
         * Validates ZIP/APK magic header (`PK\x03\x04`) so HTML error pages are rejected immediately.
         */
        fun hasValidApkMagicHeader(header: ByteArray): Boolean {
            if (header.size < 4) return false
            return header[0] == APK_MAGIC_BYTES[0] &&
                header[1] == APK_MAGIC_BYTES[1] &&
                header[2] == APK_MAGIC_BYTES[2] &&
                header[3] == APK_MAGIC_BYTES[3]
        }

        fun computeFileSha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun verifyDownloadedFileIntegrity(
            file: File,
            expectedSizeBytes: Long,
            expectedSha256: String?
        ): ApkIntegrityCheck {
            if (!file.exists() || file.length() < 4L) {
                return ApkIntegrityCheck.Invalid("Tệp tải về bị trống hoặc hỏng.")
            }
            val header = ByteArray(4)
            val readCount = FileInputStream(file).use { it.read(header) }
            if (readCount < 4 || !hasValidApkMagicHeader(header)) {
                return ApkIntegrityCheck.Invalid("Tệp tải về không phải gói APK hợp lệ (có thể do trang lỗi HTML).")
            }
            if (expectedSizeBytes > 0L && file.length() != expectedSizeBytes) {
                return ApkIntegrityCheck.Invalid("Kích thước APK không khớp máy chủ (${file.length()}/${expectedSizeBytes} byte).")
            }
            val actualSha = computeFileSha256Hex(file)
            if (!expectedSha256.isNullOrBlank()) {
                if (!verifySha256Hex(actualSha, expectedSha256)) {
                    return ApkIntegrityCheck.Invalid("Mã kiểm tra SHA-256 không khớp — đã xóa tệp để đảm bảo an toàn.")
                }
            }
            return ApkIntegrityCheck.Valid(actualSha)
        }

        fun canInstallPackages(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            } else {
                true
            }
        }

        fun openUnknownAppSourcesSettings(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
            return runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        /**
         * Launches the system package installer strictly via a `content://` FileProvider URI
         * with `FLAG_GRANT_READ_URI_PERMISSION`. Never uses `file://` or browser URLs.
         */
        fun launchApkInstaller(context: Context, apkFile: File): Boolean {
            if (!apkFile.exists()) return false
            return runCatching {
                val apkUri = FileProvider.getUriForFile(
                    context,
                    fileProviderAuthority(context.packageName),
                    apkFile
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        /**
         * Compares signing certificate SHA-256 digest(s) of the downloaded APK against the installed app.
         * Returns true if matching, false if different (user must back up JSON and uninstall old build).
         */
        fun verifyApkSignatureMatchesInstalled(context: Context, apkFile: File): Boolean {
            return runCatching {
                val pm = context.packageManager
                val installedDigests = readSigningCertDigests(pm, context.packageName, apkPath = null)
                val archiveDigests = readSigningCertDigests(pm, packageName = null, apkPath = apkFile.absolutePath)
                if (installedDigests.isEmpty() || archiveDigests.isEmpty()) return@runCatching true
                installedDigests.any { installed ->
                    archiveDigests.any { candidate ->
                        MessageDigest.isEqual(
                            installed.toByteArray(Charsets.US_ASCII),
                            candidate.toByteArray(Charsets.US_ASCII)
                        )
                    }
                }
            }.getOrDefault(true)
        }

        private fun readSigningCertDigests(
            pm: PackageManager,
            packageName: String?,
            apkPath: String?
        ): Set<String> {
            val info: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val flag = PackageManager.GET_SIGNING_CERTIFICATES
                if (apkPath != null) {
                    pm.getPackageArchiveInfo(apkPath, flag)
                } else {
                    pm.getPackageInfo(packageName!!, flag)
                }
            } else {
                @Suppress("DEPRECATION")
                val flag = PackageManager.GET_SIGNATURES
                if (apkPath != null) {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkPath, flag)
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName!!, flag)
                }
            }
            if (info == null) return emptySet()

            val sigBytesList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = info.signingInfo ?: return emptySet()
                val signers = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                signers?.map { it.toByteArray() }.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.map { it.toByteArray() }.orEmpty()
            }

            return sigBytesList.map { bytes ->
                MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) }
            }.toSet()
        }

        fun extractVersionCode(tagName: String, assetName: String? = null, jsonVersionCode: Int = 0): Int {
            if (jsonVersionCode > 0) return jsonVersionCode
            assetName?.let { name ->
                BUILD_NUMBER_REGEX.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            }
            BUILD_NUMBER_REGEX.find(tagName)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            return 0
        }

        fun extractVersionName(tagName: String, assetName: String? = null, jsonVersionName: String? = null): String {
            jsonVersionName?.trim()?.takeIf { it.isNotBlank() }?.let { return it.removePrefix("v").removePrefix("V") }
            assetName?.let { name ->
                VERSION_NAME_REGEX.find(name)?.groupValues?.getOrNull(1)?.let { return it }
            }
            VERSION_NAME_REGEX.find(tagName)?.groupValues?.getOrNull(1)?.let { return it }
            return tagName.trim().removePrefix("v").removePrefix("V").ifBlank { "0.0" }
        }

        fun compareSemver(a: String, b: String): Int {
            val aParts = a.removePrefix("v").removePrefix("V").substringBefore('-').split('.')
                .mapNotNull { it.toIntOrNull() }
            val bParts = b.removePrefix("v").removePrefix("V").substringBefore('-').split('.')
                .mapNotNull { it.toIntOrNull() }
            val maxLen = maxOf(aParts.size, bParts.size)
            for (i in 0 until maxLen) {
                val av = aParts.getOrElse(i) { 0 }
                val bv = bParts.getOrElse(i) { 0 }
                if (av != bv) return av.compareTo(bv)
            }
            return 0
        }

        fun isNewerRelease(
            remote: UpdateReleaseInfo,
            currentVersionCode: Int,
            currentVersionName: String
        ): Boolean {
            if (remote.versionCode > 0 && currentVersionCode > 0) {
                return remote.versionCode > currentVersionCode
            }
            return compareSemver(remote.versionName, currentVersionName) > 0
        }

        fun extractSha256(assetDigest: String?, releaseBody: String?, fallbackSha: String? = null): String? {
            fallbackSha?.trim()?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
                ?.let { return it.lowercase() }
            assetDigest?.removePrefix("sha256:")?.trim()?.let { d ->
                SHA256_REGEX.find(d)?.groupValues?.getOrNull(1)?.let { return it.lowercase() }
            }
            releaseBody?.let { body ->
                val lower = body.lowercase()
                val idx = lower.indexOf("sha256").takeIf { it >= 0 } ?: lower.indexOf("sha-256")
                val slice = if (idx >= 0) body.substring(idx) else body
                SHA256_REGEX.find(slice)?.groupValues?.getOrNull(1)?.let { return it.lowercase() }
            }
            return null
        }

        fun verifySha256Hex(actualHex: String?, expectedHex: String?): Boolean {
            val a = actualHex?.trim()?.lowercase()?.takeIf { it.length == 64 } ?: return false
            val e = expectedHex?.trim()?.lowercase()?.takeIf { it.length == 64 } ?: return false
            return MessageDigest.isEqual(a.toByteArray(Charsets.US_ASCII), e.toByteArray(Charsets.US_ASCII))
        }

        fun parseGitHubReleaseJson(rawJson: String): Result<UpdateReleaseInfo> {
            return runCatching {
                val obj = JSONObject(rawJson)
                val tagName = obj.optString("tag_name").trim()
                val htmlUrl = obj.optString("html_url").trim().ifBlank { RELEASES_PAGE_URL }
                val body = obj.optString("body").trim()
                val publishedAt = obj.optString("published_at").trim()
                val assets = obj.optJSONArray("assets") ?: JSONArray()

                var matchedAsset: JSONObject? = null
                var anySignedApk: JSONObject? = null
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name").trim()
                    val candidateUrl = a.optString("browser_download_url").trim()
                    if (!isDirectApkUrl(candidateUrl)) continue
                    if (APK_ASSET_REGEX.matches(name)) {
                        matchedAsset = a
                        break
                    }
                    if (anySignedApk == null && name.endsWith(".apk", ignoreCase = true)) {
                        anySignedApk = a
                    }
                }
                val asset = matchedAsset ?: anySignedApk
                val assetName = asset?.optString("name")?.takeIf { it.isNotBlank() }
                val assetUrl = asset?.optString("browser_download_url")
                    ?.trim()
                    ?.takeIf { isDirectApkUrl(it) }
                val assetSize = asset?.optLong("size", 0L) ?: 0L
                val assetDigest = asset?.optString("digest")?.takeIf { it.isNotBlank() }

                val code = extractVersionCode(tagName, assetName)
                val vName = extractVersionName(tagName, assetName)
                val sha = extractSha256(assetDigest, body)

                UpdateReleaseInfo(
                    versionCode = code,
                    versionName = vName,
                    tagName = tagName.ifBlank { "v$vName" },
                    releaseNotes = body,
                    releaseUrl = if (htmlUrl.startsWith("https://")) htmlUrl else RELEASES_PAGE_URL,
                    apkDownloadUrl = assetUrl,
                    apkFileName = assetName,
                    apkSizeBytes = assetSize,
                    expectedSha256 = sha,
                    publishedAt = publishedAt
                )
            }
        }

        fun parseAppsJsonFallback(rawJson: String): Result<UpdateReleaseInfo> {
            return runCatching {
                val root = rawJson.trim()
                val obj = if (root.startsWith("[")) {
                    val arr = JSONArray(root)
                    var found: JSONObject? = null
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val id = item.optString("id").lowercase()
                        val name = item.optString("name").lowercase()
                        if (id.contains("ldp") || name.contains("ldp")) {
                            found = item
                            break
                        }
                    }
                    found ?: arr.optJSONObject(0)
                        ?: throw IllegalStateException("apps.json không chứa bản ghi ứng dụng.")
                } else {
                    val top = JSONObject(root)
                    val list = top.optJSONArray("apps")
                    if (list != null) {
                        var found: JSONObject? = null
                        for (i in 0 until list.length()) {
                            val item = list.optJSONObject(i) ?: continue
                            val id = item.optString("id").lowercase()
                            val name = item.optString("name").lowercase()
                            if (id.contains("ldp") || name.contains("ldp")) {
                                found = item
                                break
                            }
                        }
                        found ?: list.optJSONObject(0) ?: top
                    } else top
                }

                val tag = obj.optString("tag").ifBlank { obj.optString("tag_name") }.trim()
                val apkUrl = obj.optString("apkUrl")
                    .ifBlank { obj.optString("download_url") }
                    .trim()
                    .takeIf { isDirectApkUrl(it) }
                val apkName = apkUrl?.substringAfterLast('/')
                    ?.substringBefore('?')
                    ?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                val jsonCode = obj.optInt("versionCode", obj.optInt("version_code", 0))
                val jsonVer = obj.optString("versionName").ifBlank { obj.optString("version") }.trim()
                val code = extractVersionCode(tag, apkName, jsonCode)
                val vName = extractVersionName(tag, apkName, jsonVer)
                val notes = obj.optString("notes").ifBlank { obj.optString("changelog") }.trim()
                val sha = extractSha256(null, notes, obj.optString("sha256").ifBlank { obj.optString("apkSha256") })
                val pageUrl = obj.optString("releaseUrl").trim().takeIf { it.startsWith("https://") }
                    ?: RELEASES_PAGE_URL

                UpdateReleaseInfo(
                    versionCode = code,
                    versionName = vName,
                    tagName = tag.ifBlank { if (code > 0) "v$vName-b$code" else "v$vName" },
                    releaseNotes = notes,
                    releaseUrl = pageUrl,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = obj.optLong("sizeBytes", 0L),
                    expectedSha256 = sha
                )
            }
        }

        private fun encodeCachedRelease(r: UpdateReleaseInfo): JSONObject = JSONObject().apply {
            put("versionCode", r.versionCode)
            put("versionName", r.versionName)
            put("tagName", r.tagName)
            put("releaseNotes", r.releaseNotes.take(4000))
            put("releaseUrl", r.releaseUrl)
            put("apkDownloadUrl", r.apkDownloadUrl.orEmpty())
            put("apkFileName", r.apkFileName.orEmpty())
            put("apkSizeBytes", r.apkSizeBytes)
            put("expectedSha256", r.expectedSha256.orEmpty())
            put("publishedAt", r.publishedAt)
        }

        private fun decodeCachedRelease(o: JSONObject): UpdateReleaseInfo = UpdateReleaseInfo(
            versionCode = o.optInt("versionCode", 0),
            versionName = o.optString("versionName"),
            tagName = o.optString("tagName"),
            releaseNotes = o.optString("releaseNotes"),
            releaseUrl = o.optString("releaseUrl").ifBlank { RELEASES_PAGE_URL },
            apkDownloadUrl = o.optString("apkDownloadUrl").takeIf { isDirectApkUrl(it) },
            apkFileName = o.optString("apkFileName").takeIf { it.isNotBlank() },
            apkSizeBytes = o.optLong("apkSizeBytes", 0L),
            expectedSha256 = o.optString("expectedSha256").takeIf { it.length == 64 },
            publishedAt = o.optString("publishedAt")
        )
    }
}
