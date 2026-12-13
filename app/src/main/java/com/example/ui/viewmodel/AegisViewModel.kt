package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AegisApplication
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.InstalledAppItem
import com.example.vpn.AegisVpnService
import com.example.vpn.DomainFilterEngine
import com.example.vpn.NetworkAuditReport
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnRuntimeState
import com.example.vpn.WireGuardConfigParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AegisViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AegisApplication
    private val repository = app.repository
    private val stateHolder = app.vpnStateHolder
    private val auditEngine = app.networkAuditEngine
    private val wgManager = app.wireGuardTunnelManager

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

    private val _publicIp = MutableStateFlow("")
    val publicIp: StateFlow<String> = _publicIp.asStateFlow()

    private val _isFetchingIp = MutableStateFlow(false)
    val isFetchingIp: StateFlow<Boolean> = _isFetchingIp.asStateFlow()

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

    private val vpnControlMutex = Mutex()
    private var ipRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching { repository.ensureSeeded() }
            refreshPublicIp()
            loadInstalledApps()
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

    fun refreshPublicIp() {
        viewModelScope.launch {
            _isFetchingIp.value = true
            try {
                _publicIp.value = auditEngine.fetchPublicIpQuick()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (_publicIp.value.isBlank()) {
                    _publicIp.value = "Unavailable"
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
            val prefs = preferences.value
            val splitPackages = repository.getSplitTunnelPackages()

            if (profile != null && !profile.isLocalDnsOnly && profile.rawConfig.isNotBlank()) {
                stopLocalDnsServiceAndAwait()
                wgManager.connect(
                    profile = profile,
                    splitMode = prefs.splitTunnelMode,
                    splitPackages = splitPackages
                ) {
                    schedulePublicIpRefreshAfterConnect()
                }
            } else {
                if (wgManager.isTunnelRunning) {
                    wgManager.disconnect()
                    delay(300L)
                }
                startLocalDnsServiceOnly()
                schedulePublicIpRefreshAfterConnect()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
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
            if (wgManager.isTunnelRunning) {
                wgManager.disconnect()
            }
            stopLocalDnsServiceAndAwait()
            stateHolder.setDisconnected()
            _rotationCountdownSeconds.value = preferences.value.autoIpRotationIntervalMinutes * 60
            delay(350L)
            refreshPublicIp()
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

    private suspend fun performRotateIpLocked() {
        val profiles = serverProfiles.value
        val currentSelectedId = profiles.firstOrNull { it.isSelected }?.id
            ?: vpnState.value.activeProfileId
        val nextProfile = pickNextWireGuardProfile(profiles, currentSelectedId)
            ?: return

        val prefs = preferences.value
        val splitPackages = runCatching { repository.getSplitTunnelPackages() }.getOrDefault(emptyList())
        val wasProtected = vpnState.value.connectionState == VpnConnectionState.CONNECTED

        _rotationCountdownSeconds.value = prefs.autoIpRotationIntervalMinutes * 60
        stateHolder.setRotatingIp(true)

        try {
            stopLocalDnsServiceAndAwait()
            repository.selectServer(nextProfile.id)
            wgManager.connect(
                profile = nextProfile,
                splitMode = prefs.splitTunnelMode,
                splitPackages = splitPackages,
                isRotation = wasProtected
            ) {
                schedulePublicIpRefreshAfterConnect()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            stateHolder.setError(t.message ?: "IP rotation error")
        } finally {
            if (vpnState.value.connectionState != VpnConnectionState.CONNECTED) {
                stateHolder.setRotatingIp(false)
            }
        }
    }

    private fun schedulePublicIpRefreshAfterConnect() {
        ipRefreshJob?.cancel()
        ipRefreshJob = viewModelScope.launch {
            try {
                val previousIp = _publicIp.value
                delay(1200L)
                refreshPublicIp()
                if (_publicIp.value == previousIp || _publicIp.value == "Unavailable") {
                    delay(1800L)
                    refreshPublicIp()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Non-fatal IP probe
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
            runCatching { repository.setAdBlockEnabled(enabled) }
            notifyServiceReloadRules()
        }
    }

    fun setTrackerBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setTrackerBlockEnabled(enabled) }
            notifyServiceReloadRules()
        }
    }

    fun setMalwareBlockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setMalwareBlockEnabled(enabled) }
            notifyServiceReloadRules()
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
                _publicIp.value = report.publicIp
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
