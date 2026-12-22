package com.example.vpn

import com.example.data.local.RuleCategory

/**
 * Normalizes and validates user-defined DNS Blocklist / Allowlist entries, and hosts
 * compact built-in Ads/Trackers and Gambling/Phishing rule sets tuned for 3-4GB RAM devices.
 *
 * Subdomain matching (`*.domain.com`) is supported across both custom and built-in sets.
 */
object CustomDnsRulesHelper {
    const val MAX_CUSTOM_DNS_RULES = 300

    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")
    private val BATCH_SPLIT_REGEX = Regex("[\\s,;]+")

    enum class DomainCheckSource {
        CUSTOM_ALLOWLIST,
        CUSTOM_BLOCKLIST,
        BUILTIN_GAMBLING_PHISHING,
        BUILTIN_ADS_TRACKERS,
        ALLOWED,
        INVALID
    }

    data class DomainCheckResult(
        val normalizedDomain: String,
        val isBlocked: Boolean,
        val source: DomainCheckSource,
        val matchedRule: String? = null
    )

    data class BatchDnsAddResult(
        val blocklist: Set<String>,
        val allowlist: Set<String>,
        val addedCount: Int,
        val invalidCount: Int,
        val hitLimit: Boolean
    )

    /**
     * Compact built-in Ads & Trackers domains (exact or parent suffix match for *.domain.com).
     */
    val BUILTIN_ADS_TRACKERS: HashSet<String> = hashSetOf(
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
    val BUILTIN_GAMBLING_PHISHING: HashSet<String> = hashSetOf(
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
     * Parses single or multi-line pasted text into normalized unique domains plus invalid count.
     */
    fun parseMultipleDomains(rawInput: String): Pair<List<String>, Int> {
        val tokens = rawInput.split(BATCH_SPLIT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList<String>() to 0
        val valid = LinkedHashSet<String>()
        var invalidCount = 0
        for (token in tokens) {
            val normalized = normalizeDomain(token)
            if (normalized != null) {
                valid.add(normalized)
            } else {
                invalidCount++
            }
        }
        return valid.toList() to invalidCount
    }

    /**
     * Validates a strict IPv4 DNS address (4 decimal octets 0..255, excluding 0.0.0.0 / 255.255.255.255).
     */
    fun isValidIpv4(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty() || clean.length > 15) return false
        val parts = clean.split('.')
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return false
            if (part.length > 1 && part.startsWith('0')) return false
            val value = part.toIntOrNull() ?: return false
            if (value !in 0..255) return false
            octets[i] = value
        }
        if (octets.all { it == 0 } || octets.all { it == 255 }) return false
        return true
    }

    /**
     * Returns the matched rule entry if [domain] matches [rules] exactly or as a subdomain (`*.entry`).
     */
    fun findMatchingRule(domain: String, rules: Set<String>): String? {
        if (rules.isEmpty()) return null
        var current = domain.trim().lowercase().trimEnd('.')
        while (current.isNotEmpty()) {
            if (rules.contains(current)) return current
            val dotIdx = current.indexOf('.')
            if (dotIdx == -1) break
            current = current.substring(dotIdx + 1)
        }
        return null
    }

    /**
     * Checks whether [domain] matches any entry in [rules] either exactly or as a subdomain (`*.entry`).
     */
    fun matchesDomainOrSubdomain(domain: String, rules: Set<String>): Boolean {
        return findMatchingRule(domain, rules) != null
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
     * Diagnoses a single domain or pasted URL against custom and built-in filter lists,
     * returning whether it is allowed or blocked and which source matched.
     */
    fun diagnoseDomain(
        rawDomain: String,
        customBlocklist: Set<String>,
        customAllowlist: Set<String>,
        blockAdsAndTrackers: Boolean,
        blockGamblingPhishing: Boolean
    ): DomainCheckResult {
        val normalized = normalizeDomain(rawDomain)
            ?: return DomainCheckResult("", false, DomainCheckSource.INVALID)

        val allowSet = if (customAllowlist is HashSet<String>) customAllowlist else HashSet(customAllowlist)
        val blockSet = if (customBlocklist is HashSet<String>) customBlocklist else HashSet(customBlocklist)

        findMatchingRule(normalized, allowSet)?.let { matched ->
            return DomainCheckResult(
                normalizedDomain = normalized,
                isBlocked = false,
                source = DomainCheckSource.CUSTOM_ALLOWLIST,
                matchedRule = matched
            )
        }

        findMatchingRule(normalized, blockSet)?.let { matched ->
            return DomainCheckResult(
                normalizedDomain = normalized,
                isBlocked = true,
                source = DomainCheckSource.CUSTOM_BLOCKLIST,
                matchedRule = matched
            )
        }

        if (blockGamblingPhishing) {
            val builtInGambling = findMatchingRule(normalized, BUILTIN_GAMBLING_PHISHING)
            if (builtInGambling != null ||
                GAMBLING_PHISHING_REGEX.containsMatchIn(normalized) ||
                PHISHING_KEYWORD_REGEX.containsMatchIn(normalized)
            ) {
                return DomainCheckResult(
                    normalizedDomain = normalized,
                    isBlocked = true,
                    source = DomainCheckSource.BUILTIN_GAMBLING_PHISHING,
                    matchedRule = builtInGambling
                )
            }
        }

        if (blockAdsAndTrackers) {
            findMatchingRule(normalized, BUILTIN_ADS_TRACKERS)?.let { matched ->
                return DomainCheckResult(
                    normalizedDomain = normalized,
                    isBlocked = true,
                    source = DomainCheckSource.BUILTIN_ADS_TRACKERS,
                    matchedRule = matched
                )
            }
        }

        return DomainCheckResult(
            normalizedDomain = normalized,
            isBlocked = false,
            source = DomainCheckSource.ALLOWED
        )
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

    fun addMultipleToBlocklist(
        blocklist: Set<String>,
        allowlist: Set<String>,
        rawInput: String
    ): Result<BatchDnsAddResult> = addMultiple(blocklist, allowlist, rawInput, toBlocklist = true)

    fun addMultipleToAllowlist(
        blocklist: Set<String>,
        allowlist: Set<String>,
        rawInput: String
    ): Result<BatchDnsAddResult> = addMultiple(blocklist, allowlist, rawInput, toBlocklist = false)

    private fun addMultiple(
        blocklist: Set<String>,
        allowlist: Set<String>,
        rawInput: String,
        toBlocklist: Boolean
    ): Result<BatchDnsAddResult> {
        val (domains, invalidCount) = parseMultipleDomains(rawInput)
        if (domains.isEmpty()) {
            return Result.failure(IllegalArgumentException("INVALID_DOMAIN"))
        }
        val nextBlock = HashSet<String>(blocklist)
        val nextAllow = HashSet<String>(allowlist)
        var addedCount = 0
        var hitLimit = false
        for (domain in domains) {
            val alreadyExists = nextBlock.contains(domain) || nextAllow.contains(domain)
            if (!alreadyExists && (nextBlock.size + nextAllow.size) >= MAX_CUSTOM_DNS_RULES) {
                hitLimit = true
                break
            }
            if (toBlocklist) {
                if (nextAllow.remove(domain) || nextBlock.add(domain)) {
                    nextBlock.add(domain)
                    addedCount++
                }
            } else {
                if (nextBlock.remove(domain) || nextAllow.add(domain)) {
                    nextAllow.add(domain)
                    addedCount++
                }
            }
        }
        if (addedCount == 0 && hitLimit) {
            return Result.failure(IllegalStateException("LIMIT_REACHED"))
        }
        return Result.success(
            BatchDnsAddResult(
                blocklist = nextBlock,
                allowlist = nextAllow,
                addedCount = addedCount,
                invalidCount = invalidCount,
                hitLimit = hitLimit
            )
        )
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
