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
    data class Available(val release: AppReleaseInfo, val resolvedRepoSlug: String) : ReleaseCheckResult
    data class UpToDate(val resolvedRepoSlug: String) : ReleaseCheckResult
    data class NoReleaseFound(val repoSlug: String) : ReleaseCheckResult
    data class NoApkAssetInReleases(val repoSlug: String) : ReleaseCheckResult
    data class RepositoryNotFound(val repoSlug: String) : ReleaseCheckResult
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

    private enum class ProbeOutcome {
        FOUND_RELEASE,
        NO_APK_IN_RELEASES,
        EMPTY_RELEASES,
        REPO_NOT_FOUND,
        HTTP_ERROR
    }

    private data class RepoProbe(
        val outcome: ProbeOutcome,
        val repoSlug: String,
        val release: AppReleaseInfo? = null,
        val errorMessage: String? = null
    )

    suspend fun checkLatestRelease(
        repoInput: String,
        currentVersionName: String
    ): ReleaseCheckResult = withContext(Dispatchers.IO) {
        val primarySlug = normalizeRepoSlug(repoInput)
            ?: return@withContext ReleaseCheckResult.Failure("Invalid update channel configuration")

        try {
            val probe = probeRepoForRelease(primarySlug, currentVersionName)
            when (probe.outcome) {
                ProbeOutcome.FOUND_RELEASE -> {
                    val release = probe.release
                    if (release != null) {
                        return@withContext if (isNewerVersion(release.versionName, currentVersionName)) {
                            ReleaseCheckResult.Available(release, probe.repoSlug)
                        } else {
                            ReleaseCheckResult.UpToDate(probe.repoSlug)
                        }
                    }
                    ReleaseCheckResult.NoReleaseFound(primarySlug)
                }
                ProbeOutcome.NO_APK_IN_RELEASES -> ReleaseCheckResult.NoApkAssetInReleases(primarySlug)
                ProbeOutcome.EMPTY_RELEASES -> ReleaseCheckResult.NoReleaseFound(primarySlug)
                ProbeOutcome.REPO_NOT_FOUND -> ReleaseCheckResult.RepositoryNotFound(primarySlug)
                ProbeOutcome.HTTP_ERROR -> ReleaseCheckResult.Failure(probe.errorMessage ?: "Update server error")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ReleaseCheckResult.Failure(t.localizedMessage ?: t.message ?: "Network error")
        }
    }

    private fun probeRepoForRelease(repoSlug: String, currentVersionName: String): RepoProbe {
        // 1. Fast path: /releases/latest
        val latestUrl = "https://api.github.com/repos/$repoSlug/releases/latest"
        val latestReq = buildGithubGetRequest(latestUrl, currentVersionName)
        httpClient.newCall(latestReq).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val body = response.body?.string().orEmpty()
                    val parsed = parseReleaseJson(body)
                    if (parsed != null) {
                        return RepoProbe(ProbeOutcome.FOUND_RELEASE, repoSlug, release = parsed)
                    }
                }
                response.code == 403 || response.code == 429 -> {
                    return RepoProbe(
                        ProbeOutcome.HTTP_ERROR,
                        repoSlug,
                        errorMessage = formatRateLimitOrHttpError(response.code, response.header("X-RateLimit-Remaining"))
                    )
                }
                response.code != 404 -> {
                    return RepoProbe(
                        ProbeOutcome.HTTP_ERROR,
                        repoSlug,
                        errorMessage = "Update server HTTP ${response.code}"
                    )
                }
            }
        }

        // 2. Fallback: /releases?per_page=10 (catches prereleases & earlier releases with APK assets)
        val listUrl = "https://api.github.com/repos/$repoSlug/releases?per_page=10"
        val listReq = buildGithubGetRequest(listUrl, currentVersionName)
        var listHadAnyRelease = false
        httpClient.newCall(listReq).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val body = response.body?.string().orEmpty()
                    val listResult = parseReleasesListJson(body)
                    listHadAnyRelease = listResult.hadNonDraftRelease
                    val best = listResult.bestRelease
                    if (best != null) {
                        return RepoProbe(ProbeOutcome.FOUND_RELEASE, repoSlug, release = best)
                    }
                    if (listHadAnyRelease) {
                        return RepoProbe(ProbeOutcome.NO_APK_IN_RELEASES, repoSlug)
                    }
                }
                response.code == 403 || response.code == 429 -> {
                    return RepoProbe(
                        ProbeOutcome.HTTP_ERROR,
                        repoSlug,
                        errorMessage = formatRateLimitOrHttpError(response.code, response.header("X-RateLimit-Remaining"))
                    )
                }
                response.code != 404 -> {
                    return RepoProbe(
                        ProbeOutcome.HTTP_ERROR,
                        repoSlug,
                        errorMessage = "Update server HTTP ${response.code}"
                    )
                }
            }
        }

        // 3. Distinguish "repo does not exist / is private" (404) from "repo is public but has 0 releases" (200)
        val repoUrl = "https://api.github.com/repos/$repoSlug"
        val repoReq = buildGithubGetRequest(repoUrl, currentVersionName)
        httpClient.newCall(repoReq).execute().use { response ->
            return when {
                response.isSuccessful -> RepoProbe(ProbeOutcome.EMPTY_RELEASES, repoSlug)
                response.code == 404 -> RepoProbe(ProbeOutcome.REPO_NOT_FOUND, repoSlug)
                response.code == 403 || response.code == 429 -> RepoProbe(
                    ProbeOutcome.HTTP_ERROR,
                    repoSlug,
                    errorMessage = formatRateLimitOrHttpError(response.code, response.header("X-RateLimit-Remaining"))
                )
                else -> RepoProbe(
                    ProbeOutcome.HTTP_ERROR,
                    repoSlug,
                    errorMessage = "Update server HTTP ${response.code}"
                )
            }
        }
    }

    private fun buildGithubGetRequest(url: String, currentVersionName: String): Request {
        return Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "AegisGuard-Android/$currentVersionName")
            .get()
            .build()
    }

    private fun formatRateLimitOrHttpError(code: Int, rateRemaining: String?): String {
        return if (rateRemaining == "0" || code == 429) {
            "Update server rate limit exceeded (HTTP $code). Please retry in a few minutes."
        } else {
            "Update server HTTP $code"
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

    data class ParsedReleaseList(
        val bestRelease: AppReleaseInfo?,
        val hadNonDraftRelease: Boolean
    )

    companion object {
        const val DEFAULT_UPDATE_REPO = "phucluong132-blip/b-o-m-t"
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
            return parseReleaseMap(root)
        }

        fun parseReleasesListJson(jsonText: String): ParsedReleaseList {
            val items = MinimalJsonParser.parseArrayOrNull(jsonText)
                ?: return ParsedReleaseList(bestRelease = null, hadNonDraftRelease = false)
            var hadNonDraft = false
            val validReleases = mutableListOf<AppReleaseInfo>()
            for (item in items) {
                val map = item as? Map<*, *> ?: continue
                if (map["draft"] as? Boolean == true) continue
                hadNonDraft = true
                parseReleaseMap(map)?.let { validReleases.add(it) }
            }
            val best = validReleases.maxWithOrNull { a, b ->
                compareVersions(a.versionName, b.versionName)
            }
            return ParsedReleaseList(bestRelease = best, hadNonDraftRelease = hadNonDraft)
        }

        private fun parseReleaseMap(root: Map<*, *>): AppReleaseInfo? {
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

        fun compareVersions(a: String, b: String): Int {
            val aParts = parseNumericParts(a)
            val bParts = parseNumericParts(b)
            val maxLen = maxOf(aParts.size, bParts.size)
            for (i in 0 until maxLen) {
                val av = aParts.getOrElse(i) { 0 }
                val bv = bParts.getOrElse(i) { 0 }
                if (av != bv) return av.compareTo(bv)
            }
            return 0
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

    fun parseArrayOrNull(json: String): List<Any?>? {
        return runCatching {
            val cursor = Cursor(json)
            val parsed = cursor.readValue()
            parsed as? List<*>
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
