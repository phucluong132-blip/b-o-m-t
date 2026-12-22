package com.example.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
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
    val publishedAt: String = "",
    val versionCode: Int? = null
)

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data class UpToDate(val currentVersion: String) : AppUpdateStatus
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateStatus
    data class Downloading(
        val release: AppReleaseInfo,
        val downloadId: Long,
        val percent: Int,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val isPaused: Boolean = false
    ) : AppUpdateStatus
    data class DownloadCompleted(
        val release: AppReleaseInfo,
        val downloadId: Long,
        val fileName: String
    ) : AppUpdateStatus
    data class Error(val message: String) : AppUpdateStatus
}

sealed interface UpdateDownloadStartResult {
    data class Enqueued(val downloadId: Long, val fileName: String) : UpdateDownloadStartResult
    data object OpenedInBrowser : UpdateDownloadStartResult
    data class Failed(val reason: String) : UpdateDownloadStartResult
}

data class UpdateDownloadProgress(
    val downloadId: Long,
    val tagName: String,
    val status: Status,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val percent: Int,
    val reasonCode: Int = 0
) {
    enum class Status {
        QUEUED,
        RUNNING,
        PAUSED,
        SUCCESSFUL,
        FAILED,
        UNKNOWN
    }
}

sealed interface RollbackStatus {
    data object Hidden : RollbackStatus
    data object LoadingHistory : RollbackStatus
    data class SelectingVersion(val releases: List<AppReleaseInfo>) : RollbackStatus
    data class Error(
        val message: String,
        val releases: List<AppReleaseInfo> = emptyList()
    ) : RollbackStatus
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
        currentVersionName: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): ReleaseCheckResult = withContext(Dispatchers.IO) {
        val primarySlug = normalizeRepoSlug(repoInput)
            ?: return@withContext ReleaseCheckResult.Failure("Invalid update channel configuration")

        try {
            val probe = probeRepoForRelease(primarySlug, currentVersionName)
            when (probe.outcome) {
                ProbeOutcome.FOUND_RELEASE -> {
                    val release = probe.release
                    if (release != null) {
                        return@withContext if (
                            isNewerRelease(release, currentVersionName, currentVersionCode)
                        ) {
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
                    if (parsed.hadNonDraftRelease) {
                        return@withContext ReleaseHistoryResult.Failure("No published releases found")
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

        val tag = candidateTag
        if (tag != null) {
            val resolved = resolveWebReleaseForTag(
                repoSlug = repoSlug,
                tagName = tag,
                releaseName = "LDP VPN $tag",
                publishedAt = "",
                currentVersionName = currentVersionName
            )
            if (resolved != null) return resolved
        }

        // Step B: Fallback to releases.atom feed
        val atomReleases = fetchReleasesViaWebAtom(repoSlug, currentVersionName, maxItems = 5)
        return atomReleases.maxWithOrNull { a, b -> compareReleases(a, b) }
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
        return result.sortedWith { a, b -> compareReleases(b, a) }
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
                            publishedAt = publishedAt,
                            versionCode = parseBuildCode(tagName, parsedAsset.apkName)
                        )
                    }
                }
            }
        }

        // Direct fallback check on standard CI artifact filename app-debug.apk
        val defaultApkUrl = "https://github.com/$repoSlug/releases/download/$tagName/app-debug.apk"
        val headReq = Request.Builder()
            .url(defaultApkUrl)
            .header("User-Agent", "LDPVPN-Android/$currentVersionName")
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
                        publishedAt = publishedAt,
                        versionCode = parseBuildCode(tagName, "app-debug.apk")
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
            .header("User-Agent", "LDPVPN-Android/$currentVersionName")
            .get()
            .build()
    }

    private fun buildWebGetRequest(url: String, currentVersionName: String): Request {
        return Request.Builder()
            .url(url)
            .header("User-Agent", "LDPVPN-Android/$currentVersionName")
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

    /**
     * Opens the release download URL in the system browser via zero-permission Intent.ACTION_VIEW.
     * Compliant with Google Play Creator Program (no REQUEST_INSTALL_PACKAGES or in-app APK install).
     */
    fun openReleaseInBrowser(release: AppReleaseInfo): Result<Unit> {
        val url = resolveBrowserDownloadUrl(release)
            ?: return Result.failure(IllegalArgumentException("Insecure or missing release URL"))
        return try {
            val viewIntent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Enqueues the APK download in the system DownloadManager (runs outside the app process,
     * survives backgrounding, screen off, and process eviction).
     * Falls back to Intent.ACTION_VIEW when no direct HTTPS .apk asset URL is present.
     * Does NOT use REQUEST_INSTALL_PACKAGES or in-app APK installation.
     */
    fun startUpdateDownload(release: AppReleaseInfo): UpdateDownloadStartResult {
        if (!canEnqueueDirectApkDownload(release)) {
            return openReleaseInBrowser(release).fold(
                onSuccess = { UpdateDownloadStartResult.OpenedInBrowser },
                onFailure = { UpdateDownloadStartResult.Failed(it.localizedMessage ?: it.message ?: "No browser app found") }
            )
        }

        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return openReleaseInBrowser(release).fold(
                onSuccess = { UpdateDownloadStartResult.OpenedInBrowser },
                onFailure = { UpdateDownloadStartResult.Failed("DownloadManager unavailable") }
            )

        val directUrl = release.apkDownloadUrl.trim()
        val fileName = buildVersionedApkName(release)
        val versionLabel = release.tagName.trim().ifBlank { "v${release.versionName}" }

        return try {
            val request = DownloadManager.Request(directUrl.toUri()).apply {
                setTitle("LDP VPN $versionLabel")
                setDescription(fileName)
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedNetworkTypes(
                    DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE
                )
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                } else {
                    try {
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    } catch (_: SecurityException) {
                        setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
                    }
                }
            }
            val downloadId = dm.enqueue(request)
            UpdateDownloadStartResult.Enqueued(downloadId = downloadId, fileName = fileName)
        } catch (t: Throwable) {
            // Graceful fallback to browser if DownloadManager rejects the request on this device
            openReleaseInBrowser(release).fold(
                onSuccess = { UpdateDownloadStartResult.OpenedInBrowser },
                onFailure = {
                    UpdateDownloadStartResult.Failed(
                        t.localizedMessage ?: t.message ?: "Unable to start download"
                    )
                }
            )
        }
    }

    fun queryDownloadProgress(downloadId: Long, tagName: String = ""): UpdateDownloadProgress? {
        if (downloadId <= 0L) return null
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
        return runCatching {
            val query = DownloadManager.Query().setFilterById(downloadId)
            dm.query(query)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)

                val rawStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
                val bytesDownloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx).coerceAtLeast(0L) else 0L
                val totalBytes = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                val reasonCode = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0

                val status = when (rawStatus) {
                    DownloadManager.STATUS_PENDING -> UpdateDownloadProgress.Status.QUEUED
                    DownloadManager.STATUS_RUNNING -> UpdateDownloadProgress.Status.RUNNING
                    DownloadManager.STATUS_PAUSED -> UpdateDownloadProgress.Status.PAUSED
                    DownloadManager.STATUS_SUCCESSFUL -> UpdateDownloadProgress.Status.SUCCESSFUL
                    DownloadManager.STATUS_FAILED -> UpdateDownloadProgress.Status.FAILED
                    else -> UpdateDownloadProgress.Status.UNKNOWN
                }
                val percent = if (status == UpdateDownloadProgress.Status.SUCCESSFUL) {
                    100
                } else {
                    computeDownloadPercent(bytesDownloaded, totalBytes)
                }
                UpdateDownloadProgress(
                    downloadId = downloadId,
                    tagName = tagName,
                    status = status,
                    bytesDownloaded = bytesDownloaded,
                    totalBytes = totalBytes.coerceAtLeast(0L),
                    percent = percent,
                    reasonCode = reasonCode
                )
            }
        }.getOrNull()
    }

    fun cancelDownload(downloadId: Long): Boolean {
        if (downloadId <= 0L) return false
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return false
        return runCatching { dm.remove(downloadId) > 0 }.getOrDefault(false)
    }

    fun openSystemDownloads(): Result<Unit> {
        return try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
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
        private val BUILD_CODE_TAG_REGEX = Regex("(?:^|[-_])b(\\d+)$", RegexOption.IGNORE_CASE)
        private val BUILD_CODE_APK_REGEX = Regex("(?:^|[-_])b(\\d+)(?=[-_.]|$)", RegexOption.IGNORE_CASE)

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

        fun resolveBrowserDownloadUrl(release: AppReleaseInfo): String? {
            val direct = release.apkDownloadUrl.trim()
            if (direct.startsWith("https://", ignoreCase = true)) {
                return direct
            }
            val cleanTag = release.tagName.trim()
            return if (cleanTag.isNotBlank()) {
                "https://github.com/$DEFAULT_UPDATE_REPO/releases/tag/$cleanTag"
            } else {
                null
            }
        }

        fun canEnqueueDirectApkDownload(release: AppReleaseInfo): Boolean {
            val direct = release.apkDownloadUrl.trim()
            if (!direct.startsWith("https://", ignoreCase = true)) return false
            val withoutQuery = direct.substringBefore('?').substringBefore('#')
            return withoutQuery.endsWith(".apk", ignoreCase = true)
        }

        fun computeDownloadPercent(bytesDownloaded: Long, totalBytes: Long): Int {
            if (totalBytes <= 0L || bytesDownloaded <= 0L) return 0
            return ((bytesDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
        }

        fun buildVersionedApkName(release: AppReleaseInfo): String {
            val cleanTag = release.tagName.trim().ifBlank { "v${release.versionName}" }
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
            return sanitizeApkFileName("LDPVPN-$cleanTag.apk")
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
                compareReleases(b, a)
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
            val hrefMatch = hrefRegex.findAll(html)
                .maxByOrNull { apkAssetRank(it.groupValues[2]) }
                ?: return null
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
            val apkAsset = assets.mapNotNull { item ->
                val asset = item as? Map<*, *> ?: return@mapNotNull null
                val name = asset["name"] as? String ?: ""
                val url = asset["browser_download_url"] as? String ?: ""
                if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                    Triple(name, url, (asset["size"] as? Number)?.toLong() ?: 0L)
                } else {
                    null
                }
            }.maxByOrNull { apkAssetRank(it.first) } ?: return null

            val normalizedVersion = stripVersionPrefix(tagName)
            return AppReleaseInfo(
                tagName = tagName,
                versionName = normalizedVersion,
                releaseName = releaseName,
                releaseNotes = releaseNotes,
                apkName = apkAsset.first,
                apkDownloadUrl = apkAsset.second,
                apkSizeBytes = apkAsset.third,
                publishedAt = publishedAt,
                versionCode = parseBuildCode(tagName, apkAsset.first)
            )
        }

        fun parseBuildCode(tagName: String, apkName: String = ""): Int? {
            val tagBuildCode = BUILD_CODE_TAG_REGEX.find(tagName)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (tagBuildCode != null) return tagBuildCode
            return BUILD_CODE_APK_REGEX.find(apkName)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        fun isNewerRelease(
            release: AppReleaseInfo,
            currentVersionName: String,
            currentVersionCode: Int
        ): Boolean {
            val remoteBuildCode = release.versionCode
                ?: parseBuildCode(release.tagName, release.apkName)
            if (remoteBuildCode != null) return remoteBuildCode > currentVersionCode
            return isNewerVersion(release.versionName, currentVersionName)
        }

        private fun compareReleases(a: AppReleaseInfo, b: AppReleaseInfo): Int {
            val aBuildCode = a.versionCode ?: parseBuildCode(a.tagName, a.apkName)
            val bBuildCode = b.versionCode ?: parseBuildCode(b.tagName, b.apkName)
            return if (aBuildCode != null && bBuildCode != null) {
                aBuildCode.compareTo(bBuildCode)
            } else {
                compareVersions(a.versionName, b.versionName)
            }
        }

        private fun apkAssetRank(name: String): Int {
            val lowerName = name.lowercase(Locale.US)
            return when {
                "signed" in lowerName && "unsigned" !in lowerName -> 3
                "release" in lowerName && "unsigned" !in lowerName -> 2
                else -> 1
            }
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
