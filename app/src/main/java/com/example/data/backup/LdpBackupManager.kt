package com.example.data.backup

import com.example.data.preferences.AppPreferences
import com.example.data.preferences.CustomDnsEntry
import com.example.data.preferences.CustomDnsStore
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.WgMtuMode
import com.example.data.preferences.WireGuardProfile
import com.example.vpn.BlocklistSource
import com.example.vpn.DomainFilterEngine
import com.example.vpn.FocusSchedule
import com.example.vpn.FocusScheduleStore
import com.example.vpn.WireGuardConfigParser
import org.json.JSONArray
import org.json.JSONObject

data class WgProfileMetadata(
    val id: String,
    val name: String,
    val regionTag: String,
    val endpoint: String,
    val updatedAtMs: Long
)

data class BackupPayload(
    val schemaVersion: Int,
    val dnsProvider: DnsProvider,
    val secondaryDnsProvider: DnsProvider? = null,
    val activeCustomDnsId: String? = null,
    val dnsProtocol: DnsProtocol,
    val dnsRaceEnabled: Boolean,
    val strictFailClosed: Boolean = false,
    val networkProfileOverrideEnabled: Boolean = false,
    val wifiDnsProvider: DnsProvider = DnsProvider.ADGUARD_FAMILY,
    val wifiDnsProtocol: DnsProtocol = DnsProtocol.DOH,
    val cellularDnsProvider: DnsProvider = DnsProvider.CLOUDFLARE,
    val cellularDnsProtocol: DnsProtocol = DnsProtocol.DOT,
    val safeSearchEnabled: Boolean = false,
    val antiRebindingEnabled: Boolean = false,
    val blockIpv6DnsLeak: Boolean,
    val blockAdsTrackers: Boolean,
    val blockGambling: Boolean,
    val blockAdultNsfw: Boolean,
    val blockPiracySpam: Boolean,
    val blockPhishingMalware: Boolean,
    val customWhitelist: Set<String>,
    val customBlacklist: Set<String>,
    val vpnBypassApps: Set<String>,
    val gameProfiles: List<GameProfile>,
    val gameFocusDuration: GameFocusDuration,
    val wgForceFilterDns: Boolean,
    val wgFilterDnsProvider: DnsProvider,
    val wgKeepAlive25s: Boolean,
    val wgMtuMode: WgMtuMode,
    val notifShowLiveStats: Boolean,
    val notifAlertsEnabled: Boolean,
    val notifDangerousAlertsEnabled: Boolean,
    val wgMetadataOnly: List<WgProfileMetadata>,
    val customDnsEntries: List<CustomDnsEntry> = emptyList(),
    val blocklistSources: List<BlocklistSource> = emptyList(),
    val focusSchedules: List<FocusSchedule> = emptyList()
)

data class BackupImportPreview(
    val payload: BackupPayload,
    val summaryVi: String
)

/**
 * SAF-friendly JSON backup exporter/importer (schemaVersion = 2, backward compatible with v1).
 * STRICT SECURITY RULE: WireGuard PrivateKey, PresharedKey, raw .conf contents, and PIN hash
 * are NEVER exported.
 */
object LdpBackupManager {

    const val SCHEMA_VERSION = 2
    const val MAX_BACKUP_CHARS = 2 * 1024 * 1024

