package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.ldpDataStore: DataStore<Preferences> by preferencesDataStore(name = "ldp_vpn_prefs")

enum class VpnMode(val labelVi: String) {
    DNS_FILTER("DNS & Lọc"),
    GAME_FOCUS("Tập trung Game"),
    WIREGUARD("WireGuard")
}

enum class DnsProvider(
    val label: String,
    val primaryIp: String,
    val secondaryIp: String,
    val dohUrl: String,
    val noteVi: String,
    val isFamilySafe: Boolean = false
) {
    ADGUARD(
        label = "AdGuard Mặc định",
        primaryIp = "94.140.14.14",
        secondaryIp = "94.140.15.15",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        noteVi = "Lọc quảng cáo & mã độc"
    ),
    ADGUARD_FAMILY(
        label = "AdGuard Family",
        primaryIp = "94.140.14.15",
        secondaryIp = "94.140.15.16",
        dohUrl = "https://family.adguard-dns.com/dns-query",
        noteVi = "Chặn QC + theo dõi + 18+/SafeSearch",
        isFamilySafe = true
    ),
    CLOUDFLARE(
        label = "Cloudflare Nhanh",
        primaryIp = "1.1.1.1",
        secondaryIp = "1.0.0.1",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        noteVi = "Độ trễ thấp nhất"
    ),
    CLOUDFLARE_FAMILY(
        label = "Cloudflare Family",
        primaryIp = "1.1.1.3",
        secondaryIp = "1.0.0.3",
        dohUrl = "https://family.cloudflare-dns.com/dns-query",
        noteVi = "Chặn mã độc + 18+",
        isFamilySafe = true
    ),
    CLEANBROWSING_FAMILY(
        label = "CleanBrowsing Family",
        primaryIp = "185.228.168.168",
        secondaryIp = "185.228.169.168",
        dohUrl = "https://doh.cleanbrowsing.org/doh/family-filter/",
        noteVi = "Chặn 18+/SafeSearch + bảo mật",
        isFamilySafe = true
    ),
    GOOGLE(
        label = "Google DNS",
        primaryIp = "8.8.8.8",
        secondaryIp = "8.8.4.4",
        dohUrl = "https://dns.google/dns-query",
        noteVi = "Ổn định toàn cầu"
    ),
    QUAD9(
        label = "Quad9",
        primaryIp = "9.9.9.9",
        secondaryIp = "149.112.112.112",
        dohUrl = "https://dns.quad9.net/dns-query",
        noteVi = "Chặn lừa đảo/mã độc (DNSSEC)"
    )
}

enum class WgMtuMode(val labelVi: String, val mtuValue: Int?) {
    KEEP_CONF("Tự động", null),
    MTU_1280("1280", 1280),
    MTU_1360("1360", 1360),
    MTU_1420("1420", 1420)
}

enum class GameFocusDuration(val labelVi: String, val minutes: Int) {
    UNLIMITED("Không giới hạn", 0),
    MIN_30("30 phút", 30),
    MIN_60("60 phút", 60),
    MIN_90("90 phút", 90)
}

enum class GameLaunchMode(val labelVi: String, val shortLabel: String) {
    SAFE_OFF("An toàn (Tắt VPN trước khi mở)", "An toàn"),
    GAME_FOCUS("Tập trung Game (Chỉ cho phép game & app bỏ qua)", "Tập trung"),
    WIREGUARD("Qua WireGuard (Chỉ bỏ qua app đã chọn)", "WireGuard")
}

data class GameProfile(
    val packageName: String,
    val label: String,
    val launchMode: GameLaunchMode
)

enum class AppThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

