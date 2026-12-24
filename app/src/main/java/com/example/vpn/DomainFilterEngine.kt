package com.example.vpn

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

enum class BlockCategory {
    NONE,
    ADS_TRACKERS,
    GAMBLING,
    ADULT_NSFW,
    PIRACY_SPAM,
    PHISHING_MALWARE,
    CUSTOM
}

/**
 * Lightweight HashSet-based DNS filter engine with O(1) dot-boundary subdomain matching.
 * Supports 5 independent built-in asset categories plus user Whitelist & Blacklist.
 */
class DomainFilterEngine {

    @Volatile private var adsSet: Set<String> = emptySet()
    @Volatile private var gamblingSet: Set<String> = emptySet()
    @Volatile private var adultSet: Set<String> = emptySet()
    @Volatile private var piracySet: Set<String> = emptySet()
    @Volatile private var phishingSet: Set<String> = emptySet()

    @Volatile private var customWhitelist: Set<String> = emptySet()
    @Volatile private var customBlacklist: Set<String> = emptySet()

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

    /**
     * Checks domain against rules using strict dot-boundary parent walking:
     * Priority: Whitelist > Custom Blacklist > Phishing/Malware > Adult/NSFW > Gambling > Piracy/Spam > Ads/Trackers.
     */
    fun evaluate(rawDomain: String): BlockCategory {
        val domain = normalizeDomain(rawDomain) ?: return BlockCategory.NONE
        if (matchesSetWithSubdomains(domain, customWhitelist)) return BlockCategory.NONE
        if (matchesSetWithSubdomains(domain, customBlacklist)) return BlockCategory.CUSTOM
        if (blockPhishingEnabled && matchesSetWithSubdomains(domain, phishingSet)) {
            return BlockCategory.PHISHING_MALWARE
        }
        if (blockAdultEnabled && matchesSetWithSubdomains(domain, adultSet)) {
            return BlockCategory.ADULT_NSFW
        }
        if (blockGamblingEnabled && matchesSetWithSubdomains(domain, gamblingSet)) {
            return BlockCategory.GAMBLING
        }
        if (blockPiracyEnabled && matchesSetWithSubdomains(domain, piracySet)) {
            return BlockCategory.PIRACY_SPAM
        }
        if (blockAdsEnabled && matchesSetWithSubdomains(domain, adsSet)) {
            return BlockCategory.ADS_TRACKERS
        }
        return BlockCategory.NONE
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

        fun normalizeDomain(raw: String): String? {
            var s = raw.removePrefix("\uFEFF").trim().lowercase()
            if (s.isEmpty() || s.startsWith('#') || s.startsWith('!')) return null
            // Strip inline comments
            val hashIdx = s.indexOf('#')
            if (hashIdx > 0) s = s.substring(0, hashIdx).trim()
            // Handle hosts-file syntax like "0.0.0.0 bad.com"
            if (s.contains(' ') || s.contains('\t')) {
                val parts = s.split(Regex("\\s+")).filter { it.isNotBlank() }
                s = parts.lastOrNull() ?: return null
            }
            if (s.startsWith("http://")) s = s.removePrefix("http://")
            else if (s.startsWith("https://")) s = s.removePrefix("https://")
            s = s.substringBefore('/').substringBefore('?').substringBefore(':')
            s = s.removePrefix("*.").removePrefix(".").trimEnd('.')
            if (s.isEmpty() || !s.contains('.') || s.contains("..")) return null
            for (ch in s) {
                val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '-' || ch == '.'
                if (!ok) return null
            }
            return s
        }

        fun parseMultiLineDomains(rawText: String, maxCount: Int = 500): Set<String> {
            val out = LinkedHashSet<String>()
            val normalized = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
            for (line in normalized.lineSequence()) {
                for (token in line.split(',', ';')) {
                    val clean = normalizeDomain(token)
                    if (clean != null) {
                        out.add(clean)
                        if (out.size >= maxCount) return out
                    }
                }
            }
            return out
        }
    }
}
