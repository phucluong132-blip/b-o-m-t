package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.InstalledAppItem
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.vpn.GamingLatencyMeasurement
import com.example.vpn.VpnRuntimeState

@Composable
fun GameBoosterCard(
    vpnState: VpnRuntimeState,
    preferences: UserSecurityPreferences,
    selectedGame: InstalledAppItem?,
    allAppsForPicker: List<InstalledAppItem>,
    gamingLatency: GamingLatencyMeasurement?,
    isMeasuringLatency: Boolean,
    isActivatingBooster: Boolean,
    onSelectGame: (InstalledAppItem) -> Unit,
    onMeasureLatency: () -> Unit,
    onBoostAndPlay: (InstalledAppItem) -> Unit,
    onRelaunchGame: (InstalledAppItem) -> Unit = {},
    onStopBooster: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var showGamePicker by remember { mutableStateOf(false) }

    val isBoostActive = preferences.gameBoosterEnabled && vpnState.isGameBoosterActive
    val effectivePing = when {
        isBoostActive && vpnState.gamePingMs > 0 -> vpnState.gamePingMs
        gamingLatency != null && gamingLatency.pingMs > 0 -> gamingLatency.pingMs
        else -> -1
    }
    val effectiveJitter = when {
        isBoostActive && vpnState.gameJitterMs >= 0 -> vpnState.gameJitterMs
        gamingLatency != null && gamingLatency.jitterMs >= 0 -> gamingLatency.jitterMs
        else -> -1
    }
    val pingColor = when {
        effectivePing <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        effectivePing <= 45 -> veloColors.emerald
        effectivePing <= 90 -> veloColors.cyan
        else -> veloColors.amber
    }
    val jitterStabilityLabel = when {
        effectiveJitter < 0 -> "---"
        effectiveJitter <= 8 -> "${effectiveJitter}ms • ${strings.gameJitterStable}"
        effectiveJitter <= 20 -> "${effectiveJitter}ms • ${strings.gameJitterModerate}"
        else -> "${effectiveJitter}ms • ${strings.gameJitterHigh}"
    }
    val jitterColor = when {
        effectiveJitter < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        effectiveJitter <= 8 -> veloColors.emerald
        effectiveJitter <= 20 -> veloColors.cyan
        else -> veloColors.amber
    }

    VeloGlassCard(
        modifier = modifier.fillMaxWidth(),
        borderWidth = if (isBoostActive) 1.5.dp else 1.dp,
        borderColor = if (isBoostActive) veloColors.cyan.copy(alpha = 0.7f) else veloColors.glassBorder
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            (if (isBoostActive) veloColors.cyan else veloColors.violet).copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
                .padding(14.dp),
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
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background((if (isBoostActive) veloColors.emerald else veloColors.cyan).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = strings.gameBoosterTitle,
                            tint = if (isBoostActive) veloColors.emerald else veloColors.cyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = strings.gameBoosterTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.gameBoosterSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = (if (isBoostActive) veloColors.emerald else veloColors.violet).copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (isBoostActive) strings.gameBoosterActiveBadge else strings.gameBoosterReadyBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBoostActive) veloColors.emerald else veloColors.violet,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .border(1.dp, veloColors.glassBorder, RoundedCornerShape(12.dp))
                    .clickable { showGamePicker = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("game_booster_select_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncAppIcon(
                    packageName = selectedGame?.packageName ?: preferences.gameBoosterPackage,
                    contentDescription = selectedGame?.appName,
                    size = 36.dp,
                    cornerRadius = 9.dp,
                    fallbackIcon = Icons.Filled.Apps,
                    fallbackTint = veloColors.cyan
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedGame?.appName
                            ?: preferences.gameBoosterAppName.ifBlank { strings.gameSelectPlaceholder },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (selectedGame != null || preferences.gameBoosterAppName.isNotBlank()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedGame != null) {
                        Text(
                            text = selectedGame.packageName,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.gameChangeButton,
                    style = MaterialTheme.typography.labelMedium,
                    color = veloColors.cyan,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .clickable(enabled = !isMeasuringLatency, onClick = onMeasureLatency)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.gamePingLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isMeasuringLatency) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = veloColors.cyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = strings.gamePingLabel,
                                tint = veloColors.cyan,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (effectivePing > 0) "$effectivePing ms" else "-- ms",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        color = pingColor,
                        maxLines = 1
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1.15f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .clickable(enabled = !isMeasuringLatency, onClick = onMeasureLatency)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.NetworkCheck,
                            contentDescription = strings.gameJitterLabel,
                            tint = jitterColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = strings.gameJitterLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = jitterStabilityLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        ),
                        color = jitterColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedVisibility(visible = isBoostActive || isActivatingBooster) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = veloColors.emeraldDim,
                    border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        OptimizationCheckRow(text = strings.gameOptFocusRule)
                        val dnsLabel = vpnState.gameDnsLabel.ifBlank { preferences.dnsProvider.label }
                        OptimizationCheckRow(
                            text = String.format(strings.gameOptDnsLockedFormat, dnsLabel)
                        )
                        if (vpnState.gamePingReductionMs > 0) {
                            OptimizationCheckRow(
                                text = String.format(
                                    strings.gameOptPingReducedFormat,
                                    vpnState.gamePingReductionMs
                                )
                            )
                        }
                    }
                }
            }

            if (isBoostActive && selectedGame != null && selectedGame.packageName == preferences.gameBoosterPackage) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = veloColors.emeraldDim,
                        border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
                                text = String.format(strings.gameManualLaunchGuideFormat, selectedGame.appName),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = veloColors.emerald
                            )
                        }
                    }

                    Button(
                        onClick = { onRelaunchGame(selectedGame) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = veloColors.emerald,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("game_relaunch_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RocketLaunch,
                            contentDescription = strings.gameRelaunchButton,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.gameRelaunchButton,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    OutlinedButton(
                        onClick = onStopBooster,
                        border = BorderStroke(1.dp, veloColors.amber.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = veloColors.amber),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("game_stop_boost_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.StopCircle,
                            contentDescription = strings.gameStopBoostButton,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.gameStopBoostButton,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
                Button(
                    onClick = {
                        if (selectedGame != null) {
                            onBoostAndPlay(selectedGame)
                        } else {
                            showGamePicker = true
                        }
                    },
                    enabled = !isActivatingBooster,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("game_boost_play_button")
                ) {
                    if (isActivatingBooster) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.gameBoostingButton,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.RocketLaunch,
                            contentDescription = strings.gameBoostPlayButton,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedGame != null) {
                                strings.gameBoostPlayButton
                            } else {
                                strings.gameSelectPlaceholder
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showGamePicker) {
        GameAppPickerDialog(
            apps = allAppsForPicker,
            selectedPackage = selectedGame?.packageName ?: preferences.gameBoosterPackage,
            onDismiss = { showGamePicker = false },
            onSelect = { item ->
                showGamePicker = false
                onSelectGame(item)
            }
        )
    }
}

@Composable
private fun OptimizationCheckRow(text: String) {
    val veloColors = VeloTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = veloColors.emerald,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = veloColors.emerald,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun GameAppPickerDialog(
    apps: List<InstalledAppItem>,
    selectedPackage: String,
    onDismiss: () -> Unit,
    onSelect: (InstalledAppItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var search by remember { mutableStateOf("") }
    val filtered = remember(apps, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = veloColors.glassSurfaceElevated,
        icon = {
            Icon(
                imageVector = Icons.Filled.SportsEsports,
                contentDescription = null,
                tint = veloColors.cyan
            )
        },
        title = { Text(strings.gamePickerTitle) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(strings.gamePickerSearchHint) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = strings.cancelAction)
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.packageName }) { item ->
                        val isChosen = item.packageName == selectedPackage
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isChosen) veloColors.cyanDim
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isChosen) veloColors.cyan else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelect(item) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncAppIcon(
                                packageName = item.packageName,
                                contentDescription = item.appName,
                                size = 34.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.appName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (item.isGame) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(5.dp),
                                            color = veloColors.violet.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = strings.gameTagBadge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = veloColors.violet,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = item.packageName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelAction)
            }
        }
    )
}
