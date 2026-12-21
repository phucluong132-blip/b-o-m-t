package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PublicOff
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Dns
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preferences.PublicWifiProtectionMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.system.DiagnosticsSnapshot
import com.example.system.PrivateDnsStatusSnapshot
import com.example.system.SecurityLogEntry
import com.example.system.SensitiveAppEntry
import com.example.system.SideloadAppEntry
import com.example.system.WifiSecuritySnapshot
import com.example.ui.components.CustomDnsRulesCard
import com.example.ui.components.DiagnosticsStatusCard
import com.example.ui.components.HotspotProxyCard
import com.example.ui.components.LocalSecurityLogCard
import com.example.ui.components.OfflineMockLocationCard
import com.example.ui.components.PanicResetCard
import com.example.ui.components.PermissionAuditCard
import com.example.ui.components.PrivateDnsAuditCard
import com.example.ui.components.SideloadAuditCard
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloCollapsibleSectionHeader
import com.example.ui.components.VeloGlassCard
import com.example.ui.components.WifiSecurityAuditCard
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
    quickDnsResult: QuickDnsLatencyResult? = null,
    isCheckingQuickDns: Boolean = false,
    onRunQuickDnsCheck: () -> Unit = {},
    onRunAudit: () -> Unit,
    onSelectPublicWifiMode: (PublicWifiProtectionMode) -> Unit = {},
    onToggleKillSwitchAlert: (Boolean) -> Unit,
    onToggleIpv6Protection: (Boolean) -> Unit,
    onRequestIgnoreBatteryOptimization: () -> Unit,
    onOpenAlwaysOnVpnSettings: () -> Unit,
    onSaveMockLocationCoordinates: (String, String) -> Unit = { _, _ -> },
    onSaveMockLocationFavorites: (List<com.example.location.MockLocationPreset>) -> Unit = {},
    onSelectMockLocationMode: (com.example.data.preferences.MockLocationMode) -> Unit = {},
    onSelectMockJumpInterval: (Int) -> Unit = {},
    onSelectMockJumpRadius: (Int) -> Unit = {},
    onToggleMockShuffleSaved: (Boolean) -> Unit = {},
    hotspotProxyState: com.example.vpn.HotspotProxyState = com.example.vpn.HotspotProxyState(),
    onToggleHotspotProxy: (Boolean) -> Unit = {},
    diagnosticsSnapshot: DiagnosticsSnapshot = DiagnosticsSnapshot(),
    onRefreshDiagnostics: () -> Unit = {},
    onOpenDeveloperOptions: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    wifiSecuritySnapshot: WifiSecuritySnapshot = WifiSecuritySnapshot(),
    onRefreshWifiSecurity: () -> Unit = {},
    onProtectWithVpnFromAudit: () -> Unit = {},
    privateDnsSnapshot: PrivateDnsStatusSnapshot = PrivateDnsStatusSnapshot(),
    onOpenNetworkSettings: () -> Unit = {},
    onAddCustomDnsBlock: (String, (String?) -> Unit) -> Unit = { _, _ -> },
    onAddCustomDnsAllow: (String, (String?) -> Unit) -> Unit = { _, _ -> },
    onRemoveCustomDnsDomain: (String) -> Unit = {},
    permissionAuditEntries: List<SensitiveAppEntry> = emptyList(),
    hasScannedPermissions: Boolean = false,
    isScanningPermissions: Boolean = false,
    onScanSensitivePermissions: () -> Unit = {},
    onOpenAppPermissionSettings: (String) -> Unit = {},
    sideloadAuditEntries: List<SideloadAppEntry> = emptyList(),
    hasScannedSideload: Boolean = false,
    isScanningSideload: Boolean = false,
    onScanSideloadedApps: () -> Unit = {},
    securityLogEntries: List<SecurityLogEntry> = emptyList(),
    onClearSecurityLog: () -> Unit = {},
    selectedSplitCount: Int = 0,
    splitTunnelContent: (@Composable () -> Unit)? = null,
    onPanicReset: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    var diagnosticsExpanded by rememberSaveable { mutableStateOf(false) }
    var splitTunnelExpanded by rememberSaveable { mutableStateOf(false) }
    var filtersPermExpanded by rememberSaveable { mutableStateOf(false) }
    var localLogExpanded by rememberSaveable { mutableStateOf(false) }
    var fakeGpsExpanded by rememberSaveable { mutableStateOf(false) }
    var panicExpanded by rememberSaveable { mutableStateOf(false) }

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
                    .testTag("security_screen_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = strings.securityAuditTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                // 1. Diagnostics & Network Audit
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.NetworkCheck,
                        title = strings.securitySectionDiagnosticsNetTitle,
                        summary = strings.securitySectionDiagnosticsNetSummary,
                        expanded = diagnosticsExpanded,
                        onToggle = { diagnosticsExpanded = !diagnosticsExpanded },
                        testTag = "security_section_diagnostics_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = diagnosticsExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            DiagnosticsStatusCard(
                                snapshot = diagnosticsSnapshot,
                                onRefresh = onRefreshDiagnostics,
                                onSetupVpnKillSwitch = onOpenAlwaysOnVpnSettings,
                                onSetupMockLocation = onOpenDeveloperOptions,
                                onSetupBattery = onRequestIgnoreBatteryOptimization,
                                onSetupNotifications = onOpenNotificationSettings
                            )

                            WifiSecurityAuditCard(
                                snapshot = wifiSecuritySnapshot,
                                onRefresh = onRefreshWifiSecurity,
                                onProtectWithVpn = onProtectWithVpnFromAudit
                            )

                            PrivateDnsAuditCard(
                                snapshot = privateDnsSnapshot,
                                onOpenNetworkSettings = onOpenNetworkSettings
                            )

                            HotspotProxyCard(
                                proxyState = hotspotProxyState,
                                onToggleProxy = onToggleHotspotProxy
                            )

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
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = strings.auditIdleHint,
                                                style = MaterialTheme.typography.bodySmall,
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
                                            Text(strings.auditingProgress, maxLines = 1)
                                        } else {
                                            Icon(Icons.Filled.Security, contentDescription = strings.runAuditButton, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(strings.runAuditButton, maxLines = 1)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onRunQuickDnsCheck,
                                        enabled = !isCheckingQuickDns,
                                        border = BorderStroke(1.dp, veloColors.glassBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("quick_dns_leak_check_button")
                                    ) {
                                        if (isCheckingQuickDns) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(strings.quickDnsChecking, maxLines = 1)
                                        } else {
                                            Icon(Icons.Outlined.Dns, contentDescription = strings.quickDnsTestButton, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(strings.quickDnsTestButton, maxLines = 1)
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
                                            Text(statusText, style = MaterialTheme.typography.bodySmall, color = statusTint)
                                        }
                                    }
                                }
                            }

                            VeloGlassCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Wifi, contentDescription = strings.publicWifiModeTitle, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(strings.publicWifiModeTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                            Text(strings.publicWifiModeSubtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wifi_watchdog_chip_${mode.name}")
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = veloColors.subtleDivider)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onToggleKillSwitchAlert(!preferences.killSwitchAlertEnabled) },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.NotificationsActive, contentDescription = strings.killSwitchTitle, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(strings.killSwitchTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                            Text(strings.killSwitchDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Switch(
                                            checked = preferences.killSwitchAlertEnabled,
                                            onCheckedChange = onToggleKillSwitchAlert,
                                            modifier = Modifier.testTag("toggle_kill_switch"),
                                            colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.onPrimary, checkedTrackColor = veloColors.emerald)
                                        )
                                    }
                                    HorizontalDivider(color = veloColors.subtleDivider)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onToggleIpv6Protection(!preferences.ipv6LeakProtection) },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.PublicOff, contentDescription = strings.ipv6ShieldTitle, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(strings.ipv6ShieldTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                            Text(strings.ipv6ShieldDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Switch(
                                            checked = preferences.ipv6LeakProtection,
                                            onCheckedChange = onToggleIpv6Protection,
                                            modifier = Modifier.testTag("toggle_ipv6_protection"),
                                            colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.onPrimary, checkedTrackColor = veloColors.emerald)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Split Tunnel & App Firewall (moved here from Servers tab)
                if (splitTunnelContent != null) {
                    item {
                        VeloCollapsibleSectionHeader(
                            icon = Icons.Filled.Apps,
                            title = strings.securitySectionSplitTunnelTitle,
                            summary = String.format(strings.securitySectionSplitTunnelSummaryFormat, selectedSplitCount),
                            badgeText = if (selectedSplitCount > 0) "$selectedSplitCount" else null,
                            expanded = splitTunnelExpanded,
                            onToggle = { splitTunnelExpanded = !splitTunnelExpanded },
                            testTag = "security_section_split_tunnel_header"
                        )
                    }
                    item {
                        AnimatedVisibility(
                            visible = splitTunnelExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            VeloGlassCard {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(520.dp)
                                ) {
                                    splitTunnelContent()
                                }
                            }
                        }
                    }
                }

                // 3. Filters, Permissions & Sideload Audit
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.Shield,
                        title = strings.securitySectionFiltersPermTitle,
                        summary = strings.securitySectionFiltersPermSummary,
                        expanded = filtersPermExpanded,
                        onToggle = { filtersPermExpanded = !filtersPermExpanded },
                        testTag = "security_section_filters_perm_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = filtersPermExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CustomDnsRulesCard(
                                blocklist = preferences.customDnsBlocklist,
                                allowlist = preferences.customDnsAllowlist,
                                onAddBlockDomain = onAddCustomDnsBlock,
                                onAddAllowDomain = onAddCustomDnsAllow,
                                onRemoveDomain = onRemoveCustomDnsDomain
                            )
                            PermissionAuditCard(
                                entries = permissionAuditEntries,
                                hasScanned = hasScannedPermissions,
                                isScanning = isScanningPermissions,
                                onScan = onScanSensitivePermissions,
                                onOpenAppSettings = onOpenAppPermissionSettings
                            )
                            SideloadAuditCard(
                                entries = sideloadAuditEntries,
                                hasScanned = hasScannedSideload,
                                isScanning = isScanningSideload,
                                language = preferences.language,
                                onScan = onScanSideloadedApps,
                                onOpenAppDetails = onOpenAppPermissionSettings
                            )
                        }
                    }
                }

                // 4. Local Security Log (max 20 events)
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.History,
                        title = strings.securitySectionLocalLogTitle,
                        summary = String.format(strings.securitySectionLocalLogSummaryFormat, securityLogEntries.size),
                        badgeText = if (securityLogEntries.isNotEmpty()) "${securityLogEntries.size}" else null,
                        expanded = localLogExpanded,
                        onToggle = { localLogExpanded = !localLogExpanded },
                        testTag = "security_section_local_log_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = localLogExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        LocalSecurityLogCard(
                            entries = securityLogEntries,
                            onClear = onClearSecurityLog
                        )
                    }
                }

                // 5. Offline Fake GPS (300ms stationary lock)
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.LocationOn,
                        title = strings.securitySectionFakeGpsTitle,
                        summary = strings.mockLocationSubtitle,
                        expanded = fakeGpsExpanded,
                        onToggle = { fakeGpsExpanded = !fakeGpsExpanded },
                        testTag = "security_section_fake_gps_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = fakeGpsExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        OfflineMockLocationCard(
                            savedLat = preferences.mockLocationLat,
                            savedLng = preferences.mockLocationLng,
                            savedFavorites = preferences.mockLocationFavorites,
                            mockMode = preferences.mockLocationMode,
                            jumpIntervalSeconds = preferences.mockJumpIntervalSeconds,
                            jumpRadiusMeters = preferences.mockJumpRadiusMeters,
                            shuffleSavedList = preferences.mockShuffleSavedList,
                            onSaveCoordinates = onSaveMockLocationCoordinates,
                            onSaveFavorites = onSaveMockLocationFavorites,
                            onSelectMode = onSelectMockLocationMode,
                            onSelectIntervalSeconds = onSelectMockJumpInterval,
                            onSelectRadiusMeters = onSelectMockJumpRadius,
                            onToggleShuffleSaved = onToggleMockShuffleSaved
                        )
                    }
                }

                // 6. Safety Mode (Panic Reset)
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.RestartAlt,
                        title = strings.securitySectionPanicResetTitle,
                        summary = strings.securitySectionPanicResetSummary,
                        expanded = panicExpanded,
                        onToggle = { panicExpanded = !panicExpanded },
                        testTag = "security_section_panic_reset_header"
                    )
                }
                item {
                    AnimatedVisibility(
                        visible = panicExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        PanicResetCard(onConfirmPanicReset = onPanicReset)
                    }
                }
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
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(report.transportLabel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text("IP: ${report.publicIp}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (report.isp.isNotBlank()) {
                Text("${strings.auditIspLabel}: ${report.isp}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                text = if (report.vpnActive) strings.auditVpnDnsActiveBadge else strings.auditVpnDnsOffBadge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (report.vpnActive) veloColors.emerald else veloColors.amber
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(shape = RoundedCornerShape(12.dp), color = scoreColor.copy(alpha = 0.16f)) {
            Text(
                text = "${report.overallScore}/100",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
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
        Icon(imageVector = icon, contentDescription = badge, tint = color, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(item.summary, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.width(6.dp))
                Text(badge, style = MaterialTheme.typography.labelSmall, color = color)
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
