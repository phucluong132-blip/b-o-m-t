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

enum class DnsProtocol(val labelVi: String, val shortLabel: String) {
    DOH("DoH (HTTPS)", "DoH"),
    DOT("DoT (TLS 853)", "DoT"),
    UDP("UDP/53", "UDP")
}

enum class LiquidEffectLevel(val labelVi: String, val shortLabel: String) {
    MINIMAL("Tối giản (tiết kiệm pin)", "Tối giản"),
    BALANCED("Cân bằng", "Cân bằng"),
    VIVID("Sống động", "Sống động");

    companion object {
        fun fromStored(name: String?): LiquidEffectLevel =
            entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

enum class DnsProvider(
    val label: String,
    val primaryIp: String,
    val secondaryIp: String,
    val dohUrl: String,
    val dotHost: String,
    val noteVi: String,
    val isFamilySafe: Boolean = false
) {
    ADGUARD(
        label = "AdGuard Mặc định",
        primaryIp = "94.140.14.14",
        secondaryIp = "94.140.15.15",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        dotHost = "dns.adguard-dns.com",
        noteVi = "Lọc quảng cáo & mã độc"
    ),
    ADGUARD_FAMILY(
        label = "AdGuard Family",
        primaryIp = "94.140.14.15",
        secondaryIp = "94.140.15.16",
        dohUrl = "https://family.adguard-dns.com/dns-query",
        dotHost = "family.adguard-dns.com",
        noteVi = "Chặn QC + theo dõi + 18+/SafeSearch",
        isFamilySafe = true
    ),
    CLOUDFLARE(
        label = "Cloudflare Nhanh",
        primaryIp = "1.1.1.1",
        secondaryIp = "1.0.0.1",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        dotHost = "one.one.one.one",
        noteVi = "Độ trễ thấp nhất"
    ),
    CLOUDFLARE_FAMILY(
        label = "Cloudflare Family",
        primaryIp = "1.1.1.3",
        secondaryIp = "1.0.0.3",
        dohUrl = "https://family.cloudflare-dns.com/dns-query",
        dotHost = "family.cloudflare-dns.com",
        noteVi = "Chặn mã độc + 18+",
        isFamilySafe = true
    ),
    CLEANBROWSING_FAMILY(
        label = "CleanBrowsing Family",
        primaryIp = "185.228.168.168",
        secondaryIp = "185.228.169.168",
        dohUrl = "https://doh.cleanbrowsing.org/doh/family-filter/",
        dotHost = "family-filter-dns.cleanbrowsing.org",
        noteVi = "Chặn 18+/SafeSearch + bảo mật",
        isFamilySafe = true
    ),
    GOOGLE(
        label = "Google DNS",
        primaryIp = "8.8.8.8",
        secondaryIp = "8.8.4.4",
        dohUrl = "https://dns.google/dns-query",
        dotHost = "dns.google",
        noteVi = "Ổn định toàn cầu"
    ),
    QUAD9(
        label = "Quad9",
        primaryIp = "9.9.9.9",
        secondaryIp = "149.112.112.112",
        dohUrl = "https://dns.quad9.net/dns-query",
        dotHost = "dns.quad9.net",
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
    MIN_90("90 phút", 90),
    CUSTOM("Tự chỉnh", -1)
}

enum class GameLaunchMode(val labelVi: String, val shortLabel: String) {
    SAFE_OFF("An toàn (Tắt VPN trước khi mở)", "An toàn"),
    GAME_FOCUS("Tập trung Game (Chỉ cho phép game & app bỏ qua)", "Tập trung"),
    WIREGUARD("Qua WireGuard (Chỉ bỏ qua app đã chọn)", "WireGuard")
}

data class GameProfile(
    val packageName: String,
    val label: String,
    val launchMode: GameLaunchMode,
    val wgProfileId: String? = null,
    val defaultDuration: GameFocusDuration = GameFocusDuration.MIN_60
)

enum class QuickPreset(
    val labelVi: String,
    val subtitleVi: String
) {
    DAILY("Hàng ngày", "AdGuard • DoH • Lọc chuẩn"),
    FAMILY("Gia đình", "AdGuard Family • 18+ • SafeSearch"),
    GAMING("Chơi game", "Cloudflare • UDP • Nhanh"),
    PRIVATE("Riêng tư", "Quad9 • DoT • Chặn lừa đảo")
}

enum class AppThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

data class AppPreferences(
    val vpnMode: VpnMode = VpnMode.DNS_FILTER,
    val dnsProvider: DnsProvider = DnsProvider.ADGUARD_FAMILY,
    val secondaryDnsProvider: DnsProvider? = null,
    val activeCustomDnsId: String? = null,
    val dnsRaceEnabled: Boolean = true,
    val dnsProtocol: DnsProtocol = DnsProtocol.DOH,
    val strictFailClosed: Boolean = false,
    val networkProfileOverrideEnabled: Boolean = false,
    val wifiDnsProvider: DnsProvider = DnsProvider.ADGUARD_FAMILY,
    val wifiDnsProtocol: DnsProtocol = DnsProtocol.DOH,
    val cellularDnsProvider: DnsProvider = DnsProvider.CLOUDFLARE,
    val cellularDnsProtocol: DnsProtocol = DnsProtocol.DOT,
    val safeSearchEnabled: Boolean = false,
    val antiRebindingEnabled: Boolean = false,
    val dnsLogEnabled: Boolean = false,
    val dnsLogCapacity: Int = 300,
    val blockIpv6DnsLeak: Boolean = true,
    val blockAdsTrackers: Boolean = true,
    val blockGambling: Boolean = true,
    val blockAdultNsfw: Boolean = true,
    val blockPiracySpam: Boolean = true,
    val blockPhishingMalware: Boolean = true,
    val customWhitelist: Set<String> = emptySet(),
    val customBlacklist: Set<String> = emptySet(),
    val gameFocusDuration: GameFocusDuration = GameFocusDuration.MIN_60,
    val customGameFocusMinutes: Int = 45,
    val vpnBypassApps: Set<String> = emptySet(),
    val wireGuardConfigText: String = "",
    val wireGuardProfileName: String = "",
    val wgForceFilterDns: Boolean = false,
    val wgFilterDnsProvider: DnsProvider = DnsProvider.ADGUARD_FAMILY,
    val wgKeepAlive25s: Boolean = true,
    val wgMtuMode: WgMtuMode = WgMtuMode.KEEP_CONF,
    val wgAutoReconnectOnNetworkSwitch: Boolean = true,
    val gameProfiles: List<GameProfile> = emptyList(),
    val notifShowLiveStats: Boolean = true,
    val notifAlertsEnabled: Boolean = true,
    val notifDangerousAlertsEnabled: Boolean = false,
    val hapticEnabled: Boolean = true,
    val liquidEffectLevel: LiquidEffectLevel = LiquidEffectLevel.BALANCED,
    val onboardingDone: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.DARK
) {
    val effectiveGameFocusMinutes: Int
        get() = if (gameFocusDuration == GameFocusDuration.CUSTOM) {
            customGameFocusMinutes.coerceIn(5, 360)
        } else {
            gameFocusDuration.minutes
        }
}

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val VPN_MODE = stringPreferencesKey("vpn_mode")
        val DNS_PROVIDER = stringPreferencesKey("dns_provider")
        val SECONDARY_DNS_PROVIDER = stringPreferencesKey("secondary_dns_provider")
        val ACTIVE_CUSTOM_DNS_ID = stringPreferencesKey("active_custom_dns_id")
        val DNS_RACE = booleanPreferencesKey("dns_race")
        val PREFER_DOH = booleanPreferencesKey("prefer_doh")
        val DNS_PROTOCOL = stringPreferencesKey("dns_protocol")
        val STRICT_FAIL_CLOSED = booleanPreferencesKey("strict_fail_closed")
        val NET_OVERRIDE_ENABLED = booleanPreferencesKey("net_override_enabled")
        val WIFI_DNS_PROVIDER = stringPreferencesKey("wifi_dns_provider")
        val WIFI_DNS_PROTOCOL = stringPreferencesKey("wifi_dns_protocol")
        val CELL_DNS_PROVIDER = stringPreferencesKey("cell_dns_provider")
        val CELL_DNS_PROTOCOL = stringPreferencesKey("cell_dns_protocol")
        val SAFESEARCH_ENABLED = booleanPreferencesKey("safesearch_enabled")
        val ANTI_REBINDING_ENABLED = booleanPreferencesKey("anti_rebinding_enabled")
        val DNS_LOG_ENABLED = booleanPreferencesKey("dns_log_enabled")
        val DNS_LOG_CAPACITY = intPreferencesKey("dns_log_capacity")
        val BLOCK_IPV6_DNS_LEAK = booleanPreferencesKey("block_ipv6_dns_leak")
        val BLOCK_ADS = booleanPreferencesKey("block_ads_trackers")
        val BLOCK_GAMBLING = booleanPreferencesKey("block_gambling")
        val BLOCK_ADULT = booleanPreferencesKey("block_adult_nsfw")
        val BLOCK_PIRACY = booleanPreferencesKey("block_piracy_spam")
        val BLOCK_PHISHING = booleanPreferencesKey("block_phishing_malware")
        val CUSTOM_WHITELIST = stringSetPreferencesKey("custom_whitelist")
        val CUSTOM_BLACKLIST = stringSetPreferencesKey("custom_blacklist")
        val GAME_FOCUS_DURATION = intPreferencesKey("game_focus_duration_min")
        val GAME_FOCUS_CUSTOM_MIN = intPreferencesKey("game_focus_custom_min")
        val VPN_BYPASS_APPS = stringSetPreferencesKey("vpn_bypass_apps")
        val WG_CONFIG_TEXT = stringPreferencesKey("wg_config_text")
        val WG_PROFILE_NAME = stringPreferencesKey("wg_profile_name")
        val WG_FORCE_FILTER_DNS = booleanPreferencesKey("wg_force_filter_dns")
        val WG_FILTER_DNS_PROVIDER = stringPreferencesKey("wg_filter_dns_provider")
        val WG_KEEP_ALIVE_25S = booleanPreferencesKey("wg_keep_alive_25s")
        val WG_MTU_MODE = stringPreferencesKey("wg_mtu_mode")
        val WG_AUTO_RECONNECT_NET_SWITCH = booleanPreferencesKey("wg_auto_reconnect_net_switch")
        val GAME_PROFILES = stringSetPreferencesKey("game_profiles_v1")
        val NOTIF_SHOW_LIVE_STATS = booleanPreferencesKey("notif_show_live_stats")
        val NOTIF_ALERTS_ENABLED = booleanPreferencesKey("notif_alerts_enabled")
        val NOTIF_DANGEROUS_ALERTS_ENABLED = booleanPreferencesKey("notif_dangerous_alerts_enabled")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val LIQUID_EFFECT_LEVEL = stringPreferencesKey("liquid_effect_level")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val preferencesFlow: Flow<AppPreferences> = context.ldpDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p -> mapPreferences(p) }

    suspend fun getSnapshot(): AppPreferences = preferencesFlow.first()

    private fun mapPreferences(p: Preferences): AppPreferences {
        val mode = p[Keys.VPN_MODE]?.let { n -> VpnMode.entries.firstOrNull { it.name == n } } ?: VpnMode.DNS_FILTER
        val dns = p[Keys.DNS_PROVIDER]?.let { n -> DnsProvider.entries.firstOrNull { it.name == n } } ?: DnsProvider.ADGUARD_FAMILY
        val secondaryDns = p[Keys.SECONDARY_DNS_PROVIDER]?.takeIf { it.isNotBlank() }?.let { n ->
            DnsProvider.entries.firstOrNull { it.name == n }
        }
        val activeCustomId = p[Keys.ACTIVE_CUSTOM_DNS_ID]?.takeIf { it.isNotBlank() }
        val wgDns = p[Keys.WG_FILTER_DNS_PROVIDER]?.let { n -> DnsProvider.entries.firstOrNull { it.name == n } }
            ?.takeIf { it in WG_FILTER_DNS_OPTIONS } ?: DnsProvider.ADGUARD_FAMILY
        val wgMtu = p[Keys.WG_MTU_MODE]?.let { n -> WgMtuMode.entries.firstOrNull { it.name == n } } ?: WgMtuMode.KEEP_CONF
        val durationMin = p[Keys.GAME_FOCUS_DURATION] ?: GameFocusDuration.MIN_60.minutes
        val duration = GameFocusDuration.entries.firstOrNull { it.minutes == durationMin } ?: GameFocusDuration.MIN_60
        val theme = p[Keys.THEME_MODE]?.let { n -> AppThemeMode.entries.firstOrNull { it.name == n } } ?: AppThemeMode.DARK
        val protocol = p[Keys.DNS_PROTOCOL]?.let { n -> DnsProtocol.entries.firstOrNull { it.name == n } }
            ?: if (p[Keys.PREFER_DOH] == false) DnsProtocol.UDP else DnsProtocol.DOH
        val wifiDns = p[Keys.WIFI_DNS_PROVIDER]?.let { n -> DnsProvider.entries.firstOrNull { it.name == n } } ?: DnsProvider.ADGUARD_FAMILY
        val wifiProto = p[Keys.WIFI_DNS_PROTOCOL]?.let { n -> DnsProtocol.entries.firstOrNull { it.name == n } } ?: DnsProtocol.DOH
        val cellDns = p[Keys.CELL_DNS_PROVIDER]?.let { n -> DnsProvider.entries.firstOrNull { it.name == n } } ?: DnsProvider.CLOUDFLARE
        val cellProto = p[Keys.CELL_DNS_PROTOCOL]?.let { n -> DnsProtocol.entries.firstOrNull { it.name == n } } ?: DnsProtocol.DOT
        val logCap = com.example.vpn.DnsQueryLogBuffer.normalizeCapacity(p[Keys.DNS_LOG_CAPACITY] ?: 300)

        return AppPreferences(
            vpnMode = mode,
            dnsProvider = dns,
            secondaryDnsProvider = secondaryDns,
            activeCustomDnsId = activeCustomId,
            dnsRaceEnabled = p[Keys.DNS_RACE] ?: true,
            dnsProtocol = protocol,
            strictFailClosed = p[Keys.STRICT_FAIL_CLOSED] ?: false,
            networkProfileOverrideEnabled = p[Keys.NET_OVERRIDE_ENABLED] ?: false,
            wifiDnsProvider = wifiDns,
            wifiDnsProtocol = wifiProto,
            cellularDnsProvider = cellDns,
            cellularDnsProtocol = cellProto,
            safeSearchEnabled = p[Keys.SAFESEARCH_ENABLED] ?: false,
            antiRebindingEnabled = p[Keys.ANTI_REBINDING_ENABLED] ?: false,
            dnsLogEnabled = p[Keys.DNS_LOG_ENABLED] ?: false,
            dnsLogCapacity = logCap,
            blockIpv6DnsLeak = p[Keys.BLOCK_IPV6_DNS_LEAK] ?: true,
            blockAdsTrackers = p[Keys.BLOCK_ADS] ?: true,
            blockGambling = p[Keys.BLOCK_GAMBLING] ?: true,
            blockAdultNsfw = p[Keys.BLOCK_ADULT] ?: true,
            blockPiracySpam = p[Keys.BLOCK_PIRACY] ?: true,
            blockPhishingMalware = p[Keys.BLOCK_PHISHING] ?: true,
            customWhitelist = p[Keys.CUSTOM_WHITELIST] ?: emptySet(),
            customBlacklist = p[Keys.CUSTOM_BLACKLIST] ?: emptySet(),
            gameFocusDuration = duration,
            customGameFocusMinutes = (p[Keys.GAME_FOCUS_CUSTOM_MIN] ?: 45).coerceIn(5, 360),
            vpnBypassApps = p[Keys.VPN_BYPASS_APPS] ?: emptySet(),
            wireGuardConfigText = p[Keys.WG_CONFIG_TEXT].orEmpty(),
            wireGuardProfileName = p[Keys.WG_PROFILE_NAME].orEmpty(),
            wgForceFilterDns = p[Keys.WG_FORCE_FILTER_DNS] ?: false,
            wgFilterDnsProvider = wgDns,
            wgKeepAlive25s = p[Keys.WG_KEEP_ALIVE_25S] ?: true,
            wgMtuMode = wgMtu,
            wgAutoReconnectOnNetworkSwitch = p[Keys.WG_AUTO_RECONNECT_NET_SWITCH] ?: true,
            gameProfiles = parseGameProfiles(p[Keys.GAME_PROFILES] ?: emptySet()),
            notifShowLiveStats = p[Keys.NOTIF_SHOW_LIVE_STATS] ?: true,
            notifAlertsEnabled = p[Keys.NOTIF_ALERTS_ENABLED] ?: true,
            notifDangerousAlertsEnabled = p[Keys.NOTIF_DANGEROUS_ALERTS_ENABLED] ?: false,
            hapticEnabled = p[Keys.HAPTIC_ENABLED] ?: true,
            liquidEffectLevel = LiquidEffectLevel.fromStored(p[Keys.LIQUID_EFFECT_LEVEL]),
            onboardingDone = p[Keys.ONBOARDING_DONE] ?: false,
            themeMode = theme
        )
    }

    suspend fun applyHighSecurityPreset() {
        context.ldpDataStore.edit { p ->
            p[Keys.VPN_MODE] = VpnMode.DNS_FILTER.name
            p[Keys.DNS_PROVIDER] = DnsProvider.ADGUARD_FAMILY.name
            p[Keys.ACTIVE_CUSTOM_DNS_ID] = ""
            p[Keys.DNS_PROTOCOL] = DnsProtocol.DOH.name
            p[Keys.PREFER_DOH] = true
            p[Keys.BLOCK_IPV6_DNS_LEAK] = true
            p[Keys.BLOCK_ADS] = true
            p[Keys.BLOCK_GAMBLING] = true
            p[Keys.BLOCK_ADULT] = true
            p[Keys.BLOCK_PIRACY] = true
            p[Keys.BLOCK_PHISHING] = true
            p[Keys.SAFESEARCH_ENABLED] = true
            p[Keys.ANTI_REBINDING_ENABLED] = true
        }
    }

    suspend fun applyPreset(preset: QuickPreset) {
        context.ldpDataStore.edit { p ->
            p[Keys.VPN_MODE] = VpnMode.DNS_FILTER.name
            p[Keys.ACTIVE_CUSTOM_DNS_ID] = ""
            when (preset) {
                QuickPreset.DAILY -> {
                    p[Keys.DNS_PROVIDER] = DnsProvider.ADGUARD.name
                    p[Keys.DNS_PROTOCOL] = DnsProtocol.DOH.name
                    p[Keys.PREFER_DOH] = true
                    p[Keys.DNS_RACE] = true
                    p[Keys.BLOCK_IPV6_DNS_LEAK] = true
                    p[Keys.BLOCK_ADS] = true
                    p[Keys.BLOCK_GAMBLING] = true
                    p[Keys.BLOCK_ADULT] = false
                    p[Keys.BLOCK_PIRACY] = true
                    p[Keys.BLOCK_PHISHING] = true
                    p[Keys.SAFESEARCH_ENABLED] = false
                }
                QuickPreset.FAMILY -> {
                    p[Keys.DNS_PROVIDER] = DnsProvider.ADGUARD_FAMILY.name
                    p[Keys.DNS_PROTOCOL] = DnsProtocol.DOH.name
                    p[Keys.PREFER_DOH] = true
                    p[Keys.DNS_RACE] = true
                    p[Keys.BLOCK_IPV6_DNS_LEAK] = true
                    p[Keys.BLOCK_ADS] = true
                    p[Keys.BLOCK_GAMBLING] = true
                    p[Keys.BLOCK_ADULT] = true
                    p[Keys.BLOCK_PIRACY] = true
                    p[Keys.BLOCK_PHISHING] = true
                    p[Keys.SAFESEARCH_ENABLED] = true
                }
                QuickPreset.GAMING -> {
                    p[Keys.DNS_PROVIDER] = DnsProvider.CLOUDFLARE.name
                    p[Keys.DNS_PROTOCOL] = DnsProtocol.UDP.name
                    p[Keys.PREFER_DOH] = false
                    p[Keys.DNS_RACE] = true
                    p[Keys.BLOCK_IPV6_DNS_LEAK] = true
                    p[Keys.BLOCK_ADS] = false
                    p[Keys.BLOCK_GAMBLING] = true
                    p[Keys.BLOCK_ADULT] = false
                    p[Keys.BLOCK_PIRACY] = false
                    p[Keys.BLOCK_PHISHING] = true
                    p[Keys.SAFESEARCH_ENABLED] = false
                }
                QuickPreset.PRIVATE -> {
                    p[Keys.DNS_PROVIDER] = DnsProvider.QUAD9.name
                    p[Keys.DNS_PROTOCOL] = DnsProtocol.DOT.name
                    p[Keys.PREFER_DOH] = false
                    p[Keys.DNS_RACE] = true
                    p[Keys.BLOCK_IPV6_DNS_LEAK] = true
                    p[Keys.BLOCK_ADS] = true
                    p[Keys.BLOCK_GAMBLING] = true
                    p[Keys.BLOCK_ADULT] = true
                    p[Keys.BLOCK_PIRACY] = true
                    p[Keys.BLOCK_PHISHING] = true
                    p[Keys.ANTI_REBINDING_ENABLED] = true
                }
            }
        }
    }

    suspend fun resetCustomRulesOnly() {
        context.ldpDataStore.edit { p ->
            p[Keys.CUSTOM_WHITELIST] = emptySet()
            p[Keys.CUSTOM_BLACKLIST] = emptySet()
        }
    }

    suspend fun resetDnsAndProtocolOnly() {
        context.ldpDataStore.edit { p ->
            p[Keys.DNS_PROVIDER] = DnsProvider.ADGUARD_FAMILY.name
            p[Keys.SECONDARY_DNS_PROVIDER] = ""
            p[Keys.ACTIVE_CUSTOM_DNS_ID] = ""
            p[Keys.DNS_PROTOCOL] = DnsProtocol.DOH.name
            p[Keys.PREFER_DOH] = true
            p[Keys.DNS_RACE] = true
            p[Keys.STRICT_FAIL_CLOSED] = false
            p[Keys.NET_OVERRIDE_ENABLED] = false
            p[Keys.WIFI_DNS_PROVIDER] = DnsProvider.ADGUARD_FAMILY.name
            p[Keys.WIFI_DNS_PROTOCOL] = DnsProtocol.DOH.name
            p[Keys.CELL_DNS_PROVIDER] = DnsProvider.CLOUDFLARE.name
            p[Keys.CELL_DNS_PROTOCOL] = DnsProtocol.DOT.name
        }
    }

    suspend fun resetPresetDefaultsOnly() {
        applyPreset(QuickPreset.DAILY)
    }

    suspend fun setVpnMode(mode: VpnMode) { context.ldpDataStore.edit { it[Keys.VPN_MODE] = mode.name } }
    suspend fun setDnsProvider(provider: DnsProvider) {
        context.ldpDataStore.edit { p ->
            p[Keys.DNS_PROVIDER] = provider.name
            p[Keys.ACTIVE_CUSTOM_DNS_ID] = ""
        }
    }
    suspend fun setSecondaryDnsProvider(provider: DnsProvider?) {
        context.ldpDataStore.edit { it[Keys.SECONDARY_DNS_PROVIDER] = provider?.name.orEmpty() }
    }
    suspend fun setActiveCustomDnsId(id: String?) {
        context.ldpDataStore.edit { it[Keys.ACTIVE_CUSTOM_DNS_ID] = id.orEmpty() }
    }
    suspend fun setDnsRaceEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.DNS_RACE] = enabled } }
    suspend fun setDnsProtocol(protocol: DnsProtocol) {
        context.ldpDataStore.edit { p ->
            p[Keys.DNS_PROTOCOL] = protocol.name
            p[Keys.PREFER_DOH] = (protocol == DnsProtocol.DOH)
        }
    }
    suspend fun setStrictFailClosed(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.STRICT_FAIL_CLOSED] = enabled } }
    suspend fun setNetworkProfileOverrideEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.NET_OVERRIDE_ENABLED] = enabled } }
    suspend fun setWifiDnsProfile(provider: DnsProvider, protocol: DnsProtocol) {
        context.ldpDataStore.edit { p ->
            p[Keys.WIFI_DNS_PROVIDER] = provider.name
            p[Keys.WIFI_DNS_PROTOCOL] = protocol.name
        }
    }
    suspend fun setCellularDnsProfile(provider: DnsProvider, protocol: DnsProtocol) {
        context.ldpDataStore.edit { p ->
            p[Keys.CELL_DNS_PROVIDER] = provider.name
            p[Keys.CELL_DNS_PROTOCOL] = protocol.name
        }
    }
    suspend fun setSafeSearchEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.SAFESEARCH_ENABLED] = enabled } }
    suspend fun setAntiRebindingEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.ANTI_REBINDING_ENABLED] = enabled } }
    suspend fun setDnsLogEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.DNS_LOG_ENABLED] = enabled } }
    suspend fun setDnsLogCapacity(capacity: Int) {
        context.ldpDataStore.edit { it[Keys.DNS_LOG_CAPACITY] = com.example.vpn.DnsQueryLogBuffer.normalizeCapacity(capacity) }
    }
    suspend fun setBlockIpv6DnsLeak(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.BLOCK_IPV6_DNS_LEAK] = enabled } }
    suspend fun setBlockAdsTrackers(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.BLOCK_ADS] = enabled } }
    suspend fun setBlockGambling(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.BLOCK_GAMBLING] = enabled } }
    suspend fun setBlockAdultNsfw(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.BLOCK_ADULT] = enabled } }
    suspend fun setBlockPiracySpam(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.BLOCK_PIRACY] = enabled } }
    suspend fun setBlockPhishingMalware(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.BLOCK_PHISHING] = enabled } }
    suspend fun setOnboardingDone(done: Boolean) { context.ldpDataStore.edit { it[Keys.ONBOARDING_DONE] = done } }

    suspend fun setCustomWhitelist(domains: Set<String>) {
        context.ldpDataStore.edit { it[Keys.CUSTOM_WHITELIST] = domains.take(MAX_CUSTOM_RULES).toSet() }
    }

    suspend fun setCustomBlacklist(domains: Set<String>) {
        context.ldpDataStore.edit { it[Keys.CUSTOM_BLACKLIST] = domains.take(MAX_CUSTOM_RULES).toSet() }
    }

    suspend fun addCustomAllowRule(domain: String, removeFromBlocklist: Boolean = false) {
        context.ldpDataStore.edit { p ->
            val allow = (p[Keys.CUSTOM_WHITELIST] ?: emptySet()).toMutableSet()
            if (allow.size < MAX_CUSTOM_RULES) allow.add(domain)
            p[Keys.CUSTOM_WHITELIST] = allow
            if (removeFromBlocklist) {
                val block = (p[Keys.CUSTOM_BLACKLIST] ?: emptySet()).toMutableSet()
                block.remove(domain)
                p[Keys.CUSTOM_BLACKLIST] = block
            }
        }
    }

    suspend fun addBulkCustomAllowRules(domains: Collection<String>) {
        context.ldpDataStore.edit { p ->
            val allow = (p[Keys.CUSTOM_WHITELIST] ?: emptySet()).toMutableSet()
            for (d in domains) {
                if (allow.size >= MAX_CUSTOM_RULES) break
                allow.add(d)
            }
            p[Keys.CUSTOM_WHITELIST] = allow
        }
    }

    suspend fun removeCustomAllowRule(domain: String) {
        context.ldpDataStore.edit { p ->
            val allow = (p[Keys.CUSTOM_WHITELIST] ?: emptySet()).toMutableSet()
            allow.remove(domain)
            p[Keys.CUSTOM_WHITELIST] = allow
        }
    }

    suspend fun addCustomBlockRule(domain: String, removeFromAllowlist: Boolean = false) {
        context.ldpDataStore.edit { p ->
            val block = (p[Keys.CUSTOM_BLACKLIST] ?: emptySet()).toMutableSet()
            if (block.size < MAX_CUSTOM_RULES) block.add(domain)
            p[Keys.CUSTOM_BLACKLIST] = block
            if (removeFromAllowlist) {
                val allow = (p[Keys.CUSTOM_WHITELIST] ?: emptySet()).toMutableSet()
                allow.remove(domain)
                p[Keys.CUSTOM_WHITELIST] = allow
            }
        }
    }

    suspend fun addBulkCustomBlockRules(domains: Collection<String>) {
        context.ldpDataStore.edit { p ->
            val block = (p[Keys.CUSTOM_BLACKLIST] ?: emptySet()).toMutableSet()
            for (d in domains) {
                if (block.size >= MAX_CUSTOM_RULES) break
                block.add(d)
            }
            p[Keys.CUSTOM_BLACKLIST] = block
        }
    }

    suspend fun removeCustomBlockRule(domain: String) {
        context.ldpDataStore.edit { p ->
            val block = (p[Keys.CUSTOM_BLACKLIST] ?: emptySet()).toMutableSet()
            block.remove(domain)
            p[Keys.CUSTOM_BLACKLIST] = block
        }
    }

    suspend fun setGameFocusDuration(duration: GameFocusDuration) {
        context.ldpDataStore.edit { it[Keys.GAME_FOCUS_DURATION] = duration.minutes }
    }

    suspend fun setCustomGameFocusMinutes(minutes: Int) {
        context.ldpDataStore.edit { p ->
            p[Keys.GAME_FOCUS_CUSTOM_MIN] = minutes.coerceIn(5, 360)
            p[Keys.GAME_FOCUS_DURATION] = GameFocusDuration.CUSTOM.minutes
        }
    }

    suspend fun toggleVpnBypassApp(pkg: String) {
        context.ldpDataStore.edit { p ->
            val current = p[Keys.VPN_BYPASS_APPS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(pkg)) current.remove(pkg)
            p[Keys.VPN_BYPASS_APPS] = current
        }
    }

    suspend fun clearVpnBypassApps() { context.ldpDataStore.edit { it[Keys.VPN_BYPASS_APPS] = emptySet() } }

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

    suspend fun setWgForceFilterDns(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.WG_FORCE_FILTER_DNS] = enabled } }
    suspend fun setWgFilterDnsProvider(provider: DnsProvider) {
        val safe = if (provider in WG_FILTER_DNS_OPTIONS) provider else DnsProvider.ADGUARD_FAMILY
        context.ldpDataStore.edit { it[Keys.WG_FILTER_DNS_PROVIDER] = safe.name }
    }
    suspend fun setWgKeepAlive25s(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.WG_KEEP_ALIVE_25S] = enabled } }
    suspend fun setWgMtuMode(mode: WgMtuMode) { context.ldpDataStore.edit { it[Keys.WG_MTU_MODE] = mode.name } }
    suspend fun setWgAutoReconnectOnNetworkSwitch(enabled: Boolean) {
        context.ldpDataStore.edit { it[Keys.WG_AUTO_RECONNECT_NET_SWITCH] = enabled }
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

    suspend fun setNotifShowLiveStats(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.NOTIF_SHOW_LIVE_STATS] = enabled } }
    suspend fun setNotifAlertsEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.NOTIF_ALERTS_ENABLED] = enabled } }
    suspend fun setNotifDangerousAlertsEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.NOTIF_DANGEROUS_ALERTS_ENABLED] = enabled } }
    suspend fun setHapticEnabled(enabled: Boolean) { context.ldpDataStore.edit { it[Keys.HAPTIC_ENABLED] = enabled } }
    suspend fun setLiquidEffectLevel(level: LiquidEffectLevel) { context.ldpDataStore.edit { it[Keys.LIQUID_EFFECT_LEVEL] = level.name } }
    suspend fun setThemeMode(mode: AppThemeMode) { context.ldpDataStore.edit { it[Keys.THEME_MODE] = mode.name } }

    suspend fun applyBackup(
        payload: com.example.data.backup.BackupPayload,
        isInstalled: (String) -> Boolean
    ) {
        val installedBypass = payload.vpnBypassApps.filter { isInstalled(it) }.toSet()
        val installedGames = payload.gameProfiles.filter { isInstalled(it.packageName) }
        context.ldpDataStore.edit { p ->
            p[Keys.DNS_PROVIDER] = payload.dnsProvider.name
            p[Keys.SECONDARY_DNS_PROVIDER] = payload.secondaryDnsProvider?.name.orEmpty()
            p[Keys.ACTIVE_CUSTOM_DNS_ID] = payload.activeCustomDnsId.orEmpty()
            p[Keys.DNS_PROTOCOL] = payload.dnsProtocol.name
            p[Keys.PREFER_DOH] = (payload.dnsProtocol == DnsProtocol.DOH)
            p[Keys.DNS_RACE] = payload.dnsRaceEnabled
            p[Keys.STRICT_FAIL_CLOSED] = payload.strictFailClosed
            p[Keys.NET_OVERRIDE_ENABLED] = payload.networkProfileOverrideEnabled
            p[Keys.WIFI_DNS_PROVIDER] = payload.wifiDnsProvider.name
            p[Keys.WIFI_DNS_PROTOCOL] = payload.wifiDnsProtocol.name
            p[Keys.CELL_DNS_PROVIDER] = payload.cellularDnsProvider.name
            p[Keys.CELL_DNS_PROTOCOL] = payload.cellularDnsProtocol.name
            p[Keys.SAFESEARCH_ENABLED] = payload.safeSearchEnabled
            p[Keys.ANTI_REBINDING_ENABLED] = payload.antiRebindingEnabled
            p[Keys.BLOCK_IPV6_DNS_LEAK] = payload.blockIpv6DnsLeak
            p[Keys.BLOCK_ADS] = payload.blockAdsTrackers
            p[Keys.BLOCK_GAMBLING] = payload.blockGambling
            p[Keys.BLOCK_ADULT] = payload.blockAdultNsfw
            p[Keys.BLOCK_PIRACY] = payload.blockPiracySpam
            p[Keys.BLOCK_PHISHING] = payload.blockPhishingMalware
            p[Keys.CUSTOM_WHITELIST] = payload.customWhitelist.take(MAX_CUSTOM_RULES).toSet()
            p[Keys.CUSTOM_BLACKLIST] = payload.customBlacklist.take(MAX_CUSTOM_RULES).toSet()
            p[Keys.VPN_BYPASS_APPS] = installedBypass
            p[Keys.GAME_PROFILES] = encodeGameProfiles(installedGames)
            p[Keys.GAME_FOCUS_DURATION] = payload.gameFocusDuration.minutes
            p[Keys.WG_FORCE_FILTER_DNS] = payload.wgForceFilterDns
            val safeWgDns = if (payload.wgFilterDnsProvider in WG_FILTER_DNS_OPTIONS) {
                payload.wgFilterDnsProvider
            } else DnsProvider.ADGUARD_FAMILY
            p[Keys.WG_FILTER_DNS_PROVIDER] = safeWgDns.name
            p[Keys.WG_KEEP_ALIVE_25S] = payload.wgKeepAlive25s
            p[Keys.WG_MTU_MODE] = payload.wgMtuMode.name
            p[Keys.NOTIF_SHOW_LIVE_STATS] = payload.notifShowLiveStats
            p[Keys.NOTIF_ALERTS_ENABLED] = payload.notifAlertsEnabled
            p[Keys.NOTIF_DANGEROUS_ALERTS_ENABLED] = payload.notifDangerousAlertsEnabled
        }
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

        fun matchingPreset(prefs: AppPreferences): QuickPreset? {
            return when {
                prefs.dnsProvider == DnsProvider.ADGUARD &&
                    prefs.dnsProtocol == DnsProtocol.DOH &&
                    prefs.blockAdsTrackers &&
                    prefs.blockGambling &&
                    !prefs.blockAdultNsfw &&
                    prefs.blockPiracySpam &&
                    prefs.blockPhishingMalware -> QuickPreset.DAILY
                prefs.dnsProvider == DnsProvider.ADGUARD_FAMILY &&
                    prefs.dnsProtocol == DnsProtocol.DOH &&
                    prefs.blockAdsTrackers &&
                    prefs.blockGambling &&
                    prefs.blockAdultNsfw &&
                    prefs.blockPiracySpam &&
                    prefs.blockPhishingMalware -> QuickPreset.FAMILY
                prefs.dnsProvider == DnsProvider.CLOUDFLARE &&
                    prefs.dnsProtocol == DnsProtocol.UDP &&
                    !prefs.blockAdsTrackers &&
                    prefs.blockGambling &&
                    !prefs.blockAdultNsfw &&
                    !prefs.blockPiracySpam &&
                    prefs.blockPhishingMalware -> QuickPreset.GAMING
                prefs.dnsProvider == DnsProvider.QUAD9 &&
                    prefs.dnsProtocol == DnsProtocol.DOT &&
                    prefs.blockAdsTrackers &&
                    prefs.blockGambling &&
                    prefs.blockAdultNsfw &&
                    prefs.blockPiracySpam &&
                    prefs.blockPhishingMalware -> QuickPreset.PRIVATE
                else -> null
            }
        }

        fun parseGameProfiles(rawSet: Set<String>): List<GameProfile> {
            return rawSet.mapNotNull { entry ->
                val parts = entry.split('|', limit = 5)
                if (parts.size < 3) return@mapNotNull null
                val pkg = parts[0].trim()
                val rawMode = parts[1].trim()
                val mode = when (rawMode) {
                    "WIREGUARD_GAME_ONLY" -> GameLaunchMode.WIREGUARD
                    else -> GameLaunchMode.entries.firstOrNull { it.name == rawMode } ?: GameLaunchMode.SAFE_OFF
                }
                val wgId: String?
                val dur: GameFocusDuration
                val label: String
                when (parts.size) {
                    5 -> {
                        wgId = parts[2].trim().takeIf { it.isNotBlank() }
                        dur = GameFocusDuration.entries.firstOrNull { it.minutes == parts[3].trim().toIntOrNull() }
                            ?: GameFocusDuration.MIN_60
                        label = parts[4].trim().ifBlank { pkg }
                    }
                    4 -> {
                        wgId = parts[2].trim().takeIf { it.isNotBlank() }
                        dur = GameFocusDuration.MIN_60
                        label = parts[3].trim().ifBlank { pkg }
                    }
                    else -> {
                        wgId = null
                        dur = GameFocusDuration.MIN_60
                        label = parts[2].trim().ifBlank { pkg }
                    }
                }
                if (pkg.isBlank()) null else GameProfile(pkg, label, mode, wgId, dur)
            }.sortedBy { it.label.lowercase() }
        }

        fun encodeGameProfiles(profiles: List<GameProfile>): Set<String> {
            return profiles.map { p ->
                val safeLabel = p.label.replace('|', ' ').trim().ifBlank { p.packageName }
                val safeWgId = p.wgProfileId.orEmpty().replace('|', ' ').trim()
                "${p.packageName}|${p.launchMode.name}|$safeWgId|${p.defaultDuration.minutes}|$safeLabel"
            }.toSet()
        }
    }
}
