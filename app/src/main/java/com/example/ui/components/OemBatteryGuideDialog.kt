package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppLanguage
import com.example.system.OemBatteryHelper
import com.example.system.OemVendor
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.VeloTheme

@Composable
fun OemBatteryWarningBanner(
    onSetupClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    actionTestTag: String = "${testTag}_action"
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    VeloGlassCard(
        borderColor = veloColors.amber.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium,
        onClick = onSetupClick,
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(veloColors.amberDim.copy(alpha = 0.45f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.BatteryChargingFull,
                contentDescription = strings.shieldBatteryWarningTitle,
                tint = veloColors.amber,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(9.dp))
            Text(
                text = strings.oemBatteryBannerShort,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            TextButton(
                onClick = onSetupClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(actionTestTag)
            ) {
                Text(
                    text = strings.oemBatteryBannerSetupAction,
                    color = veloColors.amber,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun OemBatteryGuideDialog(
    language: AppLanguage,
    vendor: OemVendor = OemBatteryHelper.detectVendor(),
    onDismiss: () -> Unit,
    onRequestIgnoreBattery: () -> Unit,
    onOpenAutoStart: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val guide = remember(vendor, language) {
        OemBatteryHelper.getGuide(vendor = vendor, isVi = language == AppLanguage.VI)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.SettingsSuggest,
                contentDescription = null,
                tint = veloColors.emerald,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = guide.title,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = guide.vendorName,
                    style = MaterialTheme.typography.labelSmall,
                    color = veloColors.emerald
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = guide.batteryStep,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = guide.autoStartStep,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = guide.recentsLockStep,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onRequestIgnoreBattery,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = veloColors.emerald,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("oem_guide_battery_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.BatteryChargingFull,
                        contentDescription = guide.batteryButtonLabel,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = guide.batteryButtonLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onOpenAutoStart,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("oem_guide_autostart_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.RocketLaunch,
                        contentDescription = guide.autoStartButtonLabel,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = guide.autoStartButtonLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("oem_guide_close_button")
            ) {
                Text(strings.closeAction)
            }
        }
    )
}
