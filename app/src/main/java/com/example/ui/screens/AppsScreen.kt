package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import com.example.data.repository.InstalledAppItem
import com.example.ui.components.AsyncAppIcon
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.ui.viewmodel.AppTrackerInsight

@Composable
fun AppsScreen(
    apps: List<InstalledAppItem>,
    searchQuery: String,
    splitMode: SplitTunnelMode,
    selectedCount: Int,
    pendingApply: Boolean,
    selectedDnsProvider: DnsProvider = DnsProvider.ADGUARD,
    topTrackingApps: List<AppTrackerInsight> = emptyList(),
    isIkev2Selected: Boolean = false,
    activeBoostedGameName: String = "",
    onStopGameBooster: () -> Unit = {},
    onSearchChange: (String) -> Unit,
    onModeChange: (SplitTunnelMode) -> Unit,
    onSelectDnsProvider: (DnsProvider) -> Unit = {},
    onToggleApp: (String, Boolean) -> Unit,
    onApplyVpnChanges: () -> Unit,
    onWhitelistDomain: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var selectedInsight by remember { mutableStateOf<AppTrackerInsight?>(null) }

    VeloAmbientBackdrop(
        accentColor = veloColors.emerald,
        intensity = 0f,
        modifier = modifier
    ) {
        val emeraldChipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = veloColors.emeraldDim,
            selectedLabelColor = veloColors.emerald,
            selectedLeadingIconColor = veloColors.emerald
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .imePadding(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.splitTunnelTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = strings.splitTunnelSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Top Tracking Apps Insights strip
                if (topTrackingApps.isNotEmpty()) {
                    item {
                        VeloGlassCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.WarningAmber,
                                        contentDescription = strings.topTrackingAppsTitle,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = strings.topTrackingAppsTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = strings.topTrackingAppsSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    itemsIndexed(
                                        items = topTrackingApps,
                                        key = { _, item -> item.packageName }
                                    ) { idx, insight ->
                                        VeloGlassCard(
                                            elevated = true,
                                            onClick = { selectedInsight = insight },
                                            modifier = Modifier
                                                .width(134.dp)
                                                .testTag("top_tracking_app_$idx")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    AsyncAppIcon(
                                                        packageName = insight.packageName,
                                                        contentDescription = insight.appLabel,
                                                        size = 32.dp,
                                                        cornerRadius = 8.dp
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = veloColors.amberDim
                                                    ) {
                                                        Text(
                                                            text = "${insight.blockedCount}",
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontFamily = JetBrainsMonoFontFamily,
                                                                fontWeight = FontWeight.Bold
                                                            ),
                                                            color = veloColors.amber,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = insight.appLabel,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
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

                if (activeBoostedGameName.isNotBlank()) {
                    item {
                        VeloGlassCard(
                            borderColor = veloColors.emerald.copy(alpha = 0.45f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = String.format(strings.gameAppsOverrideBannerFormat, activeBoostedGameName),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = veloColors.emerald
                                )
                                OutlinedButton(
                                    onClick = onStopGameBooster,
                                    border = BorderStroke(1.dp, veloColors.glassBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        contentColor = veloColors.crimson
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(strings.gameStopBoostButton)
                                }
                            }
                        }
                    }
                }

                if (isIkev2Selected && activeBoostedGameName.isBlank()) {
                    item {
                        VeloGlassCard(
                            borderColor = veloColors.amber.copy(alpha = 0.5f)
                        ) {
                            Text(
                                text = strings.ikev2LimitationsNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = veloColors.amber,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                // Split Tunnel & Per-App Firewall Mode Selector + Quick DNS Switcher
                item {
                    VeloGlassCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    FilterChip(
                                        selected = splitMode == SplitTunnelMode.FIREWALL_BLOCK_SELECTED,
                                        onClick = { onModeChange(SplitTunnelMode.FIREWALL_BLOCK_SELECTED) },
                                        colors = emeraldChipColors,
                                        label = {
                                            Text(
                                                text = strings.firewallBlockMode,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("split_mode_firewall")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = splitMode == SplitTunnelMode.EXCLUDE_SELECTED,
                                        onClick = { onModeChange(SplitTunnelMode.EXCLUDE_SELECTED) },
                                        colors = emeraldChipColors,
                                        label = {
                                            Text(
                                                text = strings.excludeSelectedMode,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("split_mode_exclude")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = splitMode == SplitTunnelMode.INCLUDE_ONLY_SELECTED,
                                        onClick = { onModeChange(SplitTunnelMode.INCLUDE_ONLY_SELECTED) },
                                        colors = emeraldChipColors,
                                        label = {
                                            Text(
                                                text = strings.includeOnlyMode,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("split_mode_include")
                                    )
                                }
                            }
                            Text(
                                text = when (splitMode) {
                                    SplitTunnelMode.FIREWALL_BLOCK_SELECTED -> strings.firewallModeDesc
                                    SplitTunnelMode.EXCLUDE_SELECTED -> strings.excludeModeDesc
                                    SplitTunnelMode.INCLUDE_ONLY_SELECTED -> strings.includeModeDesc
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            // Quick Secure DNS Selection (Default / AdGuard / Cloudflare / Google)
                            Text(
                                text = strings.firewallQuickDnsTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val quickDnsOptions = remember {
                                listOf(
                                    DnsProvider.DEFAULT,
                                    DnsProvider.ADGUARD,
                                    DnsProvider.CLOUDFLARE,
                                    DnsProvider.GOOGLE
                                )
                            }
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(quickDnsOptions, key = { it.name }) { provider ->
                                    val chipLabel = when (provider) {
                                        DnsProvider.DEFAULT -> strings.dnsDefaultLabel
                                        DnsProvider.ADGUARD -> "AdGuard DNS"
                                        DnsProvider.CLOUDFLARE -> "Cloudflare 1.1.1.1"
                                        DnsProvider.GOOGLE -> "Google 8.8.8.8"
                                        else -> provider.label
                                    }
                                    FilterChip(
                                        selected = selectedDnsProvider == provider,
                                        onClick = { onSelectDnsProvider(provider) },
                                        colors = emeraldChipColors,
                                        label = { Text(chipLabel, maxLines = 1) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("firewall_dns_${provider.name}")
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (splitMode == SplitTunnelMode.FIREWALL_BLOCK_SELECTED) {
                                    veloColors.crimsonDim
                                } else {
                                    veloColors.emeraldDim
                                }
                            ) {
                                Text(
                                    text = "$selectedCount ${strings.selectedAppsCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (splitMode == SplitTunnelMode.FIREWALL_BLOCK_SELECTED) {
                                        veloColors.crimson
                                    } else {
                                        veloColors.emerald
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Reconnect banner if VPN is active and user modified rules
                item {
                    AnimatedVisibility(visible = pendingApply && !isIkev2Selected) {
                        VeloGlassCard(
                            borderColor = veloColors.amber.copy(alpha = 0.55f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.reconnectToApply,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = veloColors.amber,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = onApplyVpnChanges,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = veloColors.amber,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("apply_split_tunnel_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = strings.applyNow,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.applyNow)
                                }
                            }
                        }
                    }
                }

                // Search input
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text(strings.searchAppsHint) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = strings.cancelAction)
                                }
                            }
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_search_input")
                    )
                }

                if (apps.isEmpty()) {
                    item {
                        VeloGlassCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Apps,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = strings.noAppsFound,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(apps, key = { _, item -> item.packageName }) { index, appItem ->
                        Column {
                            if (index > 0) {
                                HorizontalDivider(color = veloColors.subtleDivider)
                            }
                            AppSplitRow(
                                item = appItem,
                                isFirewallMode = (splitMode == SplitTunnelMode.FIREWALL_BLOCK_SELECTED),
                                onToggle = { checked -> onToggleApp(appItem.packageName, checked) }
                            )
                        }
                    }
                }
            }
        }
    }

    selectedInsight?.let { insight ->
        AlertDialog(
            onDismissRequest = { selectedInsight = null },
            icon = {
                AsyncAppIcon(
                    packageName = insight.packageName,
                    contentDescription = insight.appLabel,
                    size = 40.dp,
                    cornerRadius = 10.dp
                )
            },
            title = {
                Text(
                    text = "${insight.appLabel} (${insight.blockedCount})",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.topTrackingDomainsTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    insight.uniqueDomains.forEachIndexed { idx, domain ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = domain,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    onWhitelistDomain(domain)
                                    selectedInsight = null
                                },
                                modifier = Modifier.testTag("whitelist_insight_domain_$idx")
                            ) {
                                Text(strings.tapToAllowHint, color = veloColors.emerald)
                            }
                        }
                        if (idx < insight.uniqueDomains.lastIndex) {
                            HorizontalDivider(color = veloColors.subtleDivider)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedInsight = null }) {
                    Text(strings.closeAction)
                }
            }
        )
    }
}

@Composable
private fun AppSplitRow(
    item: InstalledAppItem,
    isFirewallMode: Boolean = false,
    onToggle: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val activeAccent = if (isFirewallMode) veloColors.crimson else veloColors.emerald
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onToggle(!item.isSelectedForSplit) }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncAppIcon(
            packageName = item.packageName,
            contentDescription = item.appName,
            size = 40.dp,
            cornerRadius = 10.dp
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.appName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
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
            if (isFirewallMode) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (item.isSelectedForSplit) veloColors.crimsonDim else veloColors.emeraldDim
                ) {
                    Text(
                        text = if (item.isSelectedForSplit) {
                            strings.appFirewallBlockedBadge
                        } else {
                            strings.appFirewallAllowedBadge
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (item.isSelectedForSplit) veloColors.crimson else veloColors.emerald,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (item.blockedTrackerCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = veloColors.amberDim
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = veloColors.amber,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = String.format(
                                strings.appTrackersBlockedFormat,
                                item.blockedTrackerCount
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = veloColors.amber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Switch(
            checked = item.isSelectedForSplit,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = activeAccent
            )
        )
    }
}
