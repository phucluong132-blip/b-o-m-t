package com.example.vpn

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

enum class BlockCategory(val labelVi: String) {
    NONE("Cho phép"),
    ADS_TRACKERS("QC"),
    GAMBLING("Cá cược"),
    ADULT_NSFW("18+"),
    PIRACY_SPAM("Lậu/Rác"),
    PHISHING_MALWARE("Lừa đảo"),
    DYNAMIC_LIST("Blocklist động"),
    CUSTOM("Tự chặn")
}

data class FilterDecision(
    val category: BlockCategory,
    val isCustomAllow: Boolean = false,
    val matchedRuleLabel: String = category.labelVi,
    val fromFocusSchedule: Boolean = false
)

data class BulkPasteReport(
    val validDomains: Set<String>,
    val skippedBlankOrComment: Int,
    val invalidCount: Int
)

/**
 * Lightweight HashSet-based DNS filter engine with O(1) dot-boundary subdomain matching.
 * Priority: Allowlist > Custom Blocklist > Dynamic Blocklist > 5 built-in categories (+ Focus Schedule extra tightening).
 */
class DomainFilterEngine {

    @Volatile private var adsSet: Set<String> = emptySet()
    @Volatile private var gamblingSet: Set<String> = emptySet()
    @Volatile private var adultSet: Set<String> = emptySet()
    @Volatile private var piracySet: Set<String> = emptySet()
    @Volatile private var phishingSet: Set<String> = emptySet()

    @Volatile private var customWhitelist: Set<String> = emptySet()
    @Volatile private var customBlacklist: Set<String> = emptySet()
    @Volatile private var dynamicMatcher: ((String) -> Boolean)? = null

    @Volatile var blockAdsEnabled: Boolean = true
    @Volatile var blockGamblingEnabled: Boolean = true
    @Volatile var blockAdultEnabled: Boolean = true
    @Volatile var blockPiracyEnabled: Boolean = true
    @Volatile var blockPhishingEnabled: Boolean = true

    @Volatile private var assetsLoaded: Boolean = false

    val adsCount: Int get() = adsSet.size
    val gamblingCount: Int get() = gamblingSet.size
    val adultCount: Int get() = adultSet.size
    val piracyCount: Int get() = piracySet.size
    val phishingCount: Int get() = phishingSet.size

    fun sampleDomainFor(category: BlockCategory): String? = when (category) {
        BlockCategory.ADS_TRACKERS -> adsSet.firstOrNull()
        BlockCategory.GAMBLING -> gamblingSet.firstOrNull()
        BlockCategory.ADULT_NSFW -> adultSet.firstOrNull()
        BlockCategory.PIRACY_SPAM -> piracySet.firstOrNull()
        BlockCategory.PHISHING_MALWARE -> phishingSet.firstOrNull()
        BlockCategory.CUSTOM -> customBlacklist.firstOrNull()
        else -> null
    }

    fun attachDynamicBlocklistMatcher(matcher: ((String) -> Boolean)?) {
        dynamicMatcher = matcher
    }

    suspend fun loadAssetsIfNeeded(context: Context) = withContext(Dispatchers.IO) {
        if (assetsLoaded) return@withContext
        val am = context.applicationContext.assets
        adsSet = readAssetDomainSet(am, ASSET_ADS)
        gamblingSet = readAssetDomainSet(am, ASSET_GAMBLING)
        adultSet = readAssetDomainSet(am, ASSET_ADULT)
        piracySet = readAssetDomainSet(am, ASSET_PIRACY)
        phishingSet = readAssetDomainSet(am, ASSET_PHISHING)
        assetsLoaded = true
    }

    internal fun setBuiltInSetsForTest(
        ads: Set<String> = emptySet(),
        gambling: Set<String> = emptySet(),
        adult: Set<String> = emptySet(),
        piracy: Set<String> = emptySet(),
        phishing: Set<String> = emptySet()
    ) {
        adsSet = ads.mapNotNull(::normalizeDomain).toHashSet()
        gamblingSet = gambling.mapNotNull(::normalizeDomain).toHashSet()
        adultSet = adult.mapNotNull(::normalizeDomain).toHashSet()
        piracySet = piracy.mapNotNull(::normalizeDomain).toHashSet()
        phishingSet = phishing.mapNotNull(::normalizeDomain).toHashSet()
        assetsLoaded = true
    }

