package com.example.data.preferences

import com.example.location.MockLocationPreset
import org.json.JSONArray
import org.json.JSONObject

data class AegisBackupPayload(
    val version: Int = 2,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val language: AppLanguage = AppLanguage.VI,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val publicWifiMode: PublicWifiProtectionMode = PublicWifiProtectionMode.NOTIFY_ONLY,
    val adBlockEnabled: Boolean = true,
    val trackerBlockEnabled: Boolean = true,
    val malwareBlockEnabled: Boolean = true,
    val socialBlockEnabled: Boolean = true,
    val gamblingBlockEnabled: Boolean = true,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.EXCLUDE_SELECTED,
    val dnsProvider: DnsProvider = DnsProvider.ADGUARD,
    val killSwitchAlertEnabled: Boolean = true,
    val ipv6LeakProtection: Boolean = true,
    val autoReconnectEnabled: Boolean = true,
    val autoIpRotationEnabled: Boolean = false,
    val autoIpRotationIntervalMinutes: Int = 5,
    val snoozeDurationMinutes: Int = 5,
    val gameTurboCompatMode: Boolean = false,
    val gameOptimizeDndEnabled: Boolean = true,
    val gameOptimizeRotationLockEnabled: Boolean = true,
    val gameFloatingHudEnabled: Boolean = false,
    val hudPositionLocked: Boolean = false,
    val hudAutoFadeEnabled: Boolean = true,
    val thermalAlertThresholdC: Int = 42,
    val activeQuickMode: SecurityQuickMode = SecurityQuickMode.NONE,
    val customGamePackages: Set<String> = emptySet(),
    val gameWhitelistPackages: Set<String> = emptySet(),
    val perGameProfiles: Map<String, PerGameProfile> = emptyMap(),
    val splitTunnelPackages: List<String> = emptyList(),
    val mockLocationLat: String = "21.028511",
    val mockLocationLng: String = "105.854444",
    val mockLocationFavorites: List<MockLocationPreset> = emptyList()
)

object AegisBackupCodec {
    private const val SCHEMA_ID = "aegisguard_velo_backup"
    private const val SCHEMA_VERSION = 2

    fun encode(payload: AegisBackupPayload): String {
        val root = JSONObject()
        root.put("schema", SCHEMA_ID)
        root.put("version", SCHEMA_VERSION)
        root.put("exportedAtMillis", payload.exportedAtMillis)

        val settings = JSONObject().apply {
            put("language", payload.language.code)
            put("themeMode", payload.themeMode.code)
            put("publicWifiMode", payload.publicWifiMode.name)
            put("adBlockEnabled", payload.adBlockEnabled)
            put("trackerBlockEnabled", payload.trackerBlockEnabled)
            put("malwareBlockEnabled", payload.malwareBlockEnabled)
            put("socialBlockEnabled", payload.socialBlockEnabled)
            put("gamblingBlockEnabled", payload.gamblingBlockEnabled)
            put("splitTunnelMode", payload.splitTunnelMode.name)
            put("dnsProvider", payload.dnsProvider.name)
            put("killSwitchAlertEnabled", payload.killSwitchAlertEnabled)
            put("ipv6LeakProtection", payload.ipv6LeakProtection)
            put("autoReconnectEnabled", payload.autoReconnectEnabled)
            put("autoIpRotationEnabled", payload.autoIpRotationEnabled)
            put("autoIpRotationIntervalMinutes", payload.autoIpRotationIntervalMinutes)
            put("snoozeDurationMinutes", payload.snoozeDurationMinutes)
            put("gameTurboCompatMode", payload.gameTurboCompatMode)
            put("gameOptimizeDndEnabled", payload.gameOptimizeDndEnabled)
            put("gameOptimizeRotationLockEnabled", payload.gameOptimizeRotationLockEnabled)
            put("gameFloatingHudEnabled", payload.gameFloatingHudEnabled)
            put("hudPositionLocked", payload.hudPositionLocked)
            put("hudAutoFadeEnabled", payload.hudAutoFadeEnabled)
            put("thermalAlertThresholdC", payload.thermalAlertThresholdC)
            put("activeQuickMode", payload.activeQuickMode.name)
        }
        root.put("settings", settings)

        root.put("customGamePackages", JSONArray(payload.customGamePackages.toList()))
        root.put("gameWhitelistPackages", JSONArray(payload.gameWhitelistPackages.toList()))
        root.put("splitTunnelPackages", JSONArray(payload.splitTunnelPackages))
        root.put("perGameProfiles", JSONArray(UserPreferencesRepository.encodePerGameProfiles(payload.perGameProfiles)))

        val mock = JSONObject().apply {
            put("lat", payload.mockLocationLat)
            put("lng", payload.mockLocationLng)
            put("favorites", JSONArray(UserPreferencesRepository.encodeMockFavorites(payload.mockLocationFavorites)))
        }
        root.put("mockLocation", mock)
        return root.toString(2)
    }

