package com.example.vpn

/**
 * Normalizes and validates user-defined DNS Blocklist / Allowlist entries.
 * Combined capacity is capped at [MAX_CUSTOM_DNS_RULES] to keep lookup memory tiny on 4GB RAM devices.
 */
object CustomDnsRulesHelper {
    const val MAX_CUSTOM_DNS_RULES = 50

    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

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
