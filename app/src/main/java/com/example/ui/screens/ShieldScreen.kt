package com.example.ui.screens

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.InstalledAppItem
import com.example.ui.components.AutoIpRotationCard
import com.example.ui.components.GameBoosterCard
import com.example.ui.strings.AppStrings
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.vpn.GamingLatencyMeasurement
import com.example.vpn.PublicIpInfo
import com.example.vpn.QuickDnsLatencyResult
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnRuntimeState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ShieldScreen(
    vpnState: VpnRuntimeState,
    preferences: UserSecurityPreferences,
    selectedServer: VpnServerProfile?,
    publicIpInfo: PublicIpInfo,
    isFetchingIp: Boolean,
    quickDnsResult: QuickDnsLatencyResult?,
    isCheckingQuickDns: Boolean,
    selectedGameApp: InstalledAppItem?,
    gamePickerApps: List<InstalledAppItem>,
    gamingLatency: GamingLatencyMeasurement?,
    isMeasuringGamingLatency: Boolean,
    isActivatingGameBooster: Boolean,
    customRules: List<FilterRuleEntity>,
    threatLogs: List<ThreatLogEntity>,
    totalBlockedEver: Int,
    rotationCountdownSeconds: Int,
    wireGuardPoolCount: Int,
    nextRotationServer: VpnServerProfile?,
    isIgnoringBatteryOptimizations: Boolean = true,
    onToggleVpn: () -> Unit,
    onQuickPause5m: () -> Unit,
    onResumeQuickPause: () -> Unit,
    onRefreshIp: () -> Unit,
    onRunQuickDnsCheck: () -> Unit,
    onSelectGameApp: (InstalledAppItem) -> Unit,
    onMeasureGamingLatency: () -> Unit,
    onBoostAndPlayGame: (InstalledAppItem) -> Unit,
    onRelaunchGame: (String) -> Unit,
    onStopGameBooster: () -> Unit,
    onOpenServers: () -> Unit,
    onQuickSwitchToWireGuard: () -> Unit,
    onFixBatteryOptimization: () -> Unit = {},
    onToggleAutoRotate: (Boolean) -> Unit,
    onSelectRotateInterval: (Int) -> Unit,
    onRotateIpNow: () -> Unit,
    onToggleLanguage: (AppLanguage) -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleTrackerBlock: (Boolean) -> Unit,
    onToggleMalwareBlock: (Boolean) -> Unit,
    onToggleSocialBlock: (Boolean) -> Unit,
    onToggleGamblingBlock: (Boolean) -> Unit,
    onAddRule: (String, Boolean) -> Unit,
    onWhitelistDomain: (String) -> Unit,
    onDeleteRule: (Long) -> Unit,
    onTestFilter: () -> Unit,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    var showAddRuleDialog by remember { mutableStateOf(false) }
    var pendingWhitelistLog by remember { mutableStateOf<ThreatLogEntity?>(null) }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vpnState.connectionState, vpnState.connectedSinceMillis, threatLogs.size) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(if (vpnState.connectionState == VpnConnectionState.CONNECTED) 1000L else 15_000L)
        }
    }

    val elapsedSeconds = if (vpnState.connectionState == VpnConnectionState.CONNECTED && vpnState.connectedSinceMillis > 0L) {
        ((nowMillis - vpnState.connectedSinceMillis) / 1000L).coerceAtLeast(0L)
    } else 0L

    val isLocalDns = selectedServer?.isLocalDnsOnly ?: vpnState.isLocalDnsOnly

    val ambientGlowColor by animateColorAsState(
        targetValue = when {
            vpnState.isQuickPaused -> CyberAmber
            vpnState.connectionState == VpnConnectionState.CONNECTED -> CyberEmerald
            vpnState.connectionState == VpnConnectionState.CONNECTING -> ElectricCyan
            vpnState.connectionState == VpnConnectionState.ERROR -> MaterialTheme.colorScheme.error
            else -> Color(0xFF475569)
        },
        animationSpec = spring(),
        label = "ambientGlow"
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        // Dynamic top ambient status glow
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ambientGlowColor.copy(
                                alpha = when {
                                    vpnState.connectionState == VpnConnectionState.CONNECTED -> 0.22f
                                    vpnState.isQuickPaused -> 0.18f
                                    vpnState.connectionState == VpnConnectionState.CONNECTING -> 0.16f
                                    else -> 0.08f
                                }
                            ),
                            Color.Transparent
                        )
                    )
                )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ambientGlowColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = strings.appTitle,
                                tint = ambientGlowColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = strings.appTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    isLocalDns -> preferences.dnsProvider.label
                                    selectedServer?.protocol == VpnProtocol.OPENVPN.name -> "OpenVPN (libovpn3)"
                                    selectedServer?.protocol == VpnProtocol.IKEV2.name -> "IKEv2 / IPsec"
                                    else -> "WireGuard GoBackend"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                val next = if (preferences.language == AppLanguage.VI) AppLanguage.EN else AppLanguage.VI
                                onToggleLanguage(next)
                            }
                            .testTag("quick_language_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = strings.languageSettingTitle,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = preferences.language.code.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Top Telemetry Strip: Blocked, Data Saved, Live Speed
            item {
                val totalBlockedDisplay = vpnState.adsBlockedSession + vpnState.threatsBlockedSession + totalBlockedEver
                val savedBytes = vpnState.estimatedDataSavedBytes + totalBlockedEver * 38_000L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryStatTile(
                        label = "${strings.adsBlockedLabel} & ${strings.threatsBlockedLabel}",
                        value = "$totalBlockedDisplay",
                        accent = CyberEmerald,
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight()
                    )
                    TelemetryStatTile(
                        label = strings.dataSavedLabel,
                        value = formatBytes(savedBytes),
                        accent = ElectricCyan,
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                    )
                    TelemetryStatTile(
                        label = strings.liveSpeedLabel,
                        value = "↓${formatSpeedCompact(vpnState.rxSpeedBytesPerSec)} ↑${formatSpeedCompact(vpnState.txSpeedBytesPerSec)}",
                        accent = CyberAmber,
                        valueFontSizeSp = 12f,
                        modifier = Modifier
                            .weight(1.25f)
                            .fillMaxHeight()
                    )
                }
            }

            item {
                HeroShieldCard(
                    vpnState = vpnState,
                    selectedIsLocalDnsOnly = isLocalDns,
                    selectedProtocol = selectedServer?.protocol,
                    elapsedSeconds = elapsedSeconds,
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleVpn()
                    },
                    onQuickPause5m = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onQuickPause5m()
                    },
                    onResumeQuickPause = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onResumeQuickPause()
                    }
                )
            }

            if (!isIgnoringBatteryOptimizations) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CyberAmber.copy(alpha = 0.12f)),
                        border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.55f)),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(onClick = onFixBatteryOptimization)
                            .testTag("shield_battery_warning_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BatteryChargingFull,
                                contentDescription = strings.shieldBatteryWarningTitle,
                                tint = CyberAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = strings.shieldBatteryWarningTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(
                                onClick = onFixBatteryOptimization,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = strings.shieldBatteryWarningAction,
                                    color = CyberAmber,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Compact Unified Filter Card: 3 Core Pillars + 2 Preset 1-Tap Blocklists
            item {
                Text(
                    text = strings.protectionPillarsTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            item {
                UnifiedProtectionSwitchesCard(
                    preferences = preferences,
                    onToggleAdBlock = onToggleAdBlock,
                    onToggleTrackerBlock = onToggleTrackerBlock,
                    onToggleMalwareBlock = onToggleMalwareBlock,
                    onToggleSocialBlock = onToggleSocialBlock,
                    onToggleGamblingBlock = onToggleGamblingBlock
                )
            }

            // Recent Blocked Activity (visible right near the top / minimal scrolling)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.threatLogTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (threatLogs.isNotEmpty()) {
                        TextButton(onClick = onClearLogs) {
                            Text(strings.clearLogs)
                        }
                    }
                }
            }

            if (threatLogs.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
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
                items(threatLogs.take(10), key = { it.id }) { log ->
                    ThreatLogRow(
                        log = log,
                        nowMillis = nowMillis,
                        onClickAllowlist = { pendingWhitelistLog = log }
                    )
                }
            }

            item {
                IpAndNodeCard(
                    vpnState = vpnState,
                    selectedServer = selectedServer,
                    publicIpInfo = publicIpInfo,
                    isFetchingIp = isFetchingIp,
                    quickDnsResult = quickDnsResult,
                    isCheckingQuickDns = isCheckingQuickDns,
                    onRefreshIp = onRefreshIp,
                    onRunQuickDnsCheck = onRunQuickDnsCheck,
                    onOpenServers = onOpenServers,
                    onQuickSwitchToWireGuard = onQuickSwitchToWireGuard
                )
            }

            item {
                GameBoosterCard(
                    vpnState = vpnState,
                    preferences = preferences,
                    selectedGame = selectedGameApp,
                    allAppsForPicker = gamePickerApps,
                    gamingLatency = gamingLatency,
                    isMeasuringLatency = isMeasuringGamingLatency,
                    isActivatingBooster = isActivatingGameBooster,
                    onSelectGame = onSelectGameApp,
                    onMeasureLatency = onMeasureGamingLatency,
                    onBoostAndPlay = onBoostAndPlayGame,
                    onRelaunchGame = onRelaunchGame,
                    onStopBooster = onStopGameBooster
                )
            }

            item {
                AutoIpRotationCard(
                    autoRotateEnabled = preferences.autoIpRotationEnabled,
                    intervalMinutes = preferences.autoIpRotationIntervalMinutes,
                    countdownSeconds = rotationCountdownSeconds,
                    wireGuardPoolCount = wireGuardPoolCount,
                    nextServer = nextRotationServer,
                    vpnState = vpnState,
                    onToggleAutoRotate = onToggleAutoRotate,
                    onSelectInterval = onSelectRotateInterval,
                    onRotateNow = onRotateIpNow
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.domainRulesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = { showAddRuleDialog = true },
                                modifier = Modifier.testTag("add_domain_rule_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = strings.addDomainRule, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.addAction)
                            }
                        }

                        val userRules = remember(customRules) {
                            customRules.filter {
                                it.category == RuleCategory.CUSTOM_BLOCK.name || it.category == RuleCategory.ALLOWLIST.name
                            }
                        }

                        if (userRules.isEmpty()) {
                            Text(
                                text = strings.noRulesYet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            userRules.take(5).forEach { rule ->
                                val isAllow = rule.category == RuleCategory.ALLOWLIST.name
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isAllow) "ALLOW" else "BLOCK",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isAllow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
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

                        OutlinedButton(
                            onClick = onTestFilter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_threat_filter_button"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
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

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showAddRuleDialog) {
        AddDomainRuleDialog(
            onDismiss = { showAddRuleDialog = false },
            onConfirm = { domain, isAllow ->
                onAddRule(domain, isAllow)
                showAddRuleDialog = false
            }
        )
    }

    pendingWhitelistLog?.let { log ->
        AlertDialog(
            onDismissRequest = { pendingWhitelistLog = null },
            icon = {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = CyberEmerald
                )
            },
            title = { Text(strings.whitelistDialogTitle) },
            text = {
                Text(
                    text = String.format(strings.whitelistDialogBodyFormat, log.domain),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onWhitelistDomain(log.domain)
                        pendingWhitelistLog = null
                        onShowMessage(String.format(strings.whitelistAddedMessageFormat, log.domain))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberEmerald),
                    modifier = Modifier.testTag("whitelist_confirm_button")
                ) {
                    Text(strings.whitelistConfirmButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingWhitelistLog = null }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }
}

@Composable
private fun HeroShieldCard(
    vpnState: VpnRuntimeState,
    selectedIsLocalDnsOnly: Boolean,
    selectedProtocol: String?,
    elapsedSeconds: Long,
    onToggle: () -> Unit,
    onQuickPause5m: () -> Unit,
    onResumeQuickPause: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isConnected = vpnState.connectionState == VpnConnectionState.CONNECTED
    val isConnecting = vpnState.connectionState == VpnConnectionState.CONNECTING
    val isPaused = vpnState.isQuickPaused
    val isError = vpnState.connectionState == VpnConnectionState.ERROR

    val coreColor by animateColorAsState(
        targetValue = when {
            isPaused -> CyberAmber
            vpnState.connectionState == VpnConnectionState.CONNECTED -> CyberEmerald
            vpnState.connectionState == VpnConnectionState.CONNECTING -> ElectricCyan
            vpnState.connectionState == VpnConnectionState.ERROR -> MaterialTheme.colorScheme.error
            else -> Color(0xFF64748B)
        },
        animationSpec = spring(),
        label = "coreColor"
    )

    val secondaryGlow = when {
        isConnected -> ElectricCyan
        isPaused -> CyberAmber
        else -> coreColor
    }

    val infiniteTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 900 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseRadius"
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepAngle"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isConnected || isPaused) 1.5.dp else 1.dp,
            color = when {
                isConnected -> CyberEmerald.copy(alpha = 0.55f)
                isPaused -> CyberAmber.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.outline
            }
        ),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            secondaryGlow.copy(alpha = if (isConnected) 0.16f else if (isPaused) 0.14f else 0.05f),
                            Color.Transparent
                        ),
                        radius = 650f
                    )
                )
                .padding(vertical = 16.dp, horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(156.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.minDimension / 2f

                    drawCircle(
                        color = coreColor.copy(alpha = 0.18f),
                        radius = maxR * 0.92f,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )

                    if (isConnected || isConnecting) {
                        val alphaPulse = (1f - pulseRadius).coerceIn(0f, 0.5f)
                        drawCircle(
                            color = secondaryGlow.copy(alpha = alphaPulse),
                            radius = maxR * pulseRadius,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )

                        drawArc(
                            color = coreColor.copy(alpha = 0.8f),
                            startAngle = sweepAngle,
                            sweepAngle = 72f,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = when {
                        isConnected -> CyberEmerald
                        isPaused -> CyberAmber.copy(alpha = 0.2f)
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = 2.5.dp,
                        color = coreColor
                    ),
                    shadowElevation = if (isConnected) 16.dp else 2.dp,
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .clickable(onClick = if (isPaused) onResumeQuickPause else onToggle)
                        .testTag("vpn_toggle_button")
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isConnected -> Icons.Filled.GppGood
                                isPaused -> Icons.Filled.PlayArrow
                                else -> Icons.Filled.PowerSettingsNew
                            },
                            contentDescription = if (isConnected) strings.tapToDisconnect else strings.tapToConnect,
                            tint = if (isConnected) MaterialTheme.colorScheme.onPrimary else coreColor,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                isConnected -> "ON"
                                isConnecting -> "..."
                                isPaused -> formatMmSs(vpnState.quickPauseRemainingSeconds)
                                else -> "OFF"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (isConnected) MaterialTheme.colorScheme.onPrimary else coreColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = when {
                    isPaused -> strings.quickPausedStatus
                    vpnState.connectionState == VpnConnectionState.CONNECTED -> strings.statusProtected
                    vpnState.connectionState == VpnConnectionState.CONNECTING -> strings.statusConnecting
                    vpnState.connectionState == VpnConnectionState.ERROR -> strings.statusError
                    else -> strings.statusUnprotected
                },
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = coreColor,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = when {
                    isPaused -> "${strings.quickPausedSubtitle} ${formatMmSs(vpnState.quickPauseRemainingSeconds)}"
                    vpnState.connectionState == VpnConnectionState.CONNECTED -> when {
                        selectedIsLocalDnsOnly -> strings.protectedLocalDnsSubtitle
                        selectedProtocol == VpnProtocol.OPENVPN.name -> strings.protectedOpenVpnSubtitle
                        selectedProtocol == VpnProtocol.IKEV2.name -> strings.protectedIkev2Subtitle
                        else -> strings.protectedSubtitle
                    }
                    vpnState.connectionState == VpnConnectionState.CONNECTING -> strings.connectingSubtitle
                    vpnState.connectionState == VpnConnectionState.ERROR -> vpnState.errorMessage ?: strings.unprotectedSubtitle
                    else -> strings.unprotectedSubtitle
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            AnimatedVisibility(visible = isConnected) {
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = CyberEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = formatElapsed(elapsedSeconds),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = CyberEmerald
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onQuickPause5m,
                        border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .testTag("quick_pause_5m_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PauseCircleOutline,
                            contentDescription = strings.quickPause5mButton,
                            tint = CyberAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.quickPause5mButton,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberAmber,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isPaused) {
                Button(
                    onClick = onResumeQuickPause,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberAmber,
                        contentColor = Color(0xFF1F1600)
                    ),
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .heightIn(min = 44.dp)
                        .testTag("resume_quick_pause_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = strings.resumeNowButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.resumeNowButton,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (!isConnected && !isPaused) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.tapToConnect,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun UnifiedProtectionSwitchesCard(
    preferences: UserSecurityPreferences,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleTrackerBlock: (Boolean) -> Unit,
    onToggleMalwareBlock: (Boolean) -> Unit,
    onToggleSocialBlock: (Boolean) -> Unit,
    onToggleGamblingBlock: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CompactShieldToggleItem(
                icon = Icons.Filled.Block,
                title = strings.adBlockerTitle,
                description = strings.adBlockerDesc,
                checked = preferences.adBlockEnabled,
                accentColor = MaterialTheme.colorScheme.primary,
                testTag = "toggle_ad_block",
                onCheckedChange = onToggleAdBlock
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            CompactShieldToggleItem(
                icon = Icons.Filled.TrackChanges,
                title = strings.trackerBlockerTitle,
                description = strings.trackerBlockerDesc,
                checked = preferences.trackerBlockEnabled,
                accentColor = MaterialTheme.colorScheme.secondary,
                testTag = "toggle_tracker_block",
                onCheckedChange = onToggleTrackerBlock
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            CompactShieldToggleItem(
                icon = Icons.Filled.Security,
                title = strings.malwareBlockerTitle,
                description = strings.malwareBlockerDesc,
                checked = preferences.malwareBlockEnabled,
                accentColor = MaterialTheme.colorScheme.error,
                testTag = "toggle_malware_block",
                onCheckedChange = onToggleMalwareBlock
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            CompactShieldToggleItem(
                icon = Icons.Filled.Share,
                title = strings.socialBlockerTitle,
                description = strings.socialBlockerDesc,
                checked = preferences.socialBlockEnabled,
                accentColor = CyberViolet,
                testTag = "toggle_social_block",
                onCheckedChange = onToggleSocialBlock
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            CompactShieldToggleItem(
                icon = Icons.Filled.Casino,
                title = strings.gamblingBlockerTitle,
                description = strings.gamblingBlockerDesc,
                checked = preferences.gamblingBlockEnabled,
                accentColor = CyberAmber,
                testTag = "toggle_gambling_block",
                onCheckedChange = onToggleGamblingBlock
            )
        }
    }
}

@Composable
private fun CompactShieldToggleItem(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    accentColor: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accentColor.copy(alpha = if (checked) 0.16f else 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (checked) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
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
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = accentColor
            )
        )
    }
}

@Composable
private fun IpAndNodeCard(
    vpnState: VpnRuntimeState,
    selectedServer: VpnServerProfile?,
    publicIpInfo: PublicIpInfo,
    isFetchingIp: Boolean,
    quickDnsResult: QuickDnsLatencyResult?,
    isCheckingQuickDns: Boolean,
    onRefreshIp: () -> Unit,
    onRunQuickDnsCheck: () -> Unit,
    onOpenServers: () -> Unit,
    onQuickSwitchToWireGuard: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isConnected = vpnState.connectionState == VpnConnectionState.CONNECTED
    val isLocalDns = selectedServer?.isLocalDnsOnly ?: vpnState.isLocalDnsOnly

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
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
                        color = if (isConnected) CyberEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isConnected) {
                            if (isLocalDns) "DoH Port 53" else "DNS ${vpnState.dnsServer}"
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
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
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = strings.realIpLabel,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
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
                        color = if (isConnected && !isLocalDns) CyberEmerald else if (isConnected) MaterialTheme.colorScheme.secondary else CyberAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = ipCaption,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isConnected && !isLocalDns && detectedCountry.isNotBlank()) {
                            ElectricCyan
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Quick Latency & DNS Leak Check row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                    .clickable(enabled = !isCheckingQuickDns, onClick = onRunQuickDnsCheck)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("quick_dns_latency_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCheckingQuickDns) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = ElectricCyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = strings.quickDnsTestButton,
                        tint = if (quickDnsResult?.dnsLeakFree == true) CyberEmerald else ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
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
                        quickDnsResult == null -> ElectricCyan
                        quickDnsResult.dnsLeakFree -> CyberEmerald
                        else -> CyberAmber
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenServers)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("selected_server_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Public,
                    contentDescription = strings.selectedNodeLabel,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = selectedServer?.name ?: vpnState.activeProfileName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isLocalDns) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            val badgeLabel = when {
                                isLocalDns -> strings.keepOriginalIpBadge
                                selectedServer?.protocol == VpnProtocol.OPENVPN.name -> strings.openVpnBadge
                                selectedServer?.protocol == VpnProtocol.IKEV2.name -> strings.ikev2Badge
                                else -> strings.maskIpBadge
                            }
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLocalDns) CyberEmerald else ElectricCyan,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = selectedServer?.regionLabel ?: vpnState.activeRegionLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedServer != null && selectedServer.latencyMs > 0) {
                    Text(
                        text = "${selectedServer.latencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyberEmerald,
                        modifier = Modifier.padding(end = 6.dp)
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
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ElectricCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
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
}

@Composable
private fun TelemetryStatTile(
    label: String,
    value: String,
    accent: Color,
    valueFontSizeSp: Float = 16f,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = valueFontSizeSp.sp
                ),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ThreatLogRow(
    log: ThreatLogEntity,
    nowMillis: Long,
    onClickAllowlist: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val appIconBitmap = rememberAppIconBitmap(context, log.appPackageName)
    val relativeTimeText = remember(log.timestamp, nowMillis, strings) {
        formatRelativeTime(log.timestamp, nowMillis, strings)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClickAllowlist)
            .testTag("threat_log_row_${log.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (appIconBitmap != null) {
                Image(
                    bitmap = appIconBitmap,
                    contentDescription = log.appLabel.ifBlank { log.appPackageName },
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.GppBad,
                        contentDescription = log.actionTaken,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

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
                color = CyberEmerald.copy(alpha = 0.14f)
            ) {
                Text(
                    text = strings.tapToAllowHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = CyberEmerald,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun rememberAppIconBitmap(context: Context, packageName: String): ImageBitmap? {
    return remember(packageName) {
        if (packageName.isBlank()) {
            null
        } else {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                drawable.toBitmap(72, 72).asImageBitmap()
            }.getOrNull()
        }
    }
}

@Composable
private fun AddDomainRuleDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    var domain by remember { mutableStateOf("") }
    var isAllowlist by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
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
                        label = { Text(strings.blockOption) }
                    )
                    FilterChip(
                        selected = isAllowlist,
                        onClick = { isAllowlist = true },
                        label = { Text(strings.allowOption) }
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

private fun formatRelativeTime(timestampMs: Long, nowMs: Long, strings: AppStrings): String {
    val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> strings.relativeJustNow
        diffSec < 3600L -> String.format(strings.relativeMinutesAgoFormat, (diffSec / 60L).toInt())
        diffSec < 86_400L -> String.format(strings.relativeHoursAgoFormat, (diffSec / 3600L).toInt())
        else -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }
}

private fun formatElapsed(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

private fun formatMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

private fun formatSpeedCompact(bytesPerSec: Long): String {
    val kbps = bytesPerSec / 1024.0
    return when {
        bytesPerSec <= 0L -> "0K"
        kbps < 1024.0 -> String.format(Locale.US, "%.0fK", kbps)
        else -> String.format(Locale.US, "%.1fM", kbps / 1024.0)
    }
}
