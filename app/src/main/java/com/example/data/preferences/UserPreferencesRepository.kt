package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.update.AppUpdateManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.aegisDataStore: DataStore<Preferences> by preferencesDataStore(name = "aegis_prefs")

enum class AppLanguage(val code: String, val label: String) {
    VI("vi", "Tiếng Việt"),
    EN("en", "English");

    companion object {
        fun fromCode(code: String?): AppLanguage = entries.firstOrNull { it.code == code } ?: VI
    }
}

enum class SplitTunnelMode {
    EXCLUDE_SELECTED,
    INCLUDE_ONLY_SELECTED,
    FIREWALL_BLOCK_SELECTED
}

enum class DnsProvider(val label: String, val dohUrl: String, val ipAddress: String, val secondaryIp: String) {
    DEFAULT("Default (System)", "", "1.1.1.1", "8.8.8.8"),
    CLOUDFLARE("Cloudflare 1.1.1.1", "https://cloudflare-dns.com/dns-query", "1.1.1.1", "1.0.0.1"),
    ADGUARD("AdGuard DNS (Ad + Malware)", "https://dns.adguard-dns.com/dns-query", "94.140.14.14", "94.140.15.15"),
    GOOGLE("Google DNS (8.8.8.8)", "https://dns.google/dns-query", "8.8.8.8", "8.8.4.4"),
    QUAD9("Quad9 Malware Shield", "https://dns.quad9.net/dns-query", "9.9.9.9", "149.112.112.112"),
    MULLVAD("Mullvad Adblock DNS", "https://adblock.dns.mullvad.net/dns-query", "194.242.2.4", "94.140.14.14"),
    CUSTOM("Custom DNS", "", "1.1.1.2", "1.0.0.2");

    fun resolveEffectiveIp(customIpv4: String): String {
        if (this == CUSTOM) {
            val cleaned = customIpv4.trim()
            if (com.example.vpn.CustomDnsRulesHelper.isValidIpv4(cleaned)) return cleaned
        }
        return ipAddress
    }
}

enum class AppThemeMode(val code: String) {
    SYSTEM("system"),
    DARK("dark"),
    LIGHT("light");

    companion object {
        fun fromCode(code: String?): AppThemeMode = entries.firstOrNull { it.code == code } ?: SYSTEM
    }
}

enum class PublicWifiProtectionMode {
    OFF,
    NOTIFY_ONLY,
    AUTO_PROTECT
}

enum class SecurityQuickMode {
    NONE,
    MAX_SECURITY,
    GAMING,
    BATTERY_SAVER;

    companion object {
        fun fromName(name: String?): SecurityQuickMode =
            entries.firstOrNull { it.name == name } ?: NONE
    }
}

enum class MockLocationMode {
    STATIC,
    AUTO_RANDOM,
    AUTO_SAVED_LIST;

    companion object {
        fun fromName(name: String?): MockLocationMode =
            entries.firstOrNull { it.name == name } ?: STATIC
    }
}

enum class GameProfileMode {
    LOW_PING,
    BALANCED,
    BATTERY_SAVER;

