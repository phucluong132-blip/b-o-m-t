package com.example.vpn

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class BlocklistUpdateStatus(val labelVi: String) {
    NEVER("Chưa tải"),
    UPDATED("Đã cập nhật"),
    NOT_MODIFIED("Không đổi (304)"),
    ERROR("Lỗi")
}

data class BlocklistSource(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val domainCount: Int = 0,
    val diskBytes: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val lastError: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastStatus: BlocklistUpdateStatus = BlocklistUpdateStatus.NEVER
)

data class DynamicBlocklistSnapshot(
    val sources: List<BlocklistSource> = emptyList(),
    val totalDomains: Int = 0,
    val totalDiskBytes: Long = 0L,
    val lastUpdatedMs: Long = 0L
) {
    fun buildStatusSummaryVi(): String {
        val enabled = sources.filter { it.enabled }
        val updated = enabled.count { it.lastStatus == BlocklistUpdateStatus.UPDATED }
        val unchanged = enabled.count { it.lastStatus == BlocklistUpdateStatus.NOT_MODIFIED }
        val failed = enabled.count { it.lastStatus == BlocklistUpdateStatus.ERROR }
        val parts = mutableListOf<String>()
        if (updated > 0) parts.add("$updated đã cập nhật")
        if (unchanged > 0) parts.add("$unchanged không đổi")
        if (failed > 0) parts.add("$failed lỗi")
        return parts.joinToString(" · ").ifBlank { "Chưa cập nhật" }
    }
}

/**
 * Manual-update HTTPS Blocklist manager (Hosts + Adblock formats, ZERO WorkManager).
 * - Streams up to [MAX_TOTAL_BYTES] (100 MB) across enabled sources.
 * - Compiles domains into a sorted, deduplicated 64-bit FNV-1a hash binary file on disk
 *   (`filesDir/blocklists/merged_hashes.bin`) so lookup is O(log N) with minimal RAM.
 * - On download/parse error, empty payload, or non-HTTPS URL: keeps previous cached index intact!
 */