    fun exportToJson(
        prefs: AppPreferences,
        wgProfiles: List<WireGuardProfile>,
        customDnsEntries: List<CustomDnsEntry> = emptyList(),
        blocklistSources: List<BlocklistSource> = emptyList(),
        focusSchedules: List<FocusSchedule> = emptyList()
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("app", "LDP VPN")
        root.put("exportedAtMs", System.currentTimeMillis())

        root.put("dnsProvider", prefs.dnsProvider.name)
        root.put("secondaryDnsProvider", prefs.secondaryDnsProvider?.name.orEmpty())
        root.put("activeCustomDnsId", prefs.activeCustomDnsId.orEmpty())
        root.put("dnsProtocol", prefs.dnsProtocol.name)
        root.put("dnsRaceEnabled", prefs.dnsRaceEnabled)
        root.put("strictFailClosed", prefs.strictFailClosed)
        root.put("networkProfileOverrideEnabled", prefs.networkProfileOverrideEnabled)
        root.put("wifiDnsProvider", prefs.wifiDnsProvider.name)
        root.put("wifiDnsProtocol", prefs.wifiDnsProtocol.name)
        root.put("cellularDnsProvider", prefs.cellularDnsProvider.name)
        root.put("cellularDnsProtocol", prefs.cellularDnsProtocol.name)
        root.put("safeSearchEnabled", prefs.safeSearchEnabled)
        root.put("antiRebindingEnabled", prefs.antiRebindingEnabled)
        root.put("blockIpv6DnsLeak", prefs.blockIpv6DnsLeak)

        root.put(
            "filters",
            JSONObject()
                .put("ads", prefs.blockAdsTrackers)
                .put("gambling", prefs.blockGambling)
                .put("adult", prefs.blockAdultNsfw)
                .put("piracy", prefs.blockPiracySpam)
                .put("phishing", prefs.blockPhishingMalware)
        )

        root.put("customAllowlist", JSONArray(prefs.customWhitelist.sorted()))
        root.put("customBlocklist", JSONArray(prefs.customBlacklist.sorted()))
        root.put("bypassApps", JSONArray(prefs.vpnBypassApps.sorted()))
        root.put("gameFocusDurationMin", prefs.gameFocusDuration.minutes)

        val gamesArr = JSONArray()
        for (g in prefs.gameProfiles) {
            gamesArr.put(
                JSONObject()
                    .put("packageName", g.packageName)
                    .put("label", g.label)
                    .put("launchMode", g.launchMode.name)
                    .put("wgProfileId", g.wgProfileId.orEmpty())
                    .put("defaultDurationMin", g.defaultDuration.minutes)
            )
        }
        root.put("gameProfiles", gamesArr)

        root.put(
            "wgOptions",
            JSONObject()
                .put("forceFilterDns", prefs.wgForceFilterDns)
                .put("filterDnsProvider", prefs.wgFilterDnsProvider.name)
                .put("keepAlive25s", prefs.wgKeepAlive25s)
                .put("mtuMode", prefs.wgMtuMode.name)
        )

        root.put(
            "notifications",
            JSONObject()
                .put("showLiveStats", prefs.notifShowLiveStats)
                .put("alertsEnabled", prefs.notifAlertsEnabled)
                .put("dangerousAlertsEnabled", prefs.notifDangerousAlertsEnabled)
        )

        root.put("customDnsEntries", JSONArray(CustomDnsStore.encodeJson(customDnsEntries)))

        val blArr = JSONArray()
        for (b in blocklistSources) {
            if (!b.url.startsWith("https://")) continue
            blArr.put(
                JSONObject()
                    .put("id", b.id)
                    .put("name", b.name)
                    .put("url", b.url)
                    .put("enabled", b.enabled)
            )
        }
        root.put("blocklistSources", blArr)
        root.put("focusSchedules", JSONArray(FocusScheduleStore.encodeJson(focusSchedules)))

        // Metadata ONLY — strictly strips PrivateKey, PresharedKey, raw configText, and PIN hash!
        val metaArr = JSONArray()
        for (p in wgProfiles) {
            val summary = WireGuardConfigParser.extractSafeSummary(p.configText)
            metaArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("regionTag", p.regionTag)
                    .put("endpoint", summary?.endpoint.orEmpty())
                    .put("updatedAtMs", p.updatedAtMs)
            )
        }
        root.put("wireGuardProfilesMeta", metaArr)
        return root.toString(2)
    }

    fun parseAndPreview(rawJson: String): Result<BackupImportPreview> {
        return try {
            val trimmed = rawJson.removePrefix("\uFEFF").trim()
            if (trimmed.isEmpty()) {
                return Result.failure(IllegalArgumentException("Tệp sao lưu trống."))
            }
            if (trimmed.length > MAX_BACKUP_CHARS) {
                return Result.failure(IllegalArgumentException("Tệp sao lưu vượt quá giới hạn 2 MB."))
            }
            val root = JSONObject(trimmed)
            val version = root.optInt("schemaVersion", 1)
            if (version !in 1..SCHEMA_VERSION) {
                return Result.failure(
                    IllegalArgumentException("Phiên bản sao lưu không được hỗ trợ (schemaVersion=$version).")
                )
            }
            if (!root.has("filters") || !root.has("dnsProvider")) {
                return Result.failure(IllegalArgumentException("Tệp JSON thiếu cấu trúc sao lưu LDP VPN bắt buộc."))
            }

            val dnsProvider = root.optString("dnsProvider").let { name ->
                DnsProvider.entries.firstOrNull { it.name == name }
                    ?: return Result.failure(IllegalArgumentException("Nhà cung cấp DNS không hợp lệ: $name"))
            }
            val secondaryDns = root.optString("secondaryDnsProvider").takeIf { it.isNotBlank() }?.let { n ->
                DnsProvider.entries.firstOrNull { it.name == n }
            }
            val activeCustomId = root.optString("activeCustomDnsId").takeIf { it.isNotBlank() }
            val dnsProtocol = root.optString("dnsProtocol").let { n ->
                DnsProtocol.entries.firstOrNull { it.name == n } ?: DnsProtocol.DOH
            }
            val wifiDns = root.optString("wifiDnsProvider").let { n ->
                DnsProvider.entries.firstOrNull { it.name == n } ?: DnsProvider.ADGUARD_FAMILY
            }
            val wifiProto = root.optString("wifiDnsProtocol").let { n ->
                DnsProtocol.entries.firstOrNull { it.name == n } ?: DnsProtocol.DOH
            }
            val cellDns = root.optString("cellularDnsProvider").let { n ->
                DnsProvider.entries.firstOrNull { it.name == n } ?: DnsProvider.CLOUDFLARE
            }
            val cellProto = root.optString("cellularDnsProtocol").let { n ->
                DnsProtocol.entries.firstOrNull { it.name == n } ?: DnsProtocol.DOT
            }

            val filters = root.getJSONObject("filters")
            val allow = readDomainArray(root.optJSONArray("customAllowlist"))
            val block = readDomainArray(root.optJSONArray("customBlocklist"))
            val bypass = readStringArray(root.optJSONArray("bypassApps"))

            val durMin = root.optInt("gameFocusDurationMin", GameFocusDuration.MIN_60.minutes)
            val duration = GameFocusDuration.entries.firstOrNull { it.minutes == durMin } ?: GameFocusDuration.MIN_60

            val gamesArr = root.optJSONArray("gameProfiles") ?: JSONArray()
            val games = buildList {
                for (i in 0 until gamesArr.length()) {
                    val obj = gamesArr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("packageName").trim()
                    if (pkg.isBlank()) continue
                    val label = obj.optString("label").trim().ifBlank { pkg }
                    val mode = GameLaunchMode.entries.firstOrNull { it.name == obj.optString("launchMode") }
                        ?: GameLaunchMode.SAFE_OFF
                    val wgId = obj.optString("wgProfileId").trim().takeIf { it.isNotBlank() }
                    val gDur = GameFocusDuration.entries.firstOrNull {
                        it.minutes == obj.optInt("defaultDurationMin", GameFocusDuration.MIN_60.minutes)
                    } ?: GameFocusDuration.MIN_60
                    add(GameProfile(pkg, label, mode, wgId, gDur))
                }
            }

            val wgOpts = root.optJSONObject("wgOptions")
            val notifOpts = root.optJSONObject("notifications")
            val metaArr = root.optJSONArray("wireGuardProfilesMeta") ?: JSONArray()
            val metas = buildList {
                for (i in 0 until metaArr.length()) {
                    val obj = metaArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    if (id.isBlank() || name.isBlank()) continue
                    add(
                        WgProfileMetadata(
                            id = id,
                            name = name,
                            regionTag = obj.optString("regionTag").trim(),
                            endpoint = obj.optString("endpoint").trim(),
                            updatedAtMs = obj.optLong("updatedAtMs", 0L)
                        )
                    )
                }
            }

            val customDnsList = CustomDnsStore.decodeJson(root.optJSONArray("customDnsEntries")?.toString())
            val blSources = buildList {
                val arr = root.optJSONArray("blocklistSources") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("url").trim()
                    if (!url.startsWith("https://")) continue
                    add(
                        BlocklistSource(
                            id = o.optString("id").ifBlank { "imp_$i" },
                            name = o.optString("name").ifBlank { "Nguồn lọc" },
                            url = url,
                            enabled = o.optBoolean("enabled", true)
                        )
                    )
                }
            }
            val schedules = FocusScheduleStore.decodeJson(root.optJSONArray("focusSchedules")?.toString())

            val payload = BackupPayload(
                schemaVersion = version,
                dnsProvider = dnsProvider,
                secondaryDnsProvider = secondaryDns,
                activeCustomDnsId = activeCustomId,
                dnsProtocol = dnsProtocol,
                dnsRaceEnabled = root.optBoolean("dnsRaceEnabled", true),
                strictFailClosed = root.optBoolean("strictFailClosed", false),
                networkProfileOverrideEnabled = root.optBoolean("networkProfileOverrideEnabled", false),
                wifiDnsProvider = wifiDns,
                wifiDnsProtocol = wifiProto,
                cellularDnsProvider = cellDns,
                cellularDnsProtocol = cellProto,
                safeSearchEnabled = root.optBoolean("safeSearchEnabled", false),
                antiRebindingEnabled = root.optBoolean("antiRebindingEnabled", false),
                blockIpv6DnsLeak = root.optBoolean("blockIpv6DnsLeak", true),
                blockAdsTrackers = filters.optBoolean("ads", true),
                blockGambling = filters.optBoolean("gambling", true),
                blockAdultNsfw = filters.optBoolean("adult", true),
                blockPiracySpam = filters.optBoolean("piracy", true),
                blockPhishingMalware = filters.optBoolean("phishing", true),
                customWhitelist = allow,
                customBlacklist = block,
                vpnBypassApps = bypass,
                gameProfiles = games,
                gameFocusDuration = duration,
                wgForceFilterDns = wgOpts?.optBoolean("forceFilterDns", false) ?: false,
                wgFilterDnsProvider = wgOpts?.optString("filterDnsProvider")?.let { n ->
                    DnsProvider.entries.firstOrNull { it.name == n }
                } ?: DnsProvider.ADGUARD_FAMILY,
                wgKeepAlive25s = wgOpts?.optBoolean("keepAlive25s", true) ?: true,
                wgMtuMode = wgOpts?.optString("mtuMode")?.let { n ->
                    WgMtuMode.entries.firstOrNull { it.name == n }
                } ?: WgMtuMode.KEEP_CONF,
                notifShowLiveStats = notifOpts?.optBoolean("showLiveStats", true) ?: true,
                notifAlertsEnabled = notifOpts?.optBoolean("alertsEnabled", true) ?: true,
                notifDangerousAlertsEnabled = notifOpts?.optBoolean("dangerousAlertsEnabled", false) ?: false,
                wgMetadataOnly = metas,
                customDnsEntries = customDnsList,
                blocklistSources = blSources,
                focusSchedules = schedules
            )

            val summary = buildString {
                append("• Phiên bản sao lưu: v${payload.schemaVersion}\n")
                append("• DNS: ${payload.dnsProvider.label} (${payload.dnsProtocol.shortLabel})\n")
                if (payload.customDnsEntries.isNotEmpty()) append("• DNS riêng: ${payload.customDnsEntries.size} máy chủ\n")
                if (payload.blocklistSources.isNotEmpty()) append("• Blocklist động: ${payload.blocklistSources.size} nguồn HTTPS\n")
                if (payload.focusSchedules.isNotEmpty()) append("• Khung giờ tập trung: ${payload.focusSchedules.size} lịch\n")
                append("• Quy tắc riêng: ${payload.customWhitelist.size} cho phép, ${payload.customBlacklist.size} chặn\n")
                append("• Ứng dụng bỏ qua: ${payload.vpnBypassApps.size} app (tự bỏ qua app chưa cài)\n")
                append("• Hồ sơ Game: ${payload.gameProfiles.size} game\n")
                append("• Không chứa PrivateKey, PresharedKey hay hash PIN")
            }
            Result.success(BackupImportPreview(payload, summary))
        } catch (t: Throwable) {
            Result.failure(IllegalArgumentException("Không thể đọc tệp sao lưu JSON: ${t.message ?: "Sai định dạng"}"))
        }
    }

    private fun readDomainArray(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            DomainFilterEngine.normalizeDomain(arr.optString(i))?.let { out.add(it) }
        }
        return out
    }

    private fun readStringArray(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }
}
