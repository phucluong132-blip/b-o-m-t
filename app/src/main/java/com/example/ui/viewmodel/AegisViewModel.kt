package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AegisApplication
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.example.system.OemBatteryHelper
import com.example.system.PrivateDnsAuditHelper
import com.example.system.PrivateDnsStatusSnapshot
import com.example.vpn.AegisVpnService
import com.example.vpn.DomainFilterEngine
import com.example.vpn.FastDnsProbe
import com.example.vpn.SystemVpnStateHelper
import com.example.vpn.VpnNetworkMonitor
import com.example.vpn.VpnRuntimeState
import com.example.vpn.WireGuardConfigParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val isProtectedSystem: Boolean = false
)

data class FilterListCounts(
    val adsCount: Int = 0,
    val gamblingCount: Int = 0,
    val adultCount: Int = 0,
    val piracyCount: Int = 0,
    val phishingCount: Int = 0
)

data class MainUiState(
    val prefs: AppPreferences = AppPreferences(),
    val runtime: VpnRuntimeState = VpnRuntimeState(),
    val filterCounts: FilterListCounts = FilterListCounts(),
    val installedApps: List<InstalledAppItem> = emptyList(),
    val protectedPackages: Set<String> = emptySet(),
    val isLoadingApps: Boolean = false,
    val showSystemApps: Boolean = false,
    val privateDns: PrivateDnsStatusSnapshot = PrivateDnsStatusSnapshot(),
    val isIgnoringBattery: Boolean = true,
    val messageBanner: String? = null
)

class AegisViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AegisApplication
    private val prefsRepo = app.preferencesRepository

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            prefsRepo.preferencesFlow.collectLatest { prefs ->
                _uiState.update { it.copy(prefs = prefs) }
            }
        }
        viewModelScope.launch {
            app.vpnStateHolder.state.collectLatest { runtime ->
                _uiState.update { it.copy(runtime = runtime) }
            }
        }
        // Async background initialization after Frame 1
        viewModelScope.launch {
            app.domainFilterEngine.loadAssetsIfNeeded(app)
            _uiState.update {
                it.copy(
                    filterCounts = FilterListCounts(
                        adsCount = app.domainFilterEngine.adsCount,
                        gamblingCount = app.domainFilterEngine.gamblingCount,
                        adultCount = app.domainFilterEngine.adultCount,
                        piracyCount = app.domainFilterEngine.piracyCount,
                        phishingCount = app.domainFilterEngine.phishingCount
                    )
                )
            }
        }
        viewModelScope.launch {
            refreshSystemChecks()
        }
        viewModelScope.launch {
            loadInstalledApps()
        }
    }

    fun refreshSystemVpnState() {
        app.refreshSystemVpnState()
    }

    fun refreshSystemChecks() {
        val pdns = PrivateDnsAuditHelper.evaluateStatus(app)
        val ignoringBattery = OemBatteryHelper.isIgnoringBatteryOptimizations(app)
        val protectedPkgs = AegisVpnService.collectProtectedSystemPackages(app)
        app.refreshSystemVpnState()
        _uiState.update {
            it.copy(
                privateDns = pdns,
                isIgnoringBattery = ignoringBattery,
                protectedPackages = protectedPkgs
            )
        }
    }

    fun toggleShowSystemApps() {
        _uiState.update { it.copy(showSystemApps = !it.showSystemApps) }
    }

    fun loadInstalledApps() {
        if (_uiState.value.isLoadingApps) return
        _uiState.update { it.copy(isLoadingApps = true) }
        viewModelScope.launch {
            val (protectedPkgs, apps) = withContext(Dispatchers.IO) {
                val protected = AegisVpnService.collectProtectedSystemPackages(app)
                val pm = app.packageManager
                val list = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstalledApplications(0)
                    }
                }.getOrDefault(emptyList())

                val items = list.asSequence()
                    .filter { it.packageName != app.packageName }
                    .map { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }
                            .getOrDefault(info.packageName)
                        val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                            pm.getLaunchIntentForPackage(info.packageName) == null
                        InstalledAppItem(
                            packageName = info.packageName,
                            label = label,
                            isSystemApp = isSys,
                            isProtectedSystem = protected.contains(info.packageName)
                        )
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
                protected to items
            }
            _uiState.update {
                it.copy(
                    protectedPackages = protectedPkgs,
                    installedApps = apps,
                    isLoadingApps = false
                )
            }
        }
    }

    fun toggleVpn() {
        viewModelScope.launch {
            if (_uiState.value.runtime.isActive) {
                app.stopAllVpn()
            } else {
                app.startPreferredVpnMode()
            }
        }
    }

    fun emergencyStopVpn() {
        viewModelScope.launch {
            app.emergencyStopVpn()
            val stillStuck = SystemVpnStateHelper.isSystemVpnActive(app)
            setBanner(
                if (stillStuck) {
                    "Vẫn phát hiện VPN hệ thống khác đang bật. Hãy mở Cài đặt VPN hệ thống để ngắt."
                } else {
                    "Đã ngắt khẩn cấp VPN và dọn sạch kết nối."
                }
            )
        }
    }

    fun reconnectWireGuard() {
        viewModelScope.launch {
            app.reconnectWireGuard()
            setBanner("Đang kết nối lại WireGuard...")
        }
    }

    fun applyHighSecurityPreset() {
        viewModelScope.launch {
            app.applyHighSecurityPreset()
            setBanner("Đã bật Bảo mật cao: AdGuard Family + DoH + đủ 5 nhóm lọc + chống rò DNS IPv6.")
        }
    }

    fun openSystemVpnSettings() {
        SystemVpnStateHelper.openSystemVpnSettings(app)
    }

    fun openDndSettings() {
        SystemVpnStateHelper.openDndSettings(app)
    }

    fun selectMode(mode: VpnMode) {
        viewModelScope.launch {
            prefsRepo.setVpnMode(mode)
            if (_uiState.value.runtime.isActive) {
                app.startPreferredVpnMode(overrideMode = mode)
            }
        }
    }

    fun selectDnsProvider(provider: DnsProvider) {
        viewModelScope.launch { prefsRepo.setDnsProvider(provider) }
    }

    fun setDnsRaceEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDnsRaceEnabled(enabled) }
    }

    fun setPreferDoh(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPreferDoh(enabled) }
    }

    fun setBlockIpv6DnsLeak(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockIpv6DnsLeak(enabled) }
    }

    fun setBlockAds(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockAdsTrackers(enabled) }
    }

    fun setBlockGambling(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockGambling(enabled) }
    }

    fun setBlockAdult(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockAdultNsfw(enabled) }
    }

    fun setBlockPiracy(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockPiracySpam(enabled) }
    }

    fun setBlockPhishing(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockPhishingMalware(enabled) }
    }

    fun saveWhitelistText(raw: String) {
        viewModelScope.launch {
            val parsed = DomainFilterEngine.parseMultiLineDomains(raw)
            prefsRepo.setCustomWhitelist(parsed)
            setBanner("Đã lưu ${parsed.size} tên miền Bỏ chặn.")
        }
    }

    fun saveBlacklistText(raw: String) {
        viewModelScope.launch {
            val parsed = DomainFilterEngine.parseMultiLineDomains(raw)
            prefsRepo.setCustomBlacklist(parsed)
            setBanner("Đã lưu ${parsed.size} tên miền Chặn riêng.")
        }
    }

    fun importDomainsIntoList(raw: String, isWhitelist: Boolean) {
        viewModelScope.launch {
            val imported = DomainFilterEngine.parseMultiLineDomains(raw)
            if (imported.isEmpty()) {
                setBanner("Tệp không chứa tên miền hợp lệ.")
                return@launch
            }
            val current = _uiState.value.prefs
            val merged = if (isWhitelist) current.customWhitelist + imported else current.customBlacklist + imported
            if (isWhitelist) prefsRepo.setCustomWhitelist(merged) else prefsRepo.setCustomBlacklist(merged)
            setBanner("Đã nhập ${imported.size} tên miền (${if (isWhitelist) "Bỏ chặn" else "Chặn riêng"}).")
        }
    }

    fun setGameFocusDuration(duration: GameFocusDuration) {
        viewModelScope.launch { prefsRepo.setGameFocusDuration(duration) }
    }

    fun toggleVpnBypassApp(pkg: String) {
        viewModelScope.launch { prefsRepo.toggleVpnBypassApp(pkg) }
    }

    fun clearVpnBypassApps() {
        viewModelScope.launch {
            prefsRepo.clearVpnBypassApps()
            setBanner("Đã bỏ chọn toàn bộ ứng dụng được bỏ qua.")
        }
    }

    fun upsertGameProfile(item: InstalledAppItem, launchMode: GameLaunchMode) {
        viewModelScope.launch {
            prefsRepo.upsertGameProfile(
                GameProfile(packageName = item.packageName, label = item.label, launchMode = launchMode)
            )
            setBanner("Đã lưu hồ sơ ${item.label} (${launchMode.shortLabel}).")
        }
    }

    fun removeGameProfile(packageName: String) {
        viewModelScope.launch {
            prefsRepo.removeGameProfile(packageName)
        }
    }

    fun launchGameWithProfile(profile: GameProfile) {
        viewModelScope.launch {
            val error = app.prepareAndLaunchGame(profile)
            if (error != null) {
                setBanner(error)
                return@launch
            }
            val launchIntent = runCatching {
                app.packageManager.getLaunchIntentForPackage(profile.packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }.getOrNull()
            if (launchIntent != null && runCatching { app.startActivity(launchIntent) }.isSuccess) {
                setBanner("Đang mở ${profile.label} (${profile.launchMode.shortLabel})...")
            } else {
                setBanner("Không thể mở ${profile.label} trên thiết bị.")
            }
        }
    }

    fun saveWireGuardConfig(profileName: String, rawConfig: String): Boolean {
        val parsed = WireGuardConfigParser.parse(rawConfig, profileName.ifBlank { "WireGuard.conf" })
        if (parsed.isFailure) {
            setBanner(parsed.exceptionOrNull()?.message ?: "Cấu hình WireGuard không hợp lệ.")
            return false
        }
        viewModelScope.launch {
            prefsRepo.saveWireGuardConfig(
                profileName = profileName.ifBlank { parsed.getOrThrow().endpoint },
                rawConfig = parsed.getOrThrow().rawConfig
            )
            setBanner("Đã lưu cấu hình WireGuard (${parsed.getOrThrow().endpoint}).")
        }
        return true
    }

    fun clearWireGuardConfig() {
        viewModelScope.launch {
            if (_uiState.value.runtime.activeMode == VpnMode.WIREGUARD && _uiState.value.runtime.isActive) {
                app.stopAllVpn()
            }
            prefsRepo.clearWireGuardConfig()
            setBanner("Đã xóa cấu hình WireGuard.")
        }
    }

    fun setWgForceFilterDns(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setWgForceFilterDns(enabled) }
    }

    fun setWgFilterDnsProvider(provider: DnsProvider) {
        viewModelScope.launch { prefsRepo.setWgFilterDnsProvider(provider) }
    }

    fun setWgKeepAlive25s(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setWgKeepAlive25s(enabled) }
    }

    fun setWgMtuMode(mode: WgMtuMode) {
        viewModelScope.launch { prefsRepo.setWgMtuMode(mode) }
    }

    fun raceDnsNow() {
        if (_uiState.value.runtime.isRacingDns) return
        app.vpnStateHolder.setRacingDns(true)
        viewModelScope.launch {
            val networkKind = withContext(Dispatchers.IO) {
                VpnNetworkMonitor(app) {}.detectCurrentKind()
            }
            val outcome = FastDnsProbe.raceAllProviders(networkKind = networkKind)
            val detail = outcome.latencyByProviderMs.entries.joinToString(" • ") { (provider, ms) ->
                val shortName = provider.label.substringBefore(' ')
                if (ms != null) "$shortName ${ms}ms" else "$shortName lỗi"
            }
            val winner = outcome.winner
            if (winner != null) {
                prefsRepo.setDnsProvider(winner)
                app.vpnStateHolder.setDnsRaceResult(
                    "Nhanh nhất (${networkKind.labelVi}): ${winner.label} — $detail"
                )
                setBanner("Đã chọn DNS nhanh nhất: ${winner.label} (${outcome.latencyByProviderMs[winner]} ms).")
            } else {
                app.vpnStateHolder.setDnsRaceResult("Không máy chủ DNS nào phản hồi (${networkKind.labelVi}).")
                setBanner("Không thể đua DNS — kiểm tra kết nối mạng.")
            }
        }
    }

    fun measureNetworkNow() {
        if (_uiState.value.runtime.isMeasuringNetwork) return
        val targetIp = _uiState.value.runtime.activeDnsIp
            .takeIf { _uiState.value.runtime.activeMode == VpnMode.DNS_FILTER && it.isNotBlank() && !it.contains(',') }
            ?: _uiState.value.prefs.dnsProvider.primaryIp
        app.vpnStateHolder.setMeasuringNetwork(true)
        viewModelScope.launch {
            val result = FastDnsProbe.measureNetworkQuality(
                targetDnsIp = targetIp,
                probeCount = 6,
                timeoutMs = 1500
            )
            app.vpnStateHolder.setNetworkQuality(result)
        }
    }

    fun openPrivateDnsSettings() {
        val primary = PrivateDnsAuditHelper.buildNetworkSettingsIntent()
        if (runCatching { app.startActivity(primary) }.isFailure) {
            runCatching { app.startActivity(PrivateDnsAuditHelper.buildFallbackSettingsIntent()) }
        }
    }

    fun openBatteryOptimization() {
        OemBatteryHelper.openBatteryOptimizationSettings(app)
    }

    fun openOemAutoStart() {
        OemBatteryHelper.openOemAutoStartSettings(app)
    }

    fun notifyMessage(msg: String) {
        setBanner(msg)
    }

    fun clearBanner() {
        _uiState.update { it.copy(messageBanner = null) }
    }

    private fun setBanner(msg: String) {
        _uiState.update { it.copy(messageBanner = msg) }
    }

    companion object {
        private val KNOWN_GAME_HINTS = listOf(
            "free fire", "freefire", "fc mobile", "fifa", "liên quân", "lien quan",
            "arena of valor", "pubg", "bgmi", "call of duty", "roblox", "genshin",
            "honkai", "mobile legends", "mlbb", "wild rift", "valorant", "clash",
            "minecraft", "efootball", "pes", "garena", "com.dts.freefire",
            "com.ea.gp.fifamobile", "com.garena.game.kgvn", "com.tencent.ig"
        )

        fun isLikelyGame(item: InstalledAppItem): Boolean {
            val haystack = "${item.label} ${item.packageName}".lowercase()
            return KNOWN_GAME_HINTS.any { haystack.contains(it) }
        }
    }
}