    fun updateRules(
        blockAds: Boolean,
        blockGambling: Boolean,
        blockAdult: Boolean,
        blockPiracy: Boolean,
        blockPhishing: Boolean,
        whitelist: Set<String>,
        blacklist: Set<String>
    ) {
        blockAdsEnabled = blockAds
        blockGamblingEnabled = blockGambling
        blockAdultEnabled = blockAdult
        blockPiracyEnabled = blockPiracy
        blockPhishingEnabled = blockPhishing
        customWhitelist = whitelist.mapNotNull(::normalizeDomain).toHashSet()
        customBlacklist = blacklist.mapNotNull(::normalizeDomain).toHashSet()
    }

    fun evaluate(rawDomain: String): BlockCategory = evaluateDetailed(rawDomain).category

    /**
     * Checks domain against rules with optional active Focus Schedule tightening.
     * Strict priority: Allowlist > Custom Blocklist > Dynamic Blocklist > 5 categories.
     */
    fun evaluateDetailed(
        rawDomain: String,
        extraCategories: Set<BlockCategory> = emptySet(),
        extraBlockedDomains: Set<String> = emptySet()
    ): FilterDecision {
        val domain = normalizeDomain(rawDomain) ?: return FilterDecision(BlockCategory.NONE)
        if (matchesSetWithSubdomains(domain, customWhitelist)) {
            return FilterDecision(BlockCategory.NONE, isCustomAllow = true, matchedRuleLabel = "Luôn cho phép")
        }
        if (matchesSetWithSubdomains(domain, customBlacklist)) {
            return FilterDecision(BlockCategory.CUSTOM, matchedRuleLabel = "Luôn chặn")
        }
        if (extraBlockedDomains.isNotEmpty() && matchesSetWithSubdomains(domain, extraBlockedDomains)) {
            return FilterDecision(BlockCategory.CUSTOM, matchedRuleLabel = "Khung giờ tập trung", fromFocusSchedule = true)
        }
        if (dynamicMatcher?.invoke(domain) == true) {
            return FilterDecision(BlockCategory.DYNAMIC_LIST, matchedRuleLabel = "Blocklist động")
        }
        val phishingOn = blockPhishingEnabled || BlockCategory.PHISHING_MALWARE in extraCategories
        val adultOn = blockAdultEnabled || BlockCategory.ADULT_NSFW in extraCategories
        val gamblingOn = blockGamblingEnabled || BlockCategory.GAMBLING in extraCategories
        val piracyOn = blockPiracyEnabled || BlockCategory.PIRACY_SPAM in extraCategories
        val adsOn = blockAdsEnabled || BlockCategory.ADS_TRACKERS in extraCategories

        if (phishingOn && matchesSetWithSubdomains(domain, phishingSet)) {
            return FilterDecision(BlockCategory.PHISHING_MALWARE, fromFocusSchedule = !blockPhishingEnabled)
        }
        if (adultOn && matchesSetWithSubdomains(domain, adultSet)) {
            return FilterDecision(BlockCategory.ADULT_NSFW, fromFocusSchedule = !blockAdultEnabled)
        }
        if (gamblingOn && matchesSetWithSubdomains(domain, gamblingSet)) {
            return FilterDecision(BlockCategory.GAMBLING, fromFocusSchedule = !blockGamblingEnabled)
        }
        if (piracyOn && matchesSetWithSubdomains(domain, piracySet)) {
            return FilterDecision(BlockCategory.PIRACY_SPAM, fromFocusSchedule = !blockPiracyEnabled)
        }
        if (adsOn && matchesSetWithSubdomains(domain, adsSet)) {
            return FilterDecision(BlockCategory.ADS_TRACKERS, fromFocusSchedule = !blockAdsEnabled)
        }
        return FilterDecision(BlockCategory.NONE)
    }

    /**
     * Evaluates a CNAME alias chain for CNAME cloaking.
     * Returns pair of (blockedCname, FilterDecision) or null if entire chain is allowed.
     */
    fun evaluateCnameChain(
        cnameChain: List<String>,
        originalDomainAllowlisted: Boolean,
        extraCategories: Set<BlockCategory> = emptySet(),
        extraBlockedDomains: Set<String> = emptySet()
    ): Pair<String, FilterDecision>? {
        if (originalDomainAllowlisted || cnameChain.isEmpty()) return null
        for (alias in cnameChain) {
            val d = evaluateDetailed(alias, extraCategories, extraBlockedDomains)
            if (d.category != BlockCategory.NONE) {
                return alias to d
            }
        }
        return null
    }

