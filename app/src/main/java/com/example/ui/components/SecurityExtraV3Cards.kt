package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppLanguage
import com.example.system.PrivateDnsStatusSnapshot
import com.example.system.SecurityLogEntry
import com.example.system.SecurityLogType
import com.example.system.SideloadAppEntry
import com.example.system.SideloadAuditHelper
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PrivateDnsAuditCard(
    snapshot: PrivateDnsStatusSnapshot,
    onOpenNetworkSettings: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val badgeColor = if (snapshot.isEncrypted) veloColors.emerald else veloColors.amber

    VeloGlassCard(modifier = Modifier.testTag("private_dns_audit_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        imageVector = Icons.Filled.Dns,
                        contentDescription = strings.privateDnsTitle,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.privateDnsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (snapshot.isEncrypted) strings.privateDnsEncryptedBadge else strings.privateDnsOffBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            val sysHostText = if (snapshot.systemPrivateDnsActive) {
                snapshot.systemPrivateDnsHost.ifBlank { "Auto" }
            } else {
                strings.privateDnsOffBadge
            }
            Text(
                text = String.format(strings.privateDnsSysLabelFormat, sysHostText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val dohText = if (snapshot.appDohActive) {
                snapshot.appDohProviderLabel.ifBlank { "DoH" }
            } else {
                strings.privateDnsOffBadge
            }
            Text(
                text = String.format(strings.privateDnsDohLabelFormat, dohText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!snapshot.isEncrypted) {
                Text(
                    text = strings.privateDnsOffHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = veloColors.amber
                )
            }

            OutlinedButton(
                onClick = onOpenNetworkSettings,
                border = BorderStroke(1.dp, veloColors.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("private_dns_open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = strings.privateDnsOpenSettingsButton,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.privateDnsOpenSettingsButton, maxLines = 1)
            }
        }
    }
}

@Composable
fun SideloadAuditCard(
    entries: List<SideloadAppEntry>,
    hasScanned: Boolean,
    isScanning: Boolean,
    language: AppLanguage,
    onScan: () -> Unit,
    onOpenAppDetails: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val isVi = language == AppLanguage.VI

    VeloGlassCard(modifier = Modifier.testTag("sideload_audit_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.sideloadAuditTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (!hasScanned) {
                            strings.sideloadAuditSummaryIdle
                        } else {
                            String.format(strings.sideloadAuditSummaryFormat, entries.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onScan,
                    enabled = !isScanning,
                    border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sideload_audit_scan_button")
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = veloColors.emerald
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.sideloadAuditScanning, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    } else {
                        Text(strings.sideloadAuditScanButton, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }

            AnimatedVisibility(visible = hasScanned) {
                if (entries.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(veloColors.emeraldDim.copy(alpha = 0.5f))
                            .padding(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = veloColors.emerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.sideloadAuditEmpty,
                            style = MaterialTheme.typography.bodySmall,
                            color = veloColors.emerald
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.sideloadAuditTapHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        entries.forEach { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                    .clickable { onOpenAppDetails(app.packageName) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Apps,
                                    contentDescription = app.appLabel,
                                    tint = veloColors.amber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = SideloadAuditHelper.formatInstallerDisplayName(app.installerPackage, isVi),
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
            }
        }
    }
}

@Composable
fun LocalSecurityLogCard(
    entries: List<SecurityLogEntry>,
    onClear: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val formatter = remember { SimpleDateFormat("HH:mm dd/MM", Locale.getDefault()) }

    VeloGlassCard(modifier = Modifier.testTag("local_security_log_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = strings.securitySectionLocalLogTitle,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = String.format(strings.securitySectionLocalLogSummaryFormat, entries.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (entries.isNotEmpty()) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("security_log_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = strings.securityLogClearButton,
                            tint = veloColors.crimson,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.securityLogClearButton, color = veloColors.crimson, maxLines = 1)
                    }
                }
            }

            if (entries.isEmpty()) {
                Text(
                    text = strings.securitySectionLocalLogEmpty,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                entries.forEachIndexed { idx, entry ->
                    if (idx > 0) {
                        HorizontalDivider(color = veloColors.subtleDivider)
                    }
                    val dotColor = when (entry.type) {
                        SecurityLogType.VPN_ON, SecurityLogType.QUICK_MODE -> veloColors.emerald
                        SecurityLogType.OPEN_WIFI, SecurityLogType.PANIC_RESET -> veloColors.crimson
                        SecurityLogType.FAKE_GPS_ON -> veloColors.amber
                        SecurityLogType.VPN_OFF, SecurityLogType.FAKE_GPS_OFF, SecurityLogType.DNS_RULE_CHANGE ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = dotColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Text(
                            text = if (entry.timestampMs > 0L) formatter.format(Date(entry.timestampMs)) else "--",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PanicResetCard(
    onConfirmPanicReset: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var showConfirm by remember { mutableStateOf(false) }

    VeloGlassCard(
        borderColor = veloColors.crimson.copy(alpha = 0.45f),
        modifier = Modifier.testTag("panic_reset_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = strings.securitySectionPanicResetTitle,
                    tint = veloColors.crimson,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.securitySectionPanicResetSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = { showConfirm = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = veloColors.crimson,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("panic_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.RestartAlt,
                    contentDescription = strings.securityPanicResetButton,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.securityPanicResetButton,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = veloColors.crimson
                )
            },
            title = { Text(strings.securityPanicConfirmTitle) },
            text = { Text(strings.securityPanicConfirmBody) },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirm = false
                        onConfirmPanicReset()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = veloColors.crimson,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("panic_reset_confirm_button")
                ) {
                    Text(strings.securityPanicConfirmAction)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }
}
