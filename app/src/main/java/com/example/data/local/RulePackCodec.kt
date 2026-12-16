package com.example.data.local

import com.example.data.preferences.DnsProvider
import org.json.JSONArray
import org.json.JSONObject

data class RulePackPayload(
    val dnsProvider: DnsProvider?,
    val adBlockEnabled: Boolean?,
    val trackerBlockEnabled: Boolean?,
    val malwareBlockEnabled: Boolean?,
    val socialBlockEnabled: Boolean?,
    val gamblingBlockEnabled: Boolean?,
    val customRules: List<Pair<String, RuleCategory>>
)

object RulePackCodec {
    private const val SCHEMA_VERSION = 1

    fun encode(
        dnsProvider: DnsProvider,
        adBlockEnabled: Boolean,
        trackerBlockEnabled: Boolean,
        malwareBlockEnabled: Boolean,
        socialBlockEnabled: Boolean,
        gamblingBlockEnabled: Boolean,
        customRules: List<FilterRuleEntity>
    ): String {
        val root = JSONObject().apply {
            put("app", "Velo VPN")
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAtMillis", System.currentTimeMillis())
            put("dnsProvider", dnsProvider.name)
            put("shields", JSONObject().apply {
                put("adBlock", adBlockEnabled)
                put("trackerBlock", trackerBlockEnabled)
                put("malwareBlock", malwareBlockEnabled)
                put("socialBlock", socialBlockEnabled)
                put("gamblingBlock", gamblingBlockEnabled)
            })
            val array = JSONArray()
            customRules
                .filter {
                    it.category == RuleCategory.CUSTOM_BLOCK.name ||
                        it.category == RuleCategory.ALLOWLIST.name
                }
                .distinctBy { "${it.domain.lowercase()}|${it.category}" }
                .forEach { rule ->
                    array.put(
                        JSONObject().apply {
                            put("domain", rule.domain.trim().lowercase())
                            put("category", rule.category)
                        }
                    )
                }
            put("rules", array)
        }
        return root.toString(2)
    }

    fun decode(rawJson: String): Result<RulePackPayload> = runCatching {
        val root = JSONObject(rawJson.trim())
        val dns = root.optString("dnsProvider", "").takeIf { it.isNotBlank() }?.let { name ->
            runCatching { DnsProvider.valueOf(name) }.getOrNull()
        }
        val shields = root.optJSONObject("shields")
        val adBlock = if (shields?.has("adBlock") == true) shields.optBoolean("adBlock") else null
        val trackerBlock = if (shields?.has("trackerBlock") == true) shields.optBoolean("trackerBlock") else null
        val malwareBlock = if (shields?.has("malwareBlock") == true) shields.optBoolean("malwareBlock") else null
        val socialBlock = if (shields?.has("socialBlock") == true) shields.optBoolean("socialBlock") else null
        val gamblingBlock = if (shields?.has("gamblingBlock") == true) shields.optBoolean("gamblingBlock") else null

        val rulesArray = root.optJSONArray("rules") ?: JSONArray()
        val parsedRules = mutableListOf<Pair<String, RuleCategory>>()
        for (i in 0 until rulesArray.length()) {
            val obj = rulesArray.optJSONObject(i) ?: continue
            val rawDomain = obj.optString("domain", "")
                .trim()
                .lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/")
            if (rawDomain.isBlank() || !rawDomain.contains('.')) continue
            val catName = obj.optString("category", "")
            val cat = when (catName) {
                RuleCategory.ALLOWLIST.name -> RuleCategory.ALLOWLIST
                RuleCategory.CUSTOM_BLOCK.name -> RuleCategory.CUSTOM_BLOCK
                else -> RuleCategory.CUSTOM_BLOCK
            }
            parsedRules += rawDomain to cat
        }

        require(shields != null || dns != null || parsedRules.isNotEmpty()) {
            "Invalid Velo VPN rule pack format."
        }

        RulePackPayload(
            dnsProvider = dns,
            adBlockEnabled = adBlock,
            trackerBlockEnabled = trackerBlock,
            malwareBlockEnabled = malwareBlock,
            socialBlockEnabled = socialBlock,
            gamblingBlockEnabled = gamblingBlock,
            customRules = parsedRules.distinct()
        )
    }
}
