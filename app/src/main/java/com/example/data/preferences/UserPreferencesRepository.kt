package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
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
    val noteVi: String
) {
    ADGUARD(
        label = "AdGuard DNS",
        primaryIp = "94.140.14.14",
        secondaryIp = "94.140.15.15",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        noteVi = "Lọc quảng cáo & mã độc"
    ),
    CLOUDFLARE(
        label = "Cloudflare",
        primaryIp = "1.1.1.1",
        secondaryIp = "1.0.0.1",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        noteVi = "Độ trễ thấp nhất"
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
        noteVi = "Chặn lừa đảo & mã độc"
    )
}

enum class WgMtuMode(val labelVi: String, val mtuValue: Int?) {
    KEEP_CONF("Giữ theo .conf", null),
    MTU_1280("1280 (4G/5G yếu)", 1280),
    MTU_1360("1360 (Cân bằng)", 1360)
}

enum class AppThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

data class AppPreferences(
    val vpnMode: VpnMode = VpnMode.DNS_FILTER,
    val dnsProvider: DnsProvider = DnsProvider.ADGUARD,
    val dnsRaceEnabled: Boolean = true,
    val preferDoh: Boolean = true,
    val blockAdsTrackers: Boolean = true,
    val blockGambling: Boolean = true,
    val blockPhishingMalware: Boolean = true,
    val customWhitelist: Set<String> = emptySet(),
    val customBlacklist: Set<String> = emptySet(),
    val gameFocusBlockedApps: Set<String> = emptySet(),
    val vpnBypassApps: Set<String> = emptySet(),
    val wireGuardConfigText: String = "",
    val wireGuardProfileName: String = "",
    val wgForceFilterDns: Boolean = false,
    val wgFilterDnsProvider: DnsProvider = DnsProvider.ADGUARD,
    val wgKeepAlive25s: Boolean = true,
    val wgMtuMode: WgMtuMode = WgMtuMode.KEEP_CONF,
    val themeMode: AppThemeMode = AppThemeMode.DARK
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val VPN_MODE = stringPreferencesKey("vpn_mode")
        val DNS_PROVIDER = stringPreferencesKey("dns_provider")
        val DNS_RACE = booleanPreferencesKey("dns_race")
        val PREFER_DOH = booleanPreferencesKey("prefer_doh")
        val BLOCK_ADS = booleanPreferencesKey("block_ads_trackers")
        val BLOCK_GAMBLING = booleanPreferencesKey("block_gambling")
        val BLOCK_PHISHING = booleanPreferencesKey("block_phishing_malware")
        val CUSTOM_WHITELIST = stringSetPreferencesKey("custom_whitelist")
        val CUSTOM_BLACKLIST = stringSetPreferencesKey("custom_blacklist")
        val GAME_FOCUS_BLOCKED_APPS = stringSetPreferencesKey("game_focus_blocked_apps")
        val VPN_BYPASS_APPS = stringSetPreferencesKey("vpn_bypass_apps")
        val WG_CONFIG_TEXT = stringPreferencesKey("wg_config_text")
        val WG_PROFILE_NAME = stringPreferencesKey("wg_profile_name")
        val WG_FORCE_FILTER_DNS = booleanPreferencesKey("wg_force_filter_dns")
        val WG_FILTER_DNS_PROVIDER = stringPreferencesKey("wg_filter_dns_provider")
        val WG_KEEP_ALIVE_25S = booleanPreferencesKey("wg_keep_alive_25s")
        val WG_MTU_MODE = stringPreferencesKey("wg_mtu_mode")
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
        } ?: DnsProvider.ADGUARD

        val wgDns = p[Keys.WG_FILTER_DNS_PROVIDER]?.let { name ->
            DnsProvider.entries.firstOrNull { it.name == name }
        }?.takeIf { it == DnsProvider.ADGUARD || it == DnsProvider.QUAD9 } ?: DnsProvider.ADGUARD

        val wgMtu = p[Keys.WG_MTU_MODE]?.let { name ->
            WgMtuMode.entries.firstOrNull { it.name == name }
        } ?: WgMtuMode.KEEP_CONF

        val theme = p[Keys.THEME_MODE]?.let { name ->
            AppThemeMode.entries.firstOrNull { it.name == name }
        } ?: AppThemeMode.DARK

        return AppPreferences(
            vpnMode = mode,
            dnsProvider = dns,
            dnsRaceEnabled = p[Keys.DNS_RACE] ?: true,
            preferDoh = p[Keys.PREFER_DOH] ?: true,
            blockAdsTrackers = p[Keys.BLOCK_ADS] ?: true,
            blockGambling = p[Keys.BLOCK_GAMBLING] ?: true,
            blockPhishingMalware = p[Keys.BLOCK_PHISHING] ?: true,
            customWhitelist = p[Keys.CUSTOM_WHITELIST] ?: emptySet(),
            customBlacklist = p[Keys.CUSTOM_BLACKLIST] ?: emptySet(),
            gameFocusBlockedApps = p[Keys.GAME_FOCUS_BLOCKED_APPS] ?: emptySet(),
            vpnBypassApps = p[Keys.VPN_BYPASS_APPS] ?: emptySet(),
            wireGuardConfigText = p[Keys.WG_CONFIG_TEXT].orEmpty(),
            wireGuardProfileName = p[Keys.WG_PROFILE_NAME].orEmpty(),
            wgForceFilterDns = p[Keys.WG_FORCE_FILTER_DNS] ?: false,
            wgFilterDnsProvider = wgDns,
            wgKeepAlive25s = p[Keys.WG_KEEP_ALIVE_25S] ?: true,
            wgMtuMode = wgMtu,
            themeMode = theme
        )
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

    suspend fun setBlockAdsTrackers(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_ADS] = enabled }
    }

    suspend fun setBlockGambling(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.BLOCK_GAMBLING] = enabled }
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

    suspend fun toggleGameFocusBlockedApp(pkg: String) {
        context.ldpDataStore.edit { p ->
            val current = p[Keys.GAME_FOCUS_BLOCKED_APPS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(pkg)) current.remove(pkg)
            p[Keys.GAME_FOCUS_BLOCKED_APPS] = current
        }
    }

    suspend fun toggleVpnBypassApp(pkg: String) {
        context.ldpDataStore.edit { p ->
            val current = p[Keys.VPN_BYPASS_APPS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(pkg)) current.remove(pkg)
            p[Keys.VPN_BYPASS_APPS] = current
        }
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
        val safe = if (provider == DnsProvider.QUAD9) DnsProvider.QUAD9 else DnsProvider.ADGUARD
        context.ldpDataStore.edit { it[Keys.WG_FILTER_DNS_PROVIDER] = safe.name }
    }

    suspend fun setWgKeepAlive25s(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.WG_KEEP_ALIVE_25S] = enabled }
    }

    suspend fun setWgMtuMode(mode: WgMtuMode) {
        context.ldpDataStore.edit { it[Keys.WG_MTU_MODE] = mode.name }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.ldpDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    companion object {
        const val MAX_CUSTOM_RULES = 500
    }
}
