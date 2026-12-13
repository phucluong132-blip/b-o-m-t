package com.example.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
)

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data class UpToDate(val currentVersion: String) : AppUpdateStatus
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateStatus
    data class Downloading(val release: AppReleaseInfo, val progressPercent: Int) : AppUpdateStatus
    data class ReadyToInstall(val release: AppReleaseInfo, val apkFilePath: String) : AppUpdateStatus
    data class Error(val message: String) : AppUpdateStatus
}

sealed interface ApkInstallLaunchResult {
    data object Launched : ApkInstallLaunchResult
    data class NeedsInstallPermission(val apkFile: File) : ApkInstallLaunchResult
    data class Failed(val reason: String) : ApkInstallLaunchResult
}

sealed interface ReleaseCheckResult {
    data class Available(val release: AppReleaseInfo) : ReleaseCheckResult
    data object UpToDate : ReleaseCheckResult
    data object NoReleaseFound : ReleaseCheckResult
    data class Failure(val reason: String) : ReleaseCheckResult
}

class AppUpdateManager(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun checkLatestRelease(
        repoInput: String,
        currentVersionName: String
    ): ReleaseCheckResult = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(repoInput)
            ?: return@withContext ReleaseCheckResult.Failure("Invalid repository format (expected owner/repo)")

        val apiUrl = "https://api.github.com/repos/$repoSlug/releases/latest"
        try {
            val request = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AegisGuard-Android/${currentVersionName}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext ReleaseCheckResult.NoReleaseFound
                }
                if (!response.isSuccessful) {
                    return@withContext ReleaseCheckResult.Failure("GitHub API HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext ReleaseCheckResult.Failure("Empty response from GitHub")
                }

                val release = parseReleaseJson(body)
                    ?: return@withContext ReleaseCheckResult.NoReleaseFound

                if (isNewerVersion(release.versionName, currentVersionName)) {
                    ReleaseCheckResult.Available(release)
                } else {
                    ReleaseCheckResult.UpToDate
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ReleaseCheckResult.Failure(t.localizedMessage ?: t.message ?: "Network error")
        }
    }

    suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (!release.apkDownloadUrl.startsWith("https://")) {
                return@withContext Result.failure(IllegalArgumentException("Insecure APK URL"))
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean previous cached APKs to avoid filling app cache
            updatesDir.listFiles()?.forEach { existing ->
                if (existing.isFile && (existing.name.endsWith(".apk") || existing.name.endsWith(".tmp"))) {
                    runCatching { existing.delete() }
                }
            }

            val safeName = sanitizeApkFileName(release.apkName)
            val tempFile = File(updatesDir, "$safeName.tmp")
            val finalFile = File(updatesDir, safeName)

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "AegisGuard-Android")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Download HTTP ${response.code}"))
                }
                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Empty APK stream"))

                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloadedBytes = 0L
                var lastReported = -1

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("Downloaded APK file is empty"))
            }
            if (finalFile.exists()) {
                finalFile.delete()
            }
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(100)
            Result.success(finalFile)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun launchApkInstaller(activityContext: Context, apkFile: File): ApkInstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return ApkInstallLaunchResult.Failed("APK file missing in cache")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canInstall = runCatching {
                activityContext.packageManager.canRequestPackageInstalls()
            }.getOrDefault(false)
            if (!canInstall) {
                return ApkInstallLaunchResult.NeedsInstallPermission(apkFile)
            }
        }
        return try {
            val authority = "${activityContext.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(activityContext, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activityContext.startActivity(intent)
            ApkInstallLaunchResult.Launched
        } catch (t: Throwable) {
            ApkInstallLaunchResult.Failed(t.localizedMessage ?: t.message ?: "Unable to launch package installer")
        }
    }

    companion object {
        const val DEFAULT_UPDATE_REPO = "phucluong132-blip/bomt"
        private val REPO_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")

        fun normalizeRepoSlug(rawInput: String): String? {
            val cleaned = rawInput.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
                .trim('/')
                .removeSuffix(".git")
            return cleaned.takeIf { REPO_REGEX.matches(it) }
        }

        fun parseReleaseJson(jsonText: String): AppReleaseInfo? {
            val root = MinimalJsonParser.parseObjectOrNull(jsonText) ?: return null
            if (root["draft"] as? Boolean == true) return null

            val tagName = (root["tag_name"] as? String).orEmpty().trim()
            if (tagName.isBlank()) return null

            val releaseName = (root["name"] as? String).orEmpty().ifBlank { tagName }
            val releaseNotes = (root["body"] as? String).orEmpty().trim()

            val assets = root["assets"] as? List<*> ?: return null
            var apkName = ""
            var apkUrl = ""
            var apkSize = 0L

            for (item in assets) {
                val asset = item as? Map<*, *> ?: continue
                val name = asset["name"] as? String ?: ""
                val url = asset["browser_download_url"] as? String ?: ""
                if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                    apkName = name
                    apkUrl = url
                    apkSize = (asset["size"] as? Number)?.toLong() ?: 0L
                    break
                }
            }

            if (apkUrl.isBlank()) return null

            val normalizedVersion = stripVersionPrefix(tagName)
            return AppReleaseInfo(
                tagName = tagName,
                versionName = normalizedVersion,
                releaseName = releaseName,
                releaseNotes = releaseNotes,
                apkName = apkName,
                apkDownloadUrl = apkUrl,
                apkSizeBytes = apkSize
            )
        }

        fun stripVersionPrefix(raw: String): String {
            return raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .trim()
        }

        fun isNewerVersion(remoteVersionRaw: String, currentVersionRaw: String): Boolean {
            val remoteParts = parseNumericParts(remoteVersionRaw)
            val currentParts = parseNumericParts(currentVersionRaw)
            if (remoteParts.isEmpty()) return false
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r > c) return true
                if (r < c) return false
            }
            return false
        }

        private fun parseNumericParts(version: String): List<Int> {
            val clean = stripVersionPrefix(version)
            if (clean.isBlank()) return emptyList()
            return clean.split('.')
                .mapNotNull { segment ->
                    val digits = segment.takeWhile { it.isDigit() }
                    digits.toIntOrNull()
                }
        }

        private fun sanitizeApkFileName(name: String): String {
            val base = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
        }
    }
}

