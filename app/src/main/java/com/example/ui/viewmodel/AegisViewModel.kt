package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AegisApplication
import com.example.BuildConfig
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.example.system.OemBatteryHelper
import com.example.system.PrivateDnsAuditHelper
import com.example.system.PrivateDnsStatusSnapshot
import com.example.update.AppReleaseInfo
import com.example.update.InstallLaunchResult
import com.example.update.ReleaseCheckResult
import com.example.vpn.DomainFilterEngine
import com.example.vpn.FastDnsProbe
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
import java.io.File

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean
)

data class FilterListCounts(
    val adsCount: Int = 0,
    val gamblingCount: Int = 0,
    val phishingCount: Int = 0
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val label: String) : UpdateUiState
    data class Available(val release: AppReleaseInfo) : UpdateUiState
    data class Info(val message: String, val fallbackUrl: String? = null) : UpdateUiState
}

data class MainUiState(
    val prefs: AppPreferences = AppPreferences(),
    val runtime: VpnRuntimeState = VpnRuntimeState(),
    val filterCounts: FilterListCounts = FilterListCounts(),
    val installedApps: List<InstalledAppItem> = emptyList(),
    val isLoadingApps: Boolean = false,
    val privateDns: PrivateDnsStatusSnapshot = PrivateDnsStatusSnapshot(),
    val isIgnoringBattery: Boolean = true,
    val updateState: UpdateUiState = UpdateUiState.Idle,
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

    fun refreshSystemChecks() {
        val pdns = PrivateDnsAuditHelper.evaluateStatus(app)
        val ignoringBattery = OemBatteryHelper.isIgnoringBatteryOptimizations(app)
        _uiState.update {
            it.copy(
                privateDns = pdns,
                isIgnoringBattery = ignoringBattery
            )
        }
    }

    fun loadInstalledApps() {
        if (_uiState.value.isLoadingApps) return
        _uiState.update { it.copy(isLoadingApps = true) }
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = app.packageManager
                val list = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstalledApplications(0)
                    }
                }.getOrDefault(emptyList())

                list.asSequence()
                    .filter { it.packageName != app.packageName }
                    .filter { info ->
                        val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        val hasLauncher = pm.getLaunchIntentForPackage(info.packageName) != null
                        !isSys || hasLauncher
                    }
                    .map { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }
                            .getOrDefault(info.packageName)
                        val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        InstalledAppItem(
                            packageName = info.packageName,
                            label = label,
                            isSystemApp = isSys
                        )
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
            }
            _uiState.update { it.copy(installedApps = apps, isLoadingApps = false) }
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

    fun selectMode(mode: VpnMode) {
        viewModelScope.launch {
            prefsRepo.setVpnMode(mode)
            if (_uiState.value.runtime.isActive) {
                app.startPreferredVpnMode(overrideMode = mode)
            }
        }
    }

    fun selectDnsProvider(provider: DnsProvider) {
        viewModelScope.launch {
            prefsRepo.setDnsProvider(provider)
        }
    }

    fun setDnsRaceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setDnsRaceEnabled(enabled)
        }
    }

    fun setPreferDoh(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setPreferDoh(enabled)
        }
    }

    fun setBlockAds(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockAdsTrackers(enabled) }
    }

    fun setBlockGambling(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockGambling(enabled) }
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

    fun toggleGameFocusBlockedApp(pkg: String) {
        viewModelScope.launch { prefsRepo.toggleGameFocusBlockedApp(pkg) }
    }

    fun toggleVpnBypassApp(pkg: String) {
        viewModelScope.launch { prefsRepo.toggleVpnBypassApp(pkg) }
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
                rawConfig = rawConfig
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

    fun setWgMtuMode(mode: WgMtuMode) {
        viewModelScope.launch { prefsRepo.setWgMtuMode(mode) }
    }

    fun measureNetworkNow() {
        if (_uiState.value.runtime.isMeasuringNetwork) return
        val targetIp = _uiState.value.runtime.activeDnsIp
            .takeIf { _uiState.value.runtime.activeMode == VpnMode.DNS_FILTER && it.isNotBlank() && !it.contains(',') }
            ?: _uiState.value.prefs.dnsProvider.primaryIp
        app.vpnStateHolder.setMeasuringNetwork(true)
        viewModelScope.launch {
            val result = FastDnsProbe.measureNetworkQuality(targetDnsIp = targetIp)
            app.vpnStateHolder.setNetworkQuality(result)
        }
    }

    fun checkUpdates() {
        _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
        viewModelScope.launch {
            val res = app.appUpdateManager.checkLatestRelease(
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME
            )
            _uiState.update {
                it.copy(
                    updateState = when (res) {
                        is ReleaseCheckResult.Available -> UpdateUiState.Available(res.release)
                        is ReleaseCheckResult.UpToDate -> UpdateUiState.UpToDate(res.currentLabel)
                        is ReleaseCheckResult.Failure -> UpdateUiState.Info(res.reason, res.fallbackUrl)
                    }
                )
            }
        }
    }

    fun downloadRelease(release: AppReleaseInfo) {
        val result = app.appUpdateManager.enqueueApkDownload(release)
        result.fold(
            onSuccess = { (_, fileName) ->
                val msg = "Đang tải $fileName qua DownloadManager. Sau khi tải xong, bấm vào thông báo để cài đặt."
                _uiState.update { it.copy(updateState = UpdateUiState.Info(msg, release.htmlUrl)) }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        updateState = UpdateUiState.Info(
                            err.message ?: "Không tải được trực tiếp. Hãy mở GitHub Releases.",
                            release.htmlUrl
                        )
                    )
                }
            }
        )
    }

    fun tryInstallDownloadedApk(apkFile: File) {
        when (val res = app.appUpdateManager.launchApkInstaller(apkFile)) {
            InstallLaunchResult.LaunchedInstaller -> setBanner("Đang mở trình cài đặt hệ thống...")
            InstallLaunchResult.OpenedUnknownSourcesSettings ->
                setBanner("Hãy bật 'Cho phép từ nguồn này' rồi thử cài lại.")
            is InstallLaunchResult.Error -> setBanner(res.message)
        }
    }

    fun openReleasesPage(url: String? = null) {
        app.appUpdateManager.openReleasesPage(url ?: com.example.update.AppUpdateManager.RELEASES_URL)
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

    fun clearBanner() {
        _uiState.update { it.copy(messageBanner = null) }
    }

    private fun setBanner(msg: String) {
        _uiState.update { it.copy(messageBanner = msg) }
    }
}
