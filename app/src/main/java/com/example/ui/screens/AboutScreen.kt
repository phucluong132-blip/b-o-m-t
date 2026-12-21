package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.game.BatteryChargeState
import com.example.game.DeviceTelemetrySnapshot
import com.example.game.NetworkTransportKind
import com.example.game.ThermalSource
import com.example.game.VeloShieldStateKind
import com.example.ui.components.AppUpdateSectionCard
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloCollapsibleSectionHeader
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateStatus
import java.util.Locale

@Composable
fun AboutScreen(
    deviceTelemetry: DeviceTelemetrySnapshot,
    appUpdateStatus: AppUpdateStatus,
    onScreenActiveChanged: (Boolean) -> Unit,
    onRefreshDeviceTelemetry: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onStartUpdateDownload: (AppReleaseInfo) -> Unit,
    onOpenUpdateInBrowser: (AppReleaseInfo) -> Unit,
    onCancelUpdateDownload: (Long) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenRollbackPicker: () -> Unit,
    onOpenWhatsNew: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            onScreenActiveChanged(true)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> onScreenActiveChanged(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> onScreenActiveChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onScreenActiveChanged(false)
        }
    }

    VeloAmbientBackdrop(
        accentColor = veloColors.emerald,
        intensity = 0.2f,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("about_screen_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.aboutScreenTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = strings.aboutScreenSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Section 1: App Updates & Version Rollback (prominently placed near top)
                item {
                    AppUpdateSectionCard(
                        updateStatus = appUpdateStatus,
                        onCheckForUpdates = onCheckForUpdates,
                        onStartUpdateDownload = onStartUpdateDownload,
                        onOpenUpdateInBrowser = onOpenUpdateInBrowser,
                        onCancelUpdateDownload = onCancelUpdateDownload,
                        onOpenDownloads = onOpenDownloads,
                        onOpenRollbackPicker = onOpenRollbackPicker
                    )
                }

                // Section 2: App Introduction, What's New, Share & Feedback
                item {
                    AppOverviewSectionCard(onOpenWhatsNew = onOpenWhatsNew)
                }

                // Section 3: Collapsible Privacy & Licenses
                item {
                    val context = LocalContext.current
                    var privacyExpanded by rememberSaveable { mutableStateOf(false) }
                    val githubReleasesUrl = "https://github.com/${AppUpdateManager.DEFAULT_UPDATE_REPO}/releases"
                    val githubIssuesUrl = "https://github.com/${AppUpdateManager.DEFAULT_UPDATE_REPO}/issues"
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                    .testTag("about_share_github_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = strings.aboutShareGitHubButton, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.aboutShareGitHubButton, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                    .testTag("about_report_issue_button")
                            ) {
                                Icon(Icons.Filled.BugReport, contentDescription = strings.aboutReportIssueButton, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.aboutReportIssueButton, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        VeloCollapsibleSectionHeader(
                            icon = Icons.Filled.PrivacyTip,
                            title = strings.aboutPrivacyLicensesTitle,
                            summary = strings.aboutPrivacyLicensesSummary,
                            expanded = privacyExpanded,
                            onToggle = { privacyExpanded = !privacyExpanded },
                            testTag = "about_privacy_licenses_header"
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

                // Section 4: Device Hardware & Live Network Telemetry
                item {
                    DeviceTelemetrySectionCard(
                        telemetry = deviceTelemetry,
                        onRefresh = onRefreshDeviceTelemetry
                    )
                }
            }
        }
    }
}

@Composable
private fun AppOverviewSectionCard(
    onOpenWhatsNew: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    VeloGlassCard(
        borderColor = veloColors.glassBorder,
        modifier = Modifier.testTag("about_app_overview_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = strings.aboutAppSectionTitle,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = strings.aboutAppSectionTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                strings.aboutVersionBuildFormat,
                                BuildConfig.VERSION_NAME,
                                BuildConfig.VERSION_CODE
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = strings.aboutAppDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                OutlinedButton(
                    onClick = onOpenWhatsNew,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("about_whats_new_button")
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
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            FeatureSummaryRow(
                icon = Icons.Filled.VerifiedUser,
                title = strings.aboutFeatureShieldTitle,
                description = strings.aboutFeatureShieldDesc
            )
            HorizontalDivider(
                color = veloColors.subtleDivider,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            FeatureSummaryRow(
                icon = Icons.Filled.VpnKey,
                title = strings.aboutFeatureTunnelTitle,
                description = strings.aboutFeatureTunnelDesc
            )
            HorizontalDivider(
                color = veloColors.subtleDivider,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            FeatureSummaryRow(
                icon = Icons.Filled.Apps,
                title = strings.aboutFeatureFirewallTitle,
                description = strings.aboutFeatureFirewallDesc
            )
            HorizontalDivider(
                color = veloColors.subtleDivider,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            FeatureSummaryRow(
                icon = Icons.Filled.SportsEsports,
                title = strings.aboutFeatureGameTitle,
                description = strings.aboutFeatureGameDesc
            )
        }
    }
}

@Composable
private fun FeatureSummaryRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeviceTelemetrySectionCard(
    telemetry: DeviceTelemetrySnapshot,
    onRefresh: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    val netKindLabel = when (telemetry.transportKind) {
        NetworkTransportKind.WIFI -> strings.aboutNetWifi
        NetworkTransportKind.CELLULAR -> strings.aboutNetCellular
        NetworkTransportKind.ETHERNET -> strings.aboutNetEthernet
        NetworkTransportKind.OTHER -> strings.aboutNetOther
        NetworkTransportKind.OFFLINE -> strings.aboutNetOffline
    }
    val netValidity = if (telemetry.isNetworkValidated) {
        strings.aboutNetValidated
    } else {
        strings.aboutNetUnvalidated
    }
    val chargeLabel = when (telemetry.batteryChargeState) {
        BatteryChargeState.CHARGING_AC,
        BatteryChargeState.CHARGING_USB,
        BatteryChargeState.CHARGING_WIRELESS -> strings.aboutChargeCharging
        BatteryChargeState.FULL -> strings.aboutChargeFull
        BatteryChargeState.DISCHARGING -> strings.aboutChargeDischarging
    }

    val ramBarColor = when {
        telemetry.ramUsagePercent >= 88 -> veloColors.crimson
        telemetry.ramUsagePercent >= 75 -> veloColors.amber
        else -> MaterialTheme.colorScheme.primary
    }
    val storageBarColor = when {
        telemetry.storageUsagePercent >= 90 -> veloColors.crimson
        telemetry.storageUsagePercent >= 78 -> veloColors.amber
        else -> MaterialTheme.colorScheme.primary
    }
    val netValueColor = when {
        telemetry.transportKind == NetworkTransportKind.OFFLINE -> veloColors.crimson
        telemetry.isVpnTransportActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    val ramDisplayText = when {
        telemetry.ramNominalGb > 0 && telemetry.ramTotalGb > 0f -> String.format(
            Locale.US,
            strings.aboutRamNominalFormat,
            telemetry.ramNominalGb,
            telemetry.ramTotalGb
        )
        telemetry.ramTotalGb > 0f -> String.format(Locale.US, "%.1f GB", telemetry.ramTotalGb)
        else -> "--"
    }
    val ramUsageDetail = if (telemetry.ramTotalGb > 0f) {
        String.format(
            Locale.US,
            "%.1f / %.1f GB (%d%%)",
            telemetry.ramUsedGb,
            telemetry.ramTotalGb,
            telemetry.ramUsagePercent
        )
    } else {
        ""
    }

    VeloGlassCard(
        modifier = Modifier.testTag("about_device_specs_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhoneAndroid,
                        contentDescription = strings.aboutDeviceSectionTitle,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = strings.aboutDeviceSectionTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onRefresh,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("about_refresh_device_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = strings.aboutDeviceRefreshButton,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.aboutDeviceRefreshButton,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            // Group 1: Device & OS
            SpecGroupSection(
                icon = Icons.Filled.Info,
                title = strings.aboutGroupHardwareOs
            ) {
                SpecKeyValueRow(
                    label = strings.aboutSpecDeviceModel,
                    value = buildString {
                        append(telemetry.deviceDisplayName.ifBlank { "--" })
                        if (telemetry.deviceCode.isNotBlank()) {
                            append(" (${telemetry.deviceCode})")
                        }
                    }
                )
                SpecKeyValueRow(
                    label = strings.aboutSpecAndroidOs,
                    value = "Android ${telemetry.androidVersion.ifBlank { "--" }} (API ${telemetry.sdkInt})"
                )
                if (telemetry.securityPatch.isNotBlank()) {
                    SpecKeyValueRow(
                        label = strings.aboutSpecSecurityPatch,
                        value = telemetry.securityPatch
                    )
                }
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            // Group 2: Chipset, RAM & Storage
            SpecGroupSection(
                icon = Icons.Filled.Memory,
                title = strings.aboutGroupChipMemory
            ) {
                SpecKeyValueRow(
                    label = strings.aboutSpecChipset,
                    value = telemetry.socName.ifBlank { "--" }
                )
                SpecKeyValueRow(
                    label = strings.aboutSpecCpuAbi,
                    value = String.format(
                        Locale.getDefault(),
                        strings.aboutCpuCoresFormat,
                        telemetry.cpuCores,
                        telemetry.primaryAbi.ifBlank { "--" }
                    )
                )
                SpecProgressRow(
                    label = strings.aboutSpecRam,
                    primaryValue = ramDisplayText,
                    secondaryValue = ramUsageDetail,
                    progress = if (telemetry.ramTotalGb > 0f) {
                        (telemetry.ramUsagePercent / 100f).coerceIn(0f, 1f)
                    } else {
                        0f
                    },
                    barColor = ramBarColor
                )
                SpecProgressRow(
                    label = strings.aboutSpecStorage,
                    primaryValue = String.format(
                        Locale.US,
                        "%.1f / %.1f GB (%d%%)",
                        telemetry.storageUsedGb,
                        telemetry.storageTotalGb,
                        telemetry.storageUsagePercent
                    ),
                    secondaryValue = "",
                    progress = (telemetry.storageUsagePercent / 100f).coerceIn(0f, 1f),
                    barColor = storageBarColor
                )
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            // Group 3: Battery & Display
            SpecGroupSection(
                icon = Icons.Filled.BatteryChargingFull,
                title = strings.aboutGroupBatteryDisplay
            ) {
                val tempSourceLabel = when (telemetry.temperatureSource) {
                    ThermalSource.THERMAL_ZONE -> strings.gameTempSourceThermalZone
                    ThermalSource.BATTERY -> strings.gameTempSourceBattery
                    ThermalSource.UNAVAILABLE -> ""
                }
                val tempText = if (telemetry.batteryTempCelsius > 0f) {
                    val srcSuffix = if (tempSourceLabel.isNotBlank()) " ($tempSourceLabel)" else ""
                    String.format(Locale.US, " • %.1f°C%s", telemetry.batteryTempCelsius, srcSuffix)
                } else {
                    ""
                }
                SpecKeyValueRow(
                    label = strings.aboutSpecBattery,
                    value = "${telemetry.batteryPercent}% ($chargeLabel)$tempText"
                )
                val hzLabel = if (telemetry.refreshRateHz > 0) "${telemetry.refreshRateHz} Hz" else "--"
                SpecKeyValueRow(
                    label = strings.aboutSpecDisplay,
                    value = "${telemetry.screenResolution} • $hzLabel • ${telemetry.densityDpi} dpi"
                )
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            // Group 4: Live Network Status
            SpecGroupSection(
                icon = Icons.Filled.Wifi,
                title = strings.aboutGroupNetworkLive
            ) {
                SpecKeyValueRow(
                    label = strings.aboutSpecNetworkType,
                    value = if (telemetry.transportKind == NetworkTransportKind.OFFLINE) {
                        netKindLabel
                    } else {
                        "$netKindLabel • $netValidity"
                    },
                    valueColor = netValueColor
                )
                val localizedShieldStatus = when (telemetry.shieldStateKind) {
                    VeloShieldStateKind.GAME_FIREWALL -> strings.aboutShieldStatusGameFirewall
                    VeloShieldStateKind.REMOTE_TUNNEL -> telemetry.veloShieldStatusLabel.ifBlank { strings.aboutShieldStatusActive }
                    VeloShieldStateKind.LOCAL_SHIELD_ACTIVE -> strings.aboutShieldStatusActive
                    VeloShieldStateKind.CONNECTING -> strings.aboutShieldStatusConnecting
                    VeloShieldStateKind.OFF -> strings.aboutShieldStatusOff
                }
                SpecKeyValueRow(
                    label = strings.aboutSpecVpnShield,
                    value = buildString {
                        append(localizedShieldStatus)
                        if (telemetry.isVpnTransportActive) {
                            append(" (${strings.aboutNetVpnActiveBadge})")
                        }
                    },
                    valueColor = if (telemetry.isVpnTransportActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                val dnsSummary = if (telemetry.activeDnsServers.isNotEmpty()) {
                    telemetry.activeDnsServers.joinToString(", ")
                } else {
                    telemetry.configuredDnsLabel.ifBlank { "--" }
                }
                val ifaceSuffix = telemetry.interfaceName.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                SpecKeyValueRow(
                    label = strings.aboutSpecDnsInterface,
                    value = "$dnsSummary$ifaceSuffix"
                )
            }
        }
    }
}

@Composable
private fun SpecGroupSection(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        content()
    }
}

@Composable
private fun SpecKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(0.40f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium
            ),
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.60f)
        )
    }
}

@Composable
private fun SpecProgressRow(
    label: String,
    primaryValue: String,
    secondaryValue: String,
    progress: Float,
    barColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp)
            )
            Text(
                text = primaryValue,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        if (secondaryValue.isNotBlank()) {
            Text(
                text = secondaryValue,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.End
            )
        }
    }
}
