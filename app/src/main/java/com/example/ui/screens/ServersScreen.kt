package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.VpnServerProfile
import com.example.ui.components.AutoIpRotationCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.vpn.VpnRuntimeState

@Composable
fun ServersScreen(
    servers: List<VpnServerProfile>,
    vpnState: VpnRuntimeState,
    autoRotateEnabled: Boolean,
    rotateIntervalMinutes: Int,
    rotationCountdownSeconds: Int,
    nextRotationServer: VpnServerProfile?,
    isPinging: Boolean,
    onSelectServer: (VpnServerProfile) -> Unit,
    onPingAll: () -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onSelectRotateInterval: (Int) -> Unit,
    onRotateIpNow: () -> Unit,
    onImportWireGuardConf: (rawText: String, fileName: String, onResult: (Boolean) -> Unit) -> Unit,
    onShowMessage: (String) -> Unit,
    onDeleteServer: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var showPasteDialog by remember { mutableStateOf(false) }

    val localDnsServers = remember(servers) { servers.filter { it.isLocalDnsOnly } }
    val remoteVpnServers = remember(servers) { servers.filter { !it.isLocalDnsOnly } }

    val confPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fileName = queryFileName(context, uri)
        val rawText = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()

        if (rawText.isBlank()) {
            onShowMessage(strings.importWireGuardError)
        } else {
            onImportWireGuardConf(rawText, fileName) { ok ->
                onShowMessage(if (ok) strings.importWireGuardSuccess else strings.importWireGuardError)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showPasteDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_server_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = strings.pasteWireGuardTitle)
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column {
                        Text(
                            text = strings.serversTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.serversSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Action Row: Import WireGuard .conf + Ping
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { confPickerLauncher.launch(arrayOf("*/*")) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("import_wireguard_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileOpen,
                                contentDescription = strings.importWireGuardButton,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.importWireGuardButton,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onPingAll,
                            enabled = !isPinging,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .weight(0.8f)
                                .testTag("ping_servers_button")
                        ) {
                            if (isPinging) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Speed,
                                    contentDescription = strings.pingAllAction,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.pingAllAction,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Section 1: Local DNS Shield (Keeps Original IP)
                if (localDnsServers.isNotEmpty()) {
                    item {
                        SectionHeaderCard(
                            icon = Icons.Filled.Shield,
                            title = strings.localDnsSectionTitle,
                            description = strings.localDnsSectionDesc,
                            accent = CyberEmerald
                        )
                    }

                    items(localDnsServers, key = { it.id }) { server ->
                        ServerProfileCard(
                            profile = server,
                            onSelect = { onSelectServer(server) },
                            onDelete = { onDeleteServer(server.id) }
                        )
                    }
                }

                // Section 2: Real WireGuard (.conf) Profiles
                item {
                    SectionHeaderCard(
                        icon = Icons.Filled.VpnLock,
                        title = strings.remoteVpnSectionTitle,
                        description = strings.remoteVpnSectionDesc,
                        accent = ElectricCyan,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                item {
                    AutoIpRotationCard(
                        autoRotateEnabled = autoRotateEnabled,
                        intervalMinutes = rotateIntervalMinutes,
                        countdownSeconds = rotationCountdownSeconds,
                        wireGuardPoolCount = remoteVpnServers.size,
                        nextServer = nextRotationServer,
                        vpnState = vpnState,
                        onToggleAutoRotate = onToggleAutoRotate,
                        onSelectInterval = onSelectRotateInterval,
                        onRotateNow = onRotateIpNow
                    )
                }

                if (remoteVpnServers.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VpnLock,
                                    contentDescription = null,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = strings.emptyWireGuardHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { confPickerLauncher.launch(arrayOf("*/*")) },
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FileOpen,
                                        contentDescription = strings.importWireGuardButton,
                                        tint = ElectricCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(strings.importWireGuardButton, color = ElectricCyan)
                                }
                            }
                        }
                    }
                } else {
                    items(remoteVpnServers, key = { it.id }) { server ->
                        ServerProfileCard(
                            profile = server,
                            onSelect = { onSelectServer(server) },
                            onDelete = { onDeleteServer(server.id) }
                        )
                    }
                }
            }
        }
    }

    if (showPasteDialog) {
        PasteWireGuardConfigDialog(
            onDismiss = { showPasteDialog = false },
            onImport = { name, rawConf ->
                onImportWireGuardConf(rawConf, name) { ok ->
                    if (ok) {
                        showPasteDialog = false
                        onShowMessage(strings.importWireGuardSuccess)
                    } else {
                        onShowMessage(strings.importWireGuardError)
                    }
                }
            }
        )
    }
}

@Composable
private fun SectionHeaderCard(
    icon: ImageVector,
    title: String,
    description: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = accent
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ServerProfileCard(
    profile: VpnServerProfile,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val latencyColor = when {
        profile.latencyMs <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        profile.latencyMs < 60 -> CyberEmerald
        profile.latencyMs < 130 -> CyberAmber
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (profile.isSelected) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (profile.isSelected) 1.5.dp else 1.dp,
            color = if (profile.isSelected) CyberEmerald else MaterialTheme.colorScheme.outline
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onSelect)
            .testTag("server_card_${profile.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (profile.isSelected) CyberEmerald.copy(alpha = 0.16f)
                        else ElectricCyan.copy(alpha = 0.12f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profile.countryCode.take(5),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (profile.isSelected) CyberEmerald else ElectricCyan
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (profile.isLocalDnsOnly) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = if (profile.isLocalDnsOnly) strings.keepOriginalIpBadge else strings.maskIpBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (profile.isLocalDnsOnly) CyberEmerald else ElectricCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = profile.regionLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val detailLine = if (profile.rawConfig.isNotBlank()) {
                        "${profile.host}:${profile.port} • MTU ${profile.mtu} • 0.0.0.0/0"
                    } else {
                        "DoH Port 53 • ${profile.dnsServer}"
                    }
                    Text(
                        text = detailLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (profile.latencyMs > 0) {
                    Text(
                        text = "${profile.latencyMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = latencyColor
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (profile.isCustom) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = strings.deleteServer,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (profile.isSelected) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = strings.activeTag,
                            tint = CyberEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PasteWireGuardConfigDialog(
    onDismiss: () -> Unit,
    onImport: (name: String, rawConf: String) -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    var rawConf by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.pasteWireGuardTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.pasteWireGuardNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wg_name_input")
                )
                OutlinedTextField(
                    value = rawConf,
                    onValueChange = { rawConf = it; showError = false },
                    label = { Text(".conf") },
                    placeholder = { Text(strings.pasteWireGuardHint) },
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wg_raw_conf_input")
                )
                if (showError) {
                    Text(
                        text = strings.importWireGuardError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (rawConf.isBlank()) {
                        showError = true
                    } else {
                        onImport(name.ifBlank { "WireGuard" }, rawConf)
                    }
                },
                modifier = Modifier.testTag("save_server_button")
            ) {
                Text(strings.saveServerAction)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelAction)
            }
        }
    )
}

private fun queryFileName(context: android.content.Context, uri: Uri): String {
    var result = "WireGuard.conf"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex >= 0 && cursor.moveToFirst()) {
            result = cursor.getString(nameIndex) ?: result
        }
    }
    return result
}