    fun decode(rawJson: String): Result<AegisBackupPayload> {
        return runCatching {
            val root = JSONObject(rawJson.trim())
            val schema = root.optString("schema", "")
            require(schema == SCHEMA_ID || root.has("settings") || root.has("mockLocation")) {
                "Unsupported backup JSON format"
            }

            val settings = root.optJSONObject("settings") ?: JSONObject()
            val mock = root.optJSONObject("mockLocation") ?: JSONObject()

            val customGames = readStringList(root.optJSONArray("customGamePackages")).toSet()
            val whitelistGames = readStringList(root.optJSONArray("gameWhitelistPackages")).toSet()
            val splitPackages = readStringList(root.optJSONArray("splitTunnelPackages"))
            val profilesJson = root.optJSONArray("perGameProfiles")?.toString()
            val favoritesJson = mock.optJSONArray("favorites")?.toString()

            val lat = mock.optString("lat", "21.028511").trim().ifBlank { "21.028511" }
            val lng = mock.optString("lng", "105.854444").trim().ifBlank { "105.854444" }
            val validLat = lat.toDoubleOrNull()?.takeIf { it.isFinite() && it in -90.0..90.0 }?.let { lat } ?: "21.028511"
            val validLng = lng.toDoubleOrNull()?.takeIf { it.isFinite() && it in -180.0..180.0 }?.let { lng } ?: "105.854444"

            val interval = settings.optInt("autoIpRotationIntervalMinutes", 5).let {
                if (it in listOf(1, 3, 5, 15)) it else 5
            }
            val snooze = settings.optInt("snoozeDurationMinutes", 5).let {
                if (it in listOf(5, 15, 30)) it else 5
            }
            val thermal = settings.optInt("thermalAlertThresholdC", 42).let {
                if (it in listOf(40, 42, 44)) it else 42
            }

            AegisBackupPayload(
                version = root.optInt("version", 1),
                exportedAtMillis = root.optLong("exportedAtMillis", System.currentTimeMillis()),
                language = AppLanguage.fromCode(settings.optString("language", AppLanguage.VI.code)),
                themeMode = AppThemeMode.fromCode(settings.optString("themeMode", AppThemeMode.SYSTEM.code)),
                publicWifiMode = runCatching {
                    PublicWifiProtectionMode.valueOf(settings.optString("publicWifiMode", ""))
                }.getOrDefault(PublicWifiProtectionMode.NOTIFY_ONLY),
                adBlockEnabled = settings.optBoolean("adBlockEnabled", true),
                trackerBlockEnabled = settings.optBoolean("trackerBlockEnabled", true),
                malwareBlockEnabled = settings.optBoolean("malwareBlockEnabled", true),
                socialBlockEnabled = settings.optBoolean("socialBlockEnabled", true),
                gamblingBlockEnabled = settings.optBoolean("gamblingBlockEnabled", true),
                splitTunnelMode = runCatching {
                    SplitTunnelMode.valueOf(settings.optString("splitTunnelMode", ""))
                }.getOrDefault(SplitTunnelMode.EXCLUDE_SELECTED),
                dnsProvider = runCatching {
                    DnsProvider.valueOf(settings.optString("dnsProvider", ""))
                }.getOrDefault(DnsProvider.ADGUARD),
                killSwitchAlertEnabled = settings.optBoolean("killSwitchAlertEnabled", true),
                ipv6LeakProtection = settings.optBoolean("ipv6LeakProtection", true),
                autoReconnectEnabled = settings.optBoolean("autoReconnectEnabled", true),
                autoIpRotationEnabled = settings.optBoolean("autoIpRotationEnabled", false),
                autoIpRotationIntervalMinutes = interval,
                snoozeDurationMinutes = snooze,
                gameTurboCompatMode = settings.optBoolean("gameTurboCompatMode", false),
                gameOptimizeDndEnabled = settings.optBoolean("gameOptimizeDndEnabled", true),
                gameOptimizeRotationLockEnabled = settings.optBoolean("gameOptimizeRotationLockEnabled", true),
                gameFloatingHudEnabled = settings.optBoolean("gameFloatingHudEnabled", false),
                hudPositionLocked = settings.optBoolean("hudPositionLocked", false),
                hudAutoFadeEnabled = settings.optBoolean("hudAutoFadeEnabled", true),
                thermalAlertThresholdC = thermal,
                activeQuickMode = SecurityQuickMode.fromName(settings.optString("activeQuickMode", "")),
                customGamePackages = customGames,
                gameWhitelistPackages = whitelistGames,
                perGameProfiles = UserPreferencesRepository.decodePerGameProfiles(profilesJson),
                splitTunnelPackages = splitPackages,
                mockLocationLat = validLat,
                mockLocationLng = validLng,
                mockLocationFavorites = UserPreferencesRepository.decodeMockFavorites(favoritesJson)
            )
        }
    }

    private fun readStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val v = array.optString(i, "").trim()
            if (v.isNotEmpty() && !out.contains(v)) {
                out.add(v)
            }
        }
        return out
    }
}
