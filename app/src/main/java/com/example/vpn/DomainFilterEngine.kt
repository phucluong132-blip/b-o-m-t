package com.example.vpn

import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.preferences.UserSecurityPreferences

data class FilterDecision(
    val isBlocked: Boolean,
    val matchedCategory: RuleCategory? = null
)

class DomainFilterEngine {
    @Volatile
    private var allowlist: Set<String> = emptySet()

    @Volatile
    private var blockMap: Map<String, RuleCategory> = emptyMap()

    @Volatile
    private var prefs: UserSecurityPreferences = UserSecurityPreferences()

    fun updateRules(rules: List<FilterRuleEntity>, preferences: UserSecurityPreferences) {
        prefs = preferences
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
        allowlist = allows
        blockMap = blocks
    }

    fun evaluate(domain: String): FilterDecision {
        val normalized = domain.trim().lowercase().trimEnd('.')
        if (normalized.isEmpty()) return FilterDecision(false)

        if (matchesSet(normalized, allowlist)) {
            return FilterDecision(isBlocked = false)
        }

        val matchedCategory = findCategory(normalized, blockMap) ?: return FilterDecision(false)
        val shouldBlock = when (matchedCategory) {
            RuleCategory.AD -> prefs.adBlockEnabled
            RuleCategory.TRACKER -> prefs.trackerBlockEnabled
            RuleCategory.MALWARE -> prefs.malwareBlockEnabled
            RuleCategory.SOCIAL_TRACKER -> prefs.socialBlockEnabled
            RuleCategory.GAMBLING -> prefs.gamblingBlockEnabled
            RuleCategory.CUSTOM_BLOCK -> true
            RuleCategory.ALLOWLIST -> false
        }
        return FilterDecision(isBlocked = shouldBlock, matchedCategory = matchedCategory)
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
