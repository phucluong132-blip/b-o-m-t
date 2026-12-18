package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DailyBlockStatEntity
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile
import com.example.ui.components.AsyncAppIcon
import com.example.ui.components.ChartLegendPill
import com.example.ui.components.DailyStatsCanvasChart
import com.example.ui.components.VeloGlassCard
import com.example.ui.components.formatDateKeyShort
import com.example.ui.strings.AppStrings
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.vpn.PublicIpInfo
import com.example.vpn.QuickDnsLatencyResult
import com.example.vpn.TunnelSpeedResult
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnRuntimeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ShieldSheetType {
    STATS_HISTORY,
    IP_SPEED,
    GAME_BOOSTER,
    AUTO_ROTATE,
    CUSTOM_RULES
}

@Composable
fun StatsAndHistorySheetContent(
    stats7Days: List<DailyBlockStatEntity>,
    threatLogs: List<ThreatLogEntity>,
    nowMillis: Long,
    onClearLogs: () -> Unit,
    onClickAllowlist: (ThreatLogEntity) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var search by remember { mutableStateOf("") }
    var selectedIdx by remember(stats7Days.size) {
        mutableIntStateOf((stats7Days.size - 1).coerceAtLeast(0))
    }
    val safeIdx = selectedIdx.coerceIn(0, (stats7Days.size - 1).coerceAtLeast(0))
    val selectedStat = stats7Days.getOrNull(safeIdx)

    val filteredLogs = remember(threatLogs, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) threatLogs
        else threatLogs.filter {
            it.domain.lowercase().contains(q) ||
                it.appLabel.lowercase().contains(q) ||
                it.appPackageName.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.threatLogTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.dailyStats7DaysSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (threatLogs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        modifier = Modifier.testTag("clear_threat_logs_button")
                    ) {
                        Text(strings.clearLogs, color = veloColors.amber)
                    }
                }
            }
        }

        item {
            VeloGlassCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DailyStatsCanvasChart(
                        stats = stats7Days,
                        selectedIndex = safeIdx,
                        onSelectIndex = { selectedIdx = it },
                        chartHeight = 132.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ChartLegendPill(
                                color = MaterialTheme.colorScheme.primary,
                                label = strings.dailyStatsAdsLegend,
                                count = selectedStat?.adsBlocked ?: 0
                            )
                            ChartLegendPill(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                label = strings.dailyStatsTrackersLegend,
                                count = selectedStat?.trackersBlocked ?: 0
                            )
                            ChartLegendPill(
                                color = veloColors.amber,
                                label = strings.dailyStatsMalwareLegend,
                                count = selectedStat?.malwareBlocked ?: 0
                            )
                        }
                        selectedStat?.let {
                            Text(
                                text = formatDateKeyShort(it.dateKey),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(strings.activitySearchHint) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = strings.cancelAction)
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("activity_log_search_input")
            )
        }

        if (filteredLogs.isEmpty()) {
            item {
                VeloGlassCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = veloColors.emerald
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = strings.threatLogEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredLogs.take(80), key = { it.id }) { log ->
                ThreatLogRow(
                    log = log,
                    nowMillis = nowMillis,
                    onClickAllowlist = { onClickAllowlist(log) }
                )
            }
        }
    }
}

