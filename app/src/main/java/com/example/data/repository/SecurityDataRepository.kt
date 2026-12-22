package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.data.local.AegisDatabase
import com.example.data.local.DailyBlockStatEntity
import com.example.data.local.DefaultSecuritySeed
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.RulePackCodec
import com.example.data.local.SplitTunnelAppEntity
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameSessionSummary
import com.example.data.preferences.PerGameProfile
import com.example.data.preferences.PublicWifiProtectionMode
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.UserSecurityPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isSelectedForSplit: Boolean,
    val blockedTrackerCount: Int = 0,
    val isGame: Boolean = false
)

class SecurityDataRepository(
    private val context: Context,
    database: AegisDatabase,
    private val prefsRepo: UserPreferencesRepository
) {
    private val serverDao = database.vpnServerDao()
    private val ruleDao = database.filterRuleDao()
    private val threatLogDao = database.threatLogDao()
    private val splitTunnelDao = database.splitTunnelDao()
    private val dailyBlockStatDao = database.dailyBlockStatDao()
    private val seedMutex = Mutex()
    private val logWriteCounter = AtomicInteger(0)

    val serverProfilesFlow: Flow<List<VpnServerProfile>> = serverDao.observeProfiles()
    val filterRulesFlow: Flow<List<FilterRuleEntity>> = ruleDao.observeRules()
    val threatLogsFlow: Flow<List<ThreatLogEntity>> = threatLogDao.observeRecentLogs()
    val blockedCountFlow: Flow<Int> = dailyBlockStatDao.observeTotalBlockedLifetime()
    val savedBytesLifetimeFlow: Flow<Long> = dailyBlockStatDao.observeTotalSavedBytesLifetime()
    val dailyStats7DaysFlow: Flow<List<DailyBlockStatEntity>> =
        dailyBlockStatDao.observeRecentDailyStats(days = 14).map { rows ->
            buildSevenDayBuckets(rows)
        }
    val splitAppsFlow: Flow<List<SplitTunnelAppEntity>> = splitTunnelDao.observeSplitApps()
    val preferencesFlow: Flow<UserSecurityPreferences> = prefsRepo.preferencesFlow

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        seedMutex.withLock {
            try {
                serverDao.deleteLegacySimulatedProfiles()
                serverDao.updateDefaultLocalProfileName("LDP Local Privacy Shield")
                if (serverDao.countProfiles() == 0) {
                    serverDao.insertAll(DefaultSecuritySeed.defaultProfiles())
                } else if (serverDao.getSelectedProfile() == null) {
                    serverDao.observeProfiles().first().firstOrNull()?.let {
                        serverDao.markSelected(it.id)
                    }
                }
                val prefs = prefsRepo.preferencesFlow.first()
                val currentFilterVersion = 4
                if (ruleDao.countRules() == 0) {
                    ruleDao.insertAll(DefaultSecuritySeed.defaultFilterRules())
                    prefsRepo.setFilterSeedVersion(currentFilterVersion)
                } else if (prefs.filterSeedVersion < currentFilterVersion) {
                    ruleDao.deleteDomainByCategory("graph.facebook.com", RuleCategory.TRACKER.name)
                    ruleDao.updateCategoryForDomains(
                        listOf(
                            "pixel.facebook.com",
                            "an.facebook.com",
                            "ads.tiktok.com",
                            "analytics.tiktok.com",
                            "log-va.tiktokv.com",
                            "analytics-sg.tiktokv.com"
                        ),
                        RuleCategory.SOCIAL_TRACKER.name
                    )
                    val existingDomains = ruleDao.observeRules().first()
                        .map { it.domain.lowercase() }
                        .toSet()
                    val missingRules = DefaultSecuritySeed.defaultFilterRules().filter {
                        !existingDomains.contains(it.domain.lowercase())
                    }
                    if (missingRules.isNotEmpty()) {
                        ruleDao.insertAll(missingRules)
                    }
                    prefsRepo.setFilterSeedVersion(currentFilterVersion)
                }
                val currentSplitSeedVersion = 1
                if (prefs.splitTunnelSeedVersion < currentSplitSeedVersion) {
                    val existingSplitPkgs = splitTunnelDao.getAllSplitApps()
                        .map { it.packageName }
                        .toHashSet()
                    for (pkg in DEFAULT_BYPASS_COMM_PACKAGES) {
                        if (!existingSplitPkgs.contains(pkg)) {
                            splitTunnelDao.upsert(SplitTunnelAppEntity(packageName = pkg, isBypassed = true))
                        }
                    }
                    prefsRepo.setSplitTunnelSeedVersion(currentSplitSeedVersion)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep app resilient if initial storage seed encounters a transient lock
            }
        }
    }

    suspend fun selectServer(id: Long) = withContext(Dispatchers.IO) {
        serverDao.selectProfile(id)
    }

    suspend fun getSelectedServer(): VpnServerProfile? = withContext(Dispatchers.IO) {
        serverDao.getSelectedProfile()
    }

    suspend fun addCustomServer(profile: VpnServerProfile): Long = withContext(Dispatchers.IO) {
        val insertedId = serverDao.insert(profile.copy(isCustom = true))
        if (profile.isSelected) {
            serverDao.selectProfile(insertedId)
        }
        insertedId
    }

    suspend fun deleteCustomServer(id: Long) = withContext(Dispatchers.IO) {
        serverDao.deleteCustomProfile(id)
        if (serverDao.getSelectedProfile() == null) {
            serverDao.observeProfiles().first().firstOrNull()?.let { first ->
                serverDao.markSelected(first.id)
            }
        }
    }

    suspend fun updateServerLatency(id: Long, latencyMs: Int) = withContext(Dispatchers.IO) {
        serverDao.updateLatency(id, latencyMs)
    }

    suspend fun updateServerCredentials(id: Long, username: String, password: String) = withContext(Dispatchers.IO) {
        serverDao.updateCredentials(id, username, password)
    }

    suspend fun updateCustomServerProfile(id: Long, name: String, host: String, port: Int) = withContext(Dispatchers.IO) {
        serverDao.updateCustomProfile(id, name.trim(), host.trim(), port.coerceIn(1, 65535))
    }

    suspend fun addCustomRule(domain: String, category: RuleCategory) = withContext(Dispatchers.IO) {
        val normalized = domain.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
        if (normalized.isNotEmpty()) {
            ruleDao.insert(
                FilterRuleEntity(
                    domain = normalized,
                    category = category.name,
                    isEnabled = true
                )
            )
        }
    }

    suspend fun setRuleEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        ruleDao.setRuleEnabled(id, enabled)
    }

    suspend fun deleteRule(id: Long) = withContext(Dispatchers.IO) {
        ruleDao.deleteRule(id)
    }

    suspend fun getEnabledRules(): List<FilterRuleEntity> = withContext(Dispatchers.IO) {
        ruleDao.getEnabledRules()
    }

    suspend fun recordThreatLog(
        domain: String,
        category: RuleCategory,
        actionTaken: String,
        appPackageName: String = "",
        appLabel: String = ""
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        threatLogDao.insert(
            ThreatLogEntity(
                domain = domain,
                category = category.name,
                actionTaken = actionTaken,
                timestamp = now,
                appPackageName = appPackageName,
                appLabel = appLabel
            )
        )
        if (actionTaken == "BLOCKED") {
            val dateKey = formatDateKey(now)
            val (adDelta, trackerDelta, malwareDelta, savedBytes) = when (category) {
                RuleCategory.AD, RuleCategory.SOCIAL_TRACKER, RuleCategory.CUSTOM_BLOCK ->
                    QuadStats(1, 0, 0, 38_000L)
                RuleCategory.TRACKER ->
                    QuadStats(0, 1, 0, 24_000L)
                RuleCategory.MALWARE, RuleCategory.GAMBLING ->
                    QuadStats(0, 0, 1, 45_000L)
                RuleCategory.ALLOWLIST ->
                    QuadStats(0, 0, 0, 0L)
            }
            if (adDelta + trackerDelta + malwareDelta > 0) {
                dailyBlockStatDao.incrementDay(
                    dateKey = dateKey,
                    adsDelta = adDelta,
                    trackersDelta = trackerDelta,
                    malwareDelta = malwareDelta,
                    savedBytesDelta = savedBytes
                )
            }
        }
        if (logWriteCounter.incrementAndGet() % 20 == 0) {
            runCatching { threatLogDao.pruneOldLogs(keepCount = 100) }
        }
    }

    suspend fun clearThreatLogs() = withContext(Dispatchers.IO) {
        threatLogDao.clearAll()
    }

    suspend fun exportRulePackJson(): String = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val rules = ruleDao.observeRules().first()
        RulePackCodec.encode(
            dnsProvider = prefs.dnsProvider,
            adBlockEnabled = prefs.adBlockEnabled,
            trackerBlockEnabled = prefs.trackerBlockEnabled,
            malwareBlockEnabled = prefs.malwareBlockEnabled,
            socialBlockEnabled = prefs.socialBlockEnabled,
            gamblingBlockEnabled = prefs.gamblingBlockEnabled,
            customRules = rules
        )
    }

    suspend fun importRulePackJson(rawJson: String): Result<Int> = withContext(Dispatchers.IO) {
        val parsed = RulePackCodec.decode(rawJson).getOrElse { return@withContext Result.failure(it) }
        val existingSet = ruleDao.observeRules().first()
            .map { "${it.domain.lowercase()}|${it.category}" }
            .toHashSet()
        val newEntities = parsed.customRules.mapNotNull { (domain, cat) ->
            val key = "${domain.lowercase()}|${cat.name}"
            if (existingSet.add(key)) {
                FilterRuleEntity(domain = domain, category = cat.name, isEnabled = true)
            } else {
                null
            }
        }
        if (newEntities.isNotEmpty()) {
            ruleDao.insertAll(newEntities)
        }
        parsed.dnsProvider?.let { prefsRepo.setDnsProvider(it) }
        parsed.adBlockEnabled?.let { prefsRepo.setAdBlockEnabled(it) }
        parsed.trackerBlockEnabled?.let { prefsRepo.setTrackerBlockEnabled(it) }
        parsed.malwareBlockEnabled?.let { prefsRepo.setMalwareBlockEnabled(it) }
        parsed.socialBlockEnabled?.let { prefsRepo.setSocialBlockEnabled(it) }
        parsed.gamblingBlockEnabled?.let { prefsRepo.setGamblingBlockEnabled(it) }
        Result.success(newEntities.size)
    }

    suspend fun setSplitAppSelected(packageName: String, selected: Boolean) =
        withContext(Dispatchers.IO) {
            splitTunnelDao.upsert(SplitTunnelAppEntity(packageName = packageName, isBypassed = selected))
        }

    suspend fun getSplitTunnelPackages(): List<String> = withContext(Dispatchers.IO) {
        splitTunnelDao.getSelectedPackages()
    }

    suspend fun loadLaunchableApps(
        selectedPackages: Set<String>,
        customGamePackages: Set<String> = emptySet()
    ): List<InstalledAppItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
                val seen = HashSet<String>(resolveInfos.size)
                val list = resolveInfos.mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null
                    val label = info.loadLabel(pm).toString().ifBlank { pkg }
                    val appInfo = info.activityInfo?.applicationInfo
                    val isGameApp = customGamePackages.contains(pkg) || isLikelyGameApp(pkg, appInfo)
                    InstalledAppItem(
                        packageName = pkg,
                        appName = label,
                        icon = null,
                        isSelectedForSplit = selectedPackages.contains(pkg),
                        isGame = isGameApp
                    )
                }.toMutableList()

                // Include any manually added packages that might lack a standard LAUNCHER activity or were missed
                for (customPkg in customGamePackages) {
                    if (customPkg == context.packageName || !seen.add(customPkg)) continue
                    val appInfo = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.getApplicationInfo(customPkg, PackageManager.ApplicationInfoFlags.of(0))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getApplicationInfo(customPkg, 0)
                        }
                    }.getOrNull()
                    val label = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
                        ?.takeIf { it.isNotBlank() } ?: customPkg
                    list += InstalledAppItem(
                        packageName = customPkg,
                        appName = label,
                        icon = null,
                        isSelectedForSplit = selectedPackages.contains(customPkg),
                        isGame = true
                    )
                }

                list.sortedBy { it.appName.lowercase() }
            }.getOrDefault(emptyList())
        }

    suspend fun setLanguage(language: AppLanguage) = prefsRepo.setLanguage(language)
    suspend fun setThemeMode(mode: AppThemeMode) = prefsRepo.setThemeMode(mode)
    suspend fun setPublicWifiMode(mode: PublicWifiProtectionMode) = prefsRepo.setPublicWifiMode(mode)
    suspend fun setAdBlockEnabled(enabled: Boolean) = prefsRepo.setAdBlockEnabled(enabled)
    suspend fun setTrackerBlockEnabled(enabled: Boolean) = prefsRepo.setTrackerBlockEnabled(enabled)
    suspend fun setMalwareBlockEnabled(enabled: Boolean) = prefsRepo.setMalwareBlockEnabled(enabled)
    suspend fun setSocialBlockEnabled(enabled: Boolean) = prefsRepo.setSocialBlockEnabled(enabled)
    suspend fun setGamblingBlockEnabled(enabled: Boolean) = prefsRepo.setGamblingBlockEnabled(enabled)
    suspend fun setSplitTunnelMode(mode: SplitTunnelMode) = prefsRepo.setSplitTunnelMode(mode)
    suspend fun setDnsProvider(provider: DnsProvider) = prefsRepo.setDnsProvider(provider)
    suspend fun setCustomDnsIpv4(ip: String) = prefsRepo.setCustomDnsIpv4(ip)
    suspend fun setKillSwitchAlertEnabled(enabled: Boolean) = prefsRepo.setKillSwitchAlertEnabled(enabled)
    suspend fun setIpv6LeakProtection(enabled: Boolean) = prefsRepo.setIpv6LeakProtection(enabled)
    suspend fun setDisclosureAccepted(accepted: Boolean) = prefsRepo.setDisclosureAccepted(accepted)
    suspend fun setOnboardingCompleted(completed: Boolean) = prefsRepo.setOnboardingCompleted(completed)
    suspend fun setAutoIpRotationEnabled(enabled: Boolean) = prefsRepo.setAutoIpRotationEnabled(enabled)
    suspend fun setAutoIpRotationIntervalMinutes(minutes: Int) = prefsRepo.setAutoIpRotationIntervalMinutes(minutes)
    suspend fun setVpnDesiredActive(desired: Boolean) = prefsRepo.setVpnDesiredActive(desired)
    suspend fun setAutoReconnectEnabled(enabled: Boolean) = prefsRepo.setAutoReconnectEnabled(enabled)
    suspend fun setSelectedGameApp(packageName: String, appName: String) =
        prefsRepo.setSelectedGameApp(packageName, appName)
    suspend fun addCustomGamePackage(packageName: String) = prefsRepo.addCustomGamePackage(packageName)
    suspend fun removeCustomGamePackage(packageName: String) = prefsRepo.removeCustomGamePackage(packageName)
    suspend fun setGameOptimizeDndEnabled(enabled: Boolean) = prefsRepo.setGameOptimizeDndEnabled(enabled)
    suspend fun setGameOptimizeRotationLockEnabled(enabled: Boolean) =
        prefsRepo.setGameOptimizeRotationLockEnabled(enabled)
    suspend fun setGameFloatingHudEnabled(enabled: Boolean) = prefsRepo.setGameFloatingHudEnabled(enabled)
    suspend fun setGameNetworkFirewallEnabled(enabled: Boolean) =
        prefsRepo.setGameNetworkFirewallEnabled(enabled)
    suspend fun setGameTurboCompatMode(enabled: Boolean) =
        prefsRepo.setGameTurboCompatMode(enabled)
    suspend fun setMockLocationCoordinates(lat: String, lng: String) =
        prefsRepo.setMockLocationCoordinates(lat, lng)
    suspend fun setMockLocationFavorites(favorites: List<com.example.location.MockLocationPreset>) =
        prefsRepo.setMockLocationFavorites(favorites)
    suspend fun setGameWhitelistPackage(packageName: String, allowed: Boolean) =
        prefsRepo.setGameWhitelistPackage(packageName, allowed)
    suspend fun enableGameBooster(packageName: String, appName: String, fastestDnsProvider: DnsProvider) =
        prefsRepo.enableGameBooster(packageName, appName, fastestDnsProvider)
    suspend fun disableGameBoosterAndRestore() = prefsRepo.disableGameBoosterAndRestore()
    suspend fun setSnoozeDurationMinutes(minutes: Int) = prefsRepo.setSnoozeDurationMinutes(minutes)
    suspend fun setHudPositionLocked(locked: Boolean) = prefsRepo.setHudPositionLocked(locked)
    suspend fun setHudAutoFadeEnabled(enabled: Boolean) = prefsRepo.setHudAutoFadeEnabled(enabled)
    suspend fun setThermalAlertThresholdC(thresholdC: Int) = prefsRepo.setThermalAlertThresholdC(thresholdC)
    suspend fun upsertPerGameProfile(profile: PerGameProfile) = prefsRepo.upsertPerGameProfile(profile)
    suspend fun recordGameSessionSummary(summary: GameSessionSummary) = prefsRepo.recordGameSessionSummary(summary)
    suspend fun clearGameSessionSummaries() = prefsRepo.clearGameSessionSummaries()
    suspend fun setLastSeenWhatsNewVersion(versionName: String) =
        prefsRepo.setLastSeenWhatsNewVersion(versionName)
    suspend fun applySecurityQuickMode(mode: com.example.data.preferences.SecurityQuickMode) =
        prefsRepo.applySecurityQuickMode(mode)
    suspend fun setAppLockEnabled(enabled: Boolean) = prefsRepo.setAppLockEnabled(enabled)
    suspend fun setAppLockPinHash(pinHash: String) = prefsRepo.setAppLockPinHash(pinHash)
    suspend fun setAutoRestoreOnBootEnabled(enabled: Boolean) = prefsRepo.setAutoRestoreOnBootEnabled(enabled)
    suspend fun setVpnAutoOffMinutes(minutes: Int) = prefsRepo.setVpnAutoOffMinutes(minutes)
    suspend fun setMockAutoOffMinutes(minutes: Int) = prefsRepo.setMockAutoOffMinutes(minutes)
    suspend fun setGameLowBandwidthMode(enabled: Boolean) = prefsRepo.setGameLowBandwidthMode(enabled)
    suspend fun setCustomDnsLists(blocklist: Set<String>, allowlist: Set<String>) =
        prefsRepo.setCustomDnsLists(blocklist, allowlist)
    suspend fun toggleFavoriteServerId(serverId: Long) = prefsRepo.toggleFavoriteServerId(serverId)
    suspend fun removeFavoriteServerId(serverId: Long) = prefsRepo.removeFavoriteServerId(serverId)

    suspend fun exportFullBackupJson(): String = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.preferencesFlow.first()
        val splitPkgs = splitTunnelDao.getSelectedPackages()
        com.example.data.preferences.AegisBackupCodec.encode(
            com.example.data.preferences.AegisBackupPayload(
                language = prefs.language,
                themeMode = prefs.themeMode,
                publicWifiMode = prefs.publicWifiMode,
                adBlockEnabled = prefs.adBlockEnabled,
                trackerBlockEnabled = prefs.trackerBlockEnabled,
                malwareBlockEnabled = prefs.malwareBlockEnabled,
                socialBlockEnabled = prefs.socialBlockEnabled,
                gamblingBlockEnabled = prefs.gamblingBlockEnabled,
                splitTunnelMode = prefs.splitTunnelMode,
                dnsProvider = prefs.dnsProvider,
                killSwitchAlertEnabled = prefs.killSwitchAlertEnabled,
                ipv6LeakProtection = prefs.ipv6LeakProtection,
                autoReconnectEnabled = prefs.autoReconnectEnabled,
                autoIpRotationEnabled = prefs.autoIpRotationEnabled,
                autoIpRotationIntervalMinutes = prefs.autoIpRotationIntervalMinutes,
                snoozeDurationMinutes = prefs.snoozeDurationMinutes,
                gameTurboCompatMode = prefs.gameTurboCompatMode,
                gameOptimizeDndEnabled = prefs.gameOptimizeDndEnabled,
                gameOptimizeRotationLockEnabled = prefs.gameOptimizeRotationLockEnabled,
                gameFloatingHudEnabled = prefs.gameFloatingHudEnabled,
                hudPositionLocked = prefs.hudPositionLocked,
                hudAutoFadeEnabled = prefs.hudAutoFadeEnabled,
                thermalAlertThresholdC = prefs.thermalAlertThresholdC,
                activeQuickMode = prefs.activeQuickMode,
                customGamePackages = prefs.customGamePackages,
                gameWhitelistPackages = prefs.gameWhitelistPackages,
                perGameProfiles = prefs.perGameProfiles,
                splitTunnelPackages = splitPkgs,
                mockLocationLat = prefs.mockLocationLat,
                mockLocationLng = prefs.mockLocationLng,
                mockLocationFavorites = prefs.mockLocationFavorites
            )
        )
    }

    suspend fun importFullBackupJson(rawJson: String): Result<com.example.data.preferences.AegisBackupPayload> =
        withContext(Dispatchers.IO) {
            val payload = com.example.data.preferences.AegisBackupCodec.decode(rawJson)
                .getOrElse { return@withContext Result.failure(it) }
            prefsRepo.restoreFromBackup(payload)
            splitTunnelDao.clearAll()
            payload.splitTunnelPackages.forEach { pkg ->
                splitTunnelDao.upsert(SplitTunnelAppEntity(packageName = pkg, isBypassed = true))
            }
            Result.success(payload)
        }

    companion object {
        val DEFAULT_BYPASS_COMM_PACKAGES = listOf(
            "com.zing.zalo",
            "com.facebook.orca",
            "com.ss.android.ugc.trill",
            "com.zhiliaoapp.musically"
        )

        val GAME_CORE_SYSTEM_PACKAGES = listOf(
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.android.vending",
            "com.google.android.play.games"
        )

        private val KNOWN_GAME_PACKAGE_MARKERS = listOf(
            "com.garena.",
            "com.riotgames.",
            "com.mobile.legends",
            "com.tencent.",
            "com.pubg.",
            "com.mihoyo.",
            "com.hoyoverse.",
            "com.supercell.",
            "com.dts.freefire",
            "com.roblox.",
            "com.activision.",
            "com.mojang.",
            "com.vng.",
            "com.netease.",
            "com.epicgames.",
            "com.ea.gp.",
            "com.gameloft.",
            "com.innersloth.",
            "com.kiloo.",
            "com.miniclip.",
            "com.zing.game",
            "com.nintendo.",
            "com.bandainamco",
            "com.square_enix"
        )

        fun buildGameFocusWhitelist(
            gamePackage: String,
            extraWhitelistPackages: Set<String> = emptySet()
        ): List<String> {
            return (listOf(gamePackage.trim()) + GAME_CORE_SYSTEM_PACKAGES + extraWhitelistPackages.map { it.trim() })
                .filter { it.isNotBlank() }
                .distinct()
        }

        fun resolveEffectiveSplitMode(prefs: UserSecurityPreferences): SplitTunnelMode {
            return if (prefs.gameBoosterEnabled && prefs.gameBoosterPackage.isNotBlank()) {
                SplitTunnelMode.EXCLUDE_SELECTED
            } else {
                prefs.splitTunnelMode
            }
        }

        fun resolveEffectiveSplitPackages(
            prefs: UserSecurityPreferences,
            storedSplitPackages: List<String>
        ): List<String> {
            return if (prefs.gameBoosterEnabled && prefs.gameBoosterPackage.isNotBlank()) {
                buildGameFocusWhitelist(prefs.gameBoosterPackage, prefs.gameWhitelistPackages)
            } else {
                storedSplitPackages
            }
        }

        fun resolveGameFirewallBypassPackages(
            prefs: UserSecurityPreferences,
            storedSplitPackages: List<String>
        ): List<String> {
            val base = buildGameFocusWhitelist(prefs.gameBoosterPackage, prefs.gameWhitelistPackages)
            val effectiveUserMode = prefs.gameBoosterBackupSplitMode ?: prefs.splitTunnelMode
            val splitClean = storedSplitPackages.map { it.trim() }.filter { it.isNotBlank() }
            val extraBypassed = when (effectiveUserMode) {
                SplitTunnelMode.EXCLUDE_SELECTED -> (splitClean + DEFAULT_BYPASS_COMM_PACKAGES).distinct()
                SplitTunnelMode.FIREWALL_BLOCK_SELECTED -> {
                    val blockedSet = splitClean.toSet()
                    DEFAULT_BYPASS_COMM_PACKAGES.filter { !blockedSet.contains(it) }
                }
                SplitTunnelMode.INCLUDE_ONLY_SELECTED -> {
                    val includedSet = splitClean.toSet()
                    DEFAULT_BYPASS_COMM_PACKAGES.filter { !includedSet.contains(it) }
                }
            }
            return (base + extraBypassed).distinct()
        }

        fun isLikelyGameApp(packageName: String, appInfo: ApplicationInfo?): Boolean {
            if (appInfo != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    appInfo.category == ApplicationInfo.CATEGORY_GAME
                ) {
                    return true
                }
                @Suppress("DEPRECATION")
                if ((appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0) {
                    return true
                }
            }
            val lower = packageName.lowercase()
            return KNOWN_GAME_PACKAGE_MARKERS.any { lower.contains(it) } ||
                lower.contains(".game.")
        }

        private fun formatDateKey(millis: Long): String {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            return sdf.format(Date(millis))
        }

        fun buildSevenDayBuckets(
            rows: List<DailyBlockStatEntity>,
            referenceTimeMillis: Long = System.currentTimeMillis()
        ): List<DailyBlockStatEntity> {
            val map = rows.associateBy { it.dateKey }
            val cal = Calendar.getInstance().apply { timeInMillis = referenceTimeMillis }
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val result = ArrayList<DailyBlockStatEntity>(7)
            for (offset in 6 downTo 0) {
                val dayCal = cal.clone() as Calendar
                dayCal.add(Calendar.DAY_OF_YEAR, -offset)
                val key = sdf.format(dayCal.time)
                result.add(map[key] ?: DailyBlockStatEntity(dateKey = key))
            }
            return result
        }
    }
}

private data class QuadStats(
    val ads: Int,
    val trackers: Int,
    val malware: Int,
    val savedBytes: Long
)
