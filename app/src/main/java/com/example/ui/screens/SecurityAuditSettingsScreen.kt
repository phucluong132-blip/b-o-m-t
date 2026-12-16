package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PublicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tonality
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.BrowserUserAgentMode
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.PublicWifiProtectionMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateStatus
import com.example.vpn.AuditCheckItem
import com.example.vpn.AuditSeverity
import com.example.vpn.NetworkAuditReport
import java.util.Locale

@Composable
fun SecurityAuditSettingsScreen(
    preferences: UserSecurityPreferences,
    auditReport: NetworkAuditReport?,
    isAuditing: Boolean,
    appUpdateStatus: AppUpdateStatus,
    isIgnoringBatteryOptimizations: Boolean,
    onRunAudit: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    onSelectPublicWifiMode: (PublicWifiProtectionMode) -> Unit = {},
    onSelectDnsProvider: (DnsProvider) -> Unit,
    onToggleKillSwitchAlert: (Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleIpv6Protection: (Boolean) -> Unit,
    onRequestIgnoreBatteryOptimization: () -> Unit,
    onOpenAlwaysOnVpnSettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstallUpdate: (AppReleaseInfo) -> Unit,
    onInstallDownloadedApk: (String) -> Unit,
    onOpenRollbackPicker: () -> Unit,
    onToggleBrowserAdBlock: (Boolean) -> Unit = {},
    onToggleBrowserWebRtcBlock: (Boolean) -> Unit = {},
    onToggleBrowserHttpsOnly: (Boolean) -> Unit = {},
    onToggleBrowserThirdPartyCookies: (Boolean) -> Unit = {},
    onSelectBrowserUserAgent: (BrowserUserAgentMode) -> Unit = {},
    onClearBrowserData: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    VeloAmbientBackdrop(
        accentColor = veloColors.emerald,
        intensity = 0.5f,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Section 1: DNS / IP Leak & Wi-Fi Security Audit
                item {
                    Text(
                        text = strings.securityAuditTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (auditReport == null && !isAuditing) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.NetworkCheck,
                                        contentDescription = null,
                                        tint = veloColors.cyan,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = strings.auditIdleHint,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (auditReport != null) {
                                AuditSummaryHeader(report = auditReport)
                                auditReport.items.forEach { item ->
                                    AuditCheckCard(item = item)
                                }
                            }

                            Button(
                                onClick = onRunAudit,
                                enabled = !isAuditing,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = veloColors.emerald,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("run_audit_button")
                            ) {
                                if (isAuditing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = strings.auditingProgress,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = strings.runAuditButton,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.runAuditButton,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Security Settings, Appearance & Language
                item {
                    Text(
                        text = strings.settingsTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                // Theme Mode Switcher Card (System / Dark / Light)
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = when (preferences.themeMode) {
                                        AppThemeMode.DARK -> Icons.Filled.DarkMode
                                        AppThemeMode.LIGHT -> Icons.Filled.LightMode
                                        AppThemeMode.SYSTEM -> Icons.Filled.Tonality
                                    },
                                    contentDescription = strings.themeModeTitle,
                                    tint = veloColors.violet
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = strings.themeModeTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = strings.themeModeSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppThemeMode.entries.forEach { mode ->
                                    val label = when (mode) {
                                        AppThemeMode.SYSTEM -> strings.themeSystemLabel
                                        AppThemeMode.DARK -> strings.themeDarkLabel
                                        AppThemeMode.LIGHT -> strings.themeLightLabel
                                    }
                                    FilterChip(
                                        selected = preferences.themeMode == mode,
                                        onClick = { onSelectThemeMode(mode) },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("theme_chip_${mode.name}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Public Wi-Fi Auto-Protect Watchdog Card
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Wifi,
                                    contentDescription = strings.publicWifiModeTitle,
                                    tint = veloColors.amber
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = strings.publicWifiModeTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = strings.publicWifiModeSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PublicWifiProtectionMode.entries.forEach { mode ->
                                    val label = when (mode) {
                                        PublicWifiProtectionMode.OFF -> strings.publicWifiOffLabel
                                        PublicWifiProtectionMode.NOTIFY_ONLY -> strings.publicWifiNotifyLabel
                                        PublicWifiProtectionMode.AUTO_PROTECT -> strings.publicWifiAutoLabel
                                    }
                                    FilterChip(
                                        selected = preferences.publicWifiMode == mode,
                                        onClick = { onSelectPublicWifiMode(mode) },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("wifi_watchdog_chip_${mode.name}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Language Switcher Card (VI / EN)
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Language,
                                    contentDescription = strings.languageSettingTitle,
                                    tint = veloColors.cyan
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = strings.languageSettingTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppLanguage.entries.forEach { lang ->
                                    FilterChip(
                                        selected = preferences.language == lang,
                                        onClick = { onSelectLanguage(lang) },
                                        label = {
                                            Text(
                                                text = lang.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("lang_chip_${lang.code}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Encrypted DNS Provider Selection
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Dns,
                                    contentDescription = strings.dnsProviderTitle,
                                    tint = veloColors.emerald
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = strings.dnsProviderTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DnsProvider.entries.forEach { provider ->
                                val selected = preferences.dnsProvider == provider
                                val providerLabel = if (provider == DnsProvider.DEFAULT) {
                                    strings.dnsDefaultLabel
                                } else {
                                    provider.label
                                }
                                val providerSubtitle = if (provider == DnsProvider.DEFAULT) {
                                    strings.dnsDefaultDesc
                                } else {
                                    provider.dohUrl
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) veloColors.emeraldDim
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                        )
                                        .clickable { onSelectDnsProvider(provider) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                        .testTag("dns_provider_${provider.name}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = providerLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) veloColors.emerald else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = providerSubtitle,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = veloColors.emerald
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Browser Privacy & Anti-Leak Card
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = strings.browserPrivacySettingsTitle,
                                    tint = veloColors.cyan
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = strings.browserPrivacySettingsTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            BrowserSettingSwitchRow(
                                icon = Icons.Filled.Security,
                                title = strings.browserAdBlockTitle,
                                subtitle = strings.browserAdBlockDesc,
                                checked = preferences.browserAdBlockEnabled,
                                accent = veloColors.emerald,
                                onCheckedChange = onToggleBrowserAdBlock,
                                testTag = "settings_browser_adblock"
                            )
                            HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))
                            BrowserSettingSwitchRow(
                                icon = Icons.Filled.VisibilityOff,
                                title = strings.browserWebRtcTitle,
                                subtitle = strings.browserWebRtcDesc,
                                checked = preferences.browserWebRtcBlockEnabled,
                                accent = veloColors.cyan,
                                onCheckedChange = onToggleBrowserWebRtcBlock,
                                testTag = "settings_browser_webrtc"
                            )
                            HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))
                            BrowserSettingSwitchRow(
                                icon = Icons.Filled.Https,
                                title = strings.browserHttpsOnlyTitle,
                                subtitle = strings.browserHttpsOnlyDesc,
                                checked = preferences.browserHttpsOnlyEnabled,
                                accent = veloColors.emerald,
                                onCheckedChange = onToggleBrowserHttpsOnly,
                                testTag = "settings_browser_https_only"
                            )
                            HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))
                            BrowserSettingSwitchRow(
                                icon = Icons.Filled.Cookie,
                                title = strings.browserCookies3pTitle,
                                subtitle = strings.browserCookies3pDesc,
                                checked = preferences.browserBlockThirdPartyCookies,
                                accent = veloColors.amber,
                                onCheckedChange = onToggleBrowserThirdPartyCookies,
                                testTag = "settings_browser_cookies"
                            )

                            HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))

                            Text(
                                text = strings.browserUserAgentTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BrowserUserAgentMode.entries.forEach { mode ->
                                    val label = when (mode) {
                                        BrowserUserAgentMode.ANDROID -> strings.browserUaAndroid
                                        BrowserUserAgentMode.DESKTOP -> strings.browserUaDesktop
                                        BrowserUserAgentMode.PRIVATE -> strings.browserUaPrivate
                                    }
                                    FilterChip(
                                        selected = preferences.browserUserAgentMode == mode,
                                        onClick = { onSelectBrowserUserAgent(mode) },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_ua_chip_${mode.name}")
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = onClearBrowserData,
                                border = BorderStroke(1.dp, veloColors.crimson.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_clear_browser_data_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CleaningServices,
                                    contentDescription = strings.browserClearDataButton,
                                    tint = veloColors.crimson,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.browserClearDataButton,
                                    color = veloColors.crimson,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Kill Switch & IPv6 Leak Protection Toggles
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleKillSwitchAlert(!preferences.killSwitchAlertEnabled) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = strings.killSwitchTitle,
                                    tint = veloColors.amber
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.killSwitchTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = strings.killSwitchDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = preferences.killSwitchAlertEnabled,
                                    onCheckedChange = onToggleKillSwitchAlert,
                                    modifier = Modifier.testTag("toggle_kill_switch"),
                                    colors = SwitchDefaults.colors(checkedTrackColor = veloColors.amber)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleIpv6Protection(!preferences.ipv6LeakProtection) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PublicOff,
                                    contentDescription = strings.ipv6ShieldTitle,
                                    tint = veloColors.cyan
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.ipv6ShieldTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = strings.ipv6ShieldDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = preferences.ipv6LeakProtection,
                                    onCheckedChange = onToggleIpv6Protection,
                                    modifier = Modifier.testTag("toggle_ipv6_protection"),
                                    colors = SwitchDefaults.colors(checkedTrackColor = veloColors.cyan)
                                )
                            }
                        }
                    }
                }

                // Xiaomi HyperOS / Background Persistence Keep-Alive Card
                item {
                    BatteryOptimizationCard(
                        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                        autoReconnectEnabled = preferences.autoReconnectEnabled,
                        onToggleAutoReconnect = onToggleAutoReconnect,
                        onRequestIgnoreBatteryOptimization = onRequestIgnoreBatteryOptimization,
                        onOpenAlwaysOnVpnSettings = onOpenAlwaysOnVpnSettings,
                        onOpenAutoStartSettings = onOpenAutoStartSettings
                    )
                }

                // In-App Official Self-Updater (hidden repository slug)
                item {
                    AppUpdateSectionCard(
                        updateStatus = appUpdateStatus,
                        onCheckForUpdates = onCheckForUpdates,
                        onUpdateNow = onDownloadAndInstallUpdate,
                        onInstallNow = onInstallDownloadedApk,
                        onOpenRollbackPicker = onOpenRollbackPicker
                    )
                }

                item {
                    Text(
                        text = strings.notificationInfoNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                item { Spacer(modifier = Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun BatteryOptimizationCard(
    isIgnoringBatteryOptimizations: Boolean,
    autoReconnectEnabled: Boolean,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onRequestIgnoreBatteryOptimization: () -> Unit,
    onOpenAlwaysOnVpnSettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val accent = if (isIgnoringBatteryOptimizations) veloColors.emerald else veloColors.amber

    VeloGlassCard(
        borderColor = accent.copy(alpha = 0.55f),
        modifier = Modifier.testTag("battery_optimization_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.BatteryChargingFull,
                        contentDescription = strings.batteryOptTitle,
                        tint = accent
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = strings.batteryOptTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (isIgnoringBatteryOptimizations) strings.batteryOptGrantedBadge else strings.batteryOptNeedsBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = accent,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = strings.batteryOptDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .clickable { onToggleAutoReconnect(!autoReconnectEnabled) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Autorenew,
                    contentDescription = strings.autoReconnectTitle,
                    tint = veloColors.emerald
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.autoReconnectTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.autoReconnectDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = autoReconnectEnabled,
                    onCheckedChange = onToggleAutoReconnect,
                    modifier = Modifier.testTag("toggle_auto_reconnect"),
                    colors = SwitchDefaults.colors(checkedTrackColor = veloColors.emerald)
                )
            }

            if (isIgnoringBatteryOptimizations) {
                OutlinedButton(
                    onClick = onRequestIgnoreBatteryOptimization,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("ignore_battery_optimization_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = veloColors.emerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.batteryOptSettingsButton,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Button(
                    onClick = onRequestIgnoreBatteryOptimization,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = veloColors.amber,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("ignore_battery_optimization_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.BatteryChargingFull,
                        contentDescription = strings.batteryOptButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.batteryOptButton,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenAlwaysOnVpnSettings,
                border = BorderStroke(1.dp, veloColors.cyan.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("always_on_vpn_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.VpnKey,
                    contentDescription = strings.alwaysOnVpnButton,
                    tint = veloColors.cyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.alwaysOnVpnButton,
                    color = veloColors.cyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onOpenAutoStartSettings,
                border = BorderStroke(1.dp, veloColors.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("autostart_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = strings.autostartSettingsButton,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.autostartSettingsButton,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(veloColors.cyanDim)
                    .padding(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = veloColors.cyan,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.hyperOsRecentsLockTip,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AppUpdateSectionCard(
    updateStatus: AppUpdateStatus,
    onCheckForUpdates: () -> Unit,
    onUpdateNow: (AppReleaseInfo) -> Unit,
    onInstallNow: (String) -> Unit,
    onOpenRollbackPicker: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val isChecking = updateStatus is AppUpdateStatus.Checking
    val isDownloading = updateStatus is AppUpdateStatus.Downloading

    VeloGlassCard(
        borderColor = if (updateStatus is AppUpdateStatus.UpdateAvailable || updateStatus is AppUpdateStatus.ReadyToInstall) {
            veloColors.emerald.copy(alpha = 0.55f)
        } else {
            veloColors.glassBorder
        },
        modifier = Modifier.testTag("app_update_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = strings.appUpdateTitle,
                        tint = veloColors.cyan
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = strings.appUpdateTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${strings.appUpdateCurrentVersionLabel}: v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = veloColors.cyanDim
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = veloColors.cyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("official_update_channel_badge"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = strings.appUpdateOfficialBadge,
                    tint = veloColors.emerald,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.appUpdateOfficialChannelDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = veloColors.emeraldDim
                ) {
                    Text(
                        text = strings.appUpdateOfficialBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = veloColors.emerald,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            when (updateStatus) {
                AppUpdateStatus.Idle -> Unit
                AppUpdateStatus.Checking -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = veloColors.cyan
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = strings.appUpdateCheckingProgress,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is AppUpdateStatus.UpToDate -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(veloColors.emeraldDim)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = veloColors.emerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${strings.appUpdateUpToDate} (v${updateStatus.currentVersion})",
                            style = MaterialTheme.typography.bodySmall,
                            color = veloColors.emerald
                        )
                    }
                }
                is AppUpdateStatus.UpdateAvailable -> {
                    val release = updateStatus.release
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(veloColors.emeraldDim)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${strings.appUpdateAvailableTitle}: ${release.tagName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = veloColors.emerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (release.apkSizeBytes > 0L) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.1f MB",
                                        release.apkSizeBytes / (1024.0 * 1024.0)
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (release.releaseNotes.isNotBlank()) {
                            Text(
                                text = release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { onUpdateNow(release) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = veloColors.emerald,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDownload,
                                contentDescription = strings.appUpdateNowButton,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.appUpdateNowButton)
                        }
                    }
                }
                is AppUpdateStatus.Downloading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = String.format(
                                Locale.getDefault(),
                                strings.appUpdateDownloadingFormat,
                                updateStatus.progressPercent
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = veloColors.cyan
                        )
                        LinearProgressIndicator(
                            progress = { (updateStatus.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = veloColors.cyan
                        )
                    }
                }
                is AppUpdateStatus.ReadyToInstall -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(veloColors.emeraldDim)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${strings.appUpdateReadyToInstall}: ${updateStatus.release.apkName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = veloColors.emerald
                        )
                        Button(
                            onClick = { onInstallNow(updateStatus.apkFilePath) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = veloColors.emerald,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("install_apk_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = strings.appUpdateInstallNowButton,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.appUpdateInstallNowButton)
                        }
                    }
                }
                is AppUpdateStatus.Error -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(veloColors.amberDim)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = veloColors.amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = updateStatus.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = veloColors.amber
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onCheckForUpdates,
                enabled = !isChecking && !isDownloading,
                border = BorderStroke(1.dp, veloColors.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("check_update_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = strings.appUpdateCheckButton,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.appUpdateCheckButton)
            }

            OutlinedButton(
                onClick = onOpenRollbackPicker,
                enabled = !isChecking && !isDownloading,
                border = BorderStroke(1.dp, veloColors.amber.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("rollback_version_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = strings.rollbackOpenButton,
                    tint = veloColors.amber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.rollbackOpenButton,
                    color = veloColors.amber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AuditSummaryHeader(report: NetworkAuditReport) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val scoreColor = when {
        report.overallScore >= 85 -> veloColors.emerald
        report.overallScore >= 60 -> veloColors.amber
        else -> veloColors.crimson
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = report.transportLabel,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "IP: ${report.publicIp}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (report.isp.isNotBlank()) {
                Text(
                    text = "${strings.auditIspLabel}: ${report.isp}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (report.vpnActive) strings.auditVpnDnsActiveBadge else strings.auditVpnDnsOffBadge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (report.vpnActive) veloColors.emerald else veloColors.amber
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = scoreColor.copy(alpha = 0.16f)
        ) {
            Text(
                text = "${report.overallScore}/100",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = scoreColor,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun AuditCheckCard(item: AuditCheckItem) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val (color, icon, badge) = when (item.severity) {
        AuditSeverity.SECURE -> Triple(veloColors.emerald, Icons.Filled.CheckCircle, strings.secureStatus)
        AuditSeverity.WARNING -> Triple(veloColors.amber, Icons.Filled.WarningAmber, strings.warningStatus)
        AuditSeverity.INFO -> Triple(veloColors.cyan, Icons.Filled.Info, strings.infoStatus)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = badge,
            tint = color,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = color
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BrowserSettingSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = accent
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(checkedTrackColor = accent)
        )
    }
}
