package com.example.vpn

import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.preferences.UserSecurityPreferences

data class FilterDecision(
    val isBlocked: Boolean,
    val matchedCategory: RuleCategory? = null
)

class DomainFilterEngine {
    private data class FilterSnapshot(
        val allowlist: Set<String> = emptySet(),
        val blockMap: Map<String, RuleCategory> = emptyMap(),
        val prefs: UserSecurityPreferences = UserSecurityPreferences()
    )

    @Volatile
    private var snapshot: FilterSnapshot = FilterSnapshot()

    fun updateRules(rules: List<FilterRuleEntity>, preferences: UserSecurityPreferences) {
        val allows = HashSet<String>()
        val blocks = HashMap<String, RuleCategory>()
        for (rule in rules) {
            if (!rule.isEnabled) continue
            val clean = rule.domain.trim().lowercase().trimEnd('.')
            if (clean.isEmpty()) continue
            val cat = runCatching { RuleCategory.valueOf(rule.category) }.getOrNull() ?: continue
            if (cat == RuleCategory.ALLOWLIST) {
                allows.add(clean)
            } else {
                blocks[clean] = cat
            }
        }
        // User-defined custom DNS rules from Security tab (allowlist takes highest priority)
        for (raw in preferences.customDnsBlocklist) {
            val clean = CustomDnsRulesHelper.normalizeDomain(raw) ?: continue
            blocks[clean] = RuleCategory.CUSTOM_BLOCK
        }
        for (raw in preferences.customDnsAllowlist) {
            val clean = CustomDnsRulesHelper.normalizeDomain(raw) ?: continue
            allows.add(clean)
            blocks.remove(clean)
        }
        snapshot = FilterSnapshot(
            allowlist = allows,
            blockMap = blocks,
            prefs = preferences
        )
    }

    fun evaluate(domain: String): FilterDecision {
        val normalized = domain.trim().lowercase().trimEnd('.')
        if (normalized.isEmpty()) return FilterDecision(false)

        val current = snapshot
        if (matchesSet(normalized, current.allowlist)) {
            return FilterDecision(isBlocked = false)
        }

        val matchedCategory = findCategory(normalized, current.blockMap)
        if (matchedCategory != null) {
            val shouldBlock = when (matchedCategory) {
                RuleCategory.AD -> current.prefs.adBlockEnabled
                RuleCategory.TRACKER -> current.prefs.trackerBlockEnabled
                RuleCategory.MALWARE -> current.prefs.malwareBlockEnabled
                RuleCategory.SOCIAL_TRACKER -> current.prefs.socialBlockEnabled
                RuleCategory.GAMBLING -> current.prefs.gamblingBlockEnabled
                RuleCategory.CUSTOM_BLOCK -> true
                RuleCategory.ALLOWLIST -> false
            }
            return FilterDecision(isBlocked = shouldBlock, matchedCategory = matchedCategory)
        }

        val builtInMatch = CustomDnsRulesHelper.shouldBlockBuiltIn(
            domain = normalized,
            blockAdsAndTrackers = current.prefs.adBlockEnabled || current.prefs.trackerBlockEnabled,
            blockGamblingPhishing = current.prefs.gamblingBlockEnabled
        )
        return if (builtInMatch != null) {
            FilterDecision(isBlocked = true, matchedCategory = builtInMatch)
        } else {
            FilterDecision(isBlocked = false)
        }
    }

    private fun matchesSet(domain: String, set: Set<String>): Boolean {
        var current = domain
        while (current.isNotEmpty()) {
            if (set.contains(current)) return true
            val dotIdx = current.indexOf('.')
            if (dotIdx == -1) break
            current = current.substring(dotIdx + 1)
        }
        return false
    }

    private fun findCategory(domain: String, map: Map<String, RuleCategory>): RuleCategory? {
        var current = domain
        while (current.isNotEmpty()) {
            val cat = map[current]
            if (cat != null) return cat
            val dotIdx = current.indexOf('.')
            if (dotIdx == -1) break
            current = current.substring(dotIdx + 1)
        }
        return null
    }
}
