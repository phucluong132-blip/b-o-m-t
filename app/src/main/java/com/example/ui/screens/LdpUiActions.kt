package com.example.ui.screens

import androidx.compose.runtime.Immutable
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.LiquidEffectLevel
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.example.ui.viewmodel.InstalledAppItem
import com.example.vpn.BulkPasteReport

/**
 * Immutable callback holders for the 3 top-level tabs.
 * Keeping Composable signatures to (state, actions) dramatically reduces JIT bytecode size,
 * parameter allocation, and recomposition churn across tab switches.
 */
@Immutable
data class HomeTabActions(
    val onTogglePower: () -> Unit,
    val onEmergencyStop: () -> Unit,
    val onOpenSystemVpnSettings: () -> Unit,
    val onOpenPrivateDnsSettings: () -> Unit,
    val onOpenVpnSettingsDirect: () -> Unit,
    val onSelectMode: (VpnMode) -> Unit,
    val onPauseDns: (Int) -> Unit,
    val onResumeDns: () -> Unit,
    val onExtendGameFocus30m: () -> Unit,
    val onPauseGame5m: () -> Unit,
    val onResumeGameNow: () -> Unit,
    val onSelectDnsProvider: (DnsProvider) -> Unit,
    val onSelectCustomDns: (String?) -> Unit,
    val onSaveCustomDns: (String?, String, String, String, String) -> String?,
    val onDeleteCustomDns: (String) -> Unit,
    val onSelectDnsProtocol: (DnsProtocol) -> Unit,
    val onToggleDnsLogEnabled: (Boolean) -> Unit,
    val onSelectDnsLogCapacity: (Int) -> Unit,
    val onExportDnsLogTxt: () -> Unit,
    val onExportDnsLogCsv: () -> Unit,
    val onDnsLogDialogOpenChanged: (Boolean) -> Unit,
    val onClearDnsLog: () -> Unit,
    val onQuickAllowDomain: (String) -> Unit,
    val onQuickBlockDomain: (String) -> Unit,
    val onImportWgFile: () -> Unit,
    val onSaveWgProfile: (String?, String, String, String) -> String?,
    val onSelectWgProfile: (String) -> Unit,
    val onDuplicateWgProfile: (String) -> Unit,
    val onRenameWgProfile: (String, String) -> Unit,
    val onExportWgConfig: (String) -> Unit,
    val onDeleteWgProfile: (String) -> Unit,
    val onQuickProbeWg: (String) -> Unit,
    val onReconnectWg: () -> Unit,
    val onDismissCaptiveHint: () -> Unit,
    val onRunSelfTest: () -> Unit,
    val onClearSelfTest: () -> Unit,
    val onOpenBypassApps: () -> Unit
)

@Immutable
data class FilterTabActions(
    val onEnsureAppsLoaded: () -> Unit,
    val onToggleAds: (Boolean) -> Unit,
    val onToggleGambling: (Boolean) -> Unit,
    val onToggleAdult: (Boolean) -> Unit,
    val onTogglePiracy: (Boolean) -> Unit,
    val onTogglePhishing: (Boolean) -> Unit,
    val onAddAllowRule: (String) -> Boolean,
    val onRemoveAllowRule: (String) -> Unit,
    val onAddBlockRule: (String) -> Boolean,
    val onRemoveBlockRule: (String) -> Unit,
    val onClearCustomRuleError: () -> Unit,
    val onApplyBulkPaste: (String, Boolean) -> BulkPasteReport,
    val onExportCustomRulesTxt: (Boolean) -> Unit,
    val onImportWhitelistTxt: () -> Unit,
    val onImportBlacklistTxt: () -> Unit,
    val onAddBlocklistSource: (String, String) -> String?,
    val onToggleBlocklistSource: (String, Boolean) -> Unit,
    val onRemoveBlocklistSource: (String) -> Unit,
    val onUpdateBlocklistsNow: () -> Unit,
    val onDownloadBigBlocklists: () -> Unit,
    val onClearBlocklistCache: () -> Unit,
    val onSelectGameFocusDuration: (GameFocusDuration) -> Unit,
    val onSetCustomGameFocusMinutes: (Int) -> Unit,
    val onToggleBypassApp: (String) -> Unit,
    val onClearBypassApps: () -> Unit,
    val onUpsertGameProfile: (InstalledAppItem, GameLaunchMode, String?, GameFocusDuration) -> Unit,
    val onRemoveGameProfile: (String) -> Unit,
    val onLaunchGame: (GameProfile) -> Unit,
    val onRunSelfTest: () -> Unit,
    val onClearSelfTest: () -> Unit
)

