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
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PublicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tonality
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.PublicWifiProtectionMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.vpn.AuditCheckItem
import com.example.vpn.AuditSeverity
import com.example.vpn.NetworkAuditReport
import com.example.vpn.QuickDnsLatencyResult

@Composable
fun SecurityAuditSettingsScreen(
    preferences: UserSecurityPreferences,
    auditReport: NetworkAuditReport?,
    isAuditing: Boolean,
    isIgnoringBatteryOptimizations: Boolean,
    quickDnsResult: QuickDnsLatencyResult? = null,
    isCheckingQuickDns: Boolean = false,
    onRunQuickDnsCheck: () -> Unit = {},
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
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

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
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 96.dp),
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
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(26.dp)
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

                            OutlinedButton(
                                onClick = onRunQuickDnsCheck,
                                enabled = !isCheckingQuickDns,
                                border = BorderStroke(1.dp, veloColors.glassBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_dns_leak_check_button")
                            ) {
                                if (isCheckingQuickDns) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(strings.quickDnsChecking, maxLines = 1)
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Dns,
                                        contentDescription = strings.quickDnsTestButton,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.quickDnsTestButton,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            quickDnsResult?.let { dnsRes ->
                                val statusTint = if (dnsRes.dnsLeakFree) veloColors.emerald else veloColors.amber
                                val statusText = if (dnsRes.dnsLeakFree) {
                                    String.format(strings.quickDnsLeakFreeFormat, dnsRes.latencyMs, dnsRes.activeDnsDisplay)
                                } else {
                                    String.format(strings.quickDnsLeakWarningFormat, dnsRes.latencyMs, dnsRes.activeDnsDisplay)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(statusTint.copy(alpha = 0.12f))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (dnsRes.dnsLeakFree) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                                        contentDescription = null,
                                        tint = statusTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = statusTint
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

                // Appearance & Language (Grouped)
                item {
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
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                PublicWifiProtectionMode.entries.forEach { mode ->
                                    val label = when (mode) {
                                        PublicWifiProtectionMode.OFF -> strings.publicWifiOffLabel
                                        PublicWifiProtectionMode.NOTIFY_ONLY -> strings.publicWifiNotifyLabel
                                        PublicWifiProtectionMode.AUTO_PROTECT -> strings.publicWifiAutoLabel
                                    }
                                    FilterChip(
                                        selected = preferences.publicWifiMode == mode,
                                        onClick = { onSelectPublicWifiMode(mode) },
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
                                            .testTag("wifi_watchdog_chip_${mode.name}")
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
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = strings.dnsProviderTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                DnsProvider.entries.forEachIndexed { index, provider ->
                                    if (index > 0) {
                                        HorizontalDivider(color = veloColors.subtleDivider)
                                    }
                                    val selected = preferences.dnsProvider == provider
                                    val providerLabel = if (provider == DnsProvider.DEFAULT) {
                                        strings.dnsDefaultLabel
                                    } else {
                                        provider.label
                                    }
                                    val providerSubtitle = if (provider == DnsProvider.DEFAULT) {
                                        strings.dnsDefaultDesc
                                    } else {
                                        provider.ipAddress
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) veloColors.emeraldDim
                                                else androidx.compose.ui.graphics.Color.Transparent
                                            )
                                            .clickable { onSelectDnsProvider(provider) }
                                            .padding(horizontal = 10.dp, vertical = 10.dp)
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
                }

                // Kill Switch & IPv6 Leak Protection Toggles
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { onToggleKillSwitchAlert(!preferences.killSwitchAlertEnabled) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = strings.killSwitchTitle,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = preferences.killSwitchAlertEnabled,
                                    onCheckedChange = onToggleKillSwitchAlert,
                                    modifier = Modifier.testTag("toggle_kill_switch"),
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
                                    .clickable { onToggleIpv6Protection(!preferences.ipv6LeakProtection) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PublicOff,
                                    contentDescription = strings.ipv6ShieldTitle,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = preferences.ipv6LeakProtection,
                                    onCheckedChange = onToggleIpv6Protection,
                                    modifier = Modifier.testTag("toggle_ipv6_protection"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = veloColors.emerald
                                    )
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

                item {
                    Text(
                        text = strings.notificationInfoNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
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
    val statusAccent = if (isIgnoringBatteryOptimizations) veloColors.emerald else veloColors.amber

    VeloGlassCard(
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
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = strings.batteryOptDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(color = veloColors.subtleDivider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onToggleAutoReconnect(!autoReconnectEnabled) }
                    .padding(vertical = 4.dp),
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
                Spacer(modifier = Modifier.width(8.dp))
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

            if (isIgnoringBatteryOptimizations) {
                OutlinedButton(
                    onClick = onRequestIgnoreBatteryOptimization,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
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
                        containerColor = veloColors.emerald,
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
                border = BorderStroke(1.dp, veloColors.glassBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("always_on_vpn_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.VpnKey,
                    contentDescription = strings.alwaysOnVpnButton,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.alwaysOnVpnButton,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onOpenAutoStartSettings,
                border = BorderStroke(1.dp, veloColors.glassBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("autostart_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = strings.autostartSettingsButton,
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
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
        AuditSeverity.INFO -> Triple(MaterialTheme.colorScheme.primary, Icons.Filled.Info, strings.infoStatus)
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
