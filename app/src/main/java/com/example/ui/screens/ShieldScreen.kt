package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tonality
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DailyBlockStatEntity
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.local.ThreatLogEntity
import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.SecurityQuickMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.InstalledAppItem
import com.example.ui.components.AutoIpRotationCard
import com.example.ui.components.DailyStatsMiniCard
import com.example.ui.components.GameBoosterCard
import com.example.ui.components.OemBatteryWarningBanner
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloCollapsibleSectionHeader
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.vpn.GamingLatencyMeasurement
import com.example.vpn.PublicIpInfo
import com.example.vpn.QuickDnsLatencyResult
import com.example.vpn.TunnelSpeedResult
import com.example.ui.components.NetworkAccelerationCard
import com.example.ui.components.TunnelRoutingStatusBadge
import com.example.vpn.VpnConnectionState
import com.example.vpn.VpnRuntimeState
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShieldScreen(
    vpnState: VpnRuntimeState,
    preferences: UserSecurityPreferences,
    selectedServer: VpnServerProfile?,
    publicIpInfo: PublicIpInfo,
    isFetchingIp: Boolean,
    quickDnsResult: QuickDnsLatencyResult?,
    isCheckingQuickDns: Boolean,
    tunnelSpeedResult: TunnelSpeedResult?,
    isRunningSpeedTest: Boolean,
    selectedGameApp: InstalledAppItem?,
    gamePickerApps: List<InstalledAppItem>,
    gamingLatency: GamingLatencyMeasurement?,
    isMeasuringGamingLatency: Boolean,
    isActivatingGameBooster: Boolean,
    customRules: List<FilterRuleEntity>,
    threatLogs: List<ThreatLogEntity>,
    dailyStats7Days: List<DailyBlockStatEntity>,
    totalBlockedEver: Int,
    totalSavedBytesLifetime: Long,
    rotationCountdownSeconds: Int,
    wireGuardPoolCount: Int,
    nextRotationServer: VpnServerProfile?,
    isIgnoringBatteryOptimizations: Boolean = true,
    onToggleVpn: () -> Unit,
    onQuickPause5m: () -> Unit,
    onSelectSnoozeDuration: (Int) -> Unit = {},
    onQuickPauseMinutes: (Int) -> Unit = { onQuickPause5m() },
    onResumeQuickPause: () -> Unit,
    onDismissPublicWifiWarning: () -> Unit = {},
    onRefreshIp: () -> Unit,
    onRunQuickDnsCheck: () -> Unit,
    onRunSpeedBenchmark: () -> Unit,
    onSelectGameApp: (InstalledAppItem) -> Unit,
    onMeasureGamingLatency: () -> Unit,
    onBoostAndPlayGame: (InstalledAppItem) -> Unit,
    onRelaunchGame: (InstalledAppItem) -> Unit = {},
    onStopGameBooster: () -> Unit,
    onOpenServers: () -> Unit,
    onQuickSwitchToWireGuard: () -> Unit,
    onFixBatteryOptimization: () -> Unit = {},
    onToggleAutoRotate: (Boolean) -> Unit,
    onSelectRotateInterval: (Int) -> Unit,
    onRotateIpNow: () -> Unit,
    onToggleLanguage: (AppLanguage) -> Unit,
    onCycleThemeMode: (AppThemeMode) -> Unit,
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
    onExportRulePack: () -> Unit = {},
    onImportRulePack: () -> Unit = {},
    onSelectQuickMode: (SecurityQuickMode) -> Unit = {},
    onQuickConnectionCheck: () -> Unit = onRunQuickDnsCheck,
    isMeasuringFastestDns: Boolean = false,
    onToggleNetworkAcceleration: (Boolean) -> Unit = {},
    onRetestFastestDns: () -> Unit = {},
    onClearDnsCache: () -> Unit = {},
    onSelectMtuMode: (Int) -> Unit = {},
    onToggleDnsRace: (Boolean) -> Unit = {},
    onToggleFastPath: (Boolean) -> Unit = {},
    onSelectVpnAutoOffMinutes: (Int) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val haptic = LocalHapticFeedback.current

    var activeSheet by remember { mutableStateOf<ShieldSheetType?>(null) }
    var showAddRuleDialog by remember { mutableStateOf(false) }
    var showSnoozePickerDialog by remember { mutableStateOf(false) }
    var pendingWhitelistLog by remember { mutableStateOf<ThreatLogEntity?>(null) }
    var showExtendedFilters by remember { mutableStateOf(false) }
    var statsSectionExpanded by rememberSaveable { mutableStateOf(false) }
    var filtersSectionExpanded by rememberSaveable { mutableStateOf(false) }
    var toolsSectionExpanded by rememberSaveable { mutableStateOf(false) }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, vpnState.connectionState, vpnState.connectedSinceMillis) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(if (vpnState.connectionState == VpnConnectionState.CONNECTED) 1000L else 15_000L)
            }
        }
    }

    val elapsedSeconds = if (vpnState.connectionState == VpnConnectionState.CONNECTED && vpnState.connectedSinceMillis > 0L) {
        ((nowMillis - vpnState.connectedSinceMillis) / 1000L).coerceAtLeast(0L)
    } else 0L

    val isLocalDns = selectedServer?.isLocalDnsOnly ?: vpnState.isLocalDnsOnly

    val ambientGlowColor by animateColorAsState(
        targetValue = when {
            vpnState.isQuickPaused -> veloColors.amber
            vpnState.connectionState == VpnConnectionState.CONNECTED -> veloColors.emerald
            vpnState.connectionState == VpnConnectionState.CONNECTING -> veloColors.emerald
            vpnState.connectionState == VpnConnectionState.ERROR -> veloColors.crimson
            else -> Color(0xFF64748B)
        },
        animationSpec = spring(),
        label = "ambientGlow"
    )

    val glowIntensity = when {
        vpnState.connectionState == VpnConnectionState.CONNECTED -> 1.15f
        vpnState.isQuickPaused -> 0.95f
        vpnState.connectionState == VpnConnectionState.CONNECTING -> 0.85f
        else -> 0.35f
    }

    val totalBlockedDisplay = maxOf(
        totalBlockedEver,
        vpnState.adsBlockedSession + vpnState.threatsBlockedSession
    )
    val savedBytesDisplay = maxOf(
        totalSavedBytesLifetime,
        vpnState.estimatedDataSavedBytes
    )
    val userRulesCount = remember(customRules) {
        customRules.count {
            it.category == RuleCategory.CUSTOM_BLOCK.name || it.category == RuleCategory.ALLOWLIST.name
        }
    }

    VeloAmbientBackdrop(
        accentColor = ambientGlowColor,
        intensity = glowIntensity,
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Minimalist Frosted Header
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
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = strings.appTitle,
                                tint = if (vpnState.connectionState == VpnConnectionState.CONNECTED) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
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
                                        selectedServer?.protocol == VpnProtocol.OPENVPN.name -> "OpenVPN 3"
                                        selectedServer?.protocol == VpnProtocol.IKEV2.name -> "IKEv2 / IPsec"
                                        else -> "WireGuard"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Theme Mode quick switcher pill
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = veloColors.glassSurface,
                                border = BorderStroke(1.dp, veloColors.glassBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        val nextMode = when (preferences.themeMode) {
                                            AppThemeMode.SYSTEM -> AppThemeMode.DARK
                                            AppThemeMode.DARK -> AppThemeMode.LIGHT
                                            AppThemeMode.LIGHT -> AppThemeMode.SYSTEM
                                        }
                                        onCycleThemeMode(nextMode)
                                    }
                                    .testTag("quick_theme_pill")
                            ) {
                                Icon(
                                    imageVector = when (preferences.themeMode) {
                                        AppThemeMode.SYSTEM -> Icons.Filled.Tonality
                                        AppThemeMode.DARK -> Icons.Filled.DarkMode
                                        AppThemeMode.LIGHT -> Icons.Filled.LightMode
                                    },
                                    contentDescription = strings.themeModeTitle,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .size(18.dp)
                                )
                            }

                            // Language quick pill
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = veloColors.glassSurface,
                                border = BorderStroke(1.dp, veloColors.glassBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        val next = if (preferences.language == AppLanguage.VI) AppLanguage.EN else AppLanguage.VI
                                        onToggleLanguage(next)
                                    }
                                    .testTag("quick_language_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Language,
                                        contentDescription = strings.languageSettingTitle,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = preferences.language.code.uppercase(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                // Public Wi-Fi Open Warning Banner (if triggered by Watchdog)
                if (vpnState.publicWifiWarningOpen && vpnState.connectionState != VpnConnectionState.CONNECTED) {
                    item {
                        VeloGlassCard(
                            borderColor = veloColors.crimson.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.testTag("public_wifi_warning_banner")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(veloColors.crimsonDim.copy(alpha = 0.55f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Wifi,
                                        contentDescription = strings.publicWifiBannerTitle,
                                        tint = veloColors.crimson,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.publicWifiBannerTitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = onDismissPublicWifiWarning
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = strings.closeAction,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            onDismissPublicWifiWarning()
                                            onToggleVpn()
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("public_wifi_protect_button")
                                    ) {
                                        Text(
                                            text = strings.publicWifiBannerAction,
                                            color = veloColors.crimson,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Compact OEM Battery Optimization Warning Banner
                if (!isIgnoringBatteryOptimizations) {
                    item {
                        OemBatteryWarningBanner(
                            onSetupClick = onFixBatteryOptimization,
                            testTag = "shield_battery_warning_banner",
                            actionTestTag = "shield_battery_setup_button"
                        )
                    }
                }

                // Hero Frosted Power Orb + Selected Server Pill
                item {
                    HeroShieldCard(
                        vpnState = vpnState,
                        selectedServer = selectedServer,
                        selectedIsLocalDnsOnly = isLocalDns,
                        elapsedSeconds = elapsedSeconds,
                        snoozeMinutes = preferences.snoozeDurationMinutes,
                        isCheckingConnection = isCheckingQuickDns,
                        quickDnsResult = quickDnsResult,
                        onCheckConnection = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onQuickConnectionCheck()
                        },
                        onToggle = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleVpn()
                        },
                        onQuickPause5m = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showSnoozePickerDialog = true
                        },
                        onResumeQuickPause = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onResumeQuickPause()
                        },
                        onOpenServers = onOpenServers
                    )
                }

                // Compact DNS Mode + Short Ping + Quick DNS Race Toggle Card
                item {
                    val bestName = vpnState.fastestDnsLabel.ifBlank {
                        preferences.fastestDnsProviderName.takeIf { it.isNotBlank() }?.let { raw ->
                            runCatching { com.example.data.preferences.DnsProvider.valueOf(raw).label }.getOrNull()
                        }.orEmpty()
                    }
                    val displayDnsLabel = when {
                        isLocalDns -> bestName.ifBlank { preferences.dnsProvider.label }
                        else -> selectedServer?.name ?: preferences.dnsProvider.label
                    }
                    val displayPingMs = when {
                        quickDnsResult != null && quickDnsResult.latencyMs > 0 -> quickDnsResult.latencyMs
                        vpnState.fastestDnsPingMs > 0 -> vpnState.fastestDnsPingMs
                        preferences.fastestDnsPingMs > 0 -> preferences.fastestDnsPingMs
                        selectedServer != null && selectedServer.latencyMs > 0 -> selectedServer.latencyMs
                        else -> -1
                    }
                    HomeDnsInfoCard(
                        dnsLabel = displayDnsLabel,
                        isLocalMode = isLocalDns,
                        pingMs = displayPingMs,
                        dnsRaceEnabled = preferences.dnsRaceEnabled,
                        preferredMtuMode = preferences.preferredMtuMode,
                        onToggleDnsRace = onToggleDnsRace,
                        onOpenServers = onOpenServers,
                        onCheckPing = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onQuickConnectionCheck()
                        },
                        isCheckingPing = isCheckingQuickDns
                    )
                }

                // Tunnel routing status badge (Local Shield vs Foreign Tunnel + Port)
                item {
                    TunnelRoutingStatusBadge(
                        isLocalDnsOnly = isLocalDns,
                        serverName = selectedServer?.name ?: vpnState.activeProfileName,
                        countryCode = selectedServer?.countryCode ?: vpnState.activeCountryCode,
                        serverPort = selectedServer?.port ?: vpnState.activeServerPort
                    )
                }

                // 3 Quick Modes bar (Max Security / Gaming / Battery Saver)
                item {
                    QuickModesRow(
                        activeMode = preferences.activeQuickMode,
                        onSelectMode = { mode ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectQuickMode(mode)
                        }
                    )
                }

                // Compact VPN Auto-Off timer chips
                item {
                    VpnAutoOffTimerRow(
                        selectedMinutes = preferences.vpnAutoOffMinutes,
                        remainingSeconds = vpnState.vpnAutoOffRemainingSeconds,
                        onSelectMinutes = { mins ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectVpnAutoOffMinutes(mins)
                        }
                    )
                }

                // Default-collapsed Section: Stats, 7-day chart & recent blocked logs
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.TrackChanges,
                        title = strings.shieldSectionStatsTitle,
                        summary = String.format(
                            strings.shieldSectionStatsSummaryFormat,
                            totalBlockedDisplay,
                            formatBytes(savedBytesDisplay)
                        ),
                        badgeText = if (threatLogs.isNotEmpty()) "${threatLogs.size}" else null,
                        expanded = statsSectionExpanded,
                        onToggle = { statsSectionExpanded = !statsSectionExpanded },
                        testTag = "shield_section_stats_header"
                    )
                }

                item {
                    AnimatedVisibility(
                        visible = statsSectionExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            VeloGlassCard(shape = MaterialTheme.shapes.medium) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min)
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TelemetryStatColumn(
                                        label = strings.adsBlockedLabel,
                                        value = "$totalBlockedDisplay",
                                        valueColor = if (totalBlockedDisplay > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(0.95f)
                                    )
                                    VerticalDivider(color = veloColors.subtleDivider)
                                    TelemetryStatColumn(
                                        label = strings.dataSavedLabel,
                                        value = formatBytes(savedBytesDisplay),
                                        valueColor = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(0.95f)
                                    )
                                    VerticalDivider(color = veloColors.subtleDivider)
                                    TelemetryStatColumn(
                                        label = strings.liveSpeedLabel,
                                        value = "↓${formatSpeedCompact(vpnState.rxSpeedBytesPerSec)} ↑${formatSpeedCompact(vpnState.txSpeedBytesPerSec)}",
                                        valueColor = MaterialTheme.colorScheme.onSurface,
                                        valueFontSizeSp = 12f,
                                        modifier = Modifier.weight(1.15f)
                                    )
                                }
                            }
                            DailyStatsMiniCard(
                                stats7Days = dailyStats7Days,
                                onOpenHistorySheet = { activeSheet = ShieldSheetType.STATS_HISTORY },
                                modifier = Modifier.testTag("daily_stats_mini_card")
                            )
                            if (threatLogs.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    threatLogs.take(3).forEach { log ->
                                        ThreatLogRow(
                                            log = log,
                                            nowMillis = nowMillis,
                                            onClickAllowlist = { pendingWhitelistLog = log }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Collapsible Section 1: Filters, 7-day chart & recent blocked logs
                item {
                    val activeFilters = listOf(
                        preferences.adBlockEnabled,
                        preferences.trackerBlockEnabled,
                        preferences.malwareBlockEnabled,
                        preferences.socialBlockEnabled,
                        preferences.gamblingBlockEnabled
                    ).count { it }
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.Shield,
                        title = strings.shieldSectionFiltersTitle,
                        summary = strings.shieldSectionFiltersSummary,
                        badgeText = "$activeFilters/5",
                        expanded = filtersSectionExpanded,
                        onToggle = { filtersSectionExpanded = !filtersSectionExpanded },
                        testTag = "shield_section_filters_header"
                    )
                }

                item {
                    AnimatedVisibility(
                        visible = filtersSectionExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            UnifiedProtectionSwitchesCard(
                                preferences = preferences,
                                expandedPresets = showExtendedFilters,
                                onToggleExpandPresets = { showExtendedFilters = !showExtendedFilters },
                                onToggleAdBlock = onToggleAdBlock,
                                onToggleTrackerBlock = onToggleTrackerBlock,
                                onToggleMalwareBlock = onToggleMalwareBlock,
                                onToggleSocialBlock = onToggleSocialBlock,
                                onToggleGamblingBlock = onToggleGamblingBlock
                            )
                        }
                    }
                }

                // Collapsible Section 2: 2x2 Quick Tools Dock (opens ModalBottomSheets)
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.Speed,
                        title = strings.shieldSectionToolsTitle,
                        summary = strings.shieldSectionToolsSummary,
                        expanded = toolsSectionExpanded,
                        onToggle = { toolsSectionExpanded = !toolsSectionExpanded },
                        testTag = "shield_section_tools_header"
                    )
                }

                item {
                    AnimatedVisibility(
                        visible = toolsSectionExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuickToolTile(
                                    icon = Icons.Filled.Speed,
                                    title = strings.toolIpDnsTitle,
                                    subtitle = when {
                                        tunnelSpeedResult != null -> String.format(Locale.US, "%.1f Mbps", tunnelSpeedResult.downloadMbps)
                                        publicIpInfo.ip.isNotBlank() -> publicIpInfo.ip
                                        else -> strings.toolIpDnsSubtitle
                                    },
                                    isHighlighted = quickDnsResult?.dnsLeakFree == true,
                                    testTag = "tool_ip_dns_card",
                                    onClick = { activeSheet = ShieldSheetType.IP_SPEED },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                QuickToolTile(
                                    icon = Icons.Filled.SportsEsports,
                                    title = strings.toolGameBoosterTitle,
                                    subtitle = if (preferences.gameBoosterEnabled && vpnState.isGameBoosterActive) {
                                        val pingText = if (vpnState.gamePingMs > 0) "${vpnState.gamePingMs}ms" else "--ms"
                                        "${preferences.gameBoosterAppName.ifBlank { strings.gameBoosterActiveBadge }} • $pingText"
                                    } else {
                                        selectedGameApp?.appName ?: strings.gameBoosterReadyBadge
                                    },
                                    isHighlighted = preferences.gameBoosterEnabled && vpnState.isGameBoosterActive,
                                    testTag = "tool_game_booster_card",
                                    onClick = { activeSheet = ShieldSheetType.GAME_BOOSTER },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuickToolTile(
                                    icon = Icons.Filled.Autorenew,
                                    title = strings.toolAutoRotateTitle,
                                    subtitle = if (preferences.autoIpRotationEnabled && wireGuardPoolCount > 0) {
                                        formatMmSs(rotationCountdownSeconds)
                                    } else {
                                        String.format(strings.autoRotateMinuteFormat, preferences.autoIpRotationIntervalMinutes)
                                    },
                                    isHighlighted = preferences.autoIpRotationEnabled && wireGuardPoolCount > 0,
                                    testTag = "tool_auto_rotate_card",
                                    onClick = { activeSheet = ShieldSheetType.AUTO_ROTATE },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                QuickToolTile(
                                    icon = Icons.AutoMirrored.Filled.Rule,
                                    title = strings.toolCustomRulesTitle,
                                    subtitle = String.format(strings.toolRulesCountFormat, userRulesCount),
                                    isHighlighted = userRulesCount > 0,
                                    testTag = "tool_custom_rules_card",
                                    onClick = { activeSheet = ShieldSheetType.CUSTOM_RULES },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Active Tool ModalBottomSheet
    activeSheet?.let { sheetType ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = sheetState,
            containerColor = veloColors.glassSurfaceElevated
        ) {
            when (sheetType) {
                ShieldSheetType.STATS_HISTORY -> StatsAndHistorySheetContent(
                    stats7Days = dailyStats7Days,
                    threatLogs = threatLogs,
                    nowMillis = nowMillis,
                    onClearLogs = onClearLogs,
                    onClickAllowlist = { pendingWhitelistLog = it }
                )
                ShieldSheetType.IP_SPEED -> IpAndSpeedSheetContent(
                    vpnState = vpnState,
                    selectedServer = selectedServer,
                    publicIpInfo = publicIpInfo,
                    isFetchingIp = isFetchingIp,
                    quickDnsResult = quickDnsResult,
                    isCheckingQuickDns = isCheckingQuickDns,
                    tunnelSpeedResult = tunnelSpeedResult,
                    isRunningSpeedTest = isRunningSpeedTest,
                    onRefreshIp = onRefreshIp,
                    onRunQuickDnsCheck = onRunQuickDnsCheck,
                    onRunSpeedBenchmark = onRunSpeedBenchmark,
                    onOpenServers = {
                        activeSheet = null
                        onOpenServers()
                    },
                    onQuickSwitchToWireGuard = {
                        activeSheet = null
                        onQuickSwitchToWireGuard()
                    }
                )
                ShieldSheetType.GAME_BOOSTER -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(start = 18.dp, end = 18.dp, bottom = 28.dp)
                ) {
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
                ShieldSheetType.AUTO_ROTATE -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(start = 18.dp, end = 18.dp, bottom = 28.dp)
                ) {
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
                ShieldSheetType.CUSTOM_RULES -> CustomRulesSheetContent(
                    customRules = customRules,
                    onOpenAddRule = { showAddRuleDialog = true },
                    onDeleteRule = onDeleteRule,
                    onTestFilter = onTestFilter,
                    onExportRulePack = onExportRulePack,
                    onImportRulePack = onImportRulePack
                )
            }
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
        WhitelistConfirmDialog(
            domain = log.domain,
            onDismiss = { pendingWhitelistLog = null },
            onConfirm = {
                onWhitelistDomain(log.domain)
                pendingWhitelistLog = null
                onShowMessage(String.format(strings.whitelistAddedMessageFormat, log.domain))
            }
        )
    }

    if (showSnoozePickerDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showSnoozePickerDialog = false },
            title = { Text(strings.snoozeDialogTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 15, 30).forEach { minutes ->
                        val selected = preferences.snoozeDurationMinutes == minutes
                        OutlinedButton(
                            onClick = {
                                showSnoozePickerDialog = false
                                onSelectSnoozeDuration(minutes)
                                onQuickPauseMinutes(minutes)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else veloColors.glassBorder
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    Color.Transparent
                                },
                                contentColor = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("snooze_option_${minutes}m")
                        ) {
                            Text(String.format(strings.snoozeMinuteOptionFormat, minutes))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSnoozePickerDialog = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }
}

@Composable
private fun HeroShieldCard(
    vpnState: VpnRuntimeState,
    selectedServer: VpnServerProfile?,
    selectedIsLocalDnsOnly: Boolean,
    elapsedSeconds: Long,
    snoozeMinutes: Int,
    isCheckingConnection: Boolean,
    quickDnsResult: QuickDnsLatencyResult?,
    onCheckConnection: () -> Unit,
    onToggle: () -> Unit,
    onQuickPause5m: () -> Unit,
    onResumeQuickPause: () -> Unit,
    onOpenServers: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val isConnected = vpnState.connectionState == VpnConnectionState.CONNECTED
    val isConnecting = vpnState.connectionState == VpnConnectionState.CONNECTING
    val isPaused = vpnState.isQuickPaused
    val isError = vpnState.connectionState == VpnConnectionState.ERROR
    val selectedProtocol = selectedServer?.protocol

    val coreColor by animateColorAsState(
        targetValue = when {
            isPaused -> veloColors.amber
            isConnected -> veloColors.emerald
            isConnecting -> veloColors.emerald
            isError -> veloColors.crimson
            else -> Color(0xFF64748B)
        },
        animationSpec = spring(),
        label = "coreColor"
    )

    val secondaryGlow = when {
        isConnected -> veloColors.emerald
        isPaused -> veloColors.amber
        else -> coreColor
    }

    val pulseRadius: Float
    val sweepAngle: Float
    if (isConnected || isConnecting) {
        val infiniteTransition = rememberInfiniteTransition(label = "radarPulse")
        val animPulse by infiniteTransition.animateFloat(
            initialValue = 0.56f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isConnecting) 900 else 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulseRadius"
        )
        val animSweep by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sweepAngle"
        )
        pulseRadius = animPulse
        sweepAngle = animSweep
    } else {
        pulseRadius = 0.56f
        sweepAngle = 0f
    }

    VeloGlassCard(
        elevated = true,
        borderWidth = 1.dp,
        borderColor = when {
            isConnected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            isPaused -> veloColors.amber.copy(alpha = 0.5f)
            else -> veloColors.glassBorder
        },
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp, bottom = 16.dp, start = 18.dp, end = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(164.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxR = size.minDimension / 2f

                        drawCircle(
                            color = coreColor.copy(alpha = if (isConnected) 0.28f else 0.14f),
                            radius = maxR * 0.90f,
                            center = center,
                            style = Stroke(width = 1.2.dp.toPx())
                        )

                        if (isConnected || isConnecting) {
                            val alphaPulse = (1f - pulseRadius).coerceIn(0f, 0.26f)
                            drawCircle(
                                color = coreColor.copy(alpha = alphaPulse),
                                radius = maxR * pulseRadius,
                                center = center,
                                style = Stroke(width = 1.4.dp.toPx())
                            )

                            drawArc(
                                color = coreColor.copy(alpha = 0.72f),
                                startAngle = sweepAngle,
                                sweepAngle = 64f,
                                useCenter = false,
                                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = when {
                            isConnected -> MaterialTheme.colorScheme.primary
                            isPaused -> veloColors.amberDim
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(2.dp, coreColor),
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .size(116.dp)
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
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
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

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = when {
                        isPaused -> strings.quickPausedStatus
                        isConnected -> strings.homeStatusProtected
                        isConnecting -> strings.homeStatusConnecting
                        isError -> strings.statusError
                        else -> strings.homeStatusOff
                    },
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = coreColor,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = when {
                        isPaused -> "${strings.quickPausedSubtitle} ${formatMmSs(vpnState.quickPauseRemainingSeconds)}"
                        isConnected -> when {
                            selectedIsLocalDnsOnly -> strings.protectedLocalDnsSubtitle
                            selectedProtocol == VpnProtocol.OPENVPN.name -> strings.protectedOpenVpnSubtitle
                            selectedProtocol == VpnProtocol.IKEV2.name -> strings.protectedIkev2Subtitle
                            else -> strings.protectedSubtitle
                        }
                        isConnecting -> strings.connectingSubtitle
                        isError -> vpnState.errorMessage ?: strings.unprotectedSubtitle
                        else -> strings.unprotectedSubtitle
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                AnimatedVisibility(visible = isConnected) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = veloColors.emeraldDim
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = formatElapsed(elapsedSeconds),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            val pauseLabel = String.format(strings.quickPauseFormat, snoozeMinutes)
                            OutlinedButton(
                                onClick = onQuickPause5m,
                                border = BorderStroke(1.dp, veloColors.glassBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_pause_5m_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PauseCircleOutline,
                                    contentDescription = pauseLabel,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = pauseLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        // Compact "Check connection" action button while VPN is active
                        OutlinedButton(
                            onClick = onCheckConnection,
                            enabled = !isCheckingConnection,
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = veloColors.emeraldDim.copy(alpha = 0.5f),
                                contentColor = veloColors.emerald
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("shield_check_connection_button")
                        ) {
                            if (isCheckingConnection) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = veloColors.emerald
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.shieldCheckingConnection,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.NetworkCheck,
                                    contentDescription = strings.shieldCheckConnectionButton,
                                    tint = veloColors.emerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val label = if (quickDnsResult != null && quickDnsResult.latencyMs > 0) {
                                    "${strings.shieldCheckConnectionButton} • ${quickDnsResult.latencyMs}ms"
                                } else {
                                    strings.shieldCheckConnectionButton
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = isPaused) {
                    Button(
                        onClick = onResumeQuickPause,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = veloColors.amber,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .heightIn(min = 48.dp)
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
                        color = if (isError) veloColors.crimson else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            // Active node / server switcher flat row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(onClick = onOpenServers)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("selected_server_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Public,
                    contentDescription = strings.selectedNodeLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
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
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedServer != null && selectedServer.latencyMs > 0) {
                    Text(
                        text = "${selectedServer.latencyMs}ms",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = strings.navServers,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HomeDnsInfoCard(
    dnsLabel: String,
    isLocalMode: Boolean,
    pingMs: Int,
    dnsRaceEnabled: Boolean,
    preferredMtuMode: Int,
    onToggleDnsRace: (Boolean) -> Unit,
    onOpenServers: () -> Unit,
    onCheckPing: () -> Unit,
    isCheckingPing: Boolean
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val pingColor = when {
        pingMs <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        pingMs <= 60 -> veloColors.emerald
        pingMs <= 130 -> veloColors.amber
        else -> veloColors.crimson
    }
    val mtuShort = if (preferredMtuMode == 0) strings.netMtuAuto else "$preferredMtuMode"

    VeloGlassCard(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.testTag("home_dns_info_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenServers),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = strings.homeDnsInfoCardTitle,
                        tint = veloColors.emerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = dnsLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isLocalMode) {
                                "DNS • MTU $mtuShort"
                            } else {
                                "Tunnel • MTU $mtuShort"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isCheckingPing, onClick = onCheckPing)
                        .testTag("home_dns_ping_pill")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCheckingPing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = veloColors.emerald
                            )
                        } else {
                            Text(
                                text = if (pingMs > 0) "$pingMs ms" else "-- ms",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = pingColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onToggleDnsRace(!dnsRaceEnabled) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.netDnsRaceTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = strings.netDnsRaceDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = dnsRaceEnabled,
                    onCheckedChange = onToggleDnsRace,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = veloColors.emerald
                    ),
                    modifier = Modifier.testTag("home_dns_race_switch")
                )
            }
        }
    }
}

@Composable
private fun UnifiedProtectionSwitchesCard(
    preferences: UserSecurityPreferences,
    expandedPresets: Boolean,
    onToggleExpandPresets: () -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleTrackerBlock: (Boolean) -> Unit,
    onToggleMalwareBlock: (Boolean) -> Unit,
    onToggleSocialBlock: (Boolean) -> Unit,
    onToggleGamblingBlock: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    VeloGlassCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            CompactShieldToggleItem(
                icon = Icons.Filled.Block,
                title = strings.adBlockerTitle,
                description = strings.adBlockerDesc,
                checked = preferences.adBlockEnabled,
                accentColor = veloColors.emerald,
                testTag = "toggle_ad_block",
                onCheckedChange = onToggleAdBlock
            )
            HorizontalDivider(color = veloColors.subtleDivider)
            CompactShieldToggleItem(
                icon = Icons.Filled.TrackChanges,
                title = strings.trackerBlockerTitle,
                description = strings.trackerBlockerDesc,
                checked = preferences.trackerBlockEnabled,
                accentColor = veloColors.emerald,
                testTag = "toggle_tracker_block",
                onCheckedChange = onToggleTrackerBlock
            )
            HorizontalDivider(color = veloColors.subtleDivider)
            CompactShieldToggleItem(
                icon = Icons.Filled.Security,
                title = strings.malwareBlockerTitle,
                description = strings.malwareBlockerDesc,
                checked = preferences.malwareBlockEnabled,
                accentColor = veloColors.emerald,
                testTag = "toggle_malware_block",
                onCheckedChange = onToggleMalwareBlock
            )
            HorizontalDivider(color = veloColors.subtleDivider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggleExpandPresets)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("toggle_extended_presets_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.presetBlocklistsToggleLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = veloColors.emerald,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expandedPresets) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = strings.presetBlocklistsToggleLabel,
                    tint = veloColors.emerald
                )
            }

            AnimatedVisibility(visible = expandedPresets) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = veloColors.subtleDivider)
                    CompactShieldToggleItem(
                        icon = Icons.Filled.Share,
                        title = strings.socialBlockerTitle,
                        description = strings.socialBlockerDesc,
                        checked = preferences.socialBlockEnabled,
                        accentColor = veloColors.emerald,
                        testTag = "toggle_social_block",
                        onCheckedChange = onToggleSocialBlock
                    )
                    HorizontalDivider(color = veloColors.subtleDivider)
                    CompactShieldToggleItem(
                        icon = Icons.Filled.Casino,
                        title = strings.gamblingBlockerTitle,
                        description = strings.gamblingBlockerDesc,
                        checked = preferences.gamblingBlockEnabled,
                        accentColor = veloColors.emerald,
                        testTag = "toggle_gambling_block",
                        onCheckedChange = onToggleGamblingBlock
                    )
                }
            }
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
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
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
private fun TelemetryStatColumn(
    label: String,
    value: String,
    valueColor: Color,
    valueFontSizeSp: Float = 16f,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = valueFontSizeSp.sp
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickToolTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isHighlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val veloColors = VeloTheme.colors
    val primary = MaterialTheme.colorScheme.primary
    VeloGlassCard(
        modifier = modifier.testTag(testTag),
        borderColor = if (isHighlighted) primary.copy(alpha = 0.45f) else veloColors.glassBorder,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isHighlighted) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                if (isHighlighted) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(primary)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickModesRow(
    activeMode: SecurityQuickMode,
    onSelectMode: (SecurityQuickMode) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val modes = listOf(
        Triple(SecurityQuickMode.MAX_SECURITY, strings.quickModeMaxSecurity, Icons.Filled.Security),
        Triple(SecurityQuickMode.GAMING, strings.quickModeGaming, Icons.Filled.SportsEsports),
        Triple(SecurityQuickMode.BATTERY_SAVER, strings.quickModeBatterySaver, Icons.Filled.BatteryChargingFull)
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = strings.quickModesLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_modes_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            modes.forEach { (mode, label, icon) ->
                val isSelected = activeMode == mode
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) veloColors.emeraldDim else veloColors.glassSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) veloColors.emerald.copy(alpha = 0.65f) else veloColors.glassBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectMode(mode) }
                        .testTag("quick_mode_${mode.name}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = if (isSelected) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) veloColors.emerald else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        val activeDesc = when (activeMode) {
            SecurityQuickMode.MAX_SECURITY -> strings.quickModeDescMaxSecurity
            SecurityQuickMode.GAMING -> strings.quickModeDescGaming
            SecurityQuickMode.BATTERY_SAVER -> strings.quickModeDescBatterySaver
            SecurityQuickMode.NONE -> ""
        }
        if (activeDesc.isNotBlank()) {
            Text(
                text = activeDesc,
                style = MaterialTheme.typography.labelSmall,
                color = veloColors.emerald,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("quick_mode_active_desc")
            )
        }
    }
}

@Composable
private fun VpnAutoOffTimerRow(
    selectedMinutes: Int,
    remainingSeconds: Int,
    onSelectMinutes: (Int) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val options = com.example.data.preferences.UserPreferencesRepository.VALID_AUTO_OFF_MINUTES
    val emeraldChipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = veloColors.emeraldDim,
        selectedLabelColor = veloColors.emerald,
        selectedLeadingIconColor = veloColors.emerald
    )
    VeloGlassCard(
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.testTag("vpn_auto_off_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Timer,
                        contentDescription = strings.autoOffTimerLabel,
                        tint = if (selectedMinutes > 0) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = strings.autoOffTimerLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (remainingSeconds > 0) {
                    val mins = remainingSeconds / 60
                    val secs = remainingSeconds % 60
                    Text(
                        text = String.format(Locale.getDefault(), strings.autoOffRemainingFormat, mins, secs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = veloColors.amber,
                        modifier = Modifier.testTag("vpn_auto_off_countdown")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                options.forEach { mins ->
                    val label = if (mins <= 0) "∞" else "${mins}m"
                    FilterChip(
                        selected = selectedMinutes == mins,
                        onClick = { onSelectMinutes(mins) },
                        colors = emeraldChipColors,
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("vpn_auto_off_chip_$mins")
                    )
                }
            }
        }
    }
}


