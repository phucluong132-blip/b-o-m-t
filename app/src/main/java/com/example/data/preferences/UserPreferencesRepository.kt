package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.update.AppUpdateManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
    MULLVAD("Mullvad Adblock DNS", "https://adblock.dns.mullvad.net/dns-query", "194.242.2.4", "94.140.14.14")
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

enum class BrowserUserAgentMode(val userAgentString: String) {
    ANDROID(
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    ),
    DESKTOP(
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    ),
    PRIVATE(
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    )
}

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
    val vpnDesiredActive: Boolean = false,
    val autoReconnectEnabled: Boolean = true,
    val autoIpRotationEnabled: Boolean = false,
    val autoIpRotationIntervalMinutes: Int = 5,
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
    val gameWhitelistPackages: Set<String> = emptySet(),
    val browserAdBlockEnabled: Boolean = true,
    val browserWebRtcBlockEnabled: Boolean = true,
    val browserHttpsOnlyEnabled: Boolean = true,
    val browserBlockThirdPartyCookies: Boolean = true,
    val browserUserAgentMode: BrowserUserAgentMode = BrowserUserAgentMode.ANDROID,
    val browserSiteWhitelist: Set<String> = emptySet(),
    val updateRepo: String = AppUpdateManager.DEFAULT_UPDATE_REPO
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
        val VPN_DESIRED_ACTIVE = booleanPreferencesKey("vpn_desired_active")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect_enabled")
        val AUTO_IP_ROTATION_ENABLED = booleanPreferencesKey("auto_ip_rotation_enabled")
        val AUTO_IP_ROTATION_INTERVAL = intPreferencesKey("auto_ip_rotation_interval_min")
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
        val GAME_WHITELIST_PACKAGES = stringSetPreferencesKey("game_whitelist_packages")
        val BROWSER_AD_BLOCK = booleanPreferencesKey("browser_ad_block")
        val BROWSER_WEBRTC_BLOCK = booleanPreferencesKey("browser_webrtc_block")
        val BROWSER_HTTPS_ONLY = booleanPreferencesKey("browser_https_only")
        val BROWSER_BLOCK_3P_COOKIES = booleanPreferencesKey("browser_block_3p_cookies")
        val BROWSER_UA_MODE = stringPreferencesKey("browser_ua_mode")
        val BROWSER_SITE_WHITELIST = stringSetPreferencesKey("browser_site_whitelist")
    }

    val preferencesFlow: Flow<UserSecurityPreferences> = context.aegisDataStore.data.map { prefs ->
        val savedInterval = prefs[Keys.AUTO_IP_ROTATION_INTERVAL] ?: 5
        val validInterval = if (savedInterval in listOf(1, 3, 5, 15)) savedInterval else 5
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
            vpnDesiredActive = prefs[Keys.VPN_DESIRED_ACTIVE] ?: false,
            autoReconnectEnabled = prefs[Keys.AUTO_RECONNECT] ?: true,
            autoIpRotationEnabled = prefs[Keys.AUTO_IP_ROTATION_ENABLED] ?: false,
            autoIpRotationIntervalMinutes = validInterval,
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
            gameWhitelistPackages = prefs[Keys.GAME_WHITELIST_PACKAGES] ?: emptySet(),
            browserAdBlockEnabled = prefs[Keys.BROWSER_AD_BLOCK] ?: true,
            browserWebRtcBlockEnabled = prefs[Keys.BROWSER_WEBRTC_BLOCK] ?: true,
            browserHttpsOnlyEnabled = prefs[Keys.BROWSER_HTTPS_ONLY] ?: true,
            browserBlockThirdPartyCookies = prefs[Keys.BROWSER_BLOCK_3P_COOKIES] ?: true,
            browserUserAgentMode = prefs[Keys.BROWSER_UA_MODE]?.let {
                runCatching { BrowserUserAgentMode.valueOf(it) }.getOrNull()
            } ?: BrowserUserAgentMode.ANDROID,
            browserSiteWhitelist = prefs[Keys.BROWSER_SITE_WHITELIST] ?: emptySet(),
            updateRepo = AppUpdateManager.DEFAULT_UPDATE_REPO
        )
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

    suspend fun setFilterSeedVersion(version: Int) {
        context.aegisDataStore.edit { it[Keys.FILTER_SEED_VERSION] = version }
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

    suspend fun setGameWhitelistPackage(packageName: String, allowed: Boolean) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        context.aegisDataStore.edit { prefs ->
            val current = (prefs[Keys.GAME_WHITELIST_PACKAGES] ?: emptySet()).toMutableSet()
            if (allowed) current.add(clean) else current.remove(clean)
            prefs[Keys.GAME_WHITELIST_PACKAGES] = current
        }
    }

    suspend fun setBrowserAdBlockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.BROWSER_AD_BLOCK] = enabled }
    }

    suspend fun setBrowserWebRtcBlockEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.BROWSER_WEBRTC_BLOCK] = enabled }
    }

    suspend fun setBrowserHttpsOnlyEnabled(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.BROWSER_HTTPS_ONLY] = enabled }
    }

    suspend fun setBrowserBlockThirdPartyCookies(enabled: Boolean) {
        context.aegisDataStore.edit { it[Keys.BROWSER_BLOCK_3P_COOKIES] = enabled }
    }

    suspend fun setBrowserUserAgentMode(mode: BrowserUserAgentMode) {
        context.aegisDataStore.edit { it[Keys.BROWSER_UA_MODE] = mode.name }
    }

    suspend fun setBrowserSiteAdBlockEnabled(host: String, blockAdsOnSite: Boolean) {
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        if (cleanHost.isEmpty()) return
        context.aegisDataStore.edit { prefs ->
            val current = (prefs[Keys.BROWSER_SITE_WHITELIST] ?: emptySet()).toMutableSet()
            if (blockAdsOnSite) {
                current.remove(cleanHost)
            } else {
                current.add(cleanHost)
            }
            prefs[Keys.BROWSER_SITE_WHITELIST] = current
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
            prefs[Keys.SPLIT_MODE] = SplitTunnelMode.INCLUDE_ONLY_SELECTED.name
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
}
