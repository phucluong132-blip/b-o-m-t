package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import com.example.data.local.AegisDatabase
import com.example.data.local.DefaultSecuritySeed
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.SplitTunnelAppEntity
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.UserSecurityPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isSelectedForSplit: Boolean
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
    private val seedMutex = Mutex()

    val serverProfilesFlow: Flow<List<VpnServerProfile>> = serverDao.observeProfiles()
    val filterRulesFlow: Flow<List<FilterRuleEntity>> = ruleDao.observeRules()
    val threatLogsFlow: Flow<List<ThreatLogEntity>> = threatLogDao.observeRecentLogs()
    val blockedCountFlow: Flow<Int> = threatLogDao.observeBlockedCount()
    val splitAppsFlow: Flow<List<SplitTunnelAppEntity>> = splitTunnelDao.observeSplitApps()
    val preferencesFlow: Flow<UserSecurityPreferences> = prefsRepo.preferencesFlow

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        seedMutex.withLock {
            try {
                serverDao.deleteLegacySimulatedProfiles()
                if (serverDao.countProfiles() == 0) {
                    serverDao.insertAll(DefaultSecuritySeed.defaultProfiles())
                } else if (serverDao.getSelectedProfile() == null) {
                    serverDao.observeProfiles().first().firstOrNull()?.let {
                        serverDao.markSelected(it.id)
                    }
                }
                val prefs = prefsRepo.preferencesFlow.first()
                val currentSeedVersion = 2
                if (prefs.bundledWgSeedVersion < currentSeedVersion) {
                    val bundledAssets = listOf(
                        "wg-CA-FREE-34.conf" to "CA-FREE#34 (Proton VPN)",
                        "wg-CA-FREE-31.conf" to "CA-FREE#31 (Proton VPN)",
                        "wg-CA-FREE-30.conf" to "CA-FREE#30 (Proton VPN)",
                        "wg-CA-FREE-33.conf" to "CA-FREE#33 (Proton VPN)",
                        "wg-US-FREE-1.conf" to "US-FREE#1 (Proton VPN)",
                        "wg-US-FREE-4.conf" to "US-FREE#4 (Proton VPN)"
                    )
                    val existingProfiles = serverDao.observeProfiles().first().toMutableList()
                    val hasSelectedWg = existingProfiles.any { it.isSelected && !it.isLocalDnsOnly }
                    var firstInsertedWgId: Long? = null

                    for ((assetName, displayName) in bundledAssets) {
                        val bundledRaw = runCatching {
                            context.assets.open(assetName).bufferedReader().use { it.readText() }
                        }.getOrNull() ?: continue
                        val parsed = com.example.vpn.WireGuardConfigParser.parse(bundledRaw, displayName)
                        if (parsed.isSuccess) {
                            val profile = com.example.vpn.WireGuardConfigParser.toServerProfile(
                                parsed.getOrThrow(),
                                displayName
                            ).copy(isSelected = false)
                            val alreadyPresent = existingProfiles.any {
                                !it.isLocalDnsOnly && it.host == profile.host && it.port == profile.port
                            }
                            if (!alreadyPresent) {
                                val insertedId = serverDao.insert(profile)
                                existingProfiles.add(profile.copy(id = insertedId))
                                if (firstInsertedWgId == null) {
                                    firstInsertedWgId = insertedId
                                }
                            }
                        }
                    }
                    if (!hasSelectedWg && firstInsertedWgId != null) {
                        serverDao.selectProfile(firstInsertedWgId)
                    }
                    prefsRepo.setBundledWgSeedVersion(currentSeedVersion)
                }
                val currentFilterVersion = 2
                if (ruleDao.countRules() == 0) {
                    ruleDao.insertAll(DefaultSecuritySeed.defaultFilterRules())
                    prefsRepo.setFilterSeedVersion(currentFilterVersion)
                } else if (prefs.filterSeedVersion < currentFilterVersion) {
                    ruleDao.deleteDomainByCategory("graph.facebook.com", RuleCategory.TRACKER.name)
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

    suspend fun recordThreatLog(domain: String, category: RuleCategory, actionTaken: String) =
        withContext(Dispatchers.IO) {
            threatLogDao.insert(
                ThreatLogEntity(
                    domain = domain,
                    category = category.name,
                    actionTaken = actionTaken
                )
            )
        }

    suspend fun clearThreatLogs() = withContext(Dispatchers.IO) {
        threatLogDao.clearAll()
    }

    suspend fun setSplitAppSelected(packageName: String, selected: Boolean) =
        withContext(Dispatchers.IO) {
            splitTunnelDao.upsert(SplitTunnelAppEntity(packageName = packageName, isBypassed = selected))
        }

    suspend fun getSplitTunnelPackages(): List<String> = withContext(Dispatchers.IO) {
        splitTunnelDao.getSelectedPackages()
    }

    suspend fun loadLaunchableApps(selectedPackages: Set<String>): List<InstalledAppItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
                val seen = HashSet<String>()
                resolveInfos.mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null
                    val label = info.loadLabel(pm).toString().ifBlank { pkg }
                    val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                    InstalledAppItem(
                        packageName = pkg,
                        appName = label,
                        icon = icon,
                        isSelectedForSplit = selectedPackages.contains(pkg)
                    )
                }.sortedBy { it.appName.lowercase() }
            }.getOrDefault(emptyList())
        }

    suspend fun setLanguage(language: AppLanguage) = prefsRepo.setLanguage(language)
    suspend fun setAdBlockEnabled(enabled: Boolean) = prefsRepo.setAdBlockEnabled(enabled)
    suspend fun setTrackerBlockEnabled(enabled: Boolean) = prefsRepo.setTrackerBlockEnabled(enabled)
    suspend fun setMalwareBlockEnabled(enabled: Boolean) = prefsRepo.setMalwareBlockEnabled(enabled)
    suspend fun setSplitTunnelMode(mode: SplitTunnelMode) = prefsRepo.setSplitTunnelMode(mode)
    suspend fun setDnsProvider(provider: DnsProvider) = prefsRepo.setDnsProvider(provider)
    suspend fun setKillSwitchAlertEnabled(enabled: Boolean) = prefsRepo.setKillSwitchAlertEnabled(enabled)
    suspend fun setIpv6LeakProtection(enabled: Boolean) = prefsRepo.setIpv6LeakProtection(enabled)
    suspend fun setDisclosureAccepted(accepted: Boolean) = prefsRepo.setDisclosureAccepted(accepted)
    suspend fun setAutoIpRotationEnabled(enabled: Boolean) = prefsRepo.setAutoIpRotationEnabled(enabled)
    suspend fun setAutoIpRotationIntervalMinutes(minutes: Int) = prefsRepo.setAutoIpRotationIntervalMinutes(minutes)
    suspend fun setUpdateRepo(repo: String) = prefsRepo.setUpdateRepo(repo)
    suspend fun setVpnDesiredActive(desired: Boolean) = prefsRepo.setVpnDesiredActive(desired)
    suspend fun setAutoReconnectEnabled(enabled: Boolean) = prefsRepo.setAutoReconnectEnabled(enabled)
}