private object MinimalJsonParser {
    fun parseObjectOrNull(json: String): Map<String, Any?>? {
        return runCatching {
            val cursor = Cursor(json)
            val parsed = cursor.readValue()
            @Suppress("UNCHECKED_CAST")
            parsed as? Map<String, Any?>
        }.getOrNull()
    }

    private class Cursor(private val text: String) {
        private var pos = 0

        fun readValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) error("Unexpected EOF")
            return when (val ch = text[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                '-', in '0'..'9' -> readNumber()
                else -> error("Unexpected char $ch at $pos")
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                requireChar(':')
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (pos >= text.length) error("Unterminated object")
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected , or } at $pos")
                }
            }
        }

        private fun readArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(readValue())
                skipWhitespace()
                if (pos >= text.length) error("Unterminated array")
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected , or ] at $pos")
                }
            }
        }

        private fun readString(): String {
            requireChar('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) error("Bad escape")
                        when (val esc = text[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = text.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun readNumber(): Number {
            val start = pos
            while (pos < text.length && text[pos] in "0123456789+-.eE") {
                pos++
            }
            val raw = text.substring(start, pos)
            return if (raw.contains('.') || raw.contains('e', ignoreCase = true)) {
                raw.toDouble()
            } else {
                raw.toLong()
            }
        }

        private fun readLiteral(literal: String, value: Any?): Any? {
            if (!text.startsWith(literal, pos)) error("Expected $literal at $pos")
            pos += literal.length
            return value
        }

        private fun requireChar(expected: Char) {
            if (pos >= text.length || text[pos] != expected) error("Expected $expected at $pos")
            pos++
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) {
                pos++
            }
        }
    }
}