class DynamicBlocklistManager(
    context: Context? = null,
    customBaseDir: File? = null
) {
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val baseDir: File = customBaseDir
        ?: File(context!!.applicationContext.filesDir, "blocklists")
    private val indexFile: File = File(baseDir, "merged_hashes.bin")
    private val indexTempFile: File = File(baseDir, "merged_hashes.tmp")
    private val lock = Any()

    @Volatile
    private var inMemoryIndex: LongArray? = null

    @Volatile
    private var indexCount: Int = 0

    init {
        if (!baseDir.exists()) baseDir.mkdirs()
        reloadIndexMetadata()
    }

    fun getSnapshot(): DynamicBlocklistSnapshot {
        val sources = loadSources()
        val diskBytes = if (indexFile.exists()) indexFile.length() else 0L
        val latestMs = sources.maxOfOrNull { it.lastUpdatedMs } ?: 0L
        val count = synchronized(lock) {
            if (indexFile.exists()) (indexFile.length() / 8L).toInt() else 0
        }
        return DynamicBlocklistSnapshot(
            sources = sources,
            totalDomains = count,
            totalDiskBytes = diskBytes,
            lastUpdatedMs = latestMs
        )
    }

    fun loadSources(): List<BlocklistSource> {
        val p = prefs ?: return emptyList()
        val raw = p.getString(KEY_SOURCES, null) ?: return defaultSuggestedSources()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<BlocklistSource>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                if (!url.startsWith("https://")) continue
                list.add(
                    BlocklistSource(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = o.optString("name").ifBlank { "Nguồn lọc" },
                        url = url,
                        enabled = o.optBoolean("enabled", true),
                        domainCount = o.optInt("domainCount", 0),
                        diskBytes = o.optLong("diskBytes", 0L),
                        lastUpdatedMs = o.optLong("lastUpdatedMs", 0L),
                        lastError = o.optString("lastError").takeIf { it.isNotBlank() },
                        etag = o.optString("etag").takeIf { it.isNotBlank() },
                        lastModified = o.optString("lastModified").takeIf { it.isNotBlank() },
                        lastStatus = runCatching {
                            BlocklistUpdateStatus.valueOf(o.optString("lastStatus"))
                        }.getOrDefault(
                            when {
                                o.optString("lastError").isNotBlank() -> BlocklistUpdateStatus.ERROR
                                o.optLong("lastUpdatedMs", 0L) > 0L -> BlocklistUpdateStatus.UPDATED
                                else -> BlocklistUpdateStatus.NEVER
                            }
                        )
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun saveSources(sources: List<BlocklistSource>) {
        val p = prefs ?: return
        val arr = JSONArray()
        for (s in sources) {
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("url", s.url)
                    put("enabled", s.enabled)
                    put("domainCount", s.domainCount)
                    put("diskBytes", s.diskBytes)
                    put("lastUpdatedMs", s.lastUpdatedMs)
                    put("lastError", s.lastError.orEmpty())
                    put("etag", s.etag.orEmpty())
                    put("lastModified", s.lastModified.orEmpty())
                    put("lastStatus", s.lastStatus.name)
                }
            )
        }
        p.edit { putString(KEY_SOURCES, arr.toString()) }
    }

    fun addSource(name: String, rawUrl: String): Result<List<BlocklistSource>> {
        val url = rawUrl.trim()
        if (!url.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("Chỉ chấp nhận URL HTTPS (https://...)."))
        }
        if (url.contains(' ') || url.any { it.code < 0x20 || it.code == 0x7F } || url.length < 12) {
            return Result.failure(IllegalArgumentException("URL Blocklist không hợp lệ."))
        }
        val cleanName = name.trim().ifBlank { url.removePrefix("https://").substringBefore('/') }
        val current = loadSources().toMutableList()
        if (current.any { it.url.equals(url, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("Nguồn này đã tồn tại."))
        }
        if (current.size >= MAX_SOURCES) {
            return Result.failure(IllegalArgumentException("Tối đa $MAX_SOURCES nguồn Blocklist."))
        }
        current.add(
            BlocklistSource(
                id = UUID.randomUUID().toString(),
                name = cleanName.take(48),
                url = url,
                enabled = true
            )
        )
        saveSources(current)
        return Result.success(current)
    }

    fun toggleSource(id: String, enabled: Boolean): List<BlocklistSource> {
        val updated = loadSources().map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveSources(updated)
        return updated
    }

    fun removeSource(id: String): List<BlocklistSource> {
        val updated = loadSources().filterNot { it.id == id }
        saveSources(updated)
        File(baseDir, "src_$id.bin").delete()
        rebuildMergedFromCachedSources(updated)
        return updated
    }

    fun clearCache() {
        synchronized(lock) {
            inMemoryIndex = null
            indexCount = 0
            if (indexFile.exists()) indexFile.delete()
            if (indexTempFile.exists()) indexTempFile.delete()
            baseDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("src_") || f.name.endsWith(".tmp")) f.delete()
            }
        }
        val reset = loadSources().map {
            it.copy(
                domainCount = 0,
                diskBytes = 0L,
                lastUpdatedMs = 0L,
                lastError = null,
                etag = null,
                lastModified = null,
                lastStatus = BlocklistUpdateStatus.NEVER
            )
        }
        saveSources(reset)
    }

    /**
     * Checks whether [rawDomain] (or any dot-boundary parent domain) exists in the dynamic index.
     */
    fun matches(rawDomain: String): Boolean {
        val domain = DomainFilterEngine.normalizeDomain(rawDomain) ?: return false
        if (indexCount <= 0) return false
        var current = domain
        while (true) {
            if (containsHash(fnv1a64(current))) return true
            val dotIdx = current.indexOf('.')
            if (dotIdx < 0 || dotIdx + 1 >= current.length) return false
            current = current.substring(dotIdx + 1)
        }
    }

    fun containsHash(hash: Long): Boolean {
        val mem = inMemoryIndex
        if (mem != null) {
            return binarySearchUnsigned(mem, hash) >= 0
        }
        if (indexCount <= 0 || !indexFile.exists()) return false
        return synchronized(lock) {
            runCatching {
                RandomAccessFile(indexFile, "r").use { raf ->
                    var lo = 0L
                    var hi = (raf.length() / 8L) - 1L
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        raf.seek(mid * 8L)
                        val midVal = raf.readLong()
                        val cmp = compareUnsignedLong(midVal, hash)
                        when {
                            cmp < 0 -> lo = mid + 1L
                            cmp > 0 -> hi = mid - 1L
                            else -> return@use true
                        }
                    }
                    false
                }
            }.getOrDefault(false)
        }
    }

    /**
     * Ensures curated HTTPS sources (AdGuard DNS Filter, StevenBlack, OISD Small) are present
     * and enabled, then downloads all enabled lists sequentially.
     */
    suspend fun enableDefaultsAndUpdateAll(): Result<DynamicBlocklistSnapshot> = withContext(Dispatchers.IO) {
        val current = loadSources().toMutableList()
        for (def in defaultSuggestedSources()) {
            val existingIdx = current.indexOfFirst { it.url.equals(def.url, ignoreCase = true) }
            if (existingIdx >= 0) {
                current[existingIdx] = current[existingIdx].copy(enabled = true)
            } else if (current.size < MAX_SOURCES) {
                current.add(def.copy(enabled = true))
            }
        }
        saveSources(current)
        updateAllEnabled()
    }

    /**
     * Fetches all enabled HTTPS sources sequentially via streaming IO (max 100 MB total).
     * Never overwrites an existing source cache or merged index if a fetch fails or returns 0 domains.
     */
    suspend fun updateAllEnabled(): Result<DynamicBlocklistSnapshot> = withContext(Dispatchers.IO) {
        val sources = loadSources()
        val enabled = sources.filter { it.enabled }
        if (enabled.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Chưa bật nguồn Blocklist nào."))
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        var bytesDownloadedTotal = 0L
        var anyChanged = false
        var anyOk = false
        val updatedSources = ArrayList<BlocklistSource>(sources.size)
        val firstError = StringBuilder()

        try {
            for (src in sources) {
                if (!src.enabled) {
                    updatedSources.add(src)
                    continue
                }
                if (!src.url.startsWith("https://")) {
                    val err = "Chỉ hỗ trợ HTTPS."
                    if (firstError.isEmpty()) firstError.append("${src.name}: $err")
                    updatedSources.add(src.copy(lastError = err, lastStatus = BlocklistUpdateStatus.ERROR))
                    continue
                }
                val remainingBudget = (MAX_TOTAL_BYTES - bytesDownloadedTotal).coerceAtLeast(0L)
                if (remainingBudget <= 0L) {
                    val err = "Đã đạt giới hạn 100 MB."
                    if (firstError.isEmpty()) firstError.append("${src.name}: $err")
                    updatedSources.add(src.copy(lastError = err, lastStatus = BlocklistUpdateStatus.ERROR))
                    continue
                }
                val res = downloadSingleSource(client, src, remainingBudget)
                if (res.isSuccess) {
                    val info = res.getOrThrow()
                    anyOk = true
                    if (info.notModified) {
                        updatedSources.add(
                            src.copy(
                                lastError = null,
                                etag = info.etag ?: src.etag,
                                lastModified = info.lastModified ?: src.lastModified,
                                lastStatus = BlocklistUpdateStatus.NOT_MODIFIED
                            )
                        )
                    } else {
                        bytesDownloadedTotal += info.bytesRead
                        anyChanged = true
                        updatedSources.add(
                            src.copy(
                                domainCount = info.domainCount,
                                diskBytes = info.diskBytes,
                                lastUpdatedMs = System.currentTimeMillis(),
                                lastError = null,
                                etag = info.etag,
                                lastModified = info.lastModified,
                                lastStatus = BlocklistUpdateStatus.UPDATED
                            )
                        )
                    }
                } else {
                    val msg = res.exceptionOrNull()?.message ?: "Tải thất bại"
                    if (firstError.isEmpty()) firstError.append("${src.name}: $msg")
                    // Keep old cached metrics/file intact
                    updatedSources.add(src.copy(lastError = msg, lastStatus = BlocklistUpdateStatus.ERROR))
                }
            }
        } finally {
            runCatching { client.connectionPool.evictAll() }
            runCatching { client.dispatcher.executorService.shutdown() }
        }

        saveSources(updatedSources)
        if (anyOk) {
            if (anyChanged || !indexFile.exists()) {
                rebuildMergedFromCachedSources(updatedSources)
            }
            Result.success(getSnapshot())
        } else {
            Result.failure(
                IllegalStateException(
                    firstError.toString().ifBlank { "Không thể tải nguồn Blocklist nào (giữ nguyên cache cũ)." }
                )
            )
        }
    }

    internal data class SourceDownloadResult(
        val domainCount: Int,
        val bytesRead: Long,
        val diskBytes: Long,
        val notModified: Boolean = false,
        val etag: String? = null,
        val lastModified: String? = null
    )

    private fun downloadSingleSource(
        client: OkHttpClient,
        src: BlocklistSource,
        maxBytes: Long
    ): Result<SourceDownloadResult> {
        val targetFile = File(baseDir, "src_${src.id}.bin")
        val tmpFile = File(baseDir, "src_${src.id}.tmp")
        return try {
            val reqBuilder = Request.Builder()
                .url(src.url)
                .header("User-Agent", "LDP-VPN-Android")
            if (shouldSendConditionalHeaders(targetFile, src.domainCount, src.etag, src.lastModified)) {
                src.etag?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("If-None-Match", it) }
                src.lastModified?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("If-Modified-Since", it) }
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 304 && targetFile.exists() && targetFile.length() >= 8L) {
                    return Result.success(
                        SourceDownloadResult(
                            domainCount = src.domainCount,
                            bytesRead = 0L,
                            diskBytes = targetFile.length(),
                            notModified = true,
                            etag = resp.header("ETag") ?: src.etag,
                            lastModified = resp.header("Last-Modified") ?: src.lastModified
                        )
                    )
                }
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException("Lỗi HTTP ${resp.code} — giữ cache cũ."))
                }
                val finalUrl = resp.request.url.toString()
                if (!finalUrl.startsWith("https://")) {
                    return Result.failure(IllegalStateException("Chuyển hướng không phải HTTPS — đã từ chối."))
                }
                val body = resp.body ?: return Result.failure(IllegalStateException("Nội dung rỗng."))
                var bytesRead = 0L
                val hashes = HashSet<Long>(4096)
                BufferedReader(InputStreamReader(body.byteStream(), StandardCharsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        bytesRead += line.length + 1L
                        if (bytesRead > maxBytes) {
                            return Result.failure(IllegalStateException("Vượt quá trần an toàn 100 MB — giữ cache cũ."))
                        }
                        val domain = parseBlocklistLine(line)
                        if (domain != null) {
                            hashes.add(fnv1a64(domain))
                        }
                        line = reader.readLine()
                    }
                }
                if (hashes.isEmpty()) {
                    return Result.failure(IllegalStateException("Danh sách rỗng hoặc sai định dạng Hosts/Adblock."))
                }
                val sorted = sortUnsigned(hashes.toLongArray())
                if (!baseDir.exists()) baseDir.mkdirs()
                writeHashFile(tmpFile, sorted)
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                Result.success(
                    SourceDownloadResult(
                        domainCount = sorted.size,
                        bytesRead = bytesRead,
                        diskBytes = targetFile.length(),
                        notModified = false,
                        etag = resp.header("ETag"),
                        lastModified = resp.header("Last-Modified")
                    )
                )
            }
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            Result.failure(IllegalStateException(t.message ?: "Lỗi mạng — giữ cache cũ."))
        }
    }

    /**
     * Builds the unified sorted deduplicated hash index directly from cached `src_*.bin` files.
     */
    fun rebuildIndexFromHashLists(hashLists: List<LongArray>): Int {
        val mergedSet = HashSet<Long>(hashLists.sumOf { it.size }.coerceAtMost(200_000))
        for (arr in hashLists) {
            for (h in arr) mergedSet.add(h)
        }
        val sorted = sortUnsigned(mergedSet.toLongArray())
        synchronized(lock) {
            if (!baseDir.exists()) baseDir.mkdirs()
            writeHashFile(indexTempFile, sorted)
            if (!indexTempFile.renameTo(indexFile)) {
                indexTempFile.copyTo(indexFile, overwrite = true)
                indexTempFile.delete()
            }
            indexCount = sorted.size
            inMemoryIndex = if (sorted.size <= MAX_RAM_HASH_COUNT) sorted else null
        }
        return sorted.size
    }

    private fun rebuildMergedFromCachedSources(sources: List<BlocklistSource>) {
        val enabledFiles = sources.filter { it.enabled }
            .map { File(baseDir, "src_${it.id}.bin") }
            .filter { it.exists() && it.length() >= 8L }
        if (enabledFiles.isEmpty()) {
            synchronized(lock) {
                inMemoryIndex = null
                indexCount = 0
                if (indexFile.exists()) indexFile.delete()
            }
            return
        }
        val lists = enabledFiles.mapNotNull { file ->
            runCatching { readHashFile(file) }.getOrNull()
        }
        rebuildIndexFromHashLists(lists)
    }

    private fun reloadIndexMetadata() {
        synchronized(lock) {
            if (!indexFile.exists() || indexFile.length() < 8L) {
                indexCount = 0
                inMemoryIndex = null
                return
            }
            val count = (indexFile.length() / 8L).toInt()
            indexCount = count
            // Keep compact LongArray in RAM only when <= ~2 MB (260k entries); larger indexes binary-search on disk!
            inMemoryIndex = if (count <= MAX_RAM_HASH_COUNT) {
                runCatching { readHashFile(indexFile) }.getOrNull()
            } else {
                null
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "ldp_dynamic_blocklists"
        private const val KEY_SOURCES = "sources_json"
        const val MAX_TOTAL_BYTES = 100L * 1024L * 1024L // 100 MB safety ceiling
        const val MAX_SOURCES = 10
        private const val MAX_RAM_HASH_COUNT = 260_000 // ~2 MB heap max

        fun shouldSendConditionalHeaders(
            cachedFile: File,
            cachedDomainCount: Int,
            etag: String?,
            lastModified: String?
        ): Boolean {
            if (!cachedFile.exists() || cachedFile.length() < 8L || cachedDomainCount <= 0) return false
            return !etag.isNullOrBlank() || !lastModified.isNullOrBlank()
        }

        /** Pure helper evaluating HTTP response code with cached state (used in unit tests). */
        fun evaluateConditionalResponse(
            httpCode: Int,
            hasCachedFile: Boolean,
            cachedDomainCount: Int
        ): BlocklistUpdateStatus = when {
            httpCode == 304 && hasCachedFile && cachedDomainCount > 0 -> BlocklistUpdateStatus.NOT_MODIFIED
            httpCode in 200..299 -> BlocklistUpdateStatus.UPDATED
            else -> BlocklistUpdateStatus.ERROR
        }

        private const val FNV_OFFSET_BASIS = -3750763034362895579L // 0xcbf29ce484222325
        private const val FNV_PRIME = 1099511628211L               // 0x100000001b3

        /** Deterministic 64-bit FNV-1a hash of lowercase normalized domain. */
        fun fnv1a64(domain: String): Long {
            var hash = FNV_OFFSET_BASIS
            val s = domain.lowercase()
            for (i in s.indices) {
                hash = hash xor (s[i].code.toLong() and 0xFFL)
                hash *= FNV_PRIME
            }
            return hash
        }

        /**
         * Parses a single line in Hosts format (`0.0.0.0 domain.com`, `127.0.0.1 domain.com`)
         * OR Adblock format (`||domain.com^`, `||domain.com^$third-party`).
         * Ignores comments, whitelist rules (`@@`), wildcards, localhost, and invalid tokens.
         */
        fun parseBlocklistLine(rawLine: String): String? {
            var line = rawLine.removePrefix("\uFEFF").trim()
            if (line.isEmpty() || line.startsWith('#') || line.startsWith('!') ||
                line.startsWith('[') || line.startsWith("@@")
            ) {
                return null
            }
            // Adblock rule: ||example.com^ or ||example.com^$options
            if (line.startsWith("||")) {
                var body = line.removePrefix("||")
                body = body.substringBefore('^').substringBefore('$').substringBefore('/').trim()
                if (body.isEmpty() || body.contains('*')) return null
                return DomainFilterEngine.validateDomainStrict(body).getOrNull()
            }
            // Skip other Adblock cosmetic/element rules
            if (line.contains("##") || line.contains("#@#") || line.startsWith('|')) return null
            // Hosts format: 0.0.0.0 example.com / 127.0.0.1 example.com
            val noInlineComment = line.substringBefore('#').trim()
            if (noInlineComment.isEmpty()) return null
            val parts = noInlineComment.split(Regex("\\s+")).filter { it.isNotBlank() }
            val candidate = when {
                parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::") -> parts[1]
                parts.size == 1 -> parts[0]
                else -> return null
            }
            if (candidate.equals("localhost", ignoreCase = true) ||
                candidate.equals("localhost.localdomain", ignoreCase = true) ||
                candidate == "0.0.0.0" || candidate == "127.0.0.1"
            ) {
                return null
            }
            return DomainFilterEngine.validateDomainStrict(candidate).getOrNull()
        }

        fun compareUnsignedLong(a: Long, b: Long): Int {
            val aFlip = a xor Long.MIN_VALUE
            val bFlip = b xor Long.MIN_VALUE
            return aFlip.compareTo(bFlip)
        }

        fun sortUnsigned(arr: LongArray): LongArray {
            if (arr.size <= 1) return arr
            // Flip sign bit so standard TimSort/Arrays.sort orders identically to unsigned 64-bit
            for (i in arr.indices) arr[i] = arr[i] xor Long.MIN_VALUE
            arr.sort()
            for (i in arr.indices) arr[i] = arr[i] xor Long.MIN_VALUE
            return arr
        }

        fun binarySearchUnsigned(sorted: LongArray, target: Long): Int {
            var lo = 0
            var hi = sorted.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val cmp = compareUnsignedLong(sorted[mid], target)
                when {
                    cmp < 0 -> lo = mid + 1
                    cmp > 0 -> hi = mid - 1
                    else -> return mid
                }
            }
            return -1
        }

        fun writeHashFile(file: File, sorted: LongArray) {
            DataOutputStream(BufferedOutputStream(FileOutputStream(file), 16 * 1024)).use { out ->
                for (h in sorted) out.writeLong(h)
            }
        }

        fun readHashFile(file: File): LongArray {
            val count = (file.length() / 8L).toInt()
            val arr = LongArray(count)
            DataInputStream(BufferedInputStream(FileInputStream(file), 16 * 1024)).use { input ->
                for (i in 0 until count) arr[i] = input.readLong()
            }
            return arr
        }

        fun defaultSuggestedSources(): List<BlocklistSource> = listOf(
            BlocklistSource(
                id = "preset_adguard_dns",
                name = "AdGuard DNS Filter",
                url = "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
                enabled = true
            ),
            BlocklistSource(
                id = "preset_stevenblack",
                name = "StevenBlack Hosts (QC + Độc hại)",
                url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
                enabled = true
            ),
            BlocklistSource(
                id = "preset_oisd_small",
                name = "OISD Small (Adblock)",
                url = "https://small.oisd.nl/abp",
                enabled = true
            )
        )
    }
}