@Composable
fun IpAndSpeedSheetContent(
    vpnState: VpnRuntimeState,
    selectedServer: VpnServerProfile?,
    publicIpInfo: PublicIpInfo,
    isFetchingIp: Boolean,
    quickDnsResult: QuickDnsLatencyResult?,
    isCheckingQuickDns: Boolean,
    tunnelSpeedResult: TunnelSpeedResult?,
    isRunningSpeedTest: Boolean,
    onRefreshIp: () -> Unit,
    onRunQuickDnsCheck: () -> Unit,
    onRunSpeedBenchmark: () -> Unit,
    onOpenServers: () -> Unit,
    onQuickSwitchToWireGuard: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val isConnected = vpnState.connectionState == VpnConnectionState.CONNECTED
    val isLocalDns = selectedServer?.isLocalDnsOnly ?: vpnState.isLocalDnsOnly

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = strings.toolIpDnsTitle,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isLocalDns) strings.localDnsTunnelLabel else strings.maskedIpLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isConnected) {
                        if (isLocalDns) vpnState.dnsServer else (selectedServer?.virtualIp ?: vpnState.virtualIp)
                    } else {
                        "--.--.--.--"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = if (isConnected) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isConnected) {
                        "DNS ${vpnState.dnsServer}"
                    } else {
                        "---"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                    .clickable(enabled = !isFetchingIp, onClick = onRefreshIp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.realIpLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = strings.realIpLabel,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                val detectedCountry = when {
                    publicIpInfo.country.isNotBlank() && publicIpInfo.countryCode.isNotBlank() ->
                        "${publicIpInfo.country} (${publicIpInfo.countryCode})"
                    publicIpInfo.country.isNotBlank() -> publicIpInfo.country
                    publicIpInfo.countryCode.isNotBlank() -> publicIpInfo.countryCode
                    else -> ""
                }
                val ipCaption = when {
                    isLocalDns -> strings.originalIpDnsOnlyLabel
                    isConnected && detectedCountry.isNotBlank() -> detectedCountry
                    isConnected -> selectedServer?.regionLabel ?: strings.hiddenValue
                    detectedCountry.isNotBlank() -> detectedCountry
                    else -> "---"
                }
                Text(
                    text = when {
                        isFetchingIp -> strings.detectingIp
                        publicIpInfo.ip.isNotBlank() -> publicIpInfo.ip
                        else -> "---"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = if (isConnected && !isLocalDns) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = ipCaption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Quick DNS Leak & Latency button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                .clickable(enabled = !isCheckingQuickDns, onClick = onRunQuickDnsCheck)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("quick_dns_latency_button"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCheckingQuickDns) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Speed,
                    contentDescription = strings.quickDnsTestButton,
                    tint = if (quickDnsResult?.dnsLeakFree == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            val quickStatusText = when {
                isCheckingQuickDns -> strings.quickDnsChecking
                quickDnsResult == null -> strings.quickDnsTestButton
                quickDnsResult.dnsLeakFree -> String.format(
                    strings.quickDnsLeakFreeFormat,
                    quickDnsResult.latencyMs.coerceAtLeast(1),
                    quickDnsResult.activeDnsDisplay
                )
                else -> String.format(
                    strings.quickDnsLeakWarningFormat,
                    quickDnsResult.latencyMs.coerceAtLeast(1),
                    quickDnsResult.activeDnsDisplay
                )
            }
            Text(
                text = quickStatusText,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    quickDnsResult == null -> MaterialTheme.colorScheme.primary
                    quickDnsResult.dnsLeakFree -> MaterialTheme.colorScheme.primary
                    else -> veloColors.amber
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        // Real Tunnel Speed Benchmark Card
        VeloGlassCard(
            borderColor = if (tunnelSpeedResult != null) veloColors.emerald.copy(alpha = 0.45f) else veloColors.glassBorder
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (tunnelSpeedResult != null && !isRunningSpeedTest) {
                    Text(
                        text = String.format(
                            Locale.US,
                            strings.speedTestResultFormat,
                            tunnelSpeedResult.downloadMbps,
                            tunnelSpeedResult.pingMs.coerceAtLeast(1),
                            tunnelSpeedResult.jitterMs.coerceAtLeast(0)
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = veloColors.emerald
                    )
                    Text(
                        text = if (tunnelSpeedResult.testedViaVpn) strings.speedTestViaVpnLabel else strings.speedTestDirectLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = onRunSpeedBenchmark,
                    enabled = !isRunningSpeedTest,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = veloColors.emerald,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("run_speed_benchmark_button")
                ) {
                    if (isRunningSpeedTest) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.speedTestingProgress)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = strings.speedTestButton,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.speedTestButton)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                .border(1.dp, veloColors.glassBorder, RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenServers)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("sheet_selected_server_row"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Public,
                contentDescription = strings.selectedNodeLabel,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedServer?.name ?: vpnState.activeProfileName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = selectedServer?.regionLabel ?: vpnState.activeRegionLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = strings.navServers,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isLocalDns) {
            OutlinedButton(
                onClick = onQuickSwitchToWireGuard,
                border = BorderStroke(1.dp, veloColors.glassBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("quick_switch_wireguard_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.SwapHoriz,
                    contentDescription = strings.quickSwitchToWireGuardButton,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.quickSwitchToWireGuardButton,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CustomRulesSheetContent(
    customRules: List<FilterRuleEntity>,
    onOpenAddRule: () -> Unit,
    onDeleteRule: (Long) -> Unit,
    onTestFilter: () -> Unit,
    onExportRulePack: () -> Unit,
    onImportRulePack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val userRules = remember(customRules) {
        customRules.filter {
            it.category == RuleCategory.CUSTOM_BLOCK.name || it.category == RuleCategory.ALLOWLIST.name
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.domainRulesTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onOpenAddRule,
                    modifier = Modifier.testTag("add_domain_rule_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = strings.addDomainRule, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.addAction)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportRulePack,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_rules_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileUpload,
                        contentDescription = strings.exportRulesJsonButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.exportRulesJsonButton,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onImportRulePack,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("import_rules_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileDownload,
                        contentDescription = strings.importRulesJsonButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.importRulesJsonButton,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (userRules.isEmpty()) {
            item {
                VeloGlassCard {
                    Text(
                        text = strings.noRulesYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(userRules, key = { it.id }) { rule ->
                val isAllow = rule.category == RuleCategory.ALLOWLIST.name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isAllow) veloColors.emeraldDim else veloColors.crimsonDim
                    ) {
                        Text(
                            text = if (isAllow) strings.ruleAllowBadge else strings.ruleBlockBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isAllow) veloColors.emerald else veloColors.crimson,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = rule.domain,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onDeleteRule(rule.id) }) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = strings.deleteServer,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onTestFilter,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("test_threat_filter_button"),
                border = BorderStroke(1.dp, veloColors.glassBorder)
            ) {
                Icon(
                    imageVector = Icons.Outlined.BugReport,
                    contentDescription = strings.testThreatSample,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.testThreatSample)
            }
        }
    }
}

@Composable
fun ThreatLogRow(
    log: ThreatLogEntity,
    nowMillis: Long,
    onClickAllowlist: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val relativeTimeText = remember(log.timestamp, nowMillis, strings) {
        formatRelativeTime(log.timestamp, nowMillis, strings)
    }

    VeloGlassCard(
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("threat_log_row_${log.id}"),
        onClick = onClickAllowlist
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncAppIcon(
                packageName = log.appPackageName,
                contentDescription = log.appLabel.ifBlank { log.appPackageName.ifBlank { log.domain } },
                size = 32.dp,
                cornerRadius = 8.dp,
                fallbackIcon = Icons.Filled.GppBad,
                fallbackTint = veloColors.crimson
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = log.domain,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val appMeta = if (log.appLabel.isNotBlank()) "${log.appLabel} • " else ""
                Text(
                    text = "$appMeta${log.category} • $relativeTimeText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = veloColors.emeraldDim
            ) {
                Text(
                    text = strings.tapToAllowHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = veloColors.emerald,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
fun AddDomainRuleDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var domain by remember { mutableStateOf("") }
    var isAllowlist by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = veloColors.glassSurfaceElevated,
        title = { Text(strings.addDomainRule) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it },
                    label = { Text(strings.domainHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("domain_rule_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isAllowlist,
                        onClick = { isAllowlist = false },
                        label = { Text(strings.blockOption) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = isAllowlist,
                        onClick = { isAllowlist = true },
                        label = { Text(strings.allowOption) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(domain, isAllowlist) },
                enabled = domain.isNotBlank() && domain.contains("."),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(strings.addAction)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelAction)
            }
        }
    )
}

@Composable
fun WhitelistConfirmDialog(
    domain: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = veloColors.glassSurfaceElevated,
        icon = {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = veloColors.emerald
            )
        },
        title = { Text(strings.whitelistDialogTitle) },
        text = {
            Text(
                text = String.format(strings.whitelistDialogBodyFormat, domain),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = veloColors.emerald),
                modifier = Modifier.testTag("whitelist_confirm_button")
            ) {
                Text(strings.whitelistConfirmButton)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelAction)
            }
        }
    )
}

fun formatRelativeTime(timestampMs: Long, nowMs: Long, strings: AppStrings): String {
    val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> strings.relativeJustNow
        diffSec < 3600L -> String.format(strings.relativeMinutesAgoFormat, (diffSec / 60L).toInt())
        diffSec < 86_400L -> String.format(strings.relativeHoursAgoFormat, (diffSec / 3600L).toInt())
        else -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }
}

fun formatElapsed(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

fun formatMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}

fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

fun formatSpeedCompact(bytesPerSec: Long): String {
    val kbps = bytesPerSec / 1024.0
    return when {
        bytesPerSec <= 0L -> "0K"
        kbps < 1024.0 -> String.format(Locale.US, "%.0fK", kbps)
        else -> String.format(Locale.US, "%.1fM", kbps / 1024.0)
    }
}
