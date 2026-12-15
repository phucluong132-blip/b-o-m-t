package com.example.update

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val publishedAt: String = ""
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

sealed interface RollbackStatus {
    data object Hidden : RollbackStatus
    data object LoadingHistory : RollbackStatus
    data class SelectingVersion(val releases: List<AppReleaseInfo>) : RollbackStatus
    data class Downloading(
        val release: AppReleaseInfo,
        val releases: List<AppReleaseInfo>,
        val progressPercent: Int
    ) : RollbackStatus
    data class ReadyToReinstall(
        val release: AppReleaseInfo,
        val releases: List<AppReleaseInfo>,
        val cachedApkPath: String,
        val savedDisplayPath: String,
        val savedToPublicDownloads: Boolean
    ) : RollbackStatus
    data class Error(
        val message: String,
        val releases: List<AppReleaseInfo> = emptyList()
    ) : RollbackStatus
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

sealed interface ReleaseHistoryResult {
    data class Success(val releases: List<AppReleaseInfo>) : ReleaseHistoryResult
    data class Failure(val reason: String) : ReleaseHistoryResult
}

data class RollbackDownloadResult(
    val cacheApkFile: File,
    val savedDisplayPath: String,
    val savedToPublicDownloads: Boolean
)

class AppUpdateManager(private val context: Context) {

    // Prefer IPv4 addresses first so broken mobile/router IPv6 routes don't stall update checks
    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            val v4 = ArrayList<InetAddress>(all.size)
            val others = ArrayList<InetAddress>(all.size)
            for (addr in all) {
                if (addr is Inet4Address) v4.add(addr) else others.add(addr)
            }
            return v4 + others
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .dns(ipv4FirstDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val noRedirectClient = httpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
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
                ProbeOutcome.HTTP_ERROR -> ReleaseCheckResult.Failure(
                    sanitizeErrorReason(probe.errorMessage ?: "Update server error", primarySlug)
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ReleaseCheckResult.Failure(
                sanitizeErrorReason(t.localizedMessage ?: t.message ?: "Network error", primarySlug)
            )
        }
    }

    suspend fun fetchReleaseHistory(
        repoInput: String,
        currentVersionName: String
    ): ReleaseHistoryResult = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(repoInput)
            ?: return@withContext ReleaseHistoryResult.Failure("Invalid update channel configuration")

        var apiError: String? = null
        try {
            val listUrl = "https://api.github.com/repos/$repoSlug/releases?per_page=30"
            val listReq = buildGithubGetRequest(listUrl, currentVersionName)
            httpClient.newCall(listReq).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val parsed = parseReleasesListJson(body)
                    if (parsed.releases.isNotEmpty()) {
                        return@withContext ReleaseHistoryResult.Success(parsed.releases)
                    }
                    if (!parsed.hadNonDraftRelease) {
                        // Try web Atom fallback just in case API body was empty/filtered
                    } else {
                        return@withContext ReleaseHistoryResult.Failure("No installable APK releases found")
                    }
                } else if (response.code == 403 || response.code == 429) {
                    apiError = formatRateLimitOrHttpError(response.code, response.header("X-RateLimit-Remaining"))
                } else if (response.code != 404) {
                    apiError = "HTTP ${response.code}"
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            apiError = t.localizedMessage ?: t.message
        }

        // Rate-limit-free GitHub web/Atom fallback
        try {
            val webReleases = fetchReleasesViaWebAtom(repoSlug, currentVersionName)
            if (webReleases.isNotEmpty()) {
                return@withContext ReleaseHistoryResult.Success(webReleases)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (apiError == null) apiError = t.localizedMessage ?: t.message
        }

        ReleaseHistoryResult.Failure(
            sanitizeErrorReason(apiError ?: "Unable to load release history", repoSlug)
        )
    }