    private fun matchesSetWithSubdomains(domain: String, set: Set<String>): Boolean {
        if (set.isEmpty()) return false
        var current = domain
        while (true) {
            if (set.contains(current)) return true
            val dotIdx = current.indexOf('.')
            if (dotIdx < 0 || dotIdx + 1 >= current.length) return false
            current = current.substring(dotIdx + 1)
        }
    }

    private fun readAssetDomainSet(am: android.content.res.AssetManager, fileName: String): Set<String> {
        val result = HashSet<String>(512)
        runCatching {
            am.open(fileName).use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        normalizeDomain(line)?.let { result.add(it) }
                        line = reader.readLine()
                    }
                }
            }
        }
        return result
    }

    companion object {
        const val ASSET_ADS = "ads_trackers.txt"
        const val ASSET_GAMBLING = "gambling.txt"
        const val ASSET_ADULT = "adult_nsfw.txt"
        const val ASSET_PIRACY = "piracy_spam.txt"
        const val ASSET_PHISHING = "phishing_malware.txt"

        fun validateDomainStrict(raw: String): Result<String> {
            var s = raw.removePrefix("\uFEFF").trim().lowercase()
            if (s.isEmpty()) {
                return Result.failure(IllegalArgumentException("Vui lòng nhập tên miền (vd: example.com)."))
            }
            if (s.contains(' ') || s.contains('\t')) {
                return Result.failure(IllegalArgumentException("Tên miền không được chứa khoảng trắng."))
            }
            if (s.startsWith("http://")) s = s.removePrefix("http://")
            else if (s.startsWith("https://")) s = s.removePrefix("https://")
            s = s.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
            s = s.removePrefix("*.").removePrefix(".").trimEnd('.')

            if (s.isEmpty()) {
                return Result.failure(IllegalArgumentException("Tên miền không hợp lệ."))
            }
            if (s.length > 253) {
                return Result.failure(IllegalArgumentException("Tên miền quá dài (tối đa 253 ký tự)."))
            }
            if (!s.contains('.') || s.contains("..")) {
                return Result.failure(IllegalArgumentException("Tên miền cần có dấu chấm hợp lệ (vd: example.com)."))
            }
            val labels = s.split('.')
            for (label in labels) {
                if (label.isEmpty() || label.length > 63) {
                    return Result.failure(IllegalArgumentException("Nhãn tên miền không hợp lệ (1–63 ký tự)."))
                }
                if (label.startsWith('-') || label.endsWith('-')) {
                    return Result.failure(IllegalArgumentException("Nhãn tên miền không được bắt đầu/kết thúc bằng dấu '-'."))
                }
                for (ch in label) {
                    val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '-'
                    if (!ok) {
                        return Result.failure(IllegalArgumentException("Tên miền chứa ký tự không hợp lệ: '$ch'."))
                    }
                }
            }
            return Result.success(s)
        }

        fun normalizeDomain(raw: String): String? {
            var s = raw.removePrefix("\uFEFF").trim().lowercase()
            if (s.isEmpty() || s.startsWith('#') || s.startsWith('!')) return null
            val hashIdx = s.indexOf('#')
            if (hashIdx > 0) s = s.substring(0, hashIdx).trim()
            if (s.contains(' ') || s.contains('\t')) {
                val parts = s.split(Regex("\\s+")).filter { it.isNotBlank() }
                s = parts.lastOrNull() ?: return null
            }
            return validateDomainStrict(s).getOrNull()
        }

        /**
         * Bulk paste parser returning valid domains plus exact counts of skipped blank/# comment lines
         * and invalid non-comment lines.
         */
        fun parseBulkPasteReport(rawText: String, maxCount: Int = 500): BulkPasteReport {
            val out = LinkedHashSet<String>()
            var skipped = 0
            var invalid = 0
            val normalized = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
            for (rawLine in normalized.lineSequence()) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty() || trimmed.startsWith('#') || trimmed.startsWith('!')) {
                    skipped++
                    continue
                }
                val clean = normalizeDomain(trimmed)
                if (clean != null) {
                    if (out.size < maxCount) out.add(clean)
                } else {
                    invalid++
                }
            }
            return BulkPasteReport(
                validDomains = out,
                skippedBlankOrComment = skipped,
                invalidCount = invalid
            )
        }

        fun parseMultiLineDomains(rawText: String, maxCount: Int = 500): Set<String> =
            parseBulkPasteReport(rawText, maxCount).validDomains
    }
}
