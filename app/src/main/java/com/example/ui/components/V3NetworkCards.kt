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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.vpn.HotspotProxyState
import java.util.Locale

@Composable
fun TunnelRoutingStatusBadge(
    isLocalDnsOnly: Boolean,
    serverName: String,
    countryCode: String,
    serverPort: Int,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val label = if (isLocalDnsOnly) {
        strings.tunnelLocalShieldBadge
    } else {
        val cc = countryCode.ifBlank { "GL" }.uppercase(Locale.US)
        val port = if (serverPort > 0) serverPort else 443
        String.format(Locale.getDefault(), strings.tunnelForeignFormat, serverName.ifBlank { "Tunnel" }, cc, port)
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isLocalDnsOnly) veloColors.emeraldDim.copy(alpha = 0.6f) else MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.testTag("tunnel_routing_status_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isLocalDnsOnly) Icons.Filled.Shield else Icons.Filled.Public,
                contentDescription = label,
                tint = if (isLocalDnsOnly) veloColors.emerald else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isLocalDnsOnly) veloColors.emerald else MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NetworkAccelerationCard(
    enabled: Boolean,
    fastestDnsName: String,
    fastestDnsPingMs: Int,
    isMeasuring: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onRetestClick: () -> Unit,
    onClearDnsCache: (() -> Unit)? = null,
    preferredMtuMode: Int = 0,
    onSelectMtuMode: ((Int) -> Unit)? = null,
    dnsRaceEnabled: Boolean = true,
    onToggleDnsRace: ((Boolean) -> Unit)? = null,
    tcpUdpFastPathEnabled: Boolean = true,
    onToggleFastPath: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    VeloGlassCard(
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.testTag("network_acceleration_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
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
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = strings.netAccelTitle,
                        tint = if (enabled) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = strings.netAccelTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.netAccelDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = veloColors.emerald,
                        checkedTrackColor = veloColors.emeraldDim
                    ),
                    modifier = Modifier.testTag("network_acceleration_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isMeasuring -> strings.netAccelMeasuring
                        fastestDnsName.isNotBlank() && fastestDnsPingMs > 0 ->
                            String.format(Locale.getDefault(), strings.netAccelFastestFormat, fastestDnsName, fastestDnsPingMs)
                        else -> {
                            val mtuLabel = if (preferredMtuMode == 0) strings.netMtuAuto else "$preferredMtuMode"
                            "Cache 180 SWR • MTU $mtuLabel"
                        }
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (fastestDnsPingMs in 1..60) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onRetestClick,
                    enabled = !isMeasuring,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("network_acceleration_retest_button")
                ) {
                    if (isMeasuring) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = strings.netAccelRetestButton, modifier = Modifier.size(15.dp))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.netAccelRetestButton, maxLines = 1)
                }
            }

            if (onToggleDnsRace != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            checkedThumbColor = veloColors.emerald,
                            checkedTrackColor = veloColors.emeraldDim
                        ),
                        modifier = Modifier.testTag("network_dns_race_switch")
                    )
                }
            }

            if (onToggleFastPath != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.netFastPathTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.netFastPathDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = tcpUdpFastPathEnabled,
                        onCheckedChange = onToggleFastPath,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = veloColors.emerald,
                            checkedTrackColor = veloColors.emeraldDim
                        ),
                        modifier = Modifier.testTag("network_fast_path_switch")
                    )
                }
            }

            if (onSelectMtuMode != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = strings.netMtuLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val options = listOf(0, 1280, 1400, 1500)
                        for (opt in options) {
                            val selected = preferredMtuMode == opt
                            val label = if (opt == 0) strings.netMtuAuto else opt.toString()
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectMtuMode(opt) },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = veloColors.emeraldDim,
                                    selectedLabelColor = veloColors.emerald
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("network_mtu_chip_$opt")
                            )
                        }
                    }
                }
            }

            if (onClearDnsCache != null) {
                OutlinedButton(
                    onClick = onClearDnsCache,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("shield_clear_dns_cache_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = strings.clearDnsCacheButton,
                        tint = veloColors.emerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.clearDnsCacheButton, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun HotspotProxyCard(
    proxyState: HotspotProxyState,
    onToggleProxy: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val ipPortValue = if (proxyState.lanIp.isNotBlank()) "${proxyState.lanIp}:${proxyState.port}" else ""
    VeloGlassCard(
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.testTag("hotspot_proxy_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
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
                        imageVector = Icons.Filled.WifiTethering,
                        contentDescription = strings.hotspotProxyTitle,
                        tint = if (proxyState.isRunning) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.hotspotProxyTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (proxyState.isRunning) veloColors.emeraldDim else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = if (proxyState.isRunning) strings.hotspotProxyRunningBadge else strings.hotspotProxyStoppedBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (proxyState.isRunning) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = strings.hotspotProxyDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = proxyState.isRunning,
                    onCheckedChange = onToggleProxy,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = veloColors.emerald,
                        checkedTrackColor = veloColors.emeraldDim
                    ),
                    modifier = Modifier.testTag("hotspot_proxy_switch")
                )
            }

            if (proxyState.isRunning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(veloColors.emeraldDim.copy(alpha = 0.45f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (proxyState.lanIp.isNotBlank()) {
                            String.format(Locale.getDefault(), strings.hotspotProxyIpPortFormat, proxyState.lanIp, proxyState.port)
                        } else {
                            strings.hotspotProxyNoLanIp
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = veloColors.emerald
                    )
                    Text(
                        text = String.format(Locale.getDefault(), strings.hotspotProxyBlockedFormat, proxyState.blockedCount),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (ipPortValue.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(ipPortValue))
                                Toast.makeText(
                                    context,
                                    String.format(Locale.getDefault(), strings.hotspotProxyCopiedMessage, ipPortValue),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("hotspot_proxy_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = strings.hotspotProxyCopyButton,
                                tint = veloColors.emerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.hotspotProxyCopyButton,
                                color = veloColors.emerald,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = strings.hotspotProxyGuideLine1,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = strings.hotspotProxyGuideLine2,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = strings.hotspotProxyOsNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = veloColors.amber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!proxyState.errorMessage.isNullOrBlank()) {
                Text(
                    text = proxyState.errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = veloColors.crimson
                )
            }
        }
    }
}