    private fun probeRepoForRelease(repoSlug: String, currentVersionName: String): RepoProbe {
        var deferredError: String? = null
        var sawRepoNotFound = false

        // 1. Fast path: API /releases/latest
        runCatching {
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
                        deferredError = formatRateLimitOrHttpError(
                            response.code,
                            response.header("X-RateLimit-Remaining")
                        )
                    }
                    response.code == 404 -> sawRepoNotFound = true
                    else -> deferredError = "Update server HTTP ${response.code}"
                }
            }
        }.onFailure { err ->
            deferredError = err.localizedMessage ?: err.message
        }

        // 2. Fallback: API /releases?per_page=30 (only if not rate-limited)
        if (deferredError == null) {
            runCatching {
                val listUrl = "https://api.github.com/repos/$repoSlug/releases?per_page=30"
                val listReq = buildGithubGetRequest(listUrl, currentVersionName)
                httpClient.newCall(listReq).execute().use { response ->
                    when {
                        response.isSuccessful -> {
                            val body = response.body?.string().orEmpty()
                            val listResult = parseReleasesListJson(body)
                            val best = listResult.bestRelease
                            if (best != null) {
                                return RepoProbe(ProbeOutcome.FOUND_RELEASE, repoSlug, release = best)
                            }
                            if (listResult.hadNonDraftRelease) {
                                return RepoProbe(ProbeOutcome.NO_APK_IN_RELEASES, repoSlug)
                            }
                        }
                        response.code == 403 || response.code == 429 -> {
                            deferredError = formatRateLimitOrHttpError(
                                response.code,
                                response.header("X-RateLimit-Remaining")
                            )
                        }
                        response.code != 404 -> {
                            deferredError = "Update server HTTP ${response.code}"
                        }
                    }
                }
            }.onFailure { err ->
                if (deferredError == null) deferredError = err.localizedMessage ?: err.message
            }
        }

        // 3. Rate-limit-free GitHub Web Fallback (releases/latest redirect + releases.atom + expanded_assets)
        runCatching {
            val webLatest = probeLatestViaWebFallback(repoSlug, currentVersionName)
            if (webLatest != null) {
                return RepoProbe(ProbeOutcome.FOUND_RELEASE, repoSlug, release = webLatest)
            }
        }.onFailure { err ->
            if (deferredError == null) deferredError = err.localizedMessage ?: err.message
        }

        if (deferredError != null) {
            return RepoProbe(ProbeOutcome.HTTP_ERROR, repoSlug, errorMessage = deferredError)
        }

        // 4. Distinguish "repo does not exist / is private" (404) from "repo is public but has 0 releases" (200)
        return runCatching {
            val repoUrl = "https://api.github.com/repos/$repoSlug"
            val repoReq = buildGithubGetRequest(repoUrl, currentVersionName)
            httpClient.newCall(repoReq).execute().use { response ->
                when {
                    response.isSuccessful -> RepoProbe(ProbeOutcome.EMPTY_RELEASES, repoSlug)
                    response.code == 404 -> RepoProbe(ProbeOutcome.REPO_NOT_FOUND, repoSlug)
                    response.code == 403 || response.code == 429 -> RepoProbe(
                        ProbeOutcome.HTTP_ERROR,
                        repoSlug,
                        errorMessage = formatRateLimitOrHttpError(
                            response.code,
                            response.header("X-RateLimit-Remaining")
                        )
                    )
                    else -> RepoProbe(
                        ProbeOutcome.HTTP_ERROR,
                        repoSlug,
                        errorMessage = "Update server HTTP ${response.code}"
                    )
                }
            }
        }.getOrElse { err ->
            if (sawRepoNotFound) {
                RepoProbe(ProbeOutcome.EMPTY_RELEASES, repoSlug)
            } else {
                RepoProbe(
                    ProbeOutcome.HTTP_ERROR,
                    repoSlug,
                    errorMessage = err.localizedMessage ?: err.message ?: "Network error"
                )
            }
        }
    }

    private fun probeLatestViaWebFallback(
        repoSlug: String,
        currentVersionName: String
    ): AppReleaseInfo? {
        // Step A: Try HTTP redirect on /releases/latest (no REST API quota)
        val redirectUrl = "https://github.com/$repoSlug/releases/latest"
        val redirectReq = buildWebGetRequest(redirectUrl, currentVersionName)
        var candidateTag: String? = null
        noRedirectClient.newCall(redirectReq).execute().use { response ->
            val location = response.header("Location").orEmpty()
            val idx = location.indexOf("/releases/tag/")
            if (idx >= 0) {
                candidateTag = location.substring(idx + "/releases/tag/".length)
                    .substringBefore('?')
                    .substringBefore('#')
                    .trim()
                    .takeIf { it.isNotBlank() }
            }
        }

        if (candidateTag != null) {
            val tag = candidateTag!!
            val resolved = resolveWebReleaseForTag(
                repoSlug = repoSlug,
                tagName = tag,
                releaseName = "AegisGuard $tag",
                publishedAt = "",
                currentVersionName = currentVersionName
            )
            if (resolved != null) return resolved
        }

        // Step B: Fallback to releases.atom feed
        val atomReleases = fetchReleasesViaWebAtom(repoSlug, currentVersionName, maxItems = 5)
        return atomReleases.maxWithOrNull { a, b -> compareVersions(a.versionName, b.versionName) }
    }

    private fun fetchReleasesViaWebAtom(
        repoSlug: String,
        currentVersionName: String,
        maxItems: Int = 20
    ): List<AppReleaseInfo> {
        val atomUrl = "https://github.com/$repoSlug/releases.atom"
        val req = buildWebGetRequest(atomUrl, currentVersionName)
        val xmlBody = httpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                error("Web feed HTTP ${response.code}")
            }
            response.body?.string().orEmpty()
        }
        val entries = parseReleasesAtomEntries(xmlBody).take(maxItems)
        val result = ArrayList<AppReleaseInfo>(entries.size)
        for (entry in entries) {
            val resolved = resolveWebReleaseForTag(
                repoSlug = repoSlug,
                tagName = entry.tagName,
                releaseName = entry.title.ifBlank { entry.tagName },
                publishedAt = entry.updatedAt,
                currentVersionName = currentVersionName
            )
            if (resolved != null) {
                result.add(resolved)
            }
        }
        return result.sortedWith { a, b -> compareVersions(b.versionName, a.versionName) }
    }

    private fun resolveWebReleaseForTag(
        repoSlug: String,
        tagName: String,
        releaseName: String,
        publishedAt: String,
        currentVersionName: String
    ): AppReleaseInfo? {
        val expandedUrl = "https://github.com/$repoSlug/releases/expanded_assets/$tagName"
        val req = buildWebGetRequest(expandedUrl, currentVersionName)
        runCatching {
            httpClient.newCall(req).execute().use { response ->
                if (response.isSuccessful) {
                    val html = response.body?.string().orEmpty()
                    val parsedAsset = parseExpandedAssetsApk(html, repoSlug, tagName)
                    if (parsedAsset != null) {
                        return AppReleaseInfo(
                            tagName = tagName,
                            versionName = stripVersionPrefix(tagName),
                            releaseName = releaseName,
                            releaseNotes = "",
                            apkName = parsedAsset.apkName,
                            apkDownloadUrl = parsedAsset.apkDownloadUrl,
                            apkSizeBytes = parsedAsset.estimatedSizeBytes,
                            publishedAt = publishedAt
                        )
                    }
                }
            }
        }

        // Direct fallback check on standard CI artifact filename app-debug.apk
        val defaultApkUrl = "https://github.com/$repoSlug/releases/download/$tagName/app-debug.apk"
        val headReq = Request.Builder()
            .url(defaultApkUrl)
            .header("User-Agent", "AegisGuard-Android/$currentVersionName")
            .head()
            .build()
        return runCatching {
            httpClient.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val size = resp.header("Content-Length")?.toLongOrNull()
                        ?: resp.body?.contentLength()?.takeIf { it > 0L }
                        ?: 0L
                    AppReleaseInfo(
                        tagName = tagName,
                        versionName = stripVersionPrefix(tagName),
                        releaseName = releaseName,
                        releaseNotes = "",
                        apkName = "app-debug.apk",
                        apkDownloadUrl = defaultApkUrl,
                        apkSizeBytes = size,
                        publishedAt = publishedAt
                    )
                } else {
                    null
                }
            }
        }.getOrNull()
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

    private fun buildWebGetRequest(url: String, currentVersionName: String): Request {
        return Request.Builder()
            .url(url)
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
        downloadApkToCacheFile(
            release = release,
            fileNameOverride = null,
            onProgress = onProgress
        )
    }

    suspend fun downloadRollbackApk(
        release: AppReleaseInfo,
        onProgress: (Int) -> Unit
    ): Result<RollbackDownloadResult> = withContext(Dispatchers.IO) {
        val versionedName = buildVersionedApkName(release)
        val cacheResult = downloadApkToCacheFile(
            release = release,
            fileNameOverride = versionedName,
            onProgress = onProgress
        )
        cacheResult.map { cacheFile ->
            val savedPublic = copyApkToPublicDownloads(cacheFile, versionedName)
            RollbackDownloadResult(
                cacheApkFile = cacheFile,
                savedDisplayPath = if (savedPublic) {
                    "Downloads/AegisGuard/$versionedName"
                } else {
                    cacheFile.absolutePath
                },
                savedToPublicDownloads = savedPublic
            )
        }
    }

    private fun downloadApkToCacheFile(
        release: AppReleaseInfo,
        fileNameOverride: String?,
        onProgress: (Int) -> Unit
    ): Result<File> {
        return try {
            if (!release.apkDownloadUrl.startsWith("https://")) {
                return Result.failure(IllegalArgumentException("Insecure APK URL"))
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean previous cached APKs to avoid filling app cache
            updatesDir.listFiles()?.forEach { existing ->
                if (existing.isFile && (existing.name.endsWith(".apk") || existing.name.endsWith(".tmp"))) {
                    runCatching { existing.delete() }
                }
            }

            val safeName = sanitizeApkFileName(fileNameOverride ?: release.apkName)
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
                    return Result.failure(IllegalStateException("Download HTTP ${response.code}"))
                }
                val body = response.body
                    ?: return Result.failure(IllegalStateException("Empty APK stream"))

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
                return Result.failure(IllegalStateException("Downloaded APK file is empty"))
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

    private fun copyApkToPublicDownloads(sourceFile: File, displayName: String): Boolean {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val resolver = context.contentResolver
                val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/AegisGuard"
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input ->
                            input.copyTo(out)
                        }
                    } ?: error("Cannot open Downloads stream")
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    resolver.update(uri, doneValues, null, null)
                    true
                } catch (t: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw t
                }
            }.getOrDefault(false)
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = File(downloadsRoot, "AegisGuard").apply { mkdirs() }
                val dest = File(targetDir, displayName)
                sourceFile.copyTo(dest, overwrite = true)
                dest.exists() && dest.length() > 0L
            }.getOrDefault(false)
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
        val hadNonDraftRelease: Boolean,
        val releases: List<AppReleaseInfo> = emptyList()
    )

    data class AtomReleaseEntry(
        val tagName: String,
        val title: String,
        val updatedAt: String
    )

    data class ExpandedAssetMatch(
        val apkName: String,
        val apkDownloadUrl: String,
        val estimatedSizeBytes: Long
    )

    companion object {
        const val DEFAULT_UPDATE_REPO = "phucluong132-blip/b-o-m-t"
        private val REPO_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")
        private val ATOM_ENTRY_REGEX = Regex("<entry\\b[^>]*>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
        private val ATOM_TAG_LINK_REGEX = Regex("/releases/tag/([^\"'<>\\s]+)")
        private val ATOM_TITLE_REGEX = Regex("<title[^>]*>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
        private val ATOM_UPDATED_REGEX = Regex("<updated[^>]*>(.*?)</updated>", RegexOption.DOT_MATCHES_ALL)
        private val SIZE_TEXT_REGEX = Regex("(\\d+(?:\\.\\d+)?)\\s*(MB|KB|GB|B)\\b", RegexOption.IGNORE_CASE)

        fun normalizeRepoSlug(rawInput: String): String? {
            val cleaned = rawInput.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
                .trim('/')
                .removeSuffix(".git")
            return cleaned.takeIf { REPO_REGEX.matches(it) }
        }

        fun sanitizeErrorReason(rawMessage: String, repoSlug: String = DEFAULT_UPDATE_REPO): String {
            var sanitized = rawMessage.trim()
            if (repoSlug.isNotBlank()) {
                sanitized = sanitized.replace(repoSlug, "official-channel", ignoreCase = true)
            }
            sanitized = sanitized
                .replace(Regex("https?://[^\\s]+"), "update-server")
                .ifBlank { "Update server connection error" }
            return sanitized
        }

        fun buildVersionedApkName(release: AppReleaseInfo): String {
            val cleanTag = release.tagName.trim().ifBlank { "v${release.versionName}" }
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
            return sanitizeApkFileName("AegisGuard-$cleanTag.apk")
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
            val sorted = validReleases.sortedWith { a, b ->
                compareVersions(b.versionName, a.versionName)
            }
            return ParsedReleaseList(
                bestRelease = sorted.firstOrNull(),
                hadNonDraftRelease = hadNonDraft,
                releases = sorted
            )
        }

        fun parseReleasesAtomEntries(xmlText: String): List<AtomReleaseEntry> {
            val matches = ATOM_ENTRY_REGEX.findAll(xmlText)
            val entries = mutableListOf<AtomReleaseEntry>()
            for (m in matches) {
                val block = m.groupValues.getOrElse(1) { "" }
                val tag = ATOM_TAG_LINK_REGEX.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                if (tag.isBlank()) continue
                val title = ATOM_TITLE_REGEX.find(block)?.groupValues?.getOrNull(1)
                    ?.replace(Regex("<[^>]+>"), "")
                    ?.trim()
                    .orEmpty()
                val updated = ATOM_UPDATED_REGEX.find(block)?.groupValues?.getOrNull(1)
                    ?.trim()
                    .orEmpty()
                entries.add(AtomReleaseEntry(tagName = tag, title = title, updatedAt = updated))
            }
            return entries
        }

        fun parseExpandedAssetsApk(
            html: String,
            repoSlug: String,
            tagName: String
        ): ExpandedAssetMatch? {
            val escapedSlug = Regex.escape(repoSlug)
            val escapedTag = Regex.escape(tagName)
            val hrefRegex = Regex("href=\"(/$escapedSlug/releases/download/$escapedTag/([^\"]+\\.apk))\"", RegexOption.IGNORE_CASE)
            val hrefMatch = hrefRegex.find(html) ?: return null
            val relPath = hrefMatch.groupValues[1]
            val apkName = hrefMatch.groupValues[2].substringAfterLast('/')
            val tailWindow = html.substring(
                hrefMatch.range.first,
                minOf(html.length, hrefMatch.range.last + 2500)
            )
            val sizeMatch = SIZE_TEXT_REGEX.find(tailWindow)
            val estimatedBytes = if (sizeMatch != null) {
                val value = sizeMatch.groupValues[1].toDoubleOrNull() ?: 0.0
                when (sizeMatch.groupValues[2].uppercase(Locale.US)) {
                    "GB" -> (value * 1024.0 * 1024.0 * 1024.0).toLong()
                    "MB" -> (value * 1024.0 * 1024.0).toLong()
                    "KB" -> (value * 1024.0).toLong()
                    else -> value.toLong()
                }
            } else {
                0L
            }
            return ExpandedAssetMatch(
                apkName = apkName,
                apkDownloadUrl = "https://github.com$relPath",
                estimatedSizeBytes = estimatedBytes
            )
        }

        private fun parseReleaseMap(root: Map<*, *>): AppReleaseInfo? {
            if (root["draft"] as? Boolean == true) return null

            val tagName = (root["tag_name"] as? String).orEmpty().trim()
            if (tagName.isBlank()) return null

            val releaseName = (root["name"] as? String).orEmpty().ifBlank { tagName }
            val releaseNotes = (root["body"] as? String).orEmpty().trim()
            val publishedAt = (root["published_at"] as? String)
                ?: (root["created_at"] as? String)
                ?: ""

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
                apkSizeBytes = apkSize,
                publishedAt = publishedAt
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
                                if (pos + 4 <= text.length) {
                                    val hex = text.substring(pos, pos + 4)
                                    pos += 4
                                    val code = hex.toIntOrNull(16)
                                    if (code != null) sb.append(code.toChar())
                                }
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
