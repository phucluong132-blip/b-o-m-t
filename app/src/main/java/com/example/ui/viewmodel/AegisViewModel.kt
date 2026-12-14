package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AegisApplication
import com.example.BuildConfig
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.InstalledAppItem
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateStatus
import com.example.update.ReleaseCheckResult
import com.example.vpn.AegisVpnService
import com.example.vpn.DomainFilterEngine
import com.example.vpn.NetworkAuditReport
import com.example.vpn.PublicIpInfo
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnRuntimeState
import com.example.vpn.WireGuardConfigParser
import com.example.vpn.WireGuardTunnelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class AegisViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AegisApplication
    private val repository = app.repository
    private val stateHolder = app.vpnStateHolder
    private val auditEngine = app.networkAuditEngine
    private val wgManager = app.wireGuardTunnelManager
    private val updateManager = app.appUpdateManager

    val vpnState: StateFlow<VpnRuntimeState> = stateHolder.state

    val preferences: StateFlow<UserSecurityPreferences> = repository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSecurityPreferences())

    val serverProfiles: StateFlow<List<VpnServerProfile>> = repository.serverProfilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filterRules: StateFlow<List<FilterRuleEntity>> = repository.filterRulesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val threatLogs: StateFlow<List<ThreatLogEntity>> = repository.threatLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalBlockedEver: StateFlow<Int> = repository.blockedCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _publicIpInfo = MutableStateFlow(PublicIpInfo(""))
    val publicIpInfo: StateFlow<PublicIpInfo> = _publicIpInfo.asStateFlow()

    val publicIp: StateFlow<String> = _publicIpInfo
        .map { it.ip }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private val _isFetchingIp = MutableStateFlow(false)
    val isFetchingIp: StateFlow<Boolean> = _isFetchingIp.asStateFlow()

    private val _isIgnoringBatteryOptimizations = MutableStateFlow(checkIgnoringBatteryOptimizations())
    val isIgnoringBatteryOptimizations: StateFlow<Boolean> = _isIgnoringBatteryOptimizations.asStateFlow()

    private val _appSearchQuery = MutableStateFlow("")
    val appSearchQuery: StateFlow<String> = _appSearchQuery.asStateFlow()

    private val _allApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())

    val filteredApps: StateFlow<List<InstalledAppItem>> = combine(
        _allApps,
        repository.splitAppsFlow,
        _appSearchQuery
    ) { apps, splitEntities, query ->
        val selectedSet = splitEntities.filter { it.isBypassed }.map { it.packageName }.toSet()
        val q = query.trim().lowercase()
        apps.map { it.copy(isSelectedForSplit = selectedSet.contains(it.packageName)) }
            .filter {
                q.isEmpty() || it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedSplitCount: StateFlow<Int> = repository.splitAppsFlow
        .combine(_allApps) { splitEntities, _ ->
            splitEntities.count { it.isBypassed }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _auditReport = MutableStateFlow<NetworkAuditReport?>(null)
    val auditReport: StateFlow<NetworkAuditReport?> = _auditReport.asStateFlow()

    private val _isAuditing = MutableStateFlow(false)
    val isAuditing: StateFlow<Boolean> = _isAuditing.asStateFlow()

    private val _isPingingServers = MutableStateFlow(false)
    val isPingingServers: StateFlow<Boolean> = _isPingingServers.asStateFlow()

    private val _rotationCountdownSeconds = MutableStateFlow(5 * 60)
    val rotationCountdownSeconds: StateFlow<Int> = _rotationCountdownSeconds.asStateFlow()

    val nextRotationServer: StateFlow<VpnServerProfile?> = combine(
        serverProfiles,
        vpnState
    ) { profiles, _ ->
        val selectedId = profiles.firstOrNull { it.isSelected }?.id
        pickNextWireGuardProfile(profiles, selectedId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _appUpdateStatus = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.Idle)
    val appUpdateStatus: StateFlow<AppUpdateStatus> = _appUpdateStatus.asStateFlow()

    private val _pendingInstallApk = MutableStateFlow<File?>(null)
    val pendingInstallApk: StateFlow<File?> = _pendingInstallApk.asStateFlow()

    private val vpnControlMutex = app.vpnControlMutex
    private val updateMutex = Mutex()
    private var ipRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching { repository.ensureSeeded() }
            refreshPublicIp()
            loadInstalledApps()
            refreshBatteryOptimizationStatus()
            val repo = runCatching { repository.preferencesFlow.first().updateRepo }
                .getOrDefault(AppUpdateManager.DEFAULT_UPDATE_REPO)
            checkForAppUpdateInternal(repoSlugInput = repo, isAutoCheck = true)
        }
        startRotationTicker()
    }

    private fun startRotationTicker() {
        viewModelScope.launch {
            var lastIntervalMin = preferences.value.autoIpRotationIntervalMinutes
            var lastEnabled = preferences.value.autoIpRotationEnabled
            _rotationCountdownSeconds.value = lastIntervalMin * 60

            while (isActive) {
                try {
                    delay(1000L)
                    val prefs = preferences.value
                    if (prefs.autoIpRotationIntervalMinutes != lastIntervalMin ||
                        prefs.autoIpRotationEnabled != lastEnabled
                    ) {
                        lastIntervalMin = prefs.autoIpRotationIntervalMinutes
                        lastEnabled = prefs.autoIpRotationEnabled
                        _rotationCountdownSeconds.value = lastIntervalMin * 60
                    }

                    val hasWgPool = serverProfiles.value.any { !it.isLocalDnsOnly && it.rawConfig.isNotBlank() }
                    val state = vpnState.value
                    val shouldTick = prefs.autoIpRotationEnabled &&
                        hasWgPool &&
                        state.connectionState == VpnConnectionState.CONNECTED &&
                        !state.isRotatingIp &&
                        !vpnControlMutex.isLocked

                    if (shouldTick) {
                        val nextTick = _rotationCountdownSeconds.value - 1
                        if (nextTick <= 0) {
                            _rotationCountdownSeconds.value = prefs.autoIpRotationIntervalMinutes * 60
                            vpnControlMutex.withLock {
                                performRotateIpLocked()
                            }
                        } else {
                            _rotationCountdownSeconds.value = nextTick
                        }
                    } else if (!prefs.autoIpRotationEnabled || state.connectionState == VpnConnectionState.DISCONNECTED) {
                        _rotationCountdownSeconds.value = prefs.autoIpRotationIntervalMinutes * 60
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    delay(1000L)
                }
            }
        }
    }

    fun refreshBatteryOptimizationStatus() {
        _isIgnoringBatteryOptimizations.value = checkIgnoringBatteryOptimizations()
    }

    private fun checkIgnoringBatteryOptimizations(): Boolean {
        val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(app.packageName) }.getOrDefault(false)
    }

    fun refreshPublicIp(preferVpnNetwork: Boolean = wgManager.isTunnelRunning) {
        viewModelScope.launch {
            _isFetchingIp.value = true
            try {
                _publicIpInfo.value = auditEngine.fetchPublicIpInfo(preferVpnNetwork = preferVpnNetwork)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (_publicIpInfo.value.ip.isBlank()) {
                    _publicIpInfo.value = PublicIpInfo(ip = "Unavailable")
                }
            } finally {
                _isFetchingIp.value = false
            }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            try {
                val selected = repository.getSplitTunnelPackages().toSet()
                _allApps.value = repository.loadLaunchableApps(selected)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep previously loaded app list if package manager fails
            }
        }
    }

    fun startVpnService() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                startVpnServiceLocked()
            }
        }
    }

    private suspend fun startVpnServiceLocked() {
        try {
            val profile = repository.getSelectedServer()
            val prefs = repository.preferencesFlow.first()
            val splitPackages = repository.getSplitTunnelPackages()

            runCatching { repository.setVpnDesiredActive(true) }

            if (profile != null && !profile.isLocalDnsOnly && profile.rawConfig.isNotBlank()) {
                val preVpnIp = _publicIpInfo.value.ip
                _publicIpInfo.value = PublicIpInfo("")
                _isFetchingIp.value = true
                stopLocalDnsServiceAndAwait()
                val adDns = WireGuardTunnelManager.resolveAdBlockDns(
                    adBlockEnabled = prefs.adBlockEnabled,
                    trackerBlockEnabled = prefs.trackerBlockEnabled,
                    malwareBlockEnabled = prefs.malwareBlockEnabled,
                    preferredDnsProvider = prefs.dnsProvider
                )
                wgManager.connect(
                    profile = profile,
                    splitMode = prefs.splitTunnelMode,
                    splitPackages = splitPackages,
                    adBlockDnsServers = adDns
                ) {
                    schedulePublicIpRefreshAfterConnect(
                        expectVpnNetwork = true,
                        previousIpToReplace = preVpnIp
                    )
                }
            } else {
                if (wgManager.isTunnelRunning) {
                    wgManager.disconnect()
                    delay(300L)
                }
                startLocalDnsServiceOnly()
                schedulePublicIpRefreshAfterConnect(expectVpnNetwork = false, previousIpToReplace = "")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            _isFetchingIp.value = false
            stateHolder.setError(t.message ?: "Unable to start VPN service")
        }
    }

    fun stopVpnService() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                stopVpnServiceLocked()
            }
        }
    }

    private suspend fun stopVpnServiceLocked() {
        try {
            ipRefreshJob?.cancel()
            runCatching { repository.setVpnDesiredActive(false) }
            if (wgManager.isTunnelRunning) {
                wgManager.disconnect()
            }
            stopLocalDnsServiceAndAwait()
            stateHolder.setDisconnected()
            _rotationCountdownSeconds.value = preferences.value.autoIpRotationIntervalMinutes * 60
            delay(450L)
            refreshPublicIp(preferVpnNetwork = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            stateHolder.setDisconnected()
        }
    }

    fun setAutoIpRotationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setAutoIpRotationEnabled(enabled) }
            _rotationCountdownSeconds.value = preferences.value.autoIpRotationIntervalMinutes * 60
            if (enabled &&
                vpnState.value.connectionState == VpnConnectionState.CONNECTED &&
                vpnState.value.isLocalDnsOnly
            ) {
                vpnControlMutex.withLock {
                    performRotateIpLocked()
                }
            }
        }
    }

    fun setAutoIpRotationInterval(minutes: Int) {
        viewModelScope.launch {
            runCatching { repository.setAutoIpRotationIntervalMinutes(minutes) }
            _rotationCountdownSeconds.value = minutes * 60
        }
    }

    fun rotateIpNow() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                performRotateIpLocked()
            }
        }
    }

    fun switchToWireGuardAndConnect(onNeedPermissionOrEmpty: () -> Unit) {
        viewModelScope.launch {
            val nextWg = pickNextWireGuardProfile(serverProfiles.value, null)
            if (nextWg == null) {
                onNeedPermissionOrEmpty()
                return@launch
            }
            vpnControlMutex.withLock {
                runCatching { repository.selectServer(nextWg.id) }
                val needsConsent = (runCatching {
                    com.wireguard.android.backend.GoBackend.VpnService.prepare(app)
                }.getOrNull() ?: runCatching { android.net.VpnService.prepare(app) }.getOrNull()) != null
                if (needsConsent) {
                    onNeedPermissionOrEmpty()
                } else {
                    startVpnServiceLocked()
                }
            }
        }
    }

    private suspend fun performRotateIpLocked() {
        val profiles = serverProfiles.value
        val currentSelectedId = profiles.firstOrNull { it.isSelected }?.id
            ?: vpnState.value.activeProfileId
        val nextProfile = pickNextWireGuardProfile(profiles, currentSelectedId)
            ?: return

        val prefs = repository.preferencesFlow.first()
        val splitPackages = runCatching { repository.getSplitTunnelPackages() }.getOrDefault(emptyList())
        val wasProtected = vpnState.value.connectionState == VpnConnectionState.CONNECTED
        val preRotateIp = _publicIpInfo.value.ip

        _rotationCountdownSeconds.value = prefs.autoIpRotationIntervalMinutes * 60
        _publicIpInfo.value = PublicIpInfo("")
        _isFetchingIp.value = true
        stateHolder.setRotatingIp(true)

        try {
            runCatching { repository.setVpnDesiredActive(true) }
            stopLocalDnsServiceAndAwait()
            repository.selectServer(nextProfile.id)
            val adDns = WireGuardTunnelManager.resolveAdBlockDns(
                adBlockEnabled = prefs.adBlockEnabled,
                trackerBlockEnabled = prefs.trackerBlockEnabled,
                malwareBlockEnabled = prefs.malwareBlockEnabled,
                preferredDnsProvider = prefs.dnsProvider
            )
            wgManager.connect(
                profile = nextProfile,
                splitMode = prefs.splitTunnelMode,
                splitPackages = splitPackages,
                adBlockDnsServers = adDns,
                isRotation = wasProtected
            ) {
                schedulePublicIpRefreshAfterConnect(
                    expectVpnNetwork = true,
                    previousIpToReplace = preRotateIp
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            _isFetchingIp.value = false
            stateHolder.setError(t.message ?: "IP rotation error")
        } finally {
            if (vpnState.value.connectionState != VpnConnectionState.CONNECTED) {
                stateHolder.setRotatingIp(false)
            }
        }
    }

    private fun schedulePublicIpRefreshAfterConnect(
        expectVpnNetwork: Boolean,
        previousIpToReplace: String
    ) {
        ipRefreshJob?.cancel()
        ipRefreshJob = viewModelScope.launch {
            _isFetchingIp.value = true
            try {
                // Wait 1500ms after GoBackend.setState(UP) so WireGuard handshake completes cleanly
                delay(1500L)
                var latest = auditEngine.fetchPublicIpInfo(preferVpnNetwork = expectVpnNetwork)
                val shouldRetry = latest.ip == "Unavailable" ||
                    (expectVpnNetwork && previousIpToReplace.isNotBlank() &&
                        previousIpToReplace != "Unavailable" && latest.ip == previousIpToReplace)
                if (shouldRetry) {
                    delay(1500L)
                    latest = auditEngine.fetchPublicIpInfo(preferVpnNetwork = expectVpnNetwork)
                }
                _publicIpInfo.value = latest
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _publicIpInfo.value = PublicIpInfo("Unavailable")
            } finally {
                _isFetchingIp.value = false
            }
        }
    }

    private fun startLocalDnsServiceOnly() {
        try {
            val intent = Intent(app, AegisVpnService::class.java).apply {
                action = AegisVpnService.ACTION_CONNECT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
        } catch (t: Throwable) {
            stateHolder.setError(t.message ?: "Unable to launch local DNS shield")
        }
    }

    private suspend fun stopLocalDnsServiceAndAwait() {
        if (AegisVpnService.isRunning ||
            (vpnState.value.isLocalDnsOnly && vpnState.value.connectionState != VpnConnectionState.DISCONNECTED)
        ) {
            runCatching {
                val intent = Intent(app, AegisVpnService::class.java).apply {
                    action = AegisVpnService.ACTION_DISCONNECT
                }
                app.startService(intent)
            }
            var waitedMs = 0
            while (AegisVpnService.isRunning && waitedMs < 1000) {
                delay(50L)
                waitedMs += 50
            }
            delay(150L)
        }
    }

    fun restartVpnIfConnected() {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                    startVpnServiceLocked()
                }
            }
        }
    }

    fun selectServer(profile: VpnServerProfile) {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                runCatching { repository.selectServer(profile.id) }
                if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                    startVpnServiceLocked()
                }
            }
        }
    }

    fun importWireGuardConfig(rawText: String, fileName: String, onResult: (Boolean) -> Unit) {
        val parsedResult = WireGuardConfigParser.parse(rawText, fileName)
        if (parsedResult.isFailure) {
            onResult(false)
            return
        }
        val parsed = parsedResult.getOrThrow()
        val profile = WireGuardConfigParser.toServerProfile(parsed, fileName)
        viewModelScope.launch {
            try {
                val id = repository.addCustomServer(profile)
                val measured = auditEngine.measureTcpLatency(profile.host, profile.port)
                if (measured > 0) {
                    repository.updateServerLatency(id, measured)
                }
                vpnControlMutex.withLock {
                    if (vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                        startVpnServiceLocked()
                    }
                }
                onResult(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                onResult(false)
            }
        }
    }

    fun deleteCustomServer(id: Long) {
        viewModelScope.launch {
            vpnControlMutex.withLock {
                val wasSelected = serverProfiles.value.firstOrNull { it.id == id }?.isSelected == true
                runCatching { repository.deleteCustomServer(id) }
                if (wasSelected && vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
                    startVpnServiceLocked()
                }
            }
        }
    }

    fun pingAllServers() {
        viewModelScope.launch {
            _isPingingServers.value = true
            try {
                val list = serverProfiles.value
                for (server in list) {
                    val ms = auditEngine.measureTcpLatency(server.host, server.port)
                    if (ms > 0) {
                        repository.updateServerLatency(server.id, ms)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Ignore transient ping errors
            } finally {
                _isPingingServers.value = false
            }
        }
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = prev.adBlockEnabled || prev.trackerBlockEnabled || prev.malwareBlockEnabled
            runCatching { repository.setAdBlockEnabled(enabled) }
            val nextAny = enabled || prev.trackerBlockEnabled || prev.malwareBlockEnabled
            handleFilterShieldToggleChanged(prevAny != nextAny)
        }
    }

    fun setTrackerBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = prev.adBlockEnabled || prev.trackerBlockEnabled || prev.malwareBlockEnabled
            runCatching { repository.setTrackerBlockEnabled(enabled) }
            val nextAny = prev.adBlockEnabled || enabled || prev.malwareBlockEnabled
            handleFilterShieldToggleChanged(prevAny != nextAny)
        }
    }

    fun setMalwareBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prev = preferences.value
            val prevAny = prev.adBlockEnabled || prev.trackerBlockEnabled || prev.malwareBlockEnabled
            runCatching { repository.setMalwareBlockEnabled(enabled) }
            val nextAny = prev.adBlockEnabled || prev.trackerBlockEnabled || enabled
            handleFilterShieldToggleChanged(prevAny != nextAny)
        }
    }

    private suspend fun handleFilterShieldToggleChanged(wgDnsModeChanged: Boolean) {
        notifyServiceReloadRules()
        if (wgDnsModeChanged && wgManager.isTunnelRunning && vpnState.value.connectionState == VpnConnectionState.CONNECTED) {
            vpnControlMutex.withLock {
                startVpnServiceLocked()
            }
        }
    }

    fun addCustomRule(domain: String, isAllowlist: Boolean) {
        viewModelScope.launch {
            val category = if (isAllowlist) RuleCategory.ALLOWLIST else RuleCategory.CUSTOM_BLOCK
            runCatching { repository.addCustomRule(domain, category) }
            notifyServiceReloadRules()
        }
    }

    fun deleteRule(id: Long) {
        viewModelScope.launch {
            runCatching { repository.deleteRule(id) }
            notifyServiceReloadRules()
        }
    }

    fun verifyFilterWithSampleDomain() {
        viewModelScope.launch {
            runCatching {
                val rules = repository.getEnabledRules()
                val prefs = preferences.value
                val engine = DomainFilterEngine()
                engine.updateRules(rules, prefs)
                val sampleDomains = listOf(
                    "doubleclick.net",
                    "analytics.tiktok.com",
                    "malware-test.aegisguard.local"
                )
                for (domain in sampleDomains) {
                    val decision = engine.evaluate(domain)
                    if (decision.isBlocked) {
                        val cat = decision.matchedCategory ?: RuleCategory.MALWARE
                        stateHolder.recordBlocked(isAd = (cat == RuleCategory.AD))
                        repository.recordThreatLog(domain, cat, "BLOCKED")
                    }
                }
            }
        }
    }

    fun clearThreatLogs() {
        viewModelScope.launch {
            runCatching { repository.clearThreatLogs() }
        }
    }

    fun updateAppSearchQuery(query: String) {
        _appSearchQuery.value = query
    }

    fun toggleSplitApp(packageName: String, selected: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setSplitAppSelected(packageName, selected) }
            stateHolder.markSplitTunnelDirty()
        }
    }

    fun setSplitTunnelMode(mode: SplitTunnelMode) {
        viewModelScope.launch {
            runCatching { repository.setSplitTunnelMode(mode) }
            stateHolder.markSplitTunnelDirty()
        }
    }

    fun runNetworkAudit() {
        viewModelScope.launch {
            _isAuditing.value = true
            try {
                val isVpn = vpnState.value.connectionState == VpnConnectionState.CONNECTED
                val prefs = preferences.value
                val report = auditEngine.runFullAudit(
                    vpnActive = isVpn,
                    ipv6ProtectionEnabled = prefs.ipv6LeakProtection,
                    isVietnamese = prefs.language == AppLanguage.VI
                )
                _auditReport.value = report
                val refreshed = auditEngine.fetchPublicIpInfo(preferVpnNetwork = isVpn && wgManager.isTunnelRunning)
                _publicIpInfo.value = refreshed
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep UI responsive even if network diagnostic fails offline
            } finally {
                _isAuditing.value = false
            }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            runCatching { repository.setLanguage(language) }
        }
    }

    fun setDnsProvider(provider: DnsProvider) {
        viewModelScope.launch {
            runCatching { repository.setDnsProvider(provider) }
            restartVpnIfConnected()
        }
    }

    fun setKillSwitchAlert(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setKillSwitchAlertEnabled(enabled) }
        }
    }

    fun setIpv6Protection(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setIpv6LeakProtection(enabled) }
            restartVpnIfConnected()
        }
    }

    fun acceptPermissionDisclosure() {
        viewModelScope.launch {
            runCatching { repository.setDisclosureAccepted(true) }
        }
    }

    fun saveUpdateRepoAndCheck(rawRepo: String) {
        viewModelScope.launch {
            val normalized = AppUpdateManager.normalizeRepoSlug(rawRepo)
            if (normalized == null) {
                val isVi = preferences.value.language == AppLanguage.VI
                _appUpdateStatus.value = AppUpdateStatus.Error(
                    if (isVi) "Định dạng kho lưu trữ không hợp lệ (ví dụ: owner/repo)."
                    else "Invalid repository format (expected owner/repo)."
                )
                return@launch
            }
            runCatching { repository.setUpdateRepo(normalized) }
            checkForAppUpdateInternal(repoSlugInput = normalized, isAutoCheck = false)
        }
    }

    fun checkForAppUpdate(repoOverride: String? = null) {
        viewModelScope.launch {
            val candidate = repoOverride?.takeIf { it.isNotBlank() } ?: preferences.value.updateRepo
            val normalized = AppUpdateManager.normalizeRepoSlug(candidate)
            if (normalized == null) {
                val isVi = preferences.value.language == AppLanguage.VI
                _appUpdateStatus.value = AppUpdateStatus.Error(
                    if (isVi) "Định dạng kho lưu trữ không hợp lệ (ví dụ: owner/repo)."
                    else "Invalid repository format (expected owner/repo)."
                )
                return@launch
            }
            if (normalized != preferences.value.updateRepo) {
                runCatching { repository.setUpdateRepo(normalized) }
            }
            checkForAppUpdateInternal(repoSlugInput = normalized, isAutoCheck = false)
        }
    }

    private suspend fun checkForAppUpdateInternal(repoSlugInput: String, isAutoCheck: Boolean) {
        updateMutex.withLock {
            val current = _appUpdateStatus.value
            if (current is AppUpdateStatus.Downloading) return@withLock
            if (!isAutoCheck) {
                _appUpdateStatus.value = AppUpdateStatus.Checking
            }
            val isVi = preferences.value.language == AppLanguage.VI
            when (val result = updateManager.checkLatestRelease(repoSlugInput, BuildConfig.VERSION_NAME)) {
                is ReleaseCheckResult.Available -> {
                    if (result.resolvedRepoSlug != preferences.value.updateRepo) {
                        runCatching { repository.setUpdateRepo(result.resolvedRepoSlug) }
                    }
                    _appUpdateStatus.value = AppUpdateStatus.UpdateAvailable(result.release)
                }
                is ReleaseCheckResult.UpToDate -> {
                    if (result.resolvedRepoSlug != preferences.value.updateRepo) {
                        runCatching { repository.setUpdateRepo(result.resolvedRepoSlug) }
                    }
                    _appUpdateStatus.value = AppUpdateStatus.UpToDate(BuildConfig.VERSION_NAME)
                }
                is ReleaseCheckResult.NoReleaseFound -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(
                            if (isVi) "Kho '${result.repoSlug}' chưa có bản phát hành (Release) nào. Hãy kiểm tra tab Actions trên GitHub xem workflow build APK đã chạy xong chưa."
                            else "Repository '${result.repoSlug}' has no published Releases yet. Check the GitHub Actions tab to ensure the APK build workflow succeeded."
                        )
                    }
                }
                is ReleaseCheckResult.NoApkAssetInReleases -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(
                            if (isVi) "Kho '${result.repoSlug}' đã có Release nhưng chưa đính kèm tệp .apk. Hãy kiểm tra log trên tab Actions của GitHub."
                            else "Release found on '${result.repoSlug}', but no .apk asset is attached. Check GitHub Actions logs."
                        )
                    }
                }
                is ReleaseCheckResult.RepositoryNotFound -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(
                            if (isVi) "Không tìm thấy kho '${result.repoSlug}' hoặc kho đang ở chế độ Riêng tư (Private). Nếu kho là Private, hãy vào GitHub → Settings → Change visibility → Public."
                            else "Repository '${result.repoSlug}' was not found or is Private. On GitHub, open Settings → Change visibility → Public so updates can be checked."
                        )
                    }
                }
                is ReleaseCheckResult.Failure -> {
                    _appUpdateStatus.value = if (isAutoCheck) {
                        AppUpdateStatus.Idle
                    } else {
                        AppUpdateStatus.Error(result.reason)
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate(release: AppReleaseInfo) {
        viewModelScope.launch {
            updateMutex.withLock {
                if (_appUpdateStatus.value is AppUpdateStatus.Downloading) return@withLock
                _appUpdateStatus.value = AppUpdateStatus.Downloading(release, 0)
                val downloadResult = updateManager.downloadApk(release) { pct ->
                    _appUpdateStatus.value = AppUpdateStatus.Downloading(release, pct)
                }
                downloadResult.fold(
                    onSuccess = { apkFile ->
                        _appUpdateStatus.value = AppUpdateStatus.ReadyToInstall(release, apkFile.absolutePath)
                        _pendingInstallApk.value = apkFile
                    },
                    onFailure = { error ->
                        _appUpdateStatus.value = AppUpdateStatus.Error(
                            error.localizedMessage ?: error.message ?: "APK download failed"
                        )
                    }
                )
            }
        }
    }

    fun requestInstallCachedApk(filePath: String) {
        val file = File(filePath)
        if (file.exists() && file.length() > 0L) {
            _pendingInstallApk.value = file
        } else {
            val isVi = preferences.value.language == AppLanguage.VI
            _appUpdateStatus.value = AppUpdateStatus.Error(
                if (isVi) "Tệp APK không còn trong bộ nhớ đệm. Hãy tải lại."
                else "Cached APK file missing. Please download again."
            )
        }
    }

    fun consumePendingInstallApk() {
        _pendingInstallApk.value = null
    }

    private fun notifyServiceReloadRules() {
        if (AegisVpnService.isRunning &&
            vpnState.value.connectionState == VpnConnectionState.CONNECTED &&
            !wgManager.isTunnelRunning
        ) {
            runCatching {
                val intent = Intent(app, AegisVpnService::class.java).apply {
                    action = AegisVpnService.ACTION_RELOAD_RULES
                }
                app.startService(intent)
            }
        }
    }

    companion object {
        fun pickNextWireGuardProfile(
            allProfiles: List<VpnServerProfile>,
            currentId: Long?
        ): VpnServerProfile? {
            val wgPool = allProfiles
                .filter { !it.isLocalDnsOnly && it.rawConfig.isNotBlank() }
                .sortedBy { it.id }
            if (wgPool.isEmpty()) return null
            val currentIdx = wgPool.indexOfFirst { it.id == currentId }
            return if (currentIdx == -1) {
                wgPool.first()
            } else {
                wgPool[(currentIdx + 1) % wgPool.size]
            }
        }
    }
}