    companion object {
        fun fromName(name: String?): GameProfileMode =
            entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

data class PerGameProfile(
    val packageName: String,
    val autoHud: Boolean = true,
    val keepScreenOn: Boolean = false,
    val rotationLock: Boolean = true,
    val brightnessLock: Boolean = false,
    val lockedBrightnessValue: Int = -1,
    val profileMode: GameProfileMode = GameProfileMode.BALANCED
)

data class GameSessionSummary(
    val packageName: String,
    val gameName: String,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val durationSeconds: Long,
    val batteryStartPercent: Int,
    val batteryEndPercent: Int,
    val maxTempCelsius: Float,
    val avgPingMs: Int
)

data class UserSecurityPreferences(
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
    val hasAcceptedDisclosure: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val filterSeedVersion: Int = 0,
    val splitTunnelSeedVersion: Int = 0,
    val vpnDesiredActive: Boolean = false,
    val autoReconnectEnabled: Boolean = true,
    val autoIpRotationEnabled: Boolean = false,
    val autoIpRotationIntervalMinutes: Int = 5,
    val snoozeDurationMinutes: Int = 5,
    val gameBoosterEnabled: Boolean = false,
    val gameBoosterPackage: String = "",
    val gameBoosterAppName: String = "",
    val gameBoosterBackupSplitMode: SplitTunnelMode? = null,
    val gameBoosterBackupDnsProvider: DnsProvider? = null,
    val customGamePackages: Set<String> = emptySet(),
    val gameOptimizeDndEnabled: Boolean = true,
    val gameOptimizeRotationLockEnabled: Boolean = true,
    val gameFloatingHudEnabled: Boolean = false,
    val gameNetworkFirewallEnabled: Boolean = false,
    val gameTurboCompatMode: Boolean = false,
    val gameWhitelistPackages: Set<String> = emptySet(),
    val hudPositionLocked: Boolean = false,
    val hudAutoFadeEnabled: Boolean = true,
    val thermalAlertThresholdC: Int = 42,
    val perGameProfiles: Map<String, PerGameProfile> = emptyMap(),
    val gameSessionSummaries: List<GameSessionSummary> = emptyList(),
    val mockLocationLat: String = "21.028511",
    val mockLocationLng: String = "105.854444",
    val mockLocationDesiredActive: Boolean = false,
    val mockLocationFavorites: List<com.example.location.MockLocationPreset> = emptyList(),
    val updateRepo: String = AppUpdateManager.DEFAULT_UPDATE_REPO,
    val lastNotifiedUpdateVersion: String = "",
    val activeUpdateDownloadId: Long = -1L,
    val activeUpdateDownloadTag: String = "",
    val activeUpdateDownloadFileName: String = "",
    val lastSeenWhatsNewVersion: String = "",
    val activeQuickMode: SecurityQuickMode = SecurityQuickMode.NONE,
    val appLockEnabled: Boolean = false,
    val customDnsBlocklist: Set<String> = emptySet(),
    val customDnsAllowlist: Set<String> = emptySet(),
    val favoriteServerIds: Set<String> = emptySet(),
    val networkAccelerationEnabled: Boolean = true,
    val fastestDnsProviderName: String = "",
    val fastestDnsPingMs: Int = -1,
    val hotspotProxyEnabled: Boolean = false,
    val mockLocationMode: MockLocationMode = MockLocationMode.STATIC,
    val mockJumpIntervalSeconds: Int = 30,
    val mockJumpRadiusMeters: Int = 2000,
    val mockShuffleSavedList: Boolean = false,
    val customDnsIpv4: String = "",
    val appLockPinHash: String = "",
    val autoRestoreOnBootEnabled: Boolean = true,
    val vpnAutoOffMinutes: Int = 0,
    val mockAutoOffMinutes: Int = 0,
    val gameLowBandwidthMode: Boolean = false,
    val preferredMtuMode: Int = 0, // 0 = Auto, 1280, 1400, 1500
    val dnsRaceEnabled: Boolean = true,
    val tcpUdpFastPathEnabled: Boolean = true
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PUBLIC_WIFI_MODE = stringPreferencesKey("public_wifi_mode")
        val AD_BLOCK = booleanPreferencesKey("ad_block_enabled")
        val TRACKER_BLOCK = booleanPreferencesKey("tracker_block_enabled")
        val MALWARE_BLOCK = booleanPreferencesKey("malware_block_enabled")
        val SOCIAL_BLOCK = booleanPreferencesKey("social_block_enabled")
        val GAMBLING_BLOCK = booleanPreferencesKey("gambling_block_enabled")
        val SPLIT_MODE = stringPreferencesKey("split_tunnel_mode")
        val DNS_PROVIDER = stringPreferencesKey("dns_provider")
        val KILL_SWITCH_ALERT = booleanPreferencesKey("kill_switch_alert")
        val IPV6_PROTECTION = booleanPreferencesKey("ipv6_leak_protection")
        val ACCEPTED_DISCLOSURE = booleanPreferencesKey("accepted_disclosure")
        val COMPLETED_ONBOARDING = booleanPreferencesKey("completed_onboarding")
        val FILTER_SEED_VERSION = intPreferencesKey("filter_seed_version")
        val SPLIT_TUNNEL_SEED_VERSION = intPreferencesKey("split_tunnel_seed_version")
        val VPN_DESIRED_ACTIVE = booleanPreferencesKey("vpn_desired_active")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect_enabled")
        val AUTO_IP_ROTATION_ENABLED = booleanPreferencesKey("auto_ip_rotation_enabled")
        val AUTO_IP_ROTATION_INTERVAL = intPreferencesKey("auto_ip_rotation_interval_min")
        val SNOOZE_DURATION_MINUTES = intPreferencesKey("snooze_duration_minutes")
        val GAME_BOOSTER_ENABLED = booleanPreferencesKey("game_booster_enabled")
        val GAME_BOOSTER_PACKAGE = stringPreferencesKey("game_booster_package")
        val GAME_BOOSTER_APP_NAME = stringPreferencesKey("game_booster_app_name")
        val GAME_BOOSTER_BACKUP_SPLIT = stringPreferencesKey("game_booster_backup_split_mode")
        val GAME_BOOSTER_BACKUP_DNS = stringPreferencesKey("game_booster_backup_dns_provider")
        val CUSTOM_GAME_PACKAGES = stringSetPreferencesKey("custom_game_packages")
        val GAME_OPT_DND = booleanPreferencesKey("game_opt_dnd")
        val GAME_OPT_ROTATION_LOCK = booleanPreferencesKey("game_opt_rotation_lock")
        val GAME_FLOATING_HUD = booleanPreferencesKey("game_floating_hud_enabled")
        val GAME_NETWORK_FIREWALL = booleanPreferencesKey("game_network_firewall_enabled")
        val GAME_TURBO_COMPAT_MODE = booleanPreferencesKey("game_turbo_compat_mode")
        val GAME_WHITELIST_PACKAGES = stringSetPreferencesKey("game_whitelist_packages")
        val HUD_POSITION_LOCKED = booleanPreferencesKey("hud_position_locked")
        val HUD_AUTO_FADE_ENABLED = booleanPreferencesKey("hud_auto_fade_enabled")
        val THERMAL_ALERT_THRESHOLD_C = intPreferencesKey("thermal_alert_threshold_c")
        val PER_GAME_PROFILES_JSON = stringPreferencesKey("per_game_profiles_json")
        val GAME_SESSION_SUMMARIES_JSON = stringPreferencesKey("game_session_summaries_json")
        val MOCK_LOCATION_LAT = stringPreferencesKey("mock_location_lat")
        val MOCK_LOCATION_LNG = stringPreferencesKey("mock_location_lng")
        val MOCK_LOCATION_DESIRED_ACTIVE = booleanPreferencesKey("mock_location_desired_active")
        val MOCK_LOCATION_FAVORITES_JSON = stringPreferencesKey("mock_location_favorites_json")
        val LAST_NOTIFIED_UPDATE_VERSION = stringPreferencesKey("last_notified_update_version")
        val ACTIVE_UPDATE_DOWNLOAD_ID = longPreferencesKey("active_update_download_id")
        val ACTIVE_UPDATE_DOWNLOAD_TAG = stringPreferencesKey("active_update_download_tag")
        val ACTIVE_UPDATE_DOWNLOAD_FILE_NAME = stringPreferencesKey("active_update_download_file_name")
        val LAST_SEEN_WHATS_NEW_VERSION = stringPreferencesKey("last_seen_whats_new_version")
        val ACTIVE_QUICK_MODE = stringPreferencesKey("active_quick_mode")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val CUSTOM_DNS_BLOCKLIST = stringSetPreferencesKey("custom_dns_blocklist")
        val CUSTOM_DNS_ALLOWLIST = stringSetPreferencesKey("custom_dns_allowlist")
        val FAVORITE_SERVER_IDS = stringSetPreferencesKey("favorite_server_ids")
        val NETWORK_ACCELERATION_ENABLED = booleanPreferencesKey("network_acceleration_enabled")
        val FASTEST_DNS_PROVIDER_NAME = stringPreferencesKey("fastest_dns_provider_name")
        val FASTEST_DNS_PING_MS = intPreferencesKey("fastest_dns_ping_ms")
        val HOTSPOT_PROXY_ENABLED = booleanPreferencesKey("hotspot_proxy_enabled")
        val MOCK_LOCATION_MODE = stringPreferencesKey("mock_location_mode")
        val MOCK_JUMP_INTERVAL_SECONDS = intPreferencesKey("mock_jump_interval_seconds")
        val MOCK_JUMP_RADIUS_METERS = intPreferencesKey("mock_jump_radius_meters")
        val MOCK_SHUFFLE_SAVED_LIST = booleanPreferencesKey("mock_shuffle_saved_list")
        val CUSTOM_DNS_IPV4 = stringPreferencesKey("custom_dns_ipv4")
        val APP_LOCK_PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val AUTO_RESTORE_ON_BOOT = booleanPreferencesKey("auto_restore_on_boot_enabled")
        val VPN_AUTO_OFF_MINUTES = intPreferencesKey("vpn_auto_off_minutes")
        val MOCK_AUTO_OFF_MINUTES = intPreferencesKey("mock_auto_off_minutes")
        val GAME_LOW_BANDWIDTH_MODE = booleanPreferencesKey("game_low_bandwidth_mode")
        val PREFERRED_MTU_MODE = intPreferencesKey("preferred_mtu_mode")
        val DNS_RACE_ENABLED = booleanPreferencesKey("dns_race_enabled")
        val TCP_UDP_FAST_PATH_ENABLED = booleanPreferencesKey("tcp_udp_fast_path_enabled")
    }

    val preferencesFlow: Flow<UserSecurityPreferences> = context.aegisDataStore.data.map { prefs ->
        val savedInterval = prefs[Keys.AUTO_IP_ROTATION_INTERVAL] ?: 5
        val validInterval = if (savedInterval in listOf(1, 3, 5, 15)) savedInterval else 5
        val savedSnooze = prefs[Keys.SNOOZE_DURATION_MINUTES] ?: 5
        val validSnooze = if (savedSnooze in listOf(5, 15, 30)) savedSnooze else 5
        val savedThermal = prefs[Keys.THERMAL_ALERT_THRESHOLD_C] ?: 42
        val validThermal = if (savedThermal in listOf(40, 42, 44)) savedThermal else 42
        UserSecurityPreferences(
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            themeMode = AppThemeMode.fromCode(prefs[Keys.THEME_MODE]),
            publicWifiMode = prefs[Keys.PUBLIC_WIFI_MODE]?.let {
                runCatching { PublicWifiProtectionMode.valueOf(it) }.getOrNull()
            } ?: PublicWifiProtectionMode.NOTIFY_ONLY,
            adBlockEnabled = prefs[Keys.AD_BLOCK] ?: true,
            trackerBlockEnabled = prefs[Keys.TRACKER_BLOCK] ?: true,
            malwareBlockEnabled = prefs[Keys.MALWARE_BLOCK] ?: true,
            socialBlockEnabled = prefs[Keys.SOCIAL_BLOCK] ?: true,
            gamblingBlockEnabled = prefs[Keys.GAMBLING_BLOCK] ?: true,
            splitTunnelMode = prefs[Keys.SPLIT_MODE]?.let {
                runCatching { SplitTunnelMode.valueOf(it) }.getOrNull()
            } ?: SplitTunnelMode.EXCLUDE_SELECTED,
            dnsProvider = prefs[Keys.DNS_PROVIDER]?.let {
                runCatching { DnsProvider.valueOf(it) }.getOrNull()
            } ?: DnsProvider.ADGUARD,
            killSwitchAlertEnabled = prefs[Keys.KILL_SWITCH_ALERT] ?: true,
            ipv6LeakProtection = prefs[Keys.IPV6_PROTECTION] ?: true,
            hasAcceptedDisclosure = prefs[Keys.ACCEPTED_DISCLOSURE] ?: false,
            hasCompletedOnboarding = prefs[Keys.COMPLETED_ONBOARDING] ?: false,
            filterSeedVersion = prefs[Keys.FILTER_SEED_VERSION] ?: 0,
            splitTunnelSeedVersion = prefs[Keys.SPLIT_TUNNEL_SEED_VERSION] ?: 0,
            vpnDesiredActive = prefs[Keys.VPN_DESIRED_ACTIVE] ?: false,
            autoReconnectEnabled = prefs[Keys.AUTO_RECONNECT] ?: true,
            autoIpRotationEnabled = prefs[Keys.AUTO_IP_ROTATION_ENABLED] ?: false,
            autoIpRotationIntervalMinutes = validInterval,
            snoozeDurationMinutes = validSnooze,
            gameBoosterEnabled = prefs[Keys.GAME_BOOSTER_ENABLED] ?: false,
            gameBoosterPackage = prefs[Keys.GAME_BOOSTER_PACKAGE].orEmpty(),
            gameBoosterAppName = prefs[Keys.GAME_BOOSTER_APP_NAME].orEmpty(),
            gameBoosterBackupSplitMode = prefs[Keys.GAME_BOOSTER_BACKUP_SPLIT]?.let {
                runCatching { SplitTunnelMode.valueOf(it) }.getOrNull()
            },
            gameBoosterBackupDnsProvider = prefs[Keys.GAME_BOOSTER_BACKUP_DNS]?.let {
                runCatching { DnsProvider.valueOf(it) }.getOrNull()
            },
            customGamePackages = prefs[Keys.CUSTOM_GAME_PACKAGES] ?: emptySet(),
            gameOptimizeDndEnabled = prefs[Keys.GAME_OPT_DND] ?: true,
            gameOptimizeRotationLockEnabled = prefs[Keys.GAME_OPT_ROTATION_LOCK] ?: true,
            gameFloatingHudEnabled = prefs[Keys.GAME_FLOATING_HUD] ?: false,
            gameNetworkFirewallEnabled = prefs[Keys.GAME_NETWORK_FIREWALL] ?: false,
            gameTurboCompatMode = prefs[Keys.GAME_TURBO_COMPAT_MODE] ?: false,
            gameWhitelistPackages = prefs[Keys.GAME_WHITELIST_PACKAGES] ?: emptySet(),
            hudPositionLocked = prefs[Keys.HUD_POSITION_LOCKED] ?: false,
            hudAutoFadeEnabled = prefs[Keys.HUD_AUTO_FADE_ENABLED] ?: true,
            thermalAlertThresholdC = validThermal,
            perGameProfiles = decodePerGameProfiles(prefs[Keys.PER_GAME_PROFILES_JSON]),
            gameSessionSummaries = decodeGameSessions(prefs[Keys.GAME_SESSION_SUMMARIES_JSON]),
            mockLocationLat = prefs[Keys.MOCK_LOCATION_LAT].orEmpty().ifBlank { "21.028511" },
            mockLocationLng = prefs[Keys.MOCK_LOCATION_LNG].orEmpty().ifBlank { "105.854444" },
            mockLocationDesiredActive = prefs[Keys.MOCK_LOCATION_DESIRED_ACTIVE] ?: false,
            mockLocationFavorites = decodeMockFavorites(prefs[Keys.MOCK_LOCATION_FAVORITES_JSON]),
            updateRepo = AppUpdateManager.DEFAULT_UPDATE_REPO,
            lastNotifiedUpdateVersion = prefs[Keys.LAST_NOTIFIED_UPDATE_VERSION].orEmpty(),
            activeUpdateDownloadId = prefs[Keys.ACTIVE_UPDATE_DOWNLOAD_ID] ?: -1L,
            activeUpdateDownloadTag = prefs[Keys.ACTIVE_UPDATE_DOWNLOAD_TAG].orEmpty(),
            activeUpdateDownloadFileName = prefs[Keys.ACTIVE_UPDATE_DOWNLOAD_FILE_NAME].orEmpty(),
            lastSeenWhatsNewVersion = prefs[Keys.LAST_SEEN_WHATS_NEW_VERSION].orEmpty(),
            activeQuickMode = SecurityQuickMode.fromName(prefs[Keys.ACTIVE_QUICK_MODE]),
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            customDnsBlocklist = prefs[Keys.CUSTOM_DNS_BLOCKLIST] ?: emptySet(),
            customDnsAllowlist = prefs[Keys.CUSTOM_DNS_ALLOWLIST] ?: emptySet(),
            favoriteServerIds = prefs[Keys.FAVORITE_SERVER_IDS] ?: emptySet(),
            networkAccelerationEnabled = prefs[Keys.NETWORK_ACCELERATION_ENABLED] ?: true,
            fastestDnsProviderName = prefs[Keys.FASTEST_DNS_PROVIDER_NAME].orEmpty(),
            fastestDnsPingMs = prefs[Keys.FASTEST_DNS_PING_MS] ?: -1,
            hotspotProxyEnabled = prefs[Keys.HOTSPOT_PROXY_ENABLED] ?: false,
            mockLocationMode = MockLocationMode.fromName(prefs[Keys.MOCK_LOCATION_MODE]),
            mockJumpIntervalSeconds = prefs[Keys.MOCK_JUMP_INTERVAL_SECONDS]?.takeIf {
                it in VALID_JUMP_INTERVALS
            } ?: 30,
            mockJumpRadiusMeters = prefs[Keys.MOCK_JUMP_RADIUS_METERS]?.takeIf {
                it in VALID_JUMP_RADIUS_METERS
            } ?: 2000,
            mockShuffleSavedList = prefs[Keys.MOCK_SHUFFLE_SAVED_LIST] ?: false,
            customDnsIpv4 = prefs[Keys.CUSTOM_DNS_IPV4].orEmpty().trim(),
            appLockPinHash = prefs[Keys.APP_LOCK_PIN_HASH].orEmpty().trim(),
            autoRestoreOnBootEnabled = prefs[Keys.AUTO_RESTORE_ON_BOOT] ?: true,
            vpnAutoOffMinutes = prefs[Keys.VPN_AUTO_OFF_MINUTES]?.takeIf { it in VALID_AUTO_OFF_MINUTES } ?: 0,
            mockAutoOffMinutes = prefs[Keys.MOCK_AUTO_OFF_MINUTES]?.takeIf { it in VALID_AUTO_OFF_MINUTES } ?: 0,
            gameLowBandwidthMode = prefs[Keys.GAME_LOW_BANDWIDTH_MODE] ?: false,
            preferredMtuMode = prefs[Keys.PREFERRED_MTU_MODE]?.takeIf { it in VALID_MTU_MODES } ?: 0,
            dnsRaceEnabled = prefs[Keys.DNS_RACE_ENABLED] ?: true,
            tcpUdpFastPathEnabled = prefs[Keys.TCP_UDP_FAST_PATH_ENABLED] ?: true
        )
    }

    suspend fun setLastNotifiedUpdateVersion(tagOrVersion: String) {
        context.aegisDataStore.edit { it[Keys.LAST_NOTIFIED_UPDATE_VERSION] = tagOrVersion.trim() }
    }

    suspend fun setActiveUpdateDownload(downloadId: Long, tagName: String, fileName: String) {
        context.aegisDataStore.edit {
            it[Keys.ACTIVE_UPDATE_DOWNLOAD_ID] = downloadId
            it[Keys.ACTIVE_UPDATE_DOWNLOAD_TAG] = tagName.trim()
            it[Keys.ACTIVE_UPDATE_DOWNLOAD_FILE_NAME] = fileName.trim()
        }
    }

    suspend fun clearActiveUpdateDownload() {
        context.aegisDataStore.edit {
            it.remove(Keys.ACTIVE_UPDATE_DOWNLOAD_ID)
            it.remove(Keys.ACTIVE_UPDATE_DOWNLOAD_TAG)
            it.remove(Keys.ACTIVE_UPDATE_DOWNLOAD_FILE_NAME)
        }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.aegisDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.aegisDataStore.edit { it[Keys.THEME_MODE] = mode.code }
    }

    suspend fun setPublicWifiMode(mode: PublicWifiProtectionMode) {
        context.aegisDataStore.edit { it[Keys.PUBLIC_WIFI_MODE] = mode.name }
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.AD_BLOCK] = enabled }
    }

    suspend fun setTrackerBlockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.TRACKER_BLOCK] = enabled }
    }

    suspend fun setMalwareBlockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.MALWARE_BLOCK] = enabled }
    }

    suspend fun setSocialBlockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.SOCIAL_BLOCK] = enabled }
    }

    suspend fun setGamblingBlockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.GAMBLING_BLOCK] = enabled }
    }

    suspend fun setSplitTunnelMode(mode: SplitTunnelMode) {
        context.aegisDataStore.edit { it[Keys.SPLIT_MODE] = mode.name }
    }

    suspend fun setDnsProvider(provider: DnsProvider) {
        context.aegisDataStore.edit { it[Keys.DNS_PROVIDER] = provider.name }
    }

    suspend fun setCustomDnsIpv4(ip: String) {
        context.aegisDataStore.edit { it[Keys.CUSTOM_DNS_IPV4] = ip.trim() }
    }

    suspend fun setKillSwitchAlertEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.KILL_SWITCH_ALERT] = enabled }
    }

    suspend fun setIpv6LeakProtection(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.IPV6_PROTECTION] = enabled }
    }

    suspend fun setDisclosureAccepted(accepted: Boolean) {
        context.aegisDataStore.edit { it[Keys.ACCEPTED_DISCLOSURE] = accepted }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.aegisDataStore.edit { it[Keys.COMPLETED_ONBOARDING] = completed }
    }

    suspend fun setAutoIpRotationEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.AUTO_IP_ROTATION_ENABLED] = enabled }
    }

    suspend fun setAutoIpRotationIntervalMinutes(minutes: Int) {
        val valid = if (minutes in listOf(1, 3, 5, 15)) minutes else 5
        context.aegisDataStore.edit { it[Keys.AUTO_IP_ROTATION_INTERVAL] = valid }
    }

    suspend fun setSnoozeDurationMinutes(minutes: Int) {
        val valid = if (minutes in listOf(5, 15, 30)) minutes else 5
        context.aegisDataStore.edit { it[Keys.SNOOZE_DURATION_MINUTES] = valid }
    }

    suspend fun setFilterSeedVersion(version: Int) {
        context.aegisDataStore.edit { it[Keys.FILTER_SEED_VERSION] = version }
    }

    suspend fun setSplitTunnelSeedVersion(version: Int) {
        context.aegisDataStore.edit { it[Keys.SPLIT_TUNNEL_SEED_VERSION] = version }
    }

    suspend fun setVpnDesiredActive(desired: Boolean) {
        context.aegisDataStore.edit { it[Keys.VPN_DESIRED_ACTIVE] = desired }
    }

    suspend fun setAutoReconnectEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setSelectedGameApp(packageName: String, appName: String) {
        context.aegisDataStore.edit {
            it[Keys.GAME_BOOSTER_PACKAGE] = packageName
            it[Keys.GAME_BOOSTER_APP_NAME] = appName
        }
    }

    suspend fun addCustomGamePackage(packageName: String) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        context.aegisDataStore.edit { prefs ->
            val updated = (prefs[Keys.CUSTOM_GAME_PACKAGES] ?: emptySet()).toMutableSet()
            updated.add(clean)
            prefs[Keys.CUSTOM_GAME_PACKAGES] = updated
        }
    }

    suspend fun removeCustomGamePackage(packageName: String) {
        context.aegisDataStore.edit { prefs ->
            val updated = (prefs[Keys.CUSTOM_GAME_PACKAGES] ?: emptySet()).toMutableSet()
            updated.remove(packageName.trim())
            prefs[Keys.CUSTOM_GAME_PACKAGES] = updated
        }
    }

    suspend fun setGameOptimizeDndEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.GAME_OPT_DND] = enabled }
    }

    suspend fun setGameOptimizeRotationLockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.GAME_OPT_ROTATION_LOCK] = enabled }
    }

    suspend fun setGameFloatingHudEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.GAME_FLOATING_HUD] = enabled }
    }

    suspend fun setGameNetworkFirewallEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.GAME_NETWORK_FIREWALL] = enabled }
    }

    suspend fun setGameTurboCompatMode(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.GAME_TURBO_COMPAT_MODE] = enabled }
    }

    suspend fun setMockLocationCoordinates(lat: String, lng: String) {
        context.aegisDataStore.edit {
            it[Keys.MOCK_LOCATION_LAT] = lat.trim()
            it[Keys.MOCK_LOCATION_LNG] = lng.trim()
        }
    }

    suspend fun setMockLocationRuntimeDesired(
        active: Boolean,
        latitude: Double? = null,
        longitude: Double? = null
    ) {
        context.aegisDataStore.edit { prefs ->
            prefs[Keys.MOCK_LOCATION_DESIRED_ACTIVE] = active
            if (latitude != null && latitude in -90.0..90.0) {
                prefs[Keys.MOCK_LOCATION_LAT] = latitude.toString()
            }
            if (longitude != null && longitude in -180.0..180.0) {
                prefs[Keys.MOCK_LOCATION_LNG] = longitude.toString()
            }
        }
    }

    suspend fun setMockLocationFavorites(favorites: List<com.example.location.MockLocationPreset>) {
        context.aegisDataStore.edit {
            it[Keys.MOCK_LOCATION_FAVORITES_JSON] = encodeMockFavorites(favorites)
        }
    }

    suspend fun setGameWhitelistPackage(packageName: String, allowed: Boolean) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        context.aegisDataStore.edit { prefs ->
            val current = (prefs[Keys.GAME_WHITELIST_PACKAGES] ?: emptySet()).toMutableSet()
            if (allowed) current.add(clean) else current.remove(clean)
            prefs[Keys.GAME_WHITELIST_PACKAGES] = current
        }
    }

    suspend fun setHudPositionLocked(locked: Boolean) {
        context.aegisDataStore.edit { it[Keys.HUD_POSITION_LOCKED] = locked }
    }

    suspend fun setHudAutoFadeEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.HUD_AUTO_FADE_ENABLED] = enabled }
    }

    suspend fun setThermalAlertThresholdC(thresholdC: Int) {
        val valid = if (thresholdC in listOf(40, 42, 44)) thresholdC else 42
        context.aegisDataStore.edit { it[Keys.THERMAL_ALERT_THRESHOLD_C] = valid }
    }

    suspend fun upsertPerGameProfile(profile: PerGameProfile) {
        val pkg = profile.packageName.trim()
        if (pkg.isEmpty()) return
        context.aegisDataStore.edit { prefs ->
            val current = decodePerGameProfiles(prefs[Keys.PER_GAME_PROFILES_JSON]).toMutableMap()
            current[pkg] = profile.copy(packageName = pkg)
            prefs[Keys.PER_GAME_PROFILES_JSON] = encodePerGameProfiles(current)
        }
    }

    suspend fun recordGameSessionSummary(summary: GameSessionSummary) {
        context.aegisDataStore.edit { prefs ->
            val current = decodeGameSessions(prefs[Keys.GAME_SESSION_SUMMARIES_JSON])
            val updated = (listOf(summary) + current).take(MAX_GAME_SESSIONS)
            prefs[Keys.GAME_SESSION_SUMMARIES_JSON] = encodeGameSessions(updated)
        }
    }

    suspend fun clearGameSessionSummaries() {
        context.aegisDataStore.edit { it.remove(Keys.GAME_SESSION_SUMMARIES_JSON) }
    }

    suspend fun setLastSeenWhatsNewVersion(versionName: String) {
        context.aegisDataStore.edit { it[Keys.LAST_SEEN_WHATS_NEW_VERSION] = versionName.trim() }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setAppLockPinHash(pinHash: String) {
        context.aegisDataStore.edit { it[Keys.APP_LOCK_PIN_HASH] = pinHash.trim() }
    }

    suspend fun setAutoRestoreOnBootEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.AUTO_RESTORE_ON_BOOT] = enabled }
    }

    suspend fun setVpnAutoOffMinutes(minutes: Int) {
        val valid = if (minutes in VALID_AUTO_OFF_MINUTES) minutes else 0
        context.aegisDataStore.edit { it[Keys.VPN_AUTO_OFF_MINUTES] = valid }
    }

    suspend fun setMockAutoOffMinutes(minutes: Int) {
        val valid = if (minutes in VALID_AUTO_OFF_MINUTES) minutes else 0
        context.aegisDataStore.edit { it[Keys.MOCK_AUTO_OFF_MINUTES] = valid }
    }

    suspend fun setGameLowBandwidthMode(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.GAME_LOW_BANDWIDTH_MODE] = enabled }
    }

    suspend fun setPreferredMtuMode(mtu: Int) {
        val valid = if (mtu in VALID_MTU_MODES) mtu else 0
        context.aegisDataStore.edit { it[Keys.PREFERRED_MTU_MODE] = valid }
    }

    suspend fun setDnsRaceEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.DNS_RACE_ENABLED] = enabled }
    }

    suspend fun setTcpUdpFastPathEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.TCP_UDP_FAST_PATH_ENABLED] = enabled }
    }

    suspend fun setCustomDnsLists(blocklist: Set<String>, allowlist: Set<String>) {
        context.aegisDataStore.edit {
            it[Keys.CUSTOM_DNS_BLOCKLIST] = blocklist
            it[Keys.CUSTOM_DNS_ALLOWLIST] = allowlist
        }
    }

    suspend fun toggleFavoriteServerId(serverId: Long) {
        val key = serverId.toString()
        context.aegisDataStore.edit { prefs ->
            val updated = (prefs[Keys.FAVORITE_SERVER_IDS] ?: emptySet()).toMutableSet()
            if (!updated.add(key)) {
                updated.remove(key)
            }
            prefs[Keys.FAVORITE_SERVER_IDS] = updated
        }
    }

    suspend fun removeFavoriteServerId(serverId: Long) {
        val key = serverId.toString()
        context.aegisDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_SERVER_IDS] ?: return@edit
            if (key in current) {
                prefs[Keys.FAVORITE_SERVER_IDS] = current - key
            }
        }
    }

    suspend fun setNetworkAccelerationEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.NETWORK_ACCELERATION_ENABLED] = enabled }
    }

    suspend fun setFastestDnsResult(providerName: String, pingMs: Int) {
        context.aegisDataStore.edit {
            it[Keys.FASTEST_DNS_PROVIDER_NAME] = providerName
            it[Keys.FASTEST_DNS_PING_MS] = pingMs
        }
    }

    suspend fun setHotspotProxyEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.HOTSPOT_PROXY_ENABLED] = enabled }
    }

    suspend fun setMockLocationMode(mode: MockLocationMode) {
        context.aegisDataStore.edit { it[Keys.MOCK_LOCATION_MODE] = mode.name }
    }

    suspend fun setMockJumpIntervalSeconds(seconds: Int) {
        val valid = if (seconds in VALID_JUMP_INTERVALS) seconds else 30
        context.aegisDataStore.edit { it[Keys.MOCK_JUMP_INTERVAL_SECONDS] = valid }
    }

    suspend fun setMockJumpRadiusMeters(meters: Int) {
        val valid = if (meters in VALID_JUMP_RADIUS_METERS) meters else 2000
        context.aegisDataStore.edit { it[Keys.MOCK_JUMP_RADIUS_METERS] = valid }
    }

    suspend fun setMockShuffleSavedList(shuffle: Boolean) {
        context.aegisDataStore.edit { it[Keys.MOCK_SHUFFLE_SAVED_LIST] = shuffle }
    }

    suspend fun applySecurityQuickMode(mode: SecurityQuickMode) {
        context.aegisDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_QUICK_MODE] = mode.name
            when (mode) {
                SecurityQuickMode.MAX_SECURITY -> {
                    prefs[Keys.AD_BLOCK] = true
                    prefs[Keys.TRACKER_BLOCK] = true
                    prefs[Keys.MALWARE_BLOCK] = true
                    prefs[Keys.SOCIAL_BLOCK] = true
                    prefs[Keys.GAMBLING_BLOCK] = true
                    prefs[Keys.IPV6_PROTECTION] = true
                    prefs[Keys.KILL_SWITCH_ALERT] = true
                    prefs[Keys.AUTO_RECONNECT] = true
                    prefs[Keys.PUBLIC_WIFI_MODE] = PublicWifiProtectionMode.AUTO_PROTECT.name
                    prefs[Keys.DNS_PROVIDER] = DnsProvider.ADGUARD.name
                    prefs[Keys.AUTO_IP_ROTATION_ENABLED] = false
                }
                SecurityQuickMode.GAMING -> {
                    prefs[Keys.DNS_PROVIDER] = DnsProvider.CLOUDFLARE.name
                    prefs[Keys.IPV6_PROTECTION] = true
                    prefs[Keys.KILL_SWITCH_ALERT] = false
                    prefs[Keys.AUTO_RECONNECT] = true
                    prefs[Keys.AUTO_IP_ROTATION_ENABLED] = false
                    prefs[Keys.MALWARE_BLOCK] = true
                    prefs[Keys.AD_BLOCK] = true
                    prefs[Keys.TRACKER_BLOCK] = false
                    prefs[Keys.SOCIAL_BLOCK] = false
                    prefs[Keys.GAMBLING_BLOCK] = false
                }
                SecurityQuickMode.BATTERY_SAVER -> {
                    prefs[Keys.AUTO_IP_ROTATION_ENABLED] = false
                    prefs[Keys.PUBLIC_WIFI_MODE] = PublicWifiProtectionMode.NOTIFY_ONLY.name
                    prefs[Keys.KILL_SWITCH_ALERT] = false
                    prefs[Keys.AUTO_RECONNECT] = true
                    prefs[Keys.IPV6_PROTECTION] = true
                    prefs[Keys.AD_BLOCK] = true
                    prefs[Keys.TRACKER_BLOCK] = true
                    prefs[Keys.MALWARE_BLOCK] = true
                    prefs[Keys.SOCIAL_BLOCK] = false
                    prefs[Keys.GAMBLING_BLOCK] = false
                }
                SecurityQuickMode.NONE -> Unit
            }
        }
    }

    suspend fun restoreFromBackup(payload: AegisBackupPayload) {
        context.aegisDataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = payload.language.code
            prefs[Keys.THEME_MODE] = payload.themeMode.code
            prefs[Keys.PUBLIC_WIFI_MODE] = payload.publicWifiMode.name
            prefs[Keys.AD_BLOCK] = payload.adBlockEnabled
            prefs[Keys.TRACKER_BLOCK] = payload.trackerBlockEnabled
            prefs[Keys.MALWARE_BLOCK] = payload.malwareBlockEnabled
            prefs[Keys.SOCIAL_BLOCK] = payload.socialBlockEnabled
            prefs[Keys.GAMBLING_BLOCK] = payload.gamblingBlockEnabled
            prefs[Keys.SPLIT_MODE] = payload.splitTunnelMode.name
            prefs[Keys.DNS_PROVIDER] = payload.dnsProvider.name
            prefs[Keys.KILL_SWITCH_ALERT] = payload.killSwitchAlertEnabled
            prefs[Keys.IPV6_PROTECTION] = payload.ipv6LeakProtection
            prefs[Keys.AUTO_RECONNECT] = payload.autoReconnectEnabled
            prefs[Keys.AUTO_IP_ROTATION_ENABLED] = payload.autoIpRotationEnabled
            prefs[Keys.AUTO_IP_ROTATION_INTERVAL] = payload.autoIpRotationIntervalMinutes
            prefs[Keys.SNOOZE_DURATION_MINUTES] = payload.snoozeDurationMinutes
            prefs[Keys.GAME_TURBO_COMPAT_MODE] = payload.gameTurboCompatMode
            prefs[Keys.GAME_OPT_DND] = payload.gameOptimizeDndEnabled
            prefs[Keys.GAME_OPT_ROTATION_LOCK] = payload.gameOptimizeRotationLockEnabled
            prefs[Keys.GAME_FLOATING_HUD] = payload.gameFloatingHudEnabled
            prefs[Keys.HUD_POSITION_LOCKED] = payload.hudPositionLocked
            prefs[Keys.HUD_AUTO_FADE_ENABLED] = payload.hudAutoFadeEnabled
            prefs[Keys.THERMAL_ALERT_THRESHOLD_C] = payload.thermalAlertThresholdC
            prefs[Keys.ACTIVE_QUICK_MODE] = payload.activeQuickMode.name
            prefs[Keys.CUSTOM_GAME_PACKAGES] = payload.customGamePackages
            prefs[Keys.GAME_WHITELIST_PACKAGES] = payload.gameWhitelistPackages
            prefs[Keys.PER_GAME_PROFILES_JSON] = encodePerGameProfiles(payload.perGameProfiles)
            prefs[Keys.MOCK_LOCATION_LAT] = payload.mockLocationLat
            prefs[Keys.MOCK_LOCATION_LNG] = payload.mockLocationLng
            prefs[Keys.MOCK_LOCATION_FAVORITES_JSON] = encodeMockFavorites(payload.mockLocationFavorites)
        }
    }

    suspend fun enableGameBooster(
        packageName: String,
        appName: String,
        fastestDnsProvider: DnsProvider
    ) {
        context.aegisDataStore.edit { prefs ->
            val wasEnabled = prefs[Keys.GAME_BOOSTER_ENABLED] ?: false
            if (!wasEnabled) {
                val currentSplit = prefs[Keys.SPLIT_MODE] ?: SplitTunnelMode.EXCLUDE_SELECTED.name
                val currentDns = prefs[Keys.DNS_PROVIDER] ?: DnsProvider.ADGUARD.name
                prefs[Keys.GAME_BOOSTER_BACKUP_SPLIT] = currentSplit
                prefs[Keys.GAME_BOOSTER_BACKUP_DNS] = currentDns
            }
            prefs[Keys.GAME_BOOSTER_ENABLED] = true
            prefs[Keys.GAME_BOOSTER_PACKAGE] = packageName
            prefs[Keys.GAME_BOOSTER_APP_NAME] = appName
            prefs[Keys.SPLIT_MODE] = SplitTunnelMode.EXCLUDE_SELECTED.name
            prefs[Keys.DNS_PROVIDER] = fastestDnsProvider.name
        }
    }

    suspend fun disableGameBoosterAndRestore() {
        context.aegisDataStore.edit { prefs ->
            val backupSplit = prefs[Keys.GAME_BOOSTER_BACKUP_SPLIT]
            val backupDns = prefs[Keys.GAME_BOOSTER_BACKUP_DNS]
            prefs[Keys.GAME_BOOSTER_ENABLED] = false
            if (!backupSplit.isNullOrBlank()) {
                prefs[Keys.SPLIT_MODE] = backupSplit
            }
            if (!backupDns.isNullOrBlank()) {
                prefs[Keys.DNS_PROVIDER] = backupDns
            }
            prefs.remove(Keys.GAME_BOOSTER_BACKUP_SPLIT)
            prefs.remove(Keys.GAME_BOOSTER_BACKUP_DNS)
        }
    }

    companion object {
        const val MAX_GAME_SESSIONS = 15
        val VALID_JUMP_INTERVALS = listOf(10, 30, 60, 300)
        val VALID_JUMP_RADIUS_METERS = listOf(500, 2000, 10000, 50000)
        val VALID_AUTO_OFF_MINUTES = listOf(0, 15, 30, 60)
        val VALID_MTU_MODES = listOf(0, 1280, 1400, 1500)

        fun encodePerGameProfiles(profiles: Map<String, PerGameProfile>): String {
            val array = JSONArray()
            profiles.values.forEach { profile ->
                val obj = JSONObject()
                obj.put("packageName", profile.packageName)
                obj.put("autoHud", profile.autoHud)
                obj.put("keepScreenOn", profile.keepScreenOn)
                obj.put("rotationLock", profile.rotationLock)
                obj.put("brightnessLock", profile.brightnessLock)
                obj.put("lockedBrightnessValue", profile.lockedBrightnessValue)
                obj.put("profileMode", profile.profileMode.name)
                array.put(obj)
            }
            return array.toString()
        }

        fun decodePerGameProfiles(raw: String?): Map<String, PerGameProfile> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val array = JSONArray(raw)
                val map = LinkedHashMap<String, PerGameProfile>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val pkg = obj.optString("packageName", "").trim()
                    if (pkg.isEmpty()) continue
                    map[pkg] = PerGameProfile(
                        packageName = pkg,
                        autoHud = obj.optBoolean("autoHud", true),
                        keepScreenOn = obj.optBoolean("keepScreenOn", false),
                        rotationLock = obj.optBoolean("rotationLock", true),
                        brightnessLock = obj.optBoolean("brightnessLock", false),
                        lockedBrightnessValue = obj.optInt("lockedBrightnessValue", -1),
                        profileMode = GameProfileMode.fromName(obj.optString("profileMode", ""))
                    )
                }
                map.toMap()
            }.getOrDefault(emptyMap())
        }

        fun encodeGameSessions(sessions: List<GameSessionSummary>): String {
            val array = JSONArray()
            sessions.take(MAX_GAME_SESSIONS).forEach { s ->
                val obj = JSONObject()
                obj.put("packageName", s.packageName)
                obj.put("gameName", s.gameName)
                obj.put("startedAtMillis", s.startedAtMillis)
                obj.put("endedAtMillis", s.endedAtMillis)
                obj.put("durationSeconds", s.durationSeconds)
                obj.put("batteryStartPercent", s.batteryStartPercent)
                obj.put("batteryEndPercent", s.batteryEndPercent)
                obj.put("maxTempCelsius", s.maxTempCelsius.toDouble())
                obj.put("avgPingMs", s.avgPingMs)
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeGameSessions(raw: String?): List<GameSessionSummary> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                val limit = minOf(array.length(), MAX_GAME_SESSIONS)
                val list = ArrayList<GameSessionSummary>(limit)
                for (i in 0 until limit) {
                    val obj = array.optJSONObject(i) ?: continue
                    val pkg = obj.optString("packageName", "").trim()
                    val name = obj.optString("gameName", "").trim()
                    if (pkg.isEmpty() && name.isEmpty()) continue
                    list.add(
                        GameSessionSummary(
                            packageName = pkg,
                            gameName = name.ifBlank { pkg },
                            startedAtMillis = obj.optLong("startedAtMillis", 0L),
                            endedAtMillis = obj.optLong("endedAtMillis", 0L),
                            durationSeconds = obj.optLong("durationSeconds", 0L),
                            batteryStartPercent = obj.optInt("batteryStartPercent", -1),
                            batteryEndPercent = obj.optInt("batteryEndPercent", -1),
                            maxTempCelsius = obj.optDouble("maxTempCelsius", 0.0).toFloat(),
                            avgPingMs = obj.optInt("avgPingMs", -1)
                        )
                    )
                }
                list
            }.getOrDefault(emptyList())
        }

        const val MAX_MOCK_FAVORITES = 10

        fun encodeMockFavorites(favorites: List<com.example.location.MockLocationPreset>): String {
            val array = JSONArray()
            favorites.take(MAX_MOCK_FAVORITES).forEach { p ->
                val obj = JSONObject()
                obj.put("id", p.id)
                obj.put("label", p.label)
                obj.put("lat", p.latitude)
                obj.put("lng", p.longitude)
                if (p.note.isNotBlank()) obj.put("note", p.note.trim())
                if (p.isDefault) obj.put("isDefault", true)
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeMockFavorites(raw: String?): List<com.example.location.MockLocationPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                val limit = minOf(array.length(), MAX_MOCK_FAVORITES)
                val list = ArrayList<com.example.location.MockLocationPreset>(limit)
                for (i in 0 until limit) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val label = obj.optString("label", "").trim()
                    val lat = obj.optDouble("lat", Double.NaN)
                    val lng = obj.optDouble("lng", Double.NaN)
                    if (id.isEmpty() || label.isEmpty() || lat.isNaN() || lng.isNaN()) continue
                    if (lat !in -90.0..90.0 || lng !in -180.0..180.0) continue
                    list.add(
                        com.example.location.MockLocationPreset(
                            id = id,
                            label = label,
                            latitude = lat,
                            longitude = lng,
                            isBuiltIn = false,
                            note = obj.optString("note", "").trim(),
                            isDefault = obj.optBoolean("isDefault", false)
                        )
                    )
                }
                list
            }.getOrDefault(emptyList())
        }
    }
}
