package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.VpnProtocol
import com.example.data.local.VpnServerProfile
import com.example.data.preferences.DnsProvider
import com.example.ui.components.AutoIpRotationCard
import com.example.ui.components.QrCameraScannerDialog
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloCollapsibleSectionHeader
import com.example.ui.components.VeloGlassCard
import com.example.ui.components.decodeQrCodeFromImageUri
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.ui.viewmodel.VpnImportOutcome
import com.example.vpn.Ikev2AuthType
import androidx.activity.compose.BackHandler
import com.example.vpn.VpnRuntimeState
import kotlinx.coroutines.launch

@Composable
fun ServersScreen(
    servers: List<VpnServerProfile>,
    vpnState: VpnRuntimeState,
    selectedDnsProvider: DnsProvider,
    dnsLatencies: Map<DnsProvider, Int>,
    isPingingDns: Boolean,
    autoRotateEnabled: Boolean,
    rotateIntervalMinutes: Int,
    rotationCountdownSeconds: Int,
    nextRotationServer: VpnServerProfile?,
    isPinging: Boolean,
    onSelectServer: (VpnServerProfile) -> Unit,
    onSelectDnsProvider: (DnsProvider) -> Unit,
    onPingAllDns: () -> Unit,
    onPingAll: () -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onSelectRotateInterval: (Int) -> Unit,
    onRotateIpNow: () -> Unit,
    onImportVpnConfig: (
        rawText: String,
        fileName: String,
        username: String,
        password: String,
        onResult: (VpnImportOutcome) -> Unit
    ) -> Unit,
    onSaveIkev2Profile: (
        name: String,
        serverAddr: String,
        identity: String,
        authType: Ikev2AuthType,
        username: String,
        passwordOrPsk: String,
        caCertPem: String,
        onResult: (Result<Unit>) -> Unit
    ) -> Unit,
    onShowMessage: (String) -> Unit,
    onDeleteServer: (Long) -> Unit,
    favoriteServerIds: Set<String> = emptySet(),
    onToggleFavoriteServer: (Long) -> Unit = {},
    onUpdateCustomServer: (id: Long, name: String, host: String, port: Int) -> Unit = { _, _, _, _ -> },
    onPingSingleServer: (VpnServerProfile) -> Unit = {},
    onSelectFastestServer: () -> Unit = {},
    onSaveProxyProfile: (
        name: String,
        host: String,
        port: Int,
        protocol: VpnProtocol,
        countryCode: String,
        onResult: (Result<Unit>) -> Unit
    ) -> Unit = { _, _, _, _, _, onRes -> onRes(Result.success(Unit)) },
    customDnsIpv4: String = "",
    onSaveCustomDnsIpv4: (String, (Boolean) -> Unit) -> Unit = { _, cb -> cb(true) },
    onClearDnsCache: () -> Unit = {},
    hasFloatingBottomBar: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val scope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogInitialTab by remember { mutableIntStateOf(0) }
    var showQrSourceChooser by remember { mutableStateOf(false) }
    var showLiveQrScanner by remember { mutableStateOf(false) }
    var pendingOvpnCredentialsPrompt by remember { mutableStateOf<Pair<String, String>?>(null) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilterChip by rememberSaveable { mutableStateOf(ServerFilterChip.ALL) }
    var sortByPing by rememberSaveable { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<VpnServerProfile?>(null) }

    val selectedServer = remember(servers) { servers.firstOrNull { it.isSelected } }
    val remoteVpnServers = remember(servers) { servers.filter { !it.isLocalDnsOnly } }
    val filteredServers = remember(servers, searchQuery, activeFilterChip, favoriteServerIds, sortByPing) {
        ServersFilterHelper.filterAndSort(
            servers = servers,
            query = searchQuery,
            chip = activeFilterChip,
            favoriteIds = favoriteServerIds,
            sortByPing = sortByPing
        )
    }
    val hasLocalDnsInList = remember(servers) { servers.any { it.isLocalDnsOnly } }

    fun handleImportOutcome(outcome: VpnImportOutcome, onImportedCloseDialog: () -> Unit = {}) {
        when (outcome) {
            is VpnImportOutcome.Imported -> {
                onImportedCloseDialog()
                val msg = when (outcome.protocol) {
                    VpnProtocol.OPENVPN -> strings.openVpnImportSuccess
                    else -> strings.importWireGuardSuccess
                }
                onShowMessage(msg)
            }
            is VpnImportOutcome.NeedsOpenVpnCredentials -> {
                onImportedCloseDialog()
                pendingOvpnCredentialsPrompt = outcome.rawText to outcome.fileName
            }
            is VpnImportOutcome.Failed -> {
                onShowMessage(outcome.reason.ifBlank { strings.importWireGuardError })
            }
        }
    }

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
            onImportVpnConfig(rawText, fileName, "", "") { outcome ->
                handleImportOutcome(outcome)
            }
        }
    }

    val qrGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = decodeQrCodeFromImageUri(context, uri)
            if (decoded.isNullOrBlank()) {
                onShowMessage(strings.scanQrNotFoundInImage)
            } else {
                onImportVpnConfig(decoded, "QR VPN Profile", "", "") { outcome ->
                    handleImportOutcome(outcome)
                }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showLiveQrScanner = true
        } else {
            onShowMessage(strings.scanQrPermissionDenied)
        }
    }

    VeloAmbientBackdrop(
        accentColor = veloColors.emerald,
        intensity = 0f,
        modifier = modifier
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            floatingActionButton = {
                FloatingActionButton(
                    onClick = {
                        addDialogInitialTab = 0
                        showAddDialog = true
                    },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = veloColors.emerald,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .padding(bottom = if (hasFloatingBottomBar) 84.dp else 0.dp)
                        .testTag("add_server_fab")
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
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = 14.dp,
                        bottom = if (hasFloatingBottomBar) 104.dp else 92.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = strings.serversTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = strings.serversSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 1. Compact Active DNS / Local Shield Hero Card (or selected server)
                    item {
                        ActiveDnsHeroCard(
                            provider = selectedDnsProvider,
                            customDnsIpv4 = customDnsIpv4,
                            latencyMs = dnsLatencies[selectedDnsProvider],
                            isPinging = isPingingDns,
                            onRetest = onPingAllDns,
                            onClearDnsCache = onClearDnsCache
                        )
                    }

                    selectedServer?.takeIf { !it.isLocalDnsOnly }?.let { current ->
                        item {
                            SelectedServerTopBanner(
                                profile = current,
                                isFavorite = current.id.toString() in favoriteServerIds,
                                onToggleFavorite = { onToggleFavoriteServer(current.id) },
                                onTestConnection = { onPingSingleServer(current) }
                            )
                        }
                    }

                    // 2. Search input + protocol/favorites filter chips + ping controls
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(strings.serversSearchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = strings.serversSearchPlaceholder,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = if (searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = strings.cancelAction,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("servers_search_input")
                            )

                            val chipColors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = veloColors.emeraldDim,
                                selectedLabelColor = veloColors.emerald,
                                selectedLeadingIconColor = veloColors.emerald
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val chipItems = listOf(
                                    ServerFilterChip.ALL to strings.serversFilterAll,
                                    ServerFilterChip.FAVORITES to strings.serversFilterFavorites,
                                    ServerFilterChip.WIREGUARD to strings.serversFilterWireGuard,
                                    ServerFilterChip.OPENVPN to strings.serversFilterOpenVpn,
                                    ServerFilterChip.IKEV2 to strings.serversFilterIkev2
                                )
                                chipItems.forEach { (chip, label) ->
                                    FilterChip(
                                        selected = activeFilterChip == chip,
                                        onClick = { activeFilterChip = chip },
                                        colors = chipColors,
                                        leadingIcon = if (chip == ServerFilterChip.FAVORITES) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Filled.Star,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        } else null,
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("servers_filter_${chip.name}")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = onPingAll,
                                    enabled = !isPinging,
                                    border = BorderStroke(1.dp, veloColors.glassBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("ping_servers_button")
                                ) {
                                    if (isPinging) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = veloColors.emerald
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Speed,
                                            contentDescription = strings.pingAllAction,
                                            tint = veloColors.emerald,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = strings.pingAllAction,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = onSelectFastestServer,
                                    enabled = !isPinging && servers.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = veloColors.emeraldDim,
                                        contentColor = veloColors.emerald
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("select_fastest_server_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Bolt,
                                        contentDescription = strings.serversFastestButton,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = strings.serversFastestButton,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            FilterChip(
                                selected = sortByPing,
                                onClick = { sortByPing = !sortByPing },
                                colors = chipColors,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Speed,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = strings.serversSortPingLabel,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("servers_sort_ping_chip")
                            )
                        }
                    }

                    // 3. Filtered & sorted server list right at top
                    if (filteredServers.isEmpty()) {
                        item {
                            VeloGlassCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VpnLock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = if (servers.isEmpty() || (remoteVpnServers.isEmpty() && activeFilterChip != ServerFilterChip.ALL)) {
                                            strings.emptyWireGuardHint
                                        } else {
                                            strings.serversEmptyFilterHint
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredServers, key = { it.id }) { server ->
                            ServerProfileCard(
                                profile = server,
                                isFavorite = server.id.toString() in favoriteServerIds,
                                onSelect = { onSelectServer(server) },
                                onToggleFavorite = { onToggleFavoriteServer(server.id) },
                                onTestConnection = { onPingSingleServer(server) },
                                onEdit = { editingServer = server },
                                onDelete = { onDeleteServer(server.id) }
                            )
                        }
                    }

                    // 4. Default-collapsed Advanced / Add / Import / QR / IKEv2 / DNS Picker / Auto-Rotate
                    item {
                        VeloCollapsibleSectionHeader(
                            icon = Icons.Filled.Add,
                            title = strings.serversSectionAdvancedTitle,
                            summary = strings.serversSectionAdvancedSummary,
                            expanded = advancedExpanded,
                            onToggle = { advancedExpanded = !advancedExpanded },
                            testTag = "servers_section_advanced_header"
                        )
                    }

                    item {
                        AnimatedVisibility(
                            visible = advancedExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ServerQuickActionTile(
                                        icon = Icons.Filled.FileOpen,
                                        label = strings.serverActionImportShort,
                                        contentDescription = strings.importWireGuardButton,
                                        isPrimary = true,
                                        onClick = { confPickerLauncher.launch(arrayOf("*/*")) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("import_wireguard_button")
                                    )
                                    ServerQuickActionTile(
                                        icon = Icons.Filled.QrCodeScanner,
                                        label = strings.serverActionQrShort,
                                        contentDescription = strings.scanQrButton,
                                        onClick = { showQrSourceChooser = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("scan_qr_button")
                                    )
                                    ServerQuickActionTile(
                                        icon = Icons.Filled.VpnKey,
                                        label = strings.serverActionIkev2Short,
                                        contentDescription = strings.addIkev2Button,
                                        onClick = {
                                            addDialogInitialTab = 1
                                            showAddDialog = true
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("add_ikev2_button")
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                            as? android.content.ClipboardManager
                                        val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                                        if (clipText.isBlank()) {
                                            onShowMessage(strings.serversPasteClipboardEmpty)
                                        } else {
                                            val autoFileName = if (clipText.contains("remote ", ignoreCase = true) ||
                                                clipText.contains("<ca>", ignoreCase = true)
                                            ) {
                                                "clipboard.ovpn"
                                            } else {
                                                "clipboard.conf"
                                            }
                                            onImportVpnConfig(clipText, autoFileName, "", "") { outcome ->
                                                handleImportOutcome(outcome)
                                            }
                                        }
                                    },
                                    border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = veloColors.emeraldDim.copy(alpha = 0.45f),
                                        contentColor = veloColors.emerald
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("servers_paste_clipboard_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = strings.serversPasteClipboardButton,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.serversPasteClipboardButton,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (hasLocalDnsInList) {
                                    DnsQuickPickerCard(
                                        selectedProvider = selectedDnsProvider,
                                        customDnsIpv4 = customDnsIpv4,
                                        latencies = dnsLatencies,
                                        isPinging = isPingingDns,
                                        onSelectProvider = onSelectDnsProvider,
                                        onSaveCustomDnsIpv4 = onSaveCustomDnsIpv4,
                                        onPingAll = onPingAllDns
                                    )
                                }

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
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddVpnProfileDialog(
            initialTab = addDialogInitialTab,
            onDismiss = { showAddDialog = false },
            onImportConfig = { name, rawConf ->
                onImportVpnConfig(rawConf, name, "", "") { outcome ->
                    handleImportOutcome(outcome) { showAddDialog = false }
                }
            },
            onSaveIkev2 = { name, serverAddr, identity, authType, username, passwordOrPsk, caCertPem, onFormError ->
                onSaveIkev2Profile(
                    name,
                    serverAddr,
                    identity,
                    authType,
                    username,
                    passwordOrPsk,
                    caCertPem
                ) { res ->
                    res.fold(
                        onSuccess = {
                            showAddDialog = false
                            onShowMessage(strings.ikev2SaveSuccess)
                        },
                        onFailure = { err ->
                            onFormError(err.localizedMessage ?: err.message ?: "Invalid IKEv2 settings")
                        }
                    )
                }
            },
            onSaveProxy = { name, host, port, protocol, countryCode, onFormError ->
                onSaveProxyProfile(name, host, port, protocol, countryCode) { res ->
                    res.fold(
                        onSuccess = {
                            showAddDialog = false
                            onShowMessage(strings.serversProxySavedMessage)
                        },
                        onFailure = { err ->
                            onFormError(err.localizedMessage ?: strings.serversProxyInvalidMessage)
                        }
                    )
                }
            }
        )
    }

    if (showQrSourceChooser) {
        AlertDialog(
            onDismissRequest = { showQrSourceChooser = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.QrCodeScanner,
                    contentDescription = null,
                    tint = veloColors.emerald
                )
            },
            title = { Text(strings.scanQrDialogTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            showQrSourceChooser = false
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                showLiveQrScanner = true
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = veloColors.emerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("qr_camera_option_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = strings.scanQrCameraOption,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.scanQrCameraOption)
                    }

                    OutlinedButton(
                        onClick = {
                            showQrSourceChooser = false
                            qrGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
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
                            .testTag("qr_gallery_option_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = strings.scanQrGalleryOption,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.scanQrGalleryOption)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showQrSourceChooser = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }

    if (showLiveQrScanner) {
        QrCameraScannerDialog(
            hintText = strings.scanQrCameraHint,
            onDismiss = { showLiveQrScanner = false },
            onQrDetected = { rawText ->
                showLiveQrScanner = false
                onImportVpnConfig(rawText, "QR VPN Profile", "", "") { outcome ->
                    handleImportOutcome(outcome)
                }
            }
        )
    }

    pendingOvpnCredentialsPrompt?.let { (rawText, fileName) ->
        OpenVpnCredentialsDialog(
            title = strings.openVpnCredentialsTitle,
            subtitle = strings.openVpnCredentialsSubtitle,
            onDismiss = { pendingOvpnCredentialsPrompt = null },
            onConfirm = { username, password ->
                pendingOvpnCredentialsPrompt = null
                onImportVpnConfig(rawText, fileName, username, password) { outcome ->
                    handleImportOutcome(outcome)
                }
            }
        )
    }

    editingServer?.let { target ->
        EditServerProfileDialog(
            profile = target,
            onDismiss = { editingServer = null },
            onSave = { name, host, port ->
                editingServer = null
                onUpdateCustomServer(target.id, name, host, port)
            }
        )
    }
}

@Composable
private fun DnsQuickPickerCard(
    selectedProvider: DnsProvider,
    customDnsIpv4: String,
    latencies: Map<DnsProvider, Int>,
    isPinging: Boolean,
    onSelectProvider: (DnsProvider) -> Unit,
    onSaveCustomDnsIpv4: (String, (Boolean) -> Unit) -> Unit,
    onPingAll: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var customIpInput by remember(customDnsIpv4) { mutableStateOf(customDnsIpv4) }
    var customIpError by remember { mutableStateOf<String?>(null) }
    VeloGlassCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.dnsQuickPickerTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.dnsQuickPickerSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onPingAll,
                    enabled = !isPinging,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ping_all_dns_button")
                ) {
                    if (isPinging) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = strings.pingDnsButton,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = strings.pingDnsButton,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Compact 2-column DNS grid
            val dnsRows = remember { DnsProvider.entries.chunked(2) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dnsRows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { provider ->
                            val isSelected = provider == selectedProvider
                            val pingMs = latencies[provider]
                            val pingColor = when {
                                pingMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                pingMs < 60 -> veloColors.emerald
                                pingMs < 130 -> veloColors.amber
                                else -> veloColors.crimson
                            }
                            val providerLabel = when (provider) {
                                DnsProvider.DEFAULT -> strings.dnsDefaultLabel
                                DnsProvider.CUSTOM -> strings.dnsCustomLabel
                                else -> provider.label
                            }
                            val providerDetail = when (provider) {
                                DnsProvider.DEFAULT -> strings.dnsDefaultDesc
                                DnsProvider.CUSTOM -> customDnsIpv4.ifBlank { strings.dnsCustomDesc }
                                else -> provider.ipAddress
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) veloColors.emeraldDim else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) veloColors.emerald.copy(alpha = 0.6f) else veloColors.glassBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectProvider(provider) }
                                    .testTag("dns_quick_option_${provider.name}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = providerLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) veloColors.emerald else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = strings.activeTag,
                                                tint = veloColors.emerald,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = providerDetail,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (pingMs != null) {
                                            Text(
                                                text = "${pingMs}ms",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = pingColor,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            if (selectedProvider == DnsProvider.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    OutlinedTextField(
                        value = customIpInput,
                        onValueChange = {
                            customIpInput = it.trim()
                            customIpError = null
                        },
                        label = { Text(strings.dnsCustomInputLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text(strings.dnsCustomInputHint) },
                        singleLine = true,
                        isError = customIpError != null,
                        supportingText = customIpError?.let { err -> { Text(err) } },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_dns_ipv4_input")
                    )
                    Button(
                        onClick = {
                            val candidate = customIpInput.trim()
                            if (!com.example.vpn.CustomDnsRulesHelper.isValidIpv4(candidate)) {
                                customIpError = strings.dnsCustomInvalidError
                            } else {
                                customIpError = null
                                onSaveCustomDnsIpv4(candidate) { ok ->
                                    if (!ok) {
                                        customIpError = strings.dnsCustomInvalidError
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = veloColors.emerald,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .heightIn(min = 48.dp)
                            .testTag("custom_dns_ipv4_save_button")
                    ) {
                        Text(strings.dnsCustomSaveButton, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveDnsHeroCard(
    provider: DnsProvider,
    customDnsIpv4: String,
    latencyMs: Int?,
    isPinging: Boolean,
    onRetest: () -> Unit,
    onClearDnsCache: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val pingColor = when {
        latencyMs == null || latencyMs <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        latencyMs < 60 -> veloColors.emerald
        latencyMs < 130 -> veloColors.amber
        else -> veloColors.crimson
    }
    val providerLabel = when (provider) {
        DnsProvider.DEFAULT -> strings.dnsDefaultLabel
        DnsProvider.CUSTOM -> strings.dnsCustomLabel
        else -> provider.label
    }
    val providerIp = when (provider) {
        DnsProvider.DEFAULT -> strings.dnsDefaultDesc
        DnsProvider.CUSTOM -> provider.resolveEffectiveIp(customDnsIpv4)
        else -> provider.ipAddress
    }

    VeloGlassCard(
        elevated = true,
        borderColor = veloColors.emerald.copy(alpha = 0.4f),
        modifier = Modifier.testTag("servers_hero_dns_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Dns,
                    contentDescription = strings.serversHeroDnsTitle,
                    tint = veloColors.emerald,
                    modifier = Modifier.size(24.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.serversHeroDnsTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = providerLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = providerIp,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (latencyMs != null && latencyMs > 0) {
                            Text(
                                text = "${latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = pingColor,
                                maxLines = 1
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onRetest,
                    enabled = !isPinging,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("servers_hero_retest_button")
                ) {
                    if (isPinging) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = veloColors.emerald
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = strings.serversHeroRetestButton,
                            tint = veloColors.emerald,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.serversHeroRetestButton,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            OutlinedButton(
                onClick = onClearDnsCache,
                border = BorderStroke(1.dp, veloColors.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("servers_clear_dns_cache_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = strings.clearDnsCacheButton,
                    tint = veloColors.emerald,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = strings.clearDnsCacheButton,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ServerQuickActionTile(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    isLoading: Boolean = false,
    enabled: Boolean = true
) {
    val veloColors = VeloTheme.colors
    val containerColor = if (isPrimary) {
        veloColors.emeraldDim
    } else {
        veloColors.glassSurface
    }
    val borderColor = if (isPrimary) {
        veloColors.emerald.copy(alpha = 0.4f)
    } else {
        veloColors.glassBorder
    }
    val contentTint = if (isPrimary) {
        veloColors.emerald
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = contentTint
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = if (isPrimary) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MinimalSectionHeader(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SelectedServerTopBanner(
    profile: VpnServerProfile,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onTestConnection: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val pingColor = when {
        profile.latencyMs < 0 -> veloColors.crimson
        profile.latencyMs == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        profile.latencyMs < 60 -> veloColors.emerald
        profile.latencyMs < 130 -> veloColors.amber
        else -> veloColors.crimson
    }
    val pingText = when {
        profile.latencyMs < 0 -> strings.serversPingTimeout
        profile.latencyMs > 0 -> "${profile.latencyMs} ms"
        else -> "—"
    }

    VeloGlassCard(
        elevated = true,
        borderColor = veloColors.emerald.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("selected_server_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = strings.serversSelectedLabel,
                tint = veloColors.emerald,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${strings.serversSelectedLabel}: ${profile.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${profile.countryCode} • ${profile.protocol} • $pingText",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = pingColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = strings.serversStarFavoriteDesc,
                    tint = if (isFavorite) veloColors.amber else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onTestConnection,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Speed,
                    contentDescription = strings.serversMenuTest,
                    tint = veloColors.emerald,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ServerProfileCard(
    profile: VpnServerProfile,
    isFavorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTestConnection: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }

    val latencyColor = when {
        profile.latencyMs < 0 -> veloColors.crimson
        profile.latencyMs == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        profile.latencyMs < 60 -> veloColors.emerald
        profile.latencyMs < 130 -> veloColors.amber
        else -> veloColors.crimson
    }
    val latencyLabel = when {
        profile.latencyMs < 0 -> strings.serversPingTimeout
        profile.latencyMs > 0 -> "${profile.latencyMs} ms"
        else -> "—"
    }

    val protocolLabel = when {
        profile.isLocalDnsOnly -> strings.keepOriginalIpBadge
        profile.protocol == VpnProtocol.OPENVPN.name -> strings.openVpnBadge
        profile.protocol == VpnProtocol.IKEV2.name -> strings.ikev2Badge
        else -> strings.maskIpBadge
    }

    VeloGlassCard(
        elevated = profile.isSelected,
        borderColor = if (profile.isSelected) veloColors.emerald.copy(alpha = 0.55f) else veloColors.glassBorder,
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("server_card_${profile.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (profile.isSelected) veloColors.emeraldDim
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profile.countryCode.take(5),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (profile.isSelected) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = protocolLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (profile.isSelected) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "• $latencyLabel",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = latencyColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("server_star_${profile.id}")
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = strings.serversStarFavoriteDesc,
                    tint = if (isFavorite) veloColors.amber else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("server_menu_${profile.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = strings.serversMoreActionsDesc,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(strings.serversMenuTest) },
                        leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onTestConnection()
                        }
                    )
                    if (profile.isCustom) {
                        DropdownMenuItem(
                            text = { Text(strings.serversMenuEdit) },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings.serversMenuDelete, color = veloColors.crimson) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = veloColors.crimson
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditServerProfileDialog(
    profile: VpnServerProfile,
    onDismiss: () -> Unit,
    onSave: (name: String, host: String, port: Int) -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var host by remember(profile.id) { mutableStateOf(profile.host) }
    var portText by remember(profile.id) { mutableStateOf(profile.port.toString()) }
    val parsedPort = portText.trim().toIntOrNull()
    val valid = name.isNotBlank() && host.isNotBlank() && parsedPort != null && parsedPort in 1..65535

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.serversEditDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.serversEditNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(strings.serversEditHostLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(strings.serversEditPortLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (parsedPort != null) onSave(name.trim(), host.trim(), parsedPort) },
                enabled = valid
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

@Composable
private fun AddVpnProfileDialog(
    initialTab: Int,
    onDismiss: () -> Unit,
    onImportConfig: (name: String, rawConf: String) -> Unit,
    onSaveIkev2: (
        name: String,
        serverAddr: String,
        identity: String,
        authType: Ikev2AuthType,
        username: String,
        passwordOrPsk: String,
        caCertPem: String,
        onError: (String) -> Unit
    ) -> Unit,
    onSaveProxy: (
        name: String,
        host: String,
        port: Int,
        protocol: VpnProtocol,
        countryCode: String,
        onError: (String) -> Unit
    ) -> Unit = { _, _, _, _, _, _ -> }
) {
    val strings = LocalAppStrings.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

    var name by remember { mutableStateOf("") }
    var rawConf by remember { mutableStateOf("") }
    var pasteError by remember { mutableStateOf<String?>(null) }

    var ikev2Name by remember { mutableStateOf("") }
    var ikev2Server by remember { mutableStateOf("") }
    var ikev2Identity by remember { mutableStateOf("") }
    var ikev2AuthType by remember { mutableStateOf(Ikev2AuthType.USERNAME_PASSWORD) }
    var ikev2User by remember { mutableStateOf("") }
    var ikev2Secret by remember { mutableStateOf("") }
    var ikev2SecretVisible by remember { mutableStateOf(false) }
    var ikev2CaCert by remember { mutableStateOf("") }
    var ikev2Error by remember { mutableStateOf<String?>(null) }

    var proxyName by remember { mutableStateOf("") }
    var proxyHost by remember { mutableStateOf("") }
    var proxyPortText by remember { mutableStateOf("1080") }
    var proxyCountry by remember { mutableStateOf("SG") }
    var proxyProtocol by remember { mutableStateOf(VpnProtocol.SOCKS5_PROXY) }
    var proxyError by remember { mutableStateOf<String?>(null) }

    val supportsIkev2 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.pasteWireGuardTitle) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text(strings.pasteConfigTab, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tab_paste_vpn_config")
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text(strings.ikev2ConfigTab, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tab_ikev2_config")
                    )
                    FilterChip(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        label = { Text(strings.serversAddProxyTab, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tab_proxy_config")
                    )
                }

                if (selectedTab == 0) {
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
                        onValueChange = { rawConf = it; pasteError = null },
                        label = { Text(".conf / .ovpn") },
                        placeholder = { Text(strings.pasteWireGuardHint) },
                        minLines = 6,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wg_raw_conf_input")
                    )
                    pasteError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else if (selectedTab == 1) {
                    if (!supportsIkev2) {
                        Text(
                            text = strings.ikev2RequiresAndroid11,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    OutlinedTextField(
                        value = ikev2Name,
                        onValueChange = { ikev2Name = it },
                        label = { Text(strings.pasteWireGuardNameLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ikev2_name_input")
                    )
                    OutlinedTextField(
                        value = ikev2Server,
                        onValueChange = { ikev2Server = it; ikev2Error = null },
                        label = { Text(strings.ikev2ServerAddrLabel) },
                        placeholder = { Text("vpn.example.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ikev2_server_input")
                    )
                    OutlinedTextField(
                        value = ikev2Identity,
                        onValueChange = { ikev2Identity = it },
                        label = { Text(strings.ikev2IdentityLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ikev2_identity_input")
                    )

                    Text(
                        text = strings.ikev2AuthTypeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = ikev2AuthType == Ikev2AuthType.USERNAME_PASSWORD,
                            onClick = { ikev2AuthType = Ikev2AuthType.USERNAME_PASSWORD; ikev2Error = null },
                            label = { Text(strings.ikev2AuthEapLabel, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = ikev2AuthType == Ikev2AuthType.PSK,
                            onClick = { ikev2AuthType = Ikev2AuthType.PSK; ikev2Error = null },
                            label = { Text(strings.ikev2AuthPskLabel, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (ikev2AuthType == Ikev2AuthType.USERNAME_PASSWORD) {
                        OutlinedTextField(
                            value = ikev2User,
                            onValueChange = { ikev2User = it; ikev2Error = null },
                            label = { Text(strings.usernameLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ikev2_username_input")
                        )
                    }

                    OutlinedTextField(
                        value = ikev2Secret,
                        onValueChange = { ikev2Secret = it; ikev2Error = null },
                        label = {
                            Text(
                                if (ikev2AuthType == Ikev2AuthType.USERNAME_PASSWORD) strings.passwordLabel
                                else strings.pskLabel
                            )
                        },
                        singleLine = true,
                        visualTransformation = if (ikev2SecretVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { ikev2SecretVisible = !ikev2SecretVisible }) {
                                Icon(
                                    imageVector = if (ikev2SecretVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ikev2_secret_input")
                    )

                    if (ikev2AuthType == Ikev2AuthType.USERNAME_PASSWORD) {
                        OutlinedTextField(
                            value = ikev2CaCert,
                            onValueChange = { ikev2CaCert = it; ikev2Error = null },
                            label = { Text(strings.ikev2CaCertLabel) },
                            placeholder = { Text("-----BEGIN CERTIFICATE-----") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ikev2_ca_input")
                        )
                    }

                    Text(
                        text = strings.ikev2LimitationsNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ikev2Error?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else if (selectedTab == 2) {
                    OutlinedTextField(
                        value = proxyName,
                        onValueChange = { proxyName = it },
                        label = { Text(strings.serversProxyNameLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("proxy_name_input")
                    )
                    OutlinedTextField(
                        value = proxyHost,
                        onValueChange = { proxyHost = it; proxyError = null },
                        label = { Text(strings.serversProxyHostLabel) },
                        placeholder = { Text("proxy.example.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("proxy_host_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = proxyPortText,
                            onValueChange = { proxyPortText = it.filter { ch -> ch.isDigit() }.take(5); proxyError = null },
                            label = { Text(strings.serversProxyPortLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("proxy_port_input")
                        )
                        OutlinedTextField(
                            value = proxyCountry,
                            onValueChange = { proxyCountry = it.uppercase().take(2) },
                            label = { Text("CC") },
                            singleLine = true,
                            modifier = Modifier
                                .width(84.dp)
                                .testTag("proxy_country_input")
                        )
                    }
                    Text(
                        text = strings.serversProxyTypeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = proxyProtocol == VpnProtocol.SOCKS5_PROXY,
                            onClick = { proxyProtocol = VpnProtocol.SOCKS5_PROXY },
                            label = { Text("SOCKS5", maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("proxy_type_socks5")
                        )
                        FilterChip(
                            selected = proxyProtocol == VpnProtocol.HTTP_PROXY,
                            onClick = { proxyProtocol = VpnProtocol.HTTP_PROXY },
                            label = { Text("HTTP", maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("proxy_type_http")
                        )
                    }
                    proxyError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (selectedTab) {
                        0 -> {
                            if (rawConf.isBlank()) {
                                pasteError = strings.importWireGuardError
                            } else {
                                onImportConfig(name.ifBlank { "VPN Profile" }, rawConf)
                            }
                        }
                        1 -> {
                            onSaveIkev2(
                                ikev2Name.ifBlank { "IKEv2 ${ikev2Server.trim()}" },
                                ikev2Server,
                                ikev2Identity,
                                ikev2AuthType,
                                ikev2User,
                                ikev2Secret,
                                ikev2CaCert
                            ) { err ->
                                ikev2Error = err
                            }
                        }
                        else -> {
                            val parsedPort = proxyPortText.toIntOrNull() ?: -1
                            if (proxyHost.trim().isEmpty() || parsedPort !in 1..65535) {
                                proxyError = strings.serversProxyInvalidMessage
                            } else {
                                onSaveProxy(
                                    proxyName,
                                    proxyHost,
                                    parsedPort,
                                    proxyProtocol,
                                    proxyCountry
                                ) { err ->
                                    proxyError = err
                                }
                            }
                        }
                    }
                },
                enabled = selectedTab != 1 || supportsIkev2,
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

@Composable
fun OpenVpnCredentialsDialog(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onConfirm: (username: String, password: String) -> Unit
) {
    val strings = LocalAppStrings.current
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(strings.usernameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ovpn_username_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(strings.passwordLabel) },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ovpn_password_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(username.trim(), password) },
                enabled = username.isNotBlank() && password.isNotBlank(),
                modifier = Modifier.testTag("ovpn_credentials_confirm")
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
    var result = "VPNProfile"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex >= 0 && cursor.moveToFirst()) {
            result = cursor.getString(nameIndex) ?: result
        }
    }
    return result
}
