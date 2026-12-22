package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tonality
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.system.AppLockAvailability
import com.example.ui.components.AppLockCard
import com.example.ui.components.AppUpdateSectionCard
import com.example.ui.components.ConfigBackupCard
import com.example.ui.components.HotspotProxyCard
import com.example.ui.components.NetworkAccelerationCard
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloCollapsibleSectionHeader
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateStatus
import com.example.vpn.HotspotProxyState

@Composable
fun SettingsScreen(
    preferences: UserSecurityPreferences,
    isIgnoringBatteryOptimizations: Boolean,
    appLockAvailability: AppLockAvailability,
    appUpdateStatus: AppUpdateStatus,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onSetAppLockPinHash: (String) -> Unit = {},
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleAutoRestoreOnBoot: (Boolean) -> Unit = {},
    onRequestIgnoreBatteryOptimization: () -> Unit,
    onOpenAlwaysOnVpnSettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onStartUpdateDownload: (AppReleaseInfo) -> Unit,
    onOpenUpdateInBrowser: (AppReleaseInfo) -> Unit,
    onCancelUpdateDownload: (Long) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenRollbackPicker: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    hotspotProxyState: HotspotProxyState = HotspotProxyState(),
    onToggleHotspotProxy: (Boolean) -> Unit = {},
    fastestDnsName: String = "",
    fastestDnsPingMs: Int = 0,
    isMeasuringFastestDns: Boolean = false,
    onToggleNetworkAcceleration: (Boolean) -> Unit = {},
    onRetestFastestDns: () -> Unit = {},
    onClearDnsCache: () -> Unit = {},
    onSelectMtuMode: (Int) -> Unit = {},
    onToggleDnsRace: (Boolean) -> Unit = {},
    onToggleFastPath: (Boolean) -> Unit = {},
    onOpenServers: (() -> Unit)? = null,
    onOpenSecurity: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    var appearanceExpanded by rememberSaveable { mutableStateOf(false) }
    var appLockBatteryExpanded by rememberSaveable { mutableStateOf(false) }
    var backupExpanded by rememberSaveable { mutableStateOf(false) }
    var aboutUpdateExpanded by rememberSaveable { mutableStateOf(false) }
    var privacyExpanded by rememberSaveable { mutableStateOf(false) }

    val themeLabel = when (preferences.themeMode) {
        AppThemeMode.SYSTEM -> strings.themeSystemLabel
        AppThemeMode.DARK -> strings.themeDarkLabel
        AppThemeMode.LIGHT -> strings.themeLightLabel
    }
    val appearanceSummary = "$themeLabel • ${preferences.language.label}"
    val githubReleasesUrl = "https://github.com/${AppUpdateManager.DEFAULT_UPDATE_REPO}/releases"
    val githubIssuesUrl = "https://github.com/${AppUpdateManager.DEFAULT_UPDATE_REPO}/issues"

    VeloAmbientBackdrop(
        accentColor = veloColors.emerald,
        intensity = 0f,
        modifier = modifier
    ) {
        val emeraldChipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = veloColors.emeraldDim,
            selectedLabelColor = veloColors.emerald,
            selectedLeadingIconColor = veloColors.emerald
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("settings_screen_list"),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.settingsScreenTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = strings.settingsScreenSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Group 1: Phát Wi-Fi (Hotspot Proxy — OFF by default for max speed)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.settingsSectionHotspotTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = veloColors.emerald,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        HotspotProxyCard(
                            proxyState = hotspotProxyState,
                            onToggleProxy = onToggleHotspotProxy
                        )
                    }
                }

                // Group 2: TCP/UDP Fast Path & DoH/UDP + DNS Servers shortcut
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.settingsSectionFastPathTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = veloColors.emerald,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        NetworkAccelerationCard(
                            enabled = preferences.networkAccelerationEnabled,
                            fastestDnsName = fastestDnsName,
                            fastestDnsPingMs = fastestDnsPingMs,
                            isMeasuring = isMeasuringFastestDns,
                            onToggleEnabled = onToggleNetworkAcceleration,
                            onRetestClick = onRetestFastestDns,
                            onClearDnsCache = onClearDnsCache,
                            preferredMtuMode = preferences.preferredMtuMode,
                            onSelectMtuMode = onSelectMtuMode,
                            dnsRaceEnabled = preferences.dnsRaceEnabled,
                            onToggleDnsRace = onToggleDnsRace,
                            tcpUdpFastPathEnabled = preferences.tcpUdpFastPathEnabled,
                            onToggleFastPath = onToggleFastPath
                        )
                        if (onOpenServers != null) {
                            SettingsShortcutRowCard(
                                icon = Icons.Filled.Dns,
                                title = strings.settingsOpenDnsServersTitle,
                                subtitle = strings.settingsOpenDnsServersSummary,
                                onClick = onOpenServers,
                                testTag = "settings_open_servers_row"
                            )
                        }
                    }
                }

                // Group 3: General Settings & Fake GPS / Security
                if (onOpenSecurity != null) {
                    item {
                        SettingsShortcutRowCard(
                            icon = Icons.Filled.LocationOn,
                            title = strings.settingsOpenSecurityFakeGpsTitle,
                            subtitle = strings.settingsOpenSecurityFakeGpsSummary,
                            onClick = onOpenSecurity,
                            testTag = "settings_open_security_row"
                        )
                    }
                }

                // 1. Appearance & Language
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.Palette,
                        title = strings.settingsSectionAppearanceTitle,
                        summary = appearanceSummary,
                        expanded = appearanceExpanded,
                        onToggle = { appearanceExpanded = !appearanceExpanded },
                        testTag = "settings_section_appearance_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = appearanceExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        VeloGlassCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = when (preferences.themeMode) {
                                            AppThemeMode.DARK -> Icons.Filled.DarkMode
                                            AppThemeMode.LIGHT -> Icons.Filled.LightMode
                                            AppThemeMode.SYSTEM -> Icons.Filled.Tonality
                                        },
                                        contentDescription = strings.themeModeTitle,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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
                                            colors = emeraldChipColors,
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall,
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

                                HorizontalDivider(color = veloColors.subtleDivider)

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.Language,
                                        contentDescription = strings.languageSettingTitle,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                            colors = emeraldChipColors,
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
                }

                // 2. App Lock & Background Battery
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.Lock,
                        title = strings.settingsSectionAppLockBatteryTitle,
                        summary = strings.settingsSectionAppLockBatterySummary,
                        badgeText = if (preferences.appLockEnabled) "ON" else null,
                        expanded = appLockBatteryExpanded,
                        onToggle = { appLockBatteryExpanded = !appLockBatteryExpanded },
                        testTag = "settings_section_lock_battery_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = appLockBatteryExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppLockCard(
                                enabled = preferences.appLockEnabled,
                                availability = appLockAvailability,
                                pinHash = preferences.appLockPinHash,
                                onToggle = onToggleAppLock,
                                onSetPinHash = onSetAppLockPinHash
                            )
                            SettingsBatteryKeepAliveCard(
                                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                autoReconnectEnabled = preferences.autoReconnectEnabled,
                                autoRestoreOnBootEnabled = preferences.autoRestoreOnBootEnabled,
                                onToggleAutoReconnect = onToggleAutoReconnect,
                                onToggleAutoRestoreOnBoot = onToggleAutoRestoreOnBoot,
                                onRequestIgnoreBatteryOptimization = onRequestIgnoreBatteryOptimization,
                                onOpenAlwaysOnVpnSettings = onOpenAlwaysOnVpnSettings,
                                onOpenAutoStartSettings = onOpenAutoStartSettings
                            )
                        }
                    }
                }

                // 3. JSON Backup & Restore
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.Save,
                        title = strings.settingsSectionBackupTitle,
                        summary = strings.settingsSectionBackupSummary,
                        expanded = backupExpanded,
                        onToggle = { backupExpanded = !backupExpanded },
                        testTag = "settings_section_backup_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = backupExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        ConfigBackupCard(
                            onExportJson = onExportBackupJson,
                            onImportJson = onImportBackupJson
                        )
                    }
                }

                // 4. Updates, About, Privacy & Feedback
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.SystemUpdate,
                        title = strings.settingsSectionAboutUpdateTitle,
                        summary = String.format(
                            strings.settingsSectionAboutUpdateSummaryFormat,
                            BuildConfig.VERSION_NAME
                        ),
                        badgeText = if (appUpdateStatus is AppUpdateStatus.UpdateAvailable) "NEW" else "v${BuildConfig.VERSION_NAME}",
                        expanded = aboutUpdateExpanded,
                        onToggle = { aboutUpdateExpanded = !aboutUpdateExpanded },
                        testTag = "settings_section_about_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = aboutUpdateExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppUpdateSectionCard(
                                updateStatus = appUpdateStatus,
                                onCheckForUpdates = onCheckForUpdates,
                                onStartUpdateDownload = onStartUpdateDownload,
                                onOpenUpdateInBrowser = onOpenUpdateInBrowser,
                                onCancelUpdateDownload = onCancelUpdateDownload,
                                onOpenDownloads = onOpenDownloads,
                                onOpenRollbackPicker = onOpenRollbackPicker
                            )

                            VeloGlassCard {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${strings.appTitle} v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (onOpenAbout != null) {
                                        OutlinedButton(
                                            onClick = onOpenAbout,
                                            border = BorderStroke(1.dp, veloColors.glassBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("settings_open_about_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Info,
                                                contentDescription = strings.settingsOpenAboutTitle,
                                                tint = veloColors.emerald,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(strings.settingsOpenAboutTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onOpenWhatsNew,
                                        border = BorderStroke(1.dp, veloColors.glassBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_whats_new_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Info,
                                            contentDescription = strings.aboutWhatsNewButton,
                                            tint = veloColors.emerald,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(strings.aboutWhatsNewButton, maxLines = 1)
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(
                                                        Intent.EXTRA_TEXT,
                                                        String.format(
                                                            strings.aboutShareGitHubMessageFormat,
                                                            BuildConfig.VERSION_NAME,
                                                            githubReleasesUrl
                                                        )
                                                    )
                                                }
                                                runCatching {
                                                    context.startActivity(
                                                        Intent.createChooser(shareIntent, strings.aboutShareGitHubButton)
                                                    )
                                                }
                                            },
                                            border = BorderStroke(1.dp, veloColors.glassBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("settings_share_github_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Share,
                                                contentDescription = strings.aboutShareGitHubButton,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = strings.aboutShareGitHubButton,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(githubIssuesUrl)).apply {
                                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                    )
                                                }
                                            },
                                            border = BorderStroke(1.dp, veloColors.glassBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("settings_report_issue_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.BugReport,
                                                contentDescription = strings.aboutReportIssueButton,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = strings.aboutReportIssueButton,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            // Collapsible Privacy & Licenses card
                            VeloCollapsibleSectionHeader(
                                icon = Icons.Filled.PrivacyTip,
                                title = strings.aboutPrivacyLicensesTitle,
                                summary = strings.aboutPrivacyLicensesSummary,
                                expanded = privacyExpanded,
                                onToggle = { privacyExpanded = !privacyExpanded },
                                testTag = "settings_privacy_licenses_header"
                            )
                            AnimatedVisibility(visible = privacyExpanded) {
                                VeloGlassCard {
                                    Text(
                                        text = strings.aboutPrivacyLocalOnlyBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsShortcutRowCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val veloColors = VeloTheme.colors
    VeloGlassCard(
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = veloColors.emerald,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsBatteryKeepAliveCard(
    isIgnoringBatteryOptimizations: Boolean,
    autoReconnectEnabled: Boolean,
    autoRestoreOnBootEnabled: Boolean,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleAutoRestoreOnBoot: (Boolean) -> Unit,
    onRequestIgnoreBatteryOptimization: () -> Unit,
    onOpenAlwaysOnVpnSettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val statusAccent = if (isIgnoringBatteryOptimizations) veloColors.emerald else veloColors.amber

    VeloGlassCard(modifier = Modifier.testTag("settings_battery_keepalive_card")) {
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                    color = statusAccent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (isIgnoringBatteryOptimizations) strings.batteryOptGrantedBadge else strings.batteryOptNeedsBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = statusAccent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onToggleAutoReconnect(!autoReconnectEnabled) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Autorenew,
                    contentDescription = strings.autoReconnectTitle,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = autoReconnectEnabled,
                    onCheckedChange = onToggleAutoReconnect,
                    modifier = Modifier.testTag("toggle_auto_reconnect"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = veloColors.emerald
                    )
                )
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onToggleAutoRestoreOnBoot(!autoRestoreOnBootEnabled) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.VpnKey,
                    contentDescription = strings.autoRestoreBootTitle,
                    tint = if (autoRestoreOnBootEnabled) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.autoRestoreBootTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.autoRestoreBootDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = autoRestoreOnBootEnabled,
                    onCheckedChange = onToggleAutoRestoreOnBoot,
                    modifier = Modifier.testTag("toggle_auto_restore_boot"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = veloColors.emerald
                    )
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
                    Text(strings.batteryOptSettingsButton, maxLines = 1)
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
                    Text(strings.batteryOptButton, maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenAutoStartSettings,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_autostart_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = strings.autostartSettingsButton,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.autostartSettingsButton,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onOpenAlwaysOnVpnSettings,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_always_on_vpn_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.VpnKey,
                        contentDescription = strings.alwaysOnVpnButton,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.alwaysOnVpnButton,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
