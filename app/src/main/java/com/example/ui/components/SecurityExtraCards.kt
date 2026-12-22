package com.example.ui.components

import android.Manifest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.system.AppLockAvailability
import com.example.system.NetworkTransportType
import com.example.system.SensitiveAppEntry
import com.example.system.WifiSecurityLevel
import com.example.system.WifiSecuritySnapshot
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.vpn.CustomDnsRulesHelper

@Composable
fun AppLockCard(
    enabled: Boolean,
    availability: AppLockAvailability,
    pinHash: String = "",
    onToggle: (Boolean) -> Unit,
    onSetPinHash: (String) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    val hasPin = pinHash.isNotBlank()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VeloCollapsibleSectionHeader(
            icon = Icons.Filled.Fingerprint,
            title = strings.appLockTitle,
            summary = if (enabled) strings.appLockSummaryOn else strings.appLockSummaryOff,
            expanded = expanded,
            onToggle = { expanded = !expanded },
            testTag = "security_app_lock_header",
            badgeText = if (enabled) "ON" else null
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            VeloGlassCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onToggle(!enabled) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = strings.appLockToggleLabel,
                            tint = if (enabled) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.appLockToggleLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = strings.appLockToggleDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = enabled,
                            onCheckedChange = onToggle,
                            modifier = Modifier.testTag("toggle_app_lock"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = veloColors.emerald
                            )
                        )
                    }

                    if (availability == AppLockAvailability.NO_SECURITY_CREDENTIAL && !hasPin) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(veloColors.amber.copy(alpha = 0.12f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = veloColors.amber,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.appLockNoCredentialNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = veloColors.subtleDivider)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showPinDialog = true },
                            border = BorderStroke(1.dp, veloColors.glassBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("app_lock_set_pin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = veloColors.emerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (hasPin) strings.appLockChangePinButton else strings.appLockSetPinButton,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasPin) {
                            OutlinedButton(
                                onClick = { onSetPinHash("") },
                                border = BorderStroke(1.dp, veloColors.crimson.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("app_lock_clear_pin_button")
                            ) {
                                Text(
                                    text = strings.appLockClearPinButton,
                                    color = veloColors.crimson,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = if (hasPin) strings.appLockPinConfiguredNote else strings.appLockPinUnconfiguredNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasPin) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showPinDialog) {
        var pin1 by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        var dialogError by remember { mutableStateOf<String?>(null) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(if (hasPin) strings.appLockChangePinButton else strings.appLockSetPinButton) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pin1,
                        onValueChange = { raw ->
                            pin1 = raw.filter { it in '0'..'9' }.take(com.example.system.AppLockHelper.MAX_PIN_LENGTH)
                            dialogError = null
                        },
                        label = { Text(strings.appLockPinInputLabel) },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_setup_pin_input")
                    )
                    OutlinedTextField(
                        value = pin2,
                        onValueChange = { raw ->
                            pin2 = raw.filter { it in '0'..'9' }.take(com.example.system.AppLockHelper.MAX_PIN_LENGTH)
                            dialogError = null
                        },
                        label = { Text(strings.appLockPinConfirmLabel) },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword
                        ),
                        isError = dialogError != null,
                        supportingText = dialogError?.let { msg -> { Text(msg, color = veloColors.crimson) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_setup_pin_confirm_input")
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        when {
                            !com.example.system.AppLockHelper.isValidPin(pin1) ->
                                dialogError = strings.appLockPinInvalidLengthError
                            pin1 != pin2 ->
                                dialogError = strings.appLockPinMismatchError
                            else -> {
                                onSetPinHash(com.example.system.AppLockHelper.hashPin(pin1))
                                if (!enabled) onToggle(true)
                                showPinDialog = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("app_lock_save_pin_button")
                ) {
                    Text(strings.saveAction, color = veloColors.emerald)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showPinDialog = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }
}

@Composable
fun WifiSecurityAuditCard(
    snapshot: WifiSecuritySnapshot,
    onRefresh: () -> Unit,
    onProtectWithVpn: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }

    val transportLabel = when (snapshot.transportType) {
        NetworkTransportType.WIFI -> {
            if (snapshot.networkName.isNotBlank()) "${strings.wifiAuditTypeWifi} • ${snapshot.networkName}"
            else strings.wifiAuditTypeWifi
        }
        NetworkTransportType.CELLULAR -> strings.wifiAuditTypeCellular
        NetworkTransportType.ETHERNET -> strings.wifiAuditTypeEthernet
        NetworkTransportType.NONE -> strings.wifiAuditTypeOffline
    }

    val (secLabel, secColor) = when (snapshot.securityLevel) {
        WifiSecurityLevel.OPEN_DANGEROUS -> strings.wifiAuditSecOpen to veloColors.crimson
        WifiSecurityLevel.WPA3 -> strings.wifiAuditSecWpa3 to veloColors.emerald
        WifiSecurityLevel.WPA2 -> strings.wifiAuditSecWpa2 to veloColors.emerald
        WifiSecurityLevel.UNKNOWN -> strings.wifiAuditSecUnknown to veloColors.amber
        WifiSecurityLevel.NOT_APPLICABLE -> strings.wifiAuditSecNa to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val dnsDisplay = if (snapshot.activeDnsServers.isNotEmpty()) {
        snapshot.activeDnsServers.joinToString(", ")
    } else {
        "—"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VeloCollapsibleSectionHeader(
            icon = Icons.Filled.Wifi,
            title = strings.wifiAuditTitle,
            summary = "$transportLabel • $secLabel",
            expanded = expanded,
            onToggle = { expanded = !expanded },
            testTag = "security_wifi_audit_header",
            badgeText = if (snapshot.needsVpnProtection) "!" else null
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            VeloGlassCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AuditKeyValueRow(label = strings.wifiAuditNetworkLabel, value = transportLabel)
                    HorizontalDivider(color = veloColors.subtleDivider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.wifiAuditSecurityLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = secColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = secLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = secColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = veloColors.subtleDivider)
                    AuditKeyValueRow(
                        label = strings.wifiAuditDnsLabel,
                        value = dnsDisplay,
                        monoValue = true
                    )

                    if (snapshot.isVpnActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(veloColors.emeraldDim)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = veloColors.emerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.wifiAuditProtectedBadge,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = veloColors.emerald
                            )
                        }
                    } else if (snapshot.hasUnexpectedDns || snapshot.securityLevel == WifiSecurityLevel.OPEN_DANGEROUS) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(veloColors.crimson.copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = veloColors.crimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (snapshot.securityLevel == WifiSecurityLevel.OPEN_DANGEROUS) {
                                    strings.wifiAuditSecOpen
                                } else {
                                    strings.wifiAuditUnexpectedDnsWarning
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = veloColors.crimson
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (snapshot.needsVpnProtection) {
                            Button(
                                onClick = onProtectWithVpn,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = veloColors.emerald,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_audit_protect_vpn_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = strings.wifiAuditProtectCta,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.wifiAuditProtectCta,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onRefresh,
                            border = BorderStroke(1.dp, veloColors.glassBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .then(if (snapshot.needsVpnProtection) Modifier else Modifier.fillMaxWidth())
                                .heightIn(min = 48.dp)
                                .testTag("wifi_audit_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = strings.wifiAuditRefreshButton,
                                modifier = Modifier.size(18.dp)
                            )
                            if (!snapshot.needsVpnProtection) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.wifiAuditRefreshButton, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CustomDnsRulesCard(
    blocklist: Set<String>,
    allowlist: Set<String>,
    blockAdsAndTrackers: Boolean = true,
    blockGamblingPhishing: Boolean = true,
    onAddBlockDomain: (String, onError: (String?) -> Unit) -> Unit,
    onAddAllowDomain: (String, onError: (String?) -> Unit) -> Unit,
    onRemoveDomain: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    var inputNotice by remember { mutableStateOf<String?>(null) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var checkInput by remember { mutableStateOf("") }
    var checkResult by remember { mutableStateOf<CustomDnsRulesHelper.DomainCheckResult?>(null) }

    val total = CustomDnsRulesHelper.totalCount(blocklist, allowlist)
    val sortedBlocks = remember(blocklist) { blocklist.sorted() }
    val sortedAllows = remember(allowlist) { allowlist.sorted() }
    val visibleItems = if (selectedTab == 0) sortedBlocks else sortedAllows

    val mapError: (String?) -> Unit = { code ->
        when {
            code == null -> {
                inputError = null
                inputNotice = null
                input = ""
            }
            code.startsWith("BATCH_OK:") -> {
                val count = code.removePrefix("BATCH_OK:").toIntOrNull() ?: 1
                inputError = null
                inputNotice = String.format(strings.customDnsBatchAddedFormat, count)
                input = ""
            }
            code.startsWith("BATCH_PARTIAL:") -> {
                val count = code.removePrefix("BATCH_PARTIAL:").toIntOrNull() ?: 1
                inputError = null
                inputNotice = String.format(strings.customDnsBatchPartialFormat, count)
                input = ""
            }
            code == "INVALID_DOMAIN" -> {
                inputNotice = null
                inputError = strings.customDnsInvalidError
            }
            code == "LIMIT_REACHED" -> {
                inputNotice = null
                inputError = strings.customDnsLimitError
            }
            else -> {
                inputNotice = null
                inputError = code
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VeloCollapsibleSectionHeader(
            icon = Icons.Filled.Dns,
            title = strings.customDnsTitle,
            summary = String.format(
                strings.customDnsSummaryFormat,
                total,
                CustomDnsRulesHelper.MAX_CUSTOM_DNS_RULES,
                blocklist.size,
                allowlist.size
            ),
            expanded = expanded,
            onToggle = { expanded = !expanded },
            testTag = "security_custom_dns_header",
            badgeText = if (total > 0) "$total/${CustomDnsRulesHelper.MAX_CUSTOM_DNS_RULES}" else null
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            VeloGlassCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            inputError = null
                            inputNotice = null
                        },
                        label = { Text(strings.customDnsInputLabel) },
                        placeholder = { Text(strings.customDnsInputHint) },
                        singleLine = false,
                        minLines = 1,
                        maxLines = 4,
                        isError = inputError != null,
                        supportingText = {
                            Text(
                                text = inputError ?: inputNotice ?: strings.customDnsMultiLineHint,
                                color = when {
                                    inputError != null -> veloColors.crimson
                                    inputNotice != null -> veloColors.emerald
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_dns_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                selectedTab = 0
                                onAddBlockDomain(input, mapError)
                            },
                            enabled = input.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = veloColors.crimson,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("custom_dns_add_block_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Block,
                                contentDescription = strings.customDnsAddBlock,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.customDnsAddBlock, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                selectedTab = 1
                                onAddAllowDomain(input, mapError)
                            },
                            enabled = input.isNotBlank(),
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = veloColors.emeraldDim,
                                contentColor = veloColors.emerald
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("custom_dns_add_allow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = strings.customDnsAddAllow,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.customDnsAddAllow, maxLines = 1)
                        }
                    }

                    val chipColors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = veloColors.emeraldDim,
                        selectedLabelColor = veloColors.emerald
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            colors = chipColors,
                            label = {
                                Text(
                                    "${strings.customDnsBlockTab} (${sortedBlocks.size})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            colors = chipColors,
                            label = {
                                Text(
                                    "${strings.customDnsAllowTab} (${sortedAllows.size})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        )
                    }

                    if (visibleItems.isEmpty()) {
                        Text(
                            text = strings.customDnsEmptyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            visibleItems.forEach { domain ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = domain,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onRemoveDomain(domain) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove $domain",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // Compact Quick Domain Check
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.domainCheckTitle,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = checkInput,
                                onValueChange = {
                                    checkInput = it
                                    checkResult = null
                                },
                                placeholder = {
                                    Text(
                                        text = strings.domainCheckHint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("custom_dns_quick_check_input")
                            )
                            Button(
                                onClick = {
                                    checkResult = CustomDnsRulesHelper.diagnoseDomain(
                                        rawDomain = checkInput,
                                        customBlocklist = blocklist,
                                        customAllowlist = allowlist,
                                        blockAdsAndTrackers = blockAdsAndTrackers,
                                        blockGamblingPhishing = blockGamblingPhishing
                                    )
                                },
                                enabled = checkInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = veloColors.emerald,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("custom_dns_quick_check_button")
                            ) {
                                Text(strings.domainCheckButton, maxLines = 1)
                            }
                        }
                        checkResult?.let { res ->
                            val isInvalid = res.source == CustomDnsRulesHelper.DomainCheckSource.INVALID
                            val statusColor = when {
                                isInvalid -> veloColors.amber
                                res.isBlocked -> veloColors.crimson
                                else -> veloColors.emerald
                            }
                            val statusLabel = when {
                                isInvalid -> strings.customDnsInvalidError
                                res.isBlocked -> strings.domainCheckBlocked
                                else -> strings.domainCheckAllowed
                            }
                            val sourceText = when (res.source) {
                                CustomDnsRulesHelper.DomainCheckSource.CUSTOM_ALLOWLIST ->
                                    String.format(strings.domainCheckSourceCustomAllowFormat, res.matchedRule ?: res.normalizedDomain)
                                CustomDnsRulesHelper.DomainCheckSource.CUSTOM_BLOCKLIST ->
                                    String.format(strings.domainCheckSourceCustomBlockFormat, res.matchedRule ?: res.normalizedDomain)
                                CustomDnsRulesHelper.DomainCheckSource.BUILTIN_ADS_TRACKERS ->
                                    String.format(strings.domainCheckSourceAdsFormat, res.matchedRule ?: res.normalizedDomain)
                                CustomDnsRulesHelper.DomainCheckSource.BUILTIN_GAMBLING_PHISHING ->
                                    strings.domainCheckSourceGambling
                                CustomDnsRulesHelper.DomainCheckSource.ALLOWED ->
                                    strings.domainCheckSourceNone
                                CustomDnsRulesHelper.DomainCheckSource.INVALID -> ""
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(statusColor.copy(alpha = 0.12f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isInvalid) statusLabel else "${res.normalizedDomain} • $statusLabel",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = statusColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (sourceText.isNotBlank()) {
                                    Text(
                                        text = sourceText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionAuditCard(
    entries: List<SensitiveAppEntry>,
    hasScanned: Boolean,
    isScanning: Boolean,
    onScan: () -> Unit,
    onOpenAppSettings: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }

    val summary = if (hasScanned) {
        String.format(strings.permAuditSummaryFormat, entries.size)
    } else {
        strings.permAuditSummaryIdle
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VeloCollapsibleSectionHeader(
            icon = Icons.Filled.AdminPanelSettings,
            title = strings.permAuditTitle,
            summary = summary,
            expanded = expanded,
            onToggle = { expanded = !expanded },
            testTag = "security_perm_audit_header",
            badgeText = if (hasScanned && entries.isNotEmpty()) "${entries.size}" else null
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            VeloGlassCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onScan,
                        enabled = !isScanning,
                        border = BorderStroke(1.dp, veloColors.glassBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("perm_audit_scan_button")
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = veloColors.emerald
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.permAuditScanning, maxLines = 1)
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = strings.permAuditScanButton,
                                tint = veloColors.emerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.permAuditScanButton, maxLines = 1)
                        }
                    }

                    if (hasScanned) {
                        if (entries.isEmpty()) {
                            Text(
                                text = strings.permAuditEmpty,
                                style = MaterialTheme.typography.bodySmall,
                                color = veloColors.emerald
                            )
                        } else {
                            Text(
                                text = strings.permAuditTapHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                entries.forEach { app ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                            .clickable { onOpenAppSettings(app.packageName) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = app.appLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            app.permissions.forEach { perm ->
                                                val (tag, tint) = when (perm) {
                                                    Manifest.permission.ACCESS_FINE_LOCATION -> strings.permAuditLocationTag to veloColors.amber
                                                    Manifest.permission.RECORD_AUDIO -> strings.permAuditMicTag to veloColors.crimson
                                                    Manifest.permission.CAMERA -> strings.permAuditCameraTag to MaterialTheme.colorScheme.primary
                                                    else -> perm.substringAfterLast('.') to MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = tint.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = tag,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                                        color = tint,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
        }
    }
}

@Composable
private fun AuditKeyValueRow(
    label: String,
    value: String,
    monoValue: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = if (monoValue) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
                MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
