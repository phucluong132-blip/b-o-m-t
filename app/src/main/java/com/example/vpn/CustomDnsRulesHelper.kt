package com.example.vpn

import com.example.data.local.RuleCategory

/**
 * Normalizes and validates user-defined DNS Blocklist / Allowlist entries, and hosts
 * compact built-in Ads/Trackers and Gambling/Phishing rule sets tuned for 3-4GB RAM devices.
 *
 * Subdomain matching (`*.domain.com`) is supported across both custom and built-in sets.
 */
object CustomDnsRulesHelper {
    const val MAX_CUSTOM_DNS_RULES = 50

    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

    /**
     * Compact built-in Ads & Trackers domains (exact or parent suffix match for *.domain.com).
     */
    val BUILTIN_ADS_TRACKERS: Set<String> = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "google-analytics.com",
        "analytics.google.com",
        "googletagmanager.com",
        "appsflyer.com",
        "adjust.com",
        "branch.io",
        "taboola.com",
        "outbrain.com",
        "unityads.unity3d.com",
        "applovin.com",
        "vungle.com",
        "ironsrc.com",
        "supersonicads.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "adnxs.com",
        "adsrvr.org",
        "scorecardresearch.com",
        "quantserve.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "hotjar.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "exoclick.com",
        "mgid.com",
        "revcontent.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "pixel.facebook.com",
        "an.facebook.com",
        "ads.yahoo.com",
        "advertising.com",
        "moatads.com",
        "chartboost.com",
        "inmobi.com",
        "tapjoy.com",
        "flurry.com"
    )

    /**
     * Compact built-in Gambling & Phishing domains (exact or parent suffix match for *.domain.com).
     */
    val BUILTIN_GAMBLING_PHISHING: Set<String> = setOf(
        "1xbet.com",
        "bet365.com",
        "sunwin.vin",
        "sunwin.club",
        "go88.vin",
        "go88.tv",
        "rikvip.win",
        "rikvip.club",
        "hitclub.vin",
        "hitclub.com",
        "kubet.com",
        "ku777.net",
        "fb88.com",
        "w88.com",
        "m88.com",
        "bk8.com",
        "fun88.com",
        "s666.com",
        "j88.com",
        "jun88.com",
        "hi88.com",
        "f8bet.com",
        "789bet.com",
        "new88.com",
        "shbet.com",
        "iwin.club",
        "b52.club",
        "manclub.vin",
        "zowin.vin",
        "debet.com",
        "sv388.com",
        "v9bet.com",
        "188bet.com",
        "dafabet.com",
        "sbobet.com",
        "bong88.com",
        "stake.com",
        "roobet.com",
        "bit.ly.phish-check.invalid"
    )

    private val GAMBLING_PHISHING_REGEX = Regex(
        """(^|\.)((1xbet|bet365|sunwin|go88|rikvip|hitclub|kubet|ku777|fb88|w88|m88|bk8|fun88|jun88|hi88|f8bet|789bet|new88|shbet|bong88|sv388|sbobet|zowin|manclub)[0-9a-z-]*)\.[a-z]{2,10}$"""
    )

    private val PHISHING_KEYWORD_REGEX = Regex(
        """(^|[.-])(login-verify|verify-account|secure-bank|banking-login|wallet-claim|airdrop-claim|nhan-qua-mien-phi|trung-thuong-nhanh)([.-]|$)"""
    )

    fun normalizeDomain(raw: String): String? {
        var cleaned = raw.trim().lowercase()
        if (cleaned.isEmpty()) return null
        cleaned = cleaned
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("*.")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .trim()
            .trimEnd('.')
        if (cleaned.isEmpty() || cleaned.length > 253 || !cleaned.contains('.')) return null
        if (cleaned.startsWith('.') || cleaned.contains("..")) return null
        val labels = cleaned.split('.')
        if (labels.size < 2) return null
        if (labels.any { !DOMAIN_LABEL_REGEX.matches(it) }) return null
        return cleaned
    }

    /**
     * Checks whether [domain] matches any entry in [rules] either exactly or as a subdomain (`*.entry`).
     */
    fun matchesDomainOrSubdomain(domain: String, rules: Set<String>): Boolean {
        if (rules.isEmpty()) return false
        var current = domain.trim().lowercase().trimEnd('.')
        while (current.isNotEmpty()) {
            if (rules.contains(current)) return true
            val dotIdx = current.indexOf('.')
            if (dotIdx == -1) break
            current = current.substring(dotIdx + 1)
        }
        return false
    }

    /**
     * Evaluates built-in Ads/Trackers and Gambling/Phishing filters against [domain].
     */
    fun shouldBlockBuiltIn(
        domain: String,
        blockAdsAndTrackers: Boolean,
        blockGamblingPhishing: Boolean
    ): RuleCategory? {
        val clean = domain.trim().lowercase().trimEnd('.')
        if (clean.isEmpty()) return null
        if (blockGamblingPhishing) {
            if (matchesDomainOrSubdomain(clean, BUILTIN_GAMBLING_PHISHING) ||
                GAMBLING_PHISHING_REGEX.containsMatchIn(clean) ||
                PHISHING_KEYWORD_REGEX.containsMatchIn(clean)
            ) {
                return RuleCategory.GAMBLING
            }
        }
        if (blockAdsAndTrackers) {
            if (matchesDomainOrSubdomain(clean, BUILTIN_ADS_TRACKERS)) {
                return RuleCategory.AD
            }
        }
        return null
    }

    /**
     * Unified domain decision helper reused by both on-device DNS filtering and HotspotProxyServer.
     */
    fun shouldBlockDomain(
        domain: String,
        customBlocklist: Set<String>,
        customAllowlist: Set<String>,
        blockAdsAndTrackers: Boolean,
        blockGamblingPhishing: Boolean
    ): RuleCategory? {
        val clean = domain.trim().lowercase().trimEnd('.')
        if (clean.isEmpty()) return null
        if (matchesDomainOrSubdomain(clean, customAllowlist)) return null
        if (matchesDomainOrSubdomain(clean, customBlocklist)) return RuleCategory.CUSTOM_BLOCK
        return shouldBlockBuiltIn(clean, blockAdsAndTrackers, blockGamblingPhishing)
    }

    fun totalCount(blocklist: Set<String>, allowlist: Set<String>): Int {
        return (blocklist + allowlist).size
    }

    fun addToBlocklist(
        blocklist: Set<String>,
        allowlist: Set<String>,
        rawDomain: String
    ): Result<Pair<Set<String>, Set<String>>> {
        val domain = normalizeDomain(rawDomain)
            ?: return Result.failure(IllegalArgumentException("INVALID_DOMAIN"))
        val alreadyExists = blocklist.contains(domain) || allowlist.contains(domain)
        if (!alreadyExists && totalCount(blocklist, allowlist) >= MAX_CUSTOM_DNS_RULES) {
            return Result.failure(IllegalStateException("LIMIT_REACHED"))
        }
        return Result.success((blocklist + domain) to (allowlist - domain))
    }

    fun addToAllowlist(
        blocklist: Set<String>,
        allowlist: Set<String>,
        rawDomain: String
    ): Result<Pair<Set<String>, Set<String>>> {
        val domain = normalizeDomain(rawDomain)
            ?: return Result.failure(IllegalArgumentException("INVALID_DOMAIN"))
        val alreadyExists = blocklist.contains(domain) || allowlist.contains(domain)
        if (!alreadyExists && totalCount(blocklist, allowlist) >= MAX_CUSTOM_DNS_RULES) {
            return Result.failure(IllegalStateException("LIMIT_REACHED"))
        }
        return Result.success((blocklist - domain) to (allowlist + domain))
    }

    fun removeDomain(
        blocklist: Set<String>,
        allowlist: Set<String>,
        domain: String
    ): Pair<Set<String>, Set<String>> {
        val target = domain.trim().lowercase().trimEnd('.')
        return (blocklist - target) to (allowlist - target)
    }
}
