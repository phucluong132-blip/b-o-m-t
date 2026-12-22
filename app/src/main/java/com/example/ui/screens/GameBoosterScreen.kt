package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.ScreenLockLandscape
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.preferences.GameSessionSummary
import com.example.data.preferences.PerGameProfile
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.InstalledAppItem
import com.example.game.GameBoostExecutionResult
import com.example.game.GameBoosterShortcutHelper
import com.example.game.GameBoosterSystemController
import com.example.game.GameSystemTelemetry
import com.example.game.ThermalSource
import com.example.ui.components.AsyncAppIcon
import com.example.ui.components.NetworkAccelerationCard
import com.example.ui.components.OemBatteryWarningBanner
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloCollapsibleSectionHeader
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.vpn.GamingLatencyMeasurement
import com.example.vpn.NetworkStability
import com.example.vpn.PreGameNetworkCheckResult
import com.example.vpn.VpnRuntimeState
import java.util.Locale

@Composable
fun GameBoosterScreen(
    preferences: UserSecurityPreferences,
    vpnState: VpnRuntimeState,
    systemTelemetry: GameSystemTelemetry,
    lastBoostExecution: GameBoostExecutionResult?,
    selectedGameApp: InstalledAppItem?,
    gamePickerApps: List<InstalledAppItem>,
    allInstalledApps: List<InstalledAppItem>,
    gamingLatency: GamingLatencyMeasurement?,
    livePingMs: Int = -1,
    isMeasuringLatency: Boolean,
    isActivatingBooster: Boolean,
    preGameCheckResult: PreGameNetworkCheckResult? = null,
    isRunningPreGameCheck: Boolean = false,
    onRunPreGameCheck: () -> Unit = {},
    onUpdatePerGameProfile: (PerGameProfile, Activity?) -> Unit = { _, _ -> },
    onToggleHudPositionLocked: (Boolean) -> Unit = {},
    onToggleHudAutoFade: (Boolean) -> Unit = {},
    onSelectThermalAlertThreshold: (Int) -> Unit = {},
    onClearSessionHistory: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onScreenActiveChanged: (Boolean) -> Unit = {},
    onSelectGame: (InstalledAppItem) -> Unit,
    onAddManualGame: (String) -> Unit,
    onRemoveManualGame: (String) -> Unit,
    onToggleGameWhitelistApp: (String, Boolean) -> Unit = { _, _ -> },
    onMeasureLatency: () -> Unit,
    onCleanRamNow: () -> Unit,
    onToggleDndOptimize: (Boolean) -> Unit,
    onToggleRotationLock: (Boolean, Activity?) -> Unit,
    onToggleFloatingHud: (Boolean) -> Unit,
    onToggleNetworkFirewall: (Boolean) -> Unit,
    onToggleGameTurboCompat: (Boolean) -> Unit = {},
    isIgnoringBatteryOptimizations: Boolean = true,
    onFixBatteryOptimization: () -> Unit = {},
    onBoostAndPlay: (InstalledAppItem, Activity?) -> Unit,
    onRelaunchGame: (InstalledAppItem) -> Unit = {},
    onStopBooster: (Activity?) -> Unit,
    onRefreshTelemetry: () -> Unit,
    isMeasuringFastestDns: Boolean = false,
    onToggleNetworkAcceleration: (Boolean) -> Unit = {},
    onToggleLowBandwidthMode: (Boolean) -> Unit = {},
    onRetestFastestDns: () -> Unit = {},
    onSelectMtuMode: (Int) -> Unit = {},
    onToggleDnsRace: (Boolean) -> Unit = {},
    onToggleFastPath: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    var showManualAddDialog by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var showOverlayPermissionDialog by remember { mutableStateOf(false) }
    var showClearSessionsDialog by remember { mutableStateOf(false) }
    var sessionFilter by rememberSaveable { mutableStateOf(GameSessionFilter.ALL) }
    var gamesSectionExpanded by rememberSaveable { mutableStateOf(false) }
    var hudSectionExpanded by rememberSaveable { mutableStateOf(false) }
    var networkSectionExpanded by rememberSaveable { mutableStateOf(false) }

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

    val detectedGames = remember(gamePickerApps) {
        gamePickerApps.filter { it.isGame }
    }
    val whitelistedAppItems = remember(allInstalledApps, preferences.gameWhitelistPackages) {
        allInstalledApps.filter { preferences.gameWhitelistPackages.contains(it.packageName) }
    }

    val tempColor = when {
        systemTelemetry.batteryTempCelsius > 43f -> veloColors.crimson
        systemTelemetry.batteryTempCelsius > 40f -> veloColors.amber
        else -> MaterialTheme.colorScheme.onSurface
    }
    val pingMs = when {
        livePingMs == Int.MIN_VALUE -> gamingLatency?.pingMs ?: -1
        else -> livePingMs
    }
    val pingColor = when {
        pingMs <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        pingMs < 60 -> veloColors.emerald
        pingMs < 130 -> veloColors.amber
        else -> veloColors.crimson
    }

    VeloAmbientBackdrop(
        accentColor = veloColors.emerald,
        intensity = 0f,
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
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = strings.gameBoosterTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = strings.gameTabSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (vpnState.isGameBoosterActive || vpnState.isGameNetworkFirewallActive) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = veloColors.emeraldDim
                            ) {
                                Text(
                                    text = if (vpnState.isGameNetworkFirewallActive) {
                                        strings.gameBoosterActiveBadge
                                    } else {
                                        strings.activeTag
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = veloColors.emerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Compact OEM Battery Optimization Warning Banner
                if (!isIgnoringBatteryOptimizations) {
                    item {
                        OemBatteryWarningBanner(
                            onSetupClick = onFixBatteryOptimization,
                            testTag = "game_battery_warning_banner",
                            actionTestTag = "game_battery_fix_button"
                        )
                    }
                }

                // Compact Pre-match Summary Card (Ping/Jitter, Battery Temp, Game Turbo reminder)
                item {
                    PreMatchSummaryCard(
                        pingMs = pingMs,
                        jitterMs = gamingLatency?.jitterMs ?: 0,
                        batteryTempCelsius = systemTelemetry.batteryTempCelsius,
                        gameTurboCompatMode = preferences.gameTurboCompatMode,
                        pingColor = pingColor,
                        tempColor = tempColor
                    )
                }

                // Weak-Signal / Low-Bandwidth Game Mode Quick Card
                item {
                    VeloGlassCard(modifier = Modifier.testTag("game_weak_signal_card")) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onToggleLowBandwidthMode(!preferences.gameLowBandwidthMode) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = strings.gameWeakSignalTitle,
                                tint = if (preferences.gameLowBandwidthMode) veloColors.amber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.gameWeakSignalTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = strings.gameWeakSignalDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = preferences.gameLowBandwidthMode,
                                onCheckedChange = onToggleLowBandwidthMode,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = veloColors.amber
                                ),
                                modifier = Modifier.testTag("game_weak_signal_switch")
                            )
                        }
                    }
                }

                // Compact Quick Controls Card: 4 MTU chips + Floating HUD toggle
                item {
                    VeloGlassCard(modifier = Modifier.testTag("game_quick_controls_card")) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = strings.netMtuLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val mtuOptions = listOf(0, 1280, 1400, 1500)
                                mtuOptions.forEach { opt ->
                                    val selected = preferences.preferredMtuMode == opt
                                    val label = if (opt == 0) strings.netMtuAuto else opt.toString()
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectMtuMode(opt) },
                                        label = {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = veloColors.emeraldDim,
                                            selectedLabelColor = veloColors.emerald
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("game_mtu_chip_$opt")
                                    )
                                }
                            }

                            HorizontalDivider(color = veloColors.subtleDivider)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        val wantEnable = !(preferences.gameFloatingHudEnabled && systemTelemetry.hasOverlayPermission)
                                        if (wantEnable && !systemTelemetry.hasOverlayPermission) {
                                            showOverlayPermissionDialog = true
                                        } else {
                                            onToggleFloatingHud(wantEnable)
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PictureInPictureAlt,
                                    contentDescription = strings.gameHudFloatingShort,
                                    tint = if (preferences.gameFloatingHudEnabled && systemTelemetry.hasOverlayPermission) {
                                        veloColors.emerald
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = strings.gameHudFloatingShort,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = preferences.gameFloatingHudEnabled && systemTelemetry.hasOverlayPermission,
                                    onCheckedChange = { wantEnable ->
                                        if (wantEnable && !systemTelemetry.hasOverlayPermission) {
                                            showOverlayPermissionDialog = true
                                        } else {
                                            onToggleFloatingHud(wantEnable)
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = veloColors.emerald
                                    ),
                                    modifier = Modifier.testTag("game_quick_hud_switch")
                                )
                            }
                        }
                    }
                }

                // Real-time Hardware & Network Telemetry Grid (100% real sensors, 0% mock)
                item {
                    val ramValid = systemTelemetry.ramTotalGb > 0f
                    val ramFormatted = if (ramValid) {
                        String.format(
                            Locale.US,
                            strings.gameRamUsageGbFormat,
                            systemTelemetry.ramUsedGb,
                            systemTelemetry.ramTotalGb,
                            systemTelemetry.ramUsagePercent
                        )
                    } else {
                        "--"
                    }
                    val tempSourceLabel = when (systemTelemetry.temperatureSource) {
                        ThermalSource.THERMAL_ZONE -> strings.gameTempSourceThermalZone
                        ThermalSource.BATTERY -> strings.gameTempSourceBattery
                        ThermalSource.UNAVAILABLE -> "--"
                    }
                    val tempDetail = if (systemTelemetry.batteryTempCelsius > 0f) {
                        "$tempSourceLabel • ${strings.gameTelemetryBatteryLabel}: ${systemTelemetry.batteryLevel}%"
                    } else {
                        "${strings.gameTelemetryBatteryLabel}: ${systemTelemetry.batteryLevel}%"
                    }
                    val refreshHz = systemTelemetry.screenRefreshHz
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryMetricTile(
                                icon = Icons.Filled.Memory,
                                label = strings.gameTelemetryRamLabel,
                                value = if (ramValid) "${systemTelemetry.ramUsagePercent}%" else "--",
                                detail = ramFormatted,
                                valueColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricTile(
                                icon = Icons.Filled.Thermostat,
                                label = strings.gameTelemetryTempLabel,
                                value = if (systemTelemetry.batteryTempCelsius > 0f) {
                                    String.format(Locale.US, "%.1f°C", systemTelemetry.batteryTempCelsius)
                                } else {
                                    "--°C"
                                },
                                detail = tempDetail,
                                valueColor = tempColor,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryMetricTile(
                                icon = Icons.Filled.GraphicEq,
                                label = strings.gameTelemetryFpsLabel,
                                value = if (refreshHz > 0) "$refreshHz Hz" else "--",
                                detail = if (ramValid) {
                                    "${strings.gameFpsEstimatedHint} • ${String.format(Locale.getDefault(), strings.gameRamFreeMbFormat, systemTelemetry.ramAvailMb)}"
                                } else {
                                    strings.gameFpsEstimatedHint
                                },
                                valueColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricTile(
                                icon = Icons.Filled.NetworkCheck,
                                label = strings.gameTelemetryPingLabel,
                                value = if (pingMs > 0) "$pingMs ms" else "--",
                                detail = when {
                                    pingMs > 0 && gamingLatency != null && gamingLatency.jitterMs > 0 ->
                                        "1.1.1.1 • ±${gamingLatency.jitterMs} ms"
                                    pingMs > 0 -> "1.1.1.1"
                                    else -> strings.gamePingOfflineTimeout
                                },
                                valueColor = pingColor,
                                onClick = onMeasureLatency,
                                isBusy = isMeasuringLatency,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Last Boost Execution Telemetry Result Banner
                if (lastBoostExecution != null) {
                    item {
                        VeloGlassCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = veloColors.emerald
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = String.format(
                                        strings.gameBoostResultFormat,
                                        lastBoostExecution.ramFreedMb,
                                        lastBoostExecution.availRamAfterMb
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Primary CTA: Activate Game Network Boost / Stop Booster
                item {
                    val activeGame = selectedGameApp
                    val isDeviceHot = systemTelemetry.batteryTempCelsius >= preferences.thermalAlertThresholdC.toFloat()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isDeviceHot) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = veloColors.amber.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, veloColors.amber.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("game_thermal_warning_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Thermostat,
                                        contentDescription = null,
                                        tint = veloColors.amber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = String.format(
                                            Locale.getDefault(),
                                            strings.gameThermalPreLaunchWarningFormat,
                                            systemTelemetry.batteryTempCelsius
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = veloColors.amber
                                    )
                                }
                            }
                        }
                        if (activeGame != null &&
                            vpnState.isGameBoosterActive &&
                            vpnState.boostedGamePackage == activeGame.packageName
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = veloColors.emeraldDim,
                                border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = veloColors.emerald,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = String.format(
                                            strings.gameManualLaunchGuideFormat,
                                            activeGame.appName
                                        ),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = veloColors.emerald
                                    )
                                }
                            }
                            Button(
                                onClick = { onRelaunchGame(activeGame) },
                                colors = ButtonDefaults.buttonColors(containerColor = veloColors.emerald),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("game_booster_relaunch_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RocketLaunch,
                                    contentDescription = strings.gameRelaunchButton,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.gameRelaunchButton, style = MaterialTheme.typography.titleSmall)
                            }
                            OutlinedButton(
                                onClick = { onStopBooster(activity) },
                                border = BorderStroke(1.dp, veloColors.glassBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    contentColor = veloColors.crimson
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("game_booster_stop_button")
                            ) {
                                Text(strings.gameStopBoostButton)
                            }
                        } else {
                            Button(
                                onClick = {
                                    selectedGameApp?.let { onBoostAndPlay(it, activity) }
                                },
                                enabled = selectedGameApp != null && !isActivatingBooster,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = veloColors.emerald,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .testTag("game_booster_launch_button")
                            ) {
                                if (isActivatingBooster) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(strings.gameBoostingButton)
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.RocketLaunch,
                                        contentDescription = strings.gameBoostPlayButton,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.gameBoostPlayButton,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 1: Games & Per-Game Profile
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.SportsEsports,
                        title = strings.gameSectionGamesTitle,
                        summary = strings.gameSectionGamesSummary,
                        badgeText = if (detectedGames.isNotEmpty()) "${detectedGames.size}" else null,
                        expanded = gamesSectionExpanded,
                        onToggle = { gamesSectionExpanded = !gamesSectionExpanded },
                        testTag = "game_section_games_header"
                    )
                }

                item {
                    AnimatedVisibility(
                        visible = gamesSectionExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            VeloGlassCard {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.SportsEsports,
                                                contentDescription = strings.gamePickerTitle,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = strings.gamePickerTitle,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { showManualAddDialog = true },
                                            border = BorderStroke(1.dp, veloColors.glassBorder),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("game_manual_add_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = strings.gameManualAddButton,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = strings.gameManualAddButton,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }

                                    if (detectedGames.isEmpty()) {
                                        Text(
                                            text = strings.gameSelectPlaceholder,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(detectedGames, key = { it.packageName }) { game ->
                                                val isSelected = selectedGameApp?.packageName == game.packageName
                                                val isManual = preferences.customGamePackages.contains(game.packageName)
                                                VeloGlassCard(
                                                    elevated = isSelected,
                                                    borderColor = if (isSelected) veloColors.emerald else veloColors.glassBorder,
                                                    borderWidth = if (isSelected) 1.5.dp else 1.dp,
                                                    onClick = { onSelectGame(game) },
                                                    modifier = Modifier
                                                        .width(126.dp)
                                                        .testTag("game_card_${game.packageName}")
                                                ) {
                                                    Box(modifier = Modifier.fillMaxWidth()) {
                                                        Column(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(10.dp),
                                                            horizontalAlignment = Alignment.CenterHorizontally,
                                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            AsyncAppIcon(
                                                                packageName = game.packageName,
                                                                contentDescription = game.appName,
                                                                modifier = Modifier.size(40.dp)
                                                            )
                                                            Text(
                                                                text = game.appName,
                                                                style = MaterialTheme.typography.labelMedium.copy(
                                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                                ),
                                                                color = if (isSelected) veloColors.emerald else MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            val cardMode = preferences.perGameProfiles[game.packageName]?.profileMode
                                                                ?: com.example.data.preferences.GameProfileMode.BALANCED
                                                            val badgeLabel = when (cardMode) {
                                                                com.example.data.preferences.GameProfileMode.LOW_PING -> strings.gameModeLowPingShort
                                                                com.example.data.preferences.GameProfileMode.BALANCED -> strings.gameModeBalancedShort
                                                                com.example.data.preferences.GameProfileMode.BATTERY_SAVER -> strings.gameModeBatteryShort
                                                            }
                                                            val badgeColor = when (cardMode) {
                                                                com.example.data.preferences.GameProfileMode.LOW_PING -> veloColors.emerald
                                                                com.example.data.preferences.GameProfileMode.BALANCED -> MaterialTheme.colorScheme.onSurfaceVariant
                                                                com.example.data.preferences.GameProfileMode.BATTERY_SAVER -> veloColors.amber
                                                            }
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = badgeColor.copy(alpha = 0.14f)
                                                            ) {
                                                                Text(
                                                                    text = badgeLabel,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = badgeColor,
                                                                    maxLines = 1,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                        if (isManual) {
                                                            IconButton(
                                                                onClick = { onRemoveManualGame(game.packageName) },
                                                                modifier = Modifier.align(Alignment.TopEnd)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Filled.Close,
                                                                    contentDescription = strings.deleteServer,
                                                                    modifier = Modifier.size(14.dp),
                                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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

                            selectedGameApp?.let { currentGame ->
                                val currentProfile = preferences.perGameProfiles[currentGame.packageName]
                                    ?: PerGameProfile(
                                        packageName = currentGame.packageName,
                                        autoHud = preferences.gameFloatingHudEnabled,
                                        keepScreenOn = false,
                                        rotationLock = preferences.gameOptimizeRotationLockEnabled,
                                        brightnessLock = false
                                    )
                                VeloGlassCard {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = String.format(strings.perGameProfileTitleFormat, currentGame.appName),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val chipColors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = veloColors.emeraldDim,
                                                selectedLabelColor = veloColors.emerald
                                            )
                                            com.example.data.preferences.GameProfileMode.entries.forEach { mode ->
                                                val modeLabel = when (mode) {
                                                    com.example.data.preferences.GameProfileMode.LOW_PING -> strings.gameModeLowPingShort
                                                    com.example.data.preferences.GameProfileMode.BALANCED -> strings.gameModeBalancedShort
                                                    com.example.data.preferences.GameProfileMode.BATTERY_SAVER -> strings.gameModeBatteryShort
                                                }
                                                FilterChip(
                                                    selected = currentProfile.profileMode == mode,
                                                    onClick = {
                                                        onUpdatePerGameProfile(currentProfile.copy(profileMode = mode), activity)
                                                    },
                                                    colors = chipColors,
                                                    label = {
                                                        Text(
                                                            text = modeLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp)
                                                        .testTag("game_profile_mode_${mode.name}")
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = veloColors.subtleDivider)
                                        GameOptimizerToggleRow(
                                            icon = Icons.Filled.PictureInPictureAlt,
                                            title = strings.profileAutoHudLabel,
                                            subtitle = strings.gameOptHudDesc,
                                            checked = currentProfile.autoHud && systemTelemetry.hasOverlayPermission,
                                            enabled = true,
                                            testTag = "profile_auto_hud_switch",
                                            onCheckedChange = { enable ->
                                                if (enable && !systemTelemetry.hasOverlayPermission) {
                                                    showOverlayPermissionDialog = true
                                                } else {
                                                    onUpdatePerGameProfile(currentProfile.copy(autoHud = enable), activity)
                                                }
                                            }
                                        )
                                        HorizontalDivider(color = veloColors.subtleDivider)
                                        GameOptimizerToggleRow(
                                            icon = Icons.Filled.LightMode,
                                            title = strings.profileKeepScreenOnLabel,
                                            subtitle = currentGame.appName,
                                            checked = !preferences.gameTurboCompatMode && currentProfile.keepScreenOn,
                                            enabled = !preferences.gameTurboCompatMode,
                                            testTag = "profile_keep_screen_on_switch",
                                            onCheckedChange = { enable ->
                                                onUpdatePerGameProfile(currentProfile.copy(keepScreenOn = enable), activity)
                                            }
                                        )
                                        HorizontalDivider(color = veloColors.subtleDivider)
                                        GameOptimizerToggleRow(
                                            icon = Icons.Filled.ScreenLockLandscape,
                                            title = strings.profileRotationLockLabel,
                                            subtitle = strings.gameOptRotationLockDesc,
                                            checked = !preferences.gameTurboCompatMode && currentProfile.rotationLock && systemTelemetry.hasWriteSettingsPermission,
                                            enabled = !preferences.gameTurboCompatMode,
                                            testTag = "profile_rotation_lock_switch",
                                            onCheckedChange = { enable ->
                                                if (enable && !systemTelemetry.hasWriteSettingsPermission) {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        strings.gameRotationPermissionRequiredHint,
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                    runCatching {
                                                        context.startActivity(GameBoosterSystemController.buildWriteSettingsIntent(context))
                                                    }
                                                    onRefreshTelemetry()
                                                } else {
                                                    onUpdatePerGameProfile(currentProfile.copy(rotationLock = enable), activity)
                                                }
                                            }
                                        )
                                        HorizontalDivider(color = veloColors.subtleDivider)
                                        GameOptimizerToggleRow(
                                            icon = Icons.Filled.Lock,
                                            title = strings.profileBrightnessLockLabel,
                                            subtitle = strings.gamePermissionRotationBody,
                                            checked = !preferences.gameTurboCompatMode && currentProfile.brightnessLock && systemTelemetry.hasWriteSettingsPermission,
                                            enabled = !preferences.gameTurboCompatMode,
                                            testTag = "profile_brightness_lock_switch",
                                            onCheckedChange = { enable ->
                                                if (enable && !systemTelemetry.hasWriteSettingsPermission) {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        strings.gameRotationPermissionRequiredHint,
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                    runCatching {
                                                        context.startActivity(GameBoosterSystemController.buildWriteSettingsIntent(context))
                                                    }
                                                    onRefreshTelemetry()
                                                } else {
                                                    onUpdatePerGameProfile(currentProfile.copy(brightnessLock = enable), activity)
                                                }
                                            }
                                        )
                                        HorizontalDivider(color = veloColors.subtleDivider)
                                        OutlinedButton(
                                            onClick = {
                                                val ok = GameBoosterShortcutHelper.pinGameBoosterShortcut(
                                                    context = context,
                                                    packageName = currentGame.packageName,
                                                    appName = currentGame.appName
                                                )
                                                onShowMessage(
                                                    if (ok) strings.pinShortcutSuccess else strings.pinShortcutUnsupported
                                                )
                                            },
                                            border = BorderStroke(1.dp, veloColors.glassBorder),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("game_pin_shortcut_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PushPin,
                                                contentDescription = strings.pinShortcutButton,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(strings.pinShortcutButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }

                            // Gaming Network Whitelist (Zalo, Messenger, etc.)
                            VeloGlassCard {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                                imageVector = Icons.Filled.Checklist,
                                                contentDescription = strings.gameWhitelistTitle,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = strings.gameWhitelistTitle,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = strings.gameWhitelistSubtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedButton(
                                            onClick = { showWhitelistDialog = true },
                                            border = BorderStroke(1.dp, veloColors.glassBorder),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("game_whitelist_pick_button")
                                        ) {
                                            Text(
                                                text = strings.gameWhitelistPickButton,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (whitelistedAppItems.isEmpty()) {
                                        Text(
                                            text = strings.gameWhitelistEmptyHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(whitelistedAppItems, key = { it.packageName }) { item ->
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                                    border = BorderStroke(1.dp, veloColors.glassBorder),
                                                    onClick = { onToggleGameWhitelistApp(item.packageName, false) },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        AsyncAppIcon(
                                                            packageName = item.packageName,
                                                            contentDescription = item.appName,
                                                            size = 20.dp,
                                                            cornerRadius = 6.dp
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = item.appName,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Icon(
                                                            imageVector = Icons.Filled.Close,
                                                            contentDescription = strings.cancelAction,
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(14.dp)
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
                }

                // Section 2: HUD Bar & Game Turbo Compatibility
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.PictureInPictureAlt,
                        title = strings.gameSectionHudTitle,
                        summary = strings.gameSectionHudSummary,
                        expanded = hudSectionExpanded,
                        onToggle = { hudSectionExpanded = !hudSectionExpanded },
                        testTag = "game_section_hud_header"
                    )
                }

                item {
                    AnimatedVisibility(
                        visible = hudSectionExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        VeloGlassCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // 0. Game Turbo / OEM Booster Compatibility Mode
                                GameOptimizerToggleRow(
                                    icon = Icons.Filled.SportsEsports,
                                    title = strings.gameTurboCompatTitle,
                                    subtitle = strings.gameTurboCompatDesc,
                                    checked = preferences.gameTurboCompatMode,
                                    testTag = "game_turbo_compat_switch",
                                    onCheckedChange = onToggleGameTurboCompat
                                )
                                if (preferences.gameTurboCompatMode) {
                                    Text(
                                        text = strings.gameTurboCompatActiveNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = veloColors.emerald,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(veloColors.emeraldDim)
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                            .testTag("game_turbo_compat_note")
                                    )
                                }

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 1. Background RAM Cache Cleaner
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CleaningServices,
                                        contentDescription = strings.gameOptRamCleanTitle,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.gameOptRamCleanTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = strings.gameOptRamCleanDesc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = onCleanRamNow,
                                        border = BorderStroke(1.dp, veloColors.glassBorder),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("game_clean_ram_now_button")
                                    ) {
                                        Text(
                                            text = strings.gameOptCleanRamNowButton,
                                            maxLines = 1
                                        )
                                    }
                                }

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 2. Do Not Disturb (DND)
                                GameOptimizerToggleRow(
                                    icon = Icons.Filled.DoNotDisturbOn,
                                    title = strings.gameOptDndTitle,
                                    subtitle = strings.gameOptDndDesc,
                                    checked = !preferences.gameTurboCompatMode && preferences.gameOptimizeDndEnabled && systemTelemetry.hasDndPermission,
                                    enabled = !preferences.gameTurboCompatMode,
                                    testTag = "game_opt_dnd_switch",
                                    onCheckedChange = { wantEnable ->
                                        if (wantEnable && !systemTelemetry.hasDndPermission) {
                                            android.widget.Toast.makeText(
                                                context,
                                                strings.gameDndPermissionRequiredHint,
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                            runCatching {
                                                context.startActivity(GameBoosterSystemController.buildDndPermissionIntent())
                                            }
                                            onRefreshTelemetry()
                                        } else {
                                            onToggleDndOptimize(wantEnable)
                                        }
                                    }
                                )

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 3. Landscape Rotation Lock
                                GameOptimizerToggleRow(
                                    icon = Icons.Filled.ScreenLockLandscape,
                                    title = strings.gameOptRotationLockTitle,
                                    subtitle = strings.gameOptRotationLockDesc,
                                    checked = !preferences.gameTurboCompatMode && preferences.gameOptimizeRotationLockEnabled && systemTelemetry.hasWriteSettingsPermission,
                                    enabled = !preferences.gameTurboCompatMode,
                                    testTag = "game_opt_rotation_switch",
                                    onCheckedChange = { wantEnable ->
                                        if (wantEnable && !systemTelemetry.hasWriteSettingsPermission) {
                                            android.widget.Toast.makeText(
                                                context,
                                                strings.gameRotationPermissionRequiredHint,
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                            runCatching {
                                                context.startActivity(GameBoosterSystemController.buildWriteSettingsIntent(context))
                                            }
                                            onRefreshTelemetry()
                                        } else {
                                            onToggleRotationLock(wantEnable, activity)
                                        }
                                    }
                                )

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 4. Floating Game HUD Overlay
                                GameOptimizerToggleRow(
                                    icon = Icons.Filled.PictureInPictureAlt,
                                    title = strings.gameOptHudTitle,
                                    subtitle = strings.gameOptHudDesc,
                                    checked = preferences.gameFloatingHudEnabled && systemTelemetry.hasOverlayPermission,
                                    enabled = true,
                                    testTag = "game_opt_hud_switch",
                                    onCheckedChange = { wantEnable ->
                                        if (wantEnable && !systemTelemetry.hasOverlayPermission) {
                                            showOverlayPermissionDialog = true
                                        } else {
                                            onToggleFloatingHud(wantEnable)
                                        }
                                    }
                                )

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 4b. Lock HUD Position
                                GameOptimizerToggleRow(
                                    icon = Icons.Filled.Lock,
                                    title = strings.hudPositionLockTitle,
                                    subtitle = strings.hudPositionLockDesc,
                                    checked = preferences.hudPositionLocked,
                                    testTag = "game_hud_lock_switch",
                                    onCheckedChange = onToggleHudPositionLocked
                                )

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 4c. Auto-Fade HUD (3s)
                                GameOptimizerToggleRow(
                                    icon = Icons.Filled.VisibilityOff,
                                    title = strings.hudAutoFadeTitle,
                                    subtitle = strings.hudAutoFadeDesc,
                                    checked = preferences.hudAutoFadeEnabled,
                                    testTag = "game_hud_autofade_switch",
                                    onCheckedChange = onToggleHudAutoFade
                                )

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 4d. Thermal Alert Threshold Selector (40 / 42 / 44 C)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Thermostat,
                                            contentDescription = strings.thermalAlertTitle,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = strings.thermalAlertTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val chipColors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = veloColors.emeraldDim,
                                            selectedLabelColor = veloColors.emerald
                                        )
                                        listOf(40, 42, 44).forEach { deg ->
                                            FilterChip(
                                                selected = preferences.thermalAlertThresholdC == deg,
                                                onClick = { onSelectThermalAlertThreshold(deg) },
                                                colors = chipColors,
                                                label = { Text("${deg}°C", maxLines = 1) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("thermal_threshold_$deg")
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = veloColors.subtleDivider)

                                // 5. Local VPN Game Network Firewall + Low-Latency Wi-Fi Lock Switch
                                GameOptimizerToggleRow(
                                    icon = Icons.Filled.Speed,
                                    title = strings.gameOptNetworkFirewallTitle,
                                    subtitle = strings.gameOptNetworkFirewallDesc,
                                    checked = vpnState.isGameNetworkFirewallActive,
                                    testTag = "game_opt_network_firewall_switch",
                                    onCheckedChange = onToggleNetworkFirewall
                                )

                                if (vpnState.isGameNetworkFirewallActive) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = veloColors.emeraldDim,
                                        border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = veloColors.emerald,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = strings.gameNetworkActiveBadge,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = veloColors.emerald
                                                )
                                            }
                                            if (vpnState.isWifiLowLatencyLocked) {
                                                Text(
                                                    text = "• ${strings.gameWifiLockBadge}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Text(
                                                text = String.format(
                                                    Locale.getDefault(),
                                                    strings.gameTunBlockedPacketsFormat,
                                                    vpnState.gameFirewallBlockedPackets
                                                ),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Section 3: Network Stability Check & Session History
                item {
                    VeloCollapsibleSectionHeader(
                        icon = Icons.Filled.NetworkCheck,
                        title = strings.gameSectionNetworkTitle,
                        summary = strings.gameSectionNetworkSummary,
                        badgeText = if (preferences.gameSessionSummaries.isNotEmpty()) "${preferences.gameSessionSummaries.size}" else null,
                        expanded = networkSectionExpanded,
                        onToggle = { networkSectionExpanded = !networkSectionExpanded },
                        testTag = "game_section_network_header"
                    )
                }

                item {
                    AnimatedVisibility(
                        visible = networkSectionExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            val bestName = vpnState.fastestDnsLabel.ifBlank {
                                preferences.fastestDnsProviderName.takeIf { it.isNotBlank() }?.let { raw ->
                                    runCatching { com.example.data.preferences.DnsProvider.valueOf(raw).label }.getOrNull()
                                }.orEmpty()
                            }
                            val bestPing = if (vpnState.fastestDnsPingMs > 0) vpnState.fastestDnsPingMs else preferences.fastestDnsPingMs
                            NetworkAccelerationCard(
                                enabled = preferences.networkAccelerationEnabled,
                                fastestDnsName = bestName,
                                fastestDnsPingMs = bestPing,
                                isMeasuring = isMeasuringFastestDns,
                                onToggleEnabled = onToggleNetworkAcceleration,
                                onRetestClick = onRetestFastestDns,
                                preferredMtuMode = preferences.preferredMtuMode,
                                onSelectMtuMode = onSelectMtuMode,
                                dnsRaceEnabled = preferences.dnsRaceEnabled,
                                onToggleDnsRace = onToggleDnsRace,
                                tcpUdpFastPathEnabled = preferences.tcpUdpFastPathEnabled,
                                onToggleFastPath = onToggleFastPath
                            )
                            VeloGlassCard {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                                imageVector = Icons.Filled.NetworkCheck,
                                                contentDescription = strings.preGameCheckTitle,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = strings.preGameCheckTitle,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = onRunPreGameCheck,
                                    enabled = !isRunningPreGameCheck,
                                    border = BorderStroke(1.dp, veloColors.glassBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("game_precheck_button")
                                ) {
                                    if (isRunningPreGameCheck) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.preGameCheckRunning, maxLines = 1)
                                    } else {
                                        Text(strings.preGameCheckButton, maxLines = 1)
                                    }
                                }
                            }

                            preGameCheckResult?.let { check ->
                                val (badgeText, badgeColor) = when {
                                    !check.online || check.stability == NetworkStability.UNSTABLE ->
                                        strings.preGameStabilityUnstable to veloColors.crimson
                                    check.stability == NetworkStability.MODERATE ->
                                        strings.preGameStabilityModerate to veloColors.amber
                                    else ->
                                        strings.preGameStabilityStable to veloColors.emerald
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!check.online || check.avgPingMs <= 0) {
                                        Text(
                                            text = strings.gamePingOfflineTimeout,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = veloColors.crimson
                                        )
                                    } else {
                                        Text(
                                            text = "${String.format(strings.preGameAvgPingFormat, check.avgPingMs)} • " +
                                                "${String.format(strings.preGameJitterFormat, check.jitterMs)} • " +
                                                String.format(strings.preGameLossFormat, check.packetLossPercent),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFontFamily
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = badgeColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                            if (preferences.gameSessionSummaries.isNotEmpty()) {
                                val displayedSessions = remember(preferences.gameSessionSummaries, sessionFilter) {
                                    filterAndSortGameSessions(preferences.gameSessionSummaries, sessionFilter).take(5)
                                }
                                VeloGlassCard {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Filled.History,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = String.format(
                                                        strings.sessionHistoryTitleFormat,
                                                        preferences.gameSessionSummaries.size
                                                    ),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            TextButton(
                                                onClick = { showClearSessionsDialog = true },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("game_sessions_clear_button")
                                            ) {
                                                Text(strings.sessionHistoryClear)
                                            }
                                        }
                                        // Session filter chips (All / Peak Temp / Peak Ping)
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.testTag("game_session_filter_row")
                                        ) {
                                            items(GameSessionFilter.entries) { filter ->
                                                val label = when (filter) {
                                                    GameSessionFilter.ALL -> strings.gameSessionFilterAll
                                                    GameSessionFilter.HIGHEST_TEMP -> strings.gameSessionFilterHot
                                                    GameSessionFilter.HIGHEST_PING -> strings.gameSessionFilterHighPing
                                                }
                                                FilterChip(
                                                    selected = sessionFilter == filter,
                                                    onClick = { sessionFilter = filter },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = veloColors.emeraldDim,
                                                        selectedLabelColor = veloColors.emerald
                                                    ),
                                                    label = {
                                                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                                    },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("game_session_filter_${filter.name}")
                                                )
                                            }
                                        }
                                        displayedSessions.forEachIndexed { idx, session ->
                                            if (idx > 0) {
                                                HorizontalDivider(color = veloColors.subtleDivider)
                                            }
                                            GameSessionSummaryRow(session = session)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

            }
        }
    }

    if (showManualAddDialog) {
        ManualAddGameDialog(
            allApps = allInstalledApps,
            alreadyGamePackages = detectedGames.map { it.packageName }.toSet(),
            onDismiss = { showManualAddDialog = false },
            onAddPackage = { pkg ->
                onAddManualGame(pkg)
                showManualAddDialog = false
            }
        )
    }

    if (showWhitelistDialog) {
        GameWhitelistPickerDialog(
            allApps = allInstalledApps,
            selectedPackages = preferences.gameWhitelistPackages,
            onDismiss = { showWhitelistDialog = false },
            onToggleApp = onToggleGameWhitelistApp
        )
    }

    if (showOverlayPermissionDialog) {
        PermissionExplanationDialog(
            title = strings.gamePermissionOverlayTitle,
            body = strings.gamePermissionOverlayBody,
            grantLabel = strings.gamePermissionGrantButton,
            cancelLabel = strings.cancelAction,
            onDismiss = { showOverlayPermissionDialog = false },
            onGrant = {
                showOverlayPermissionDialog = false
                runCatching {
                    context.startActivity(GameBoosterSystemController.buildOverlayPermissionIntent(context))
                }
                onRefreshTelemetry()
            }
        )
    }

    if (showClearSessionsDialog) {
        AlertDialog(
            onDismissRequest = { showClearSessionsDialog = false },
            title = { Text(strings.gameSessionClearConfirmTitle) },
            text = { Text(strings.gameSessionClearConfirmBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearSessionsDialog = false
                        onClearSessionHistory()
                    },
                    modifier = Modifier.testTag("game_sessions_confirm_clear_button")
                ) {
                    Text(strings.sessionHistoryClear, color = veloColors.crimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSessionsDialog = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }
}

enum class GameSessionFilter {
    ALL,
    HIGHEST_TEMP,
    HIGHEST_PING
}

fun filterAndSortGameSessions(
    sessions: List<GameSessionSummary>,
    filter: GameSessionFilter
): List<GameSessionSummary> = when (filter) {
    GameSessionFilter.ALL -> sessions
    GameSessionFilter.HIGHEST_TEMP -> sessions.sortedByDescending { it.maxTempCelsius }
    GameSessionFilter.HIGHEST_PING -> sessions.sortedByDescending { it.avgPingMs }
}

@Composable
private fun PreMatchSummaryCard(
    pingMs: Int,
    jitterMs: Int,
    batteryTempCelsius: Float,
    gameTurboCompatMode: Boolean,
    pingColor: Color,
    tempColor: Color
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    VeloGlassCard(modifier = Modifier.testTag("game_pre_match_summary_card")) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.gamePreMatchTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (pingMs > 0) {
                            if (jitterMs > 0) "${pingMs}ms ±${jitterMs}" else "${pingMs}ms"
                        } else {
                            "-- ms"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = pingColor
                    )
                    Text(
                        text = if (batteryTempCelsius > 0f) {
                            String.format(Locale.US, "%.1f°C", batteryTempCelsius)
                        } else {
                            "--°C"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = tempColor
                    )
                }
            }
            if (gameTurboCompatMode) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = veloColors.emeraldDim.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = strings.gamePreMatchTurboNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = veloColors.emerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    detail: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    isBusy: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    VeloGlassCard(
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        icon,
                        contentDescription = label,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = valueColor,
                maxLines = 1
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GameOptimizerToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val veloColors = VeloTheme.colors
    val titleColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val subtitleColor = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = title,
            tint = subtitleColor
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = veloColors.emerald
            )
        )
    }
}

@Composable
private fun ManualAddGameDialog(
    allApps: List<InstalledAppItem>,
    alreadyGamePackages: Set<String>,
    onDismiss: () -> Unit,
    onAddPackage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var packageInput by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }

    val candidates = remember(allApps, alreadyGamePackages, search) {
        val q = search.trim().lowercase()
        allApps.filter { app ->
            !alreadyGamePackages.contains(app.packageName) &&
                (q.isEmpty() || app.appName.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }.take(40)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.gameManualAddDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = packageInput,
                    onValueChange = { packageInput = it },
                    placeholder = { Text(strings.gameManualPackageHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = strings.gameManualPickInstalledLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(strings.searchAppsHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(candidates, key = { it.packageName }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .clickable { onAddPackage(item.packageName) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncAppIcon(
                                packageName = item.packageName,
                                contentDescription = item.appName,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.appName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.packageName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = strings.addAction,
                                tint = veloColors.emerald,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddPackage(packageInput.trim()) },
                enabled = packageInput.trim().contains('.'),
                colors = ButtonDefaults.buttonColors(containerColor = veloColors.emerald)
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
private fun GameWhitelistPickerDialog(
    allApps: List<InstalledAppItem>,
    selectedPackages: Set<String>,
    onDismiss: () -> Unit,
    onToggleApp: (String, Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var search by remember { mutableStateOf("") }
    var showSelectedOnly by remember { mutableStateOf(false) }
    val filtered = remember(allApps, selectedPackages, search, showSelectedOnly) {
        val q = search.trim().lowercase()
        allApps.filter { app ->
            val matchesFilter = !showSelectedOnly || selectedPackages.contains(app.packageName)
            matchesFilter && (q.isEmpty() || app.appName.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }.sortedByDescending { selectedPackages.contains(it.packageName) }.take(80)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.gameWhitelistTitle, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = String.format(strings.gamePickerSelectedCountFormat, selectedPackages.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = veloColors.emerald
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.gameWhitelistSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showSelectedOnly,
                        onClick = { showSelectedOnly = false },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = veloColors.emeraldDim,
                            selectedLabelColor = veloColors.emerald
                        ),
                        label = { Text(strings.gamePickerFilterAll, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("game_whitelist_filter_all")
                    )
                    FilterChip(
                        selected = showSelectedOnly,
                        onClick = { showSelectedOnly = true },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = veloColors.emeraldDim,
                            selectedLabelColor = veloColors.emerald
                        ),
                        label = { Text("${strings.gamePickerFilterSelected} (${selectedPackages.size})", maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("game_whitelist_filter_selected")
                    )
                }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(strings.searchAppsHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("game_whitelist_search_input")
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.packageName }) { item ->
                        val isAllowed = selectedPackages.contains(item.packageName)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isAllowed) veloColors.emeraldDim
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                )
                                .clickable { onToggleApp(item.packageName, !isAllowed) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncAppIcon(
                                packageName = item.packageName,
                                contentDescription = item.appName,
                                size = 28.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.appName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.packageName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = isAllowed,
                                onCheckedChange = { onToggleApp(item.packageName, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = veloColors.emerald
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(strings.closeAction)
            }
        }
    )
}

@Composable
private fun PermissionExplanationDialog(
    title: String,
    body: String,
    grantLabel: String,
    cancelLabel: String,
    onDismiss: () -> Unit,
    onGrant: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(onClick = onGrant) {
                Text(grantLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(cancelLabel)
            }
        }
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun GameSessionSummaryRow(session: GameSessionSummary) {
    val strings = LocalAppStrings.current
    val durationLabel = if (session.durationSeconds >= 60L) {
        String.format(strings.sessionDurationMinutesFormat, session.durationSeconds / 60L)
    } else {
        String.format(strings.sessionDurationSecondsFormat, session.durationSeconds)
    }
    val batteryText = if (session.batteryStartPercent >= 0 && session.batteryEndPercent >= 0) {
        "${session.batteryStartPercent}%→${session.batteryEndPercent}%"
    } else {
        "--"
    }
    val tempText = if (session.maxTempCelsius > 0f) {
        String.format(Locale.US, "%.1f°C", session.maxTempCelsius)
    } else {
        "--"
    }
    val pingText = if (session.avgPingMs > 0) "${session.avgPingMs}ms" else "--"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.gameName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$durationLabel • $batteryText • $tempText • $pingText",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