@Immutable
data class SettingsTabActions(
    val onSelectDnsProtocol: (DnsProtocol) -> Unit,
    val onSelectDnsProvider: (DnsProvider) -> Unit,
    val onSelectSecondaryDns: (DnsProvider?) -> Unit,
    val onSelectCustomDns: (String?) -> Unit,
    val onSaveCustomDns: (String?, String, String, String, String) -> String?,
    val onDeleteCustomDns: (String) -> Unit,
    val onToggleNetworkOverride: (Boolean) -> Unit,
    val onToggleHaptic: (Boolean) -> Unit,
    val onSelectLiquidEffectLevel: (LiquidEffectLevel) -> Unit,
    val onOpenBypassApps: () -> Unit,
    val onImportWgFile: () -> Unit,
    val onSaveWgProfile: (String?, String, String, String) -> String?,
    val onSelectWgProfile: (String) -> Unit,
    val onBenchmarkFastestDns: () -> Unit,
    val onDuplicateWgProfile: (String) -> Unit,
    val onRenameWgProfile: (String, String) -> Unit,
    val onExportWgConfig: (String) -> Unit,
    val onDeleteWgProfile: (String) -> Unit,
    val onQuickProbeWg: (String) -> Unit,
    val onToggleWgFilterDns: (Boolean) -> Unit,
    val onToggleWgKeepAlive: (Boolean) -> Unit,
    val onToggleWgAutoReconnect: (Boolean) -> Unit,
    val onSelectWgMtu: (WgMtuMode) -> Unit,
    val onOpenPrivateDnsSettings: () -> Unit,
    val onOpenDndSettings: () -> Unit,
    val onOpenBatteryOptimization: () -> Unit,
    val onOpenOemAutoStart: () -> Unit,
    val onRequestNotifPermission: () -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onToggleNotifLiveStats: (Boolean) -> Unit,
    val onToggleNotifAlerts: (Boolean) -> Unit,
    val onToggleNotifDangerous: (Boolean) -> Unit,
    val onToggleStrictFailClosed: (Boolean) -> Unit,
    val onToggleDnsLogEnabled: (Boolean) -> Unit,
    val onSelectDnsLogCapacity: (Int) -> Unit,
    val onExportDnsLogTxt: () -> Unit,
    val onExportDnsLogCsv: () -> Unit,
    val onDnsLogDialogOpenChanged: (Boolean) -> Unit,
    val onClearDnsLog: () -> Unit,
    val onQuickAllowDomain: (String) -> Unit,
    val onQuickBlockDomain: (String) -> Unit,
    val onCheckLeak: () -> Unit,
    val onRaceDnsNow: () -> Unit,
    val onMeasureNetwork: () -> Unit,
    val onToggleBlockIpv6Leak: (Boolean) -> Unit,
    val onRequestAddQsTile: () -> Unit,
    val onExportBackupJson: () -> Unit,
    val onImportBackupJson: () -> Unit,
    val onConfirmBackupImport: () -> Unit,
    val onDismissBackupPreview: () -> Unit,
    val onResetCustomRules: () -> Unit,
    val onResetDnsProtocol: () -> Unit,
    val onResetHistoryStats: () -> Unit,
    val onClearDnsCacheOnly: () -> Unit,
    val onClearBlocklistCacheOnly: () -> Unit,
    val onRefreshHealth: () -> Unit,
    val onExportDiagnosticReport: () -> Unit,
    val onCheckForUpdates: () -> Unit,
    val onDownloadAndInstallUpdate: (com.example.system.UpdateReleaseInfo) -> Unit,
    val onCancelUpdateDownload: () -> Unit,
    val onRetryInstallApk: () -> Unit,
    val onOpenUnknownSourcesSettings: () -> Unit,
    val onToggleAutoCheckUpdate24h: (Boolean) -> Unit,
    val onEmergencyStopAndClear: () -> Unit
)
