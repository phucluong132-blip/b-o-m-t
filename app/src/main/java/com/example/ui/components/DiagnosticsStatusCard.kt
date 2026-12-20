package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.system.DiagnosticsSnapshot
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.VeloTheme
import java.util.Locale

@Composable
fun DiagnosticsStatusCard(
    snapshot: DiagnosticsSnapshot,
    onRefresh: () -> Unit,
    onSetupVpnKillSwitch: () -> Unit,
    onSetupMockLocation: () -> Unit,
    onSetupBattery: () -> Unit,
    onSetupNotifications: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var expanded by rememberSaveable { mutableStateOf(true) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        VeloCollapsibleSectionHeader(
            icon = Icons.Filled.HealthAndSafety,
            title = strings.diagnosticsTitle,
            summary = String.format(Locale.getDefault(), strings.diagnosticsSummaryFormat, snapshot.passedCount),
            badgeText = "${snapshot.passedCount}/4",
            expanded = expanded,
            onToggle = { expanded = !expanded },
            testTag = "diagnostics_section_header"
        )

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            VeloGlassCard(modifier = Modifier.testTag("diagnostics_status_card")) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiagnosticRow(
                        label = strings.diagnosticsVpnKillSwitch,
                        isOk = snapshot.vpnOrKillSwitchReady,
                        onSetup = onSetupVpnKillSwitch,
                        testTag = "diag_vpn_setup"
                    )
                    HorizontalDivider(color = veloColors.subtleDivider)
                    DiagnosticRow(
                        label = strings.diagnosticsMockLocation,
                        isOk = snapshot.mockLocationSelected,
                        onSetup = onSetupMockLocation,
                        testTag = "diag_mock_setup"
                    )
                    HorizontalDivider(color = veloColors.subtleDivider)
                    DiagnosticRow(
                        label = strings.diagnosticsBatteryOpt,
                        isOk = snapshot.batteryOptimizationIgnored,
                        onSetup = onSetupBattery,
                        testTag = "diag_battery_setup"
                    )
                    HorizontalDivider(color = veloColors.subtleDivider)
                    DiagnosticRow(
                        label = strings.diagnosticsNotifications,
                        isOk = snapshot.notificationsGranted,
                        onSetup = onSetupNotifications,
                        testTag = "diag_notifications_setup"
                    )

                    Spacer(modifier = Modifier.heightIn(min = 2.dp))
                    OutlinedButton(
                        onClick = onRefresh,
                        border = BorderStroke(1.dp, veloColors.glassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("diagnostics_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = strings.diagnosticsRefreshButton,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.diagnosticsRefreshButton, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    isOk: Boolean,
    onSetup: () -> Unit,
    testTag: String
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val dotColor = if (isOk) veloColors.emerald else veloColors.amber

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = dotColor.copy(alpha = 0.12f)
            ) {
                Text(
                    text = if (isOk) strings.diagnosticsOkBadge else strings.diagnosticsMissingBadge,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = dotColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        TextButton(
            onClick = onSetup,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag(testTag)
        ) {
            Text(
                text = strings.diagnosticsSetupButton,
                color = if (isOk) MaterialTheme.colorScheme.onSurfaceVariant else veloColors.emerald,
                maxLines = 1
            )
        }
    }
}