data class AppPreferences(
    val vpnMode: VpnMode = VpnMode.DNS_FILTER,
    val dnsProvider: DnsProvider = DnsProvider.ADGUARD_FAMILY,
    val dnsRaceEnabled: Boolean = true,
    val preferDoh: Boolean = true,
    val blockIpv6DnsLeak: Boolean = true,
    val blockAdsTrackers: Boolean = true,
    val blockGambling: Boolean = true,
    val blockAdultNsfw: Boolean = true,
    val blockPiracySpam: Boolean = true,
    val blockPhishingMalware: Boolean = true,
    val customWhitelist: Set<String> = emptySet(),
    val customBlacklist: Set<String> = emptySet(),
    val gameFocusDuration: GameFocusDuration = GameFocusDuration.MIN_60,
    val vpnBypassApps: Set<String> = emptySet(),
    val wireGuardConfigText: String = "",
    val wireGuardProfileName: String = "",
    val wgForceFilterDns: Boolean = false,
    val wgFilterDnsProvider: DnsProvider = DnsProvider.ADGUARD_FAMILY,
    val wgKeepAlive25s: Boolean = true,
    val wgMtuMode: WgMtuMode = WgMtuMode.KEEP_CONF,
    val gameProfiles: List<GameProfile> = emptyList(),
    val themeMode: AppThemeMode = AppThemeMode.DARK
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val VPN_MODE = stringPreferencesKey("vpn_mode")
        val DNS_PROVIDER = stringPreferencesKey("dns_provider")
        val DNS_RACE = booleanPreferencesKey("dns_race")
        val PREFER_DOH = booleanPreferencesKey("prefer_doh")
        val BLOCK_IPV6_DNS_LEAK = booleanPreferencesKey("block_ipv6_dns_leak")
        val BLOCK_ADS = booleanPreferencesKey("block_ads_trackers")
        val BLOCK_GAMBLING = booleanPreferencesKey("block_gambling")
        val BLOCK_ADULT = booleanPreferencesKey("block_adult_nsfw")
        val BLOCK_PIRACY = booleanPreferencesKey("block_piracy_spam")
        val BLOCK_PHISHING = booleanPreferencesKey("block_phishing_malware")
        val CUSTOM_WHITELIST = stringSetPreferencesKey("custom_whitelist")
        val CUSTOM_BLACKLIST = stringSetPreferencesKey("custom_blacklist")
        val GAME_FOCUS_DURATION = intPreferencesKey("game_focus_duration_min")
        val VPN_BYPASS_APPS = stringSetPreferencesKey("vpn_bypass_apps")
        val WG_CONFIG_TEXT = stringPreferencesKey("wg_config_text")
        val WG_PROFILE_NAME = stringPreferencesKey("wg_profile_name")
        val WG_FORCE_FILTER_DNS = booleanPreferencesKey("wg_force_filter_dns")
        val WG_FILTER_DNS_PROVIDER = stringPreferencesKey("wg_filter_dns_provider")
        val WG_KEEP_ALIVE_25S = booleanPreferencesKey("wg_keep_alive_25s")
        val WG_MTU_MODE = stringPreferencesKey("wg_mtu_mode")
        val GAME_PROFILES = stringSetPreferencesKey("game_profiles_v1")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val preferencesFlow: Flow<AppPreferences> = context.ldpDataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { p -> mapPreferences(p) }

    suspend fun getSnapshot(): AppPreferences = preferencesFlow.first()

    private fun mapPreferences(p: Preferences): AppPreferences {
        val mode = p[Keys.VPN_MODE]?.let { name ->
            VpnMode.entries.firstOrNull { it.name == name }
        } ?: VpnMode.DNS_FILTER

        val dns = p[Keys.DNS_PROVIDER]?.let { name ->
            DnsProvider.entries.firstOrNull { it.name == name }
        } ?: DnsProvider.ADGUARD_FAMILY

        val wgDns = p[Keys.WG_FILTER_DNS_PROVIDER]?.let { name ->
            DnsProvider.entries.firstOrNull { it.name == name }
        }?.takeIf { it in WG_FILTER_DNS_OPTIONS } ?: DnsProvider.ADGUARD_FAMILY

        val wgMtu = p[Keys.WG_MTU_MODE]?.let { name ->
            WgMtuMode.entries.firstOrNull { it.name == name }
        } ?: WgMtuMode.KEEP_CONF

        val durationMin = p[Keys.GAME_FOCUS_DURATION] ?: GameFocusDuration.MIN_60.minutes
        val duration = GameFocusDuration.entries.firstOrNull { it.minutes == durationMin }
            ?: GameFocusDuration.MIN_60

        val theme = p[Keys.THEME_MODE]?.let { name ->
            AppThemeMode.entries.firstOrNull { it.name == name }
        } ?: AppThemeMode.DARK

        val profiles = parseGameProfiles(p[Keys.GAME_PROFILES] ?: emptySet())

        return AppPreferences(
            vpnMode = mode,
            dnsProvider = dns,
            dnsRaceEnabled = p[Keys.DNS_RACE] ?: true,
            preferDoh = p[Keys.PREFER_DOH] ?: true,
            blockIpv6DnsLeak = p[Keys.BLOCK_IPV6_DNS_LEAK] ?: true,
            blockAdsTrackers = p[Keys.BLOCK_ADS] ?: true,
            blockGambling = p[Keys.BLOCK_GAMBLING] ?: true,
            blockAdultNsfw = p[Keys.BLOCK_ADULT] ?: true,
            blockPiracySpam = p[Keys.BLOCK_PIRACY] ?: true,
            blockPhishingMalware = p[Keys.BLOCK_PHISHING] ?: true,
            customWhitelist = p[Keys.CUSTOM_WHITELIST] ?: emptySet(),
            customBlacklist = p[Keys.CUSTOM_BLACKLIST] ?: emptySet(),
            gameFocusDuration = duration,
            vpnBypassApps = p[Keys.VPN_BYPASS_APPS] ?: emptySet(),
            wireGuardConfigText = p[Keys.WG_CONFIG_TEXT].orEmpty(),
            wireGuardProfileName = p[Keys.WG_PROFILE_NAME].orEmpty(),
            wgForceFilterDns = p[Keys.WG_FORCE_FILTER_DNS] ?: false,
            wgFilterDnsProvider = wgDns,
            wgKeepAlive25s = p[Keys.WG_KEEP_ALIVE_25S] ?: true,
            wgMtuMode = wgMtu,
            gameProfiles = profiles,
            themeMode = theme
        )
    }

    suspend fun applyHighSecurityPreset() {
        context.ldpDataStore.edit { p ->
            p[Keys.VPN_MODE] = VpnMode.DNS_FILTER.name
            p[Keys.DNS_PROVIDER] = DnsProvider.ADGUARD_FAMILY.name
            p[Keys.PREFER_DOH] = true
            p[Keys.BLOCK_IPV6_DNS_LEAK] = true
            p[Keys.BLOCK_ADS] = true
            p[Keys.BLOCK_GAMBLING] = true
            p[Keys.BLOCK_ADULT] = true
            p[Keys.BLOCK_PIRACY] = true
            p[Keys.BLOCK_PHISHING] = true
        }
    }

    suspend fun setVpnMode(mode: VpnMode) {
        context.ldpDataStore.edit { it[Keys.VPN_MODE] = mode.name }
    }

    suspend fun setDnsProvider(provider: DnsProvider) {
        context.ldpDataStore.edit { it[Keys.DNS_PROVIDER] = provider.name }
    }

    suspend fun setDnsRaceEnabled(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.DNS_RACE] = enabled }
    }

    suspend fun setPreferDoh(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.PREFER_DOH] = enabled }
    }

    suspend fun setBlockIpv6DnsLeak(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_IPV6_DNS_LEAK] = enabled }
    }

    suspend fun setBlockAdsTrackers(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_ADS] = enabled }
    }

    suspend fun setBlockGambling(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_GAMBLING] = enabled }
    }

    suspend fun setBlockAdultNsfw(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_ADULT] = enabled }
    }

    suspend fun setBlockPiracySpam(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_PIRACY] = enabled }
    }

    suspend fun setBlockPhishingMalware(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_PHISHING] = enabled }
    }

    suspend fun setCustomWhitelist(domains: Set<String>) {
        context.ldpDataStore.edit { it[Keys.CUSTOM_WHITELIST] = domains.take(MAX_CUSTOM_RULES).toSet() }
    }

    suspend fun setCustomBlacklist(domains: Set<String>) {
        context.ldpDataStore.edit { it[Keys.CUSTOM_BLACKLIST] = domains.take(MAX_CUSTOM_RULES).toSet() }
    }

    suspend fun setGameFocusDuration(duration: GameFocusDuration) {
        context.ldpDataStore.edit { it[Keys.GAME_FOCUS_DURATION] = duration.minutes }
    }

    suspend fun toggleVpnBypassApp(pkg: String) {
        context.ldpDataStore.edit { p ->
            val current = p[Keys.VPN_BYPASS_APPS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(pkg)) current.remove(pkg)
            p[Keys.VPN_BYPASS_APPS] = current
        }
    }

    suspend fun clearVpnBypassApps() {
        context.ldpDataStore.edit { it[Keys.VPN_BYPASS_APPS] = emptySet() }
    }

    suspend fun saveWireGuardConfig(profileName: String, rawConfig: String) {
        context.ldpDataStore.edit { p ->
            p[Keys.WG_PROFILE_NAME] = profileName.trim()
            p[Keys.WG_CONFIG_TEXT] = rawConfig.trim()
        }
    }

    suspend fun clearWireGuardConfig() {
        context.ldpDataStore.edit { p ->
            p[Keys.WG_PROFILE_NAME] = ""
            p[Keys.WG_CONFIG_TEXT] = ""
        }
    }

    suspend fun setWgForceFilterDns(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.WG_FORCE_FILTER_DNS] = enabled }
    }

    suspend fun setWgFilterDnsProvider(provider: DnsProvider) {
        val safe = if (provider in WG_FILTER_DNS_OPTIONS) provider else DnsProvider.ADGUARD_FAMILY
        context.ldpDataStore.edit { it[Keys.WG_FILTER_DNS_PROVIDER] = safe.name }
    }

    suspend fun setWgKeepAlive25s(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.WG_KEEP_ALIVE_25S] = enabled }
    }

    suspend fun setWgMtuMode(mode: WgMtuMode) {
        context.ldpDataStore.edit { it[Keys.WG_MTU_MODE] = mode.name }
    }

    suspend fun upsertGameProfile(profile: GameProfile) {
        context.ldpDataStore.edit { p ->
            val existing = parseGameProfiles(p[Keys.GAME_PROFILES] ?: emptySet())
                .filterNot { it.packageName == profile.packageName }
                .toMutableList()
            existing.add(profile)
            p[Keys.GAME_PROFILES] = encodeGameProfiles(existing)
        }
    }

    suspend fun removeGameProfile(packageName: String) {
        context.ldpDataStore.edit { p ->
            val remaining = parseGameProfiles(p[Keys.GAME_PROFILES] ?: emptySet())
                .filterNot { it.packageName == packageName }
            p[Keys.GAME_PROFILES] = encodeGameProfiles(remaining)
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.ldpDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    companion object {
        const val MAX_CUSTOM_RULES = 500

        val WG_FILTER_DNS_OPTIONS: List<DnsProvider> = listOf(
            DnsProvider.ADGUARD_FAMILY,
            DnsProvider.CLOUDFLARE_FAMILY,
            DnsProvider.CLEANBROWSING_FAMILY,
            DnsProvider.ADGUARD,
            DnsProvider.QUAD9
        )

        fun parseGameProfiles(rawSet: Set<String>): List<GameProfile> {
            return rawSet.mapNotNull { entry ->
                val parts = entry.split('|', limit = 3)
                if (parts.size < 3) return@mapNotNull null
                val pkg = parts[0].trim()
                val rawMode = parts[1].trim()
                val mode = when (rawMode) {
                    "WIREGUARD_GAME_ONLY" -> GameLaunchMode.WIREGUARD
                    else -> GameLaunchMode.entries.firstOrNull { it.name == rawMode }
                        ?: GameLaunchMode.SAFE_OFF
                }
                val label = parts[2].trim().ifBlank { pkg }
                if (pkg.isBlank()) null else GameProfile(pkg, label, mode)
            }.sortedBy { it.label.lowercase() }
        }

        fun encodeGameProfiles(profiles: List<GameProfile>): Set<String> {
            return profiles.map { p ->
                val safeLabel = p.label.replace('|', ' ').trim().ifBlank { p.packageName }
                "${p.packageName}|${p.launchMode.name}|$safeLabel"
            }.toSet()
        }
    }
}
