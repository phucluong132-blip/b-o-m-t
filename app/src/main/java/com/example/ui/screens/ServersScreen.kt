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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
fun ServersAndAppsHub(
    serversContent: @Composable () -> Unit,
    appsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    var selectedSegment by remember { mutableIntStateOf(0) }

    BackHandler(enabled = selectedSegment == 1) {
        selectedSegment = 0
    }

    Column(modifier = modifier.fillMaxSize()) {
        val segmentChipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = veloColors.emeraldDim,
            selectedLabelColor = veloColors.emerald,
            selectedLeadingIconColor = veloColors.emerald
        )
        Surface(
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = selectedSegment == 0,
                    onClick = { selectedSegment = 0 },
                    colors = segmentChipColors,
                    label = {
                        Text(
                            text = strings.serversTabServersSegment,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Dns,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("segment_servers")
                )
                FilterChip(
                    selected = selectedSegment == 1,
                    onClick = { selectedSegment = 1 },
                    colors = segmentChipColors,
                    label = {
                        Text(
                            text = strings.serversTabAppsSegment,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("segment_split_apps")
                )
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (selectedSegment == 0) {
                serversContent()
            } else {
                appsContent()
            }
        }
    }
}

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

    val localDnsServers = remember(servers) { servers.filter { it.isLocalDnsOnly } }
    val remoteVpnServers = remember(servers) { servers.filter { !it.isLocalDnsOnly } }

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

                    // Header + quick Ping button (prioritizes server list & latency)
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(modifier = Modifier.width(1.dp))
                            OutlinedButton(
                                onClick = onPingAll,
                                enabled = !isPinging,
                                border = BorderStroke(1.dp, veloColors.glassBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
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
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.pingAllAction,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Collapsible Add / Import / QR / IKEv2 / Auto-IP Rotation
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

                    // Section 1: Local DNS Shield (Keeps Original IP) + Quick DNS Picker & Ping
                    if (localDnsServers.isNotEmpty()) {
                        item {
                            MinimalSectionHeader(
                                icon = Icons.Filled.Shield,
                                title = strings.localDnsSectionTitle,
                                description = strings.localDnsSectionDesc
                            )
                        }

                        items(localDnsServers, key = { it.id }) { server ->
                            ServerProfileCard(
                                profile = server,
                                onSelect = { onSelectServer(server) },
                                onDelete = { onDeleteServer(server.id) }
                            )
                        }

                        item {
                            DnsQuickPickerCard(
                                selectedProvider = selectedDnsProvider,
                                latencies = dnsLatencies,
                                isPinging = isPingingDns,
                                onSelectProvider = onSelectDnsProvider,
                                onPingAll = onPingAllDns
                            )
                        }
                    }

                    // Section 2: Remote VPN Profiles (WireGuard / OpenVPN / IKEv2)
                    item {
                        MinimalSectionHeader(
                            icon = Icons.Filled.VpnLock,
                            title = strings.remoteVpnSectionTitle,
                            description = strings.remoteVpnSectionDesc,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    if (remoteVpnServers.isEmpty()) {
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
                                        modifier = Modifier.size(30.dp)
                                    )
                                    Text(
                                        text = strings.emptyWireGuardHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    OutlinedButton(
                                        onClick = { confPickerLauncher.launch(arrayOf("*/*")) },
                                        border = BorderStroke(1.dp, veloColors.glassBorder),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.FileOpen,
                                            contentDescription = strings.importWireGuardButton,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(strings.importWireGuardButton)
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
}

@Composable
private fun DnsQuickPickerCard(
    selectedProvider: DnsProvider,
    latencies: Map<DnsProvider, Int>,
    isPinging: Boolean,
    onSelectProvider: (DnsProvider) -> Unit,
    onPingAll: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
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

            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                DnsProvider.entries.forEachIndexed { index, provider ->
                    if (index > 0) {
                        HorizontalDivider(color = veloColors.subtleDivider)
                    }
                    val isSelected = provider == selectedProvider
                    val pingMs = latencies[provider]
                    val pingColor = when {
                        pingMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        pingMs < 60 -> veloColors.emerald
                        pingMs < 130 -> veloColors.amber
                        else -> veloColors.crimson
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) veloColors.emeraldDim
                                else Color.Transparent
                            )
                            .clickable { onSelectProvider(provider) }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("dns_quick_option_${provider.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val providerLabel = if (provider == DnsProvider.DEFAULT) {
                                strings.dnsDefaultLabel
                            } else {
                                provider.label
                            }
                            val providerDetail = if (provider == DnsProvider.DEFAULT) {
                                strings.dnsDefaultDesc
                            } else {
                                provider.ipAddress
                            }
                            Text(
                                text = providerLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isSelected) veloColors.emerald else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = providerDetail,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (pingMs != null) {
                            Text(
                                text = "$pingMs ms",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = pingColor,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = strings.activeTag,
                                tint = veloColors.emerald,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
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
private fun ServerProfileCard(
    profile: VpnServerProfile,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val latencyColor = when {
        profile.latencyMs <= 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        profile.latencyMs < 60 -> veloColors.emerald
        profile.latencyMs < 130 -> veloColors.amber
        else -> veloColors.crimson
    }

    val badgeLabel = when {
        profile.isLocalDnsOnly -> strings.keepOriginalIpBadge
        profile.protocol == VpnProtocol.OPENVPN.name -> strings.openVpnBadge
        profile.protocol == VpnProtocol.IKEV2.name -> strings.ikev2Badge
        else -> strings.maskIpBadge
    }
    val badgeTextColor = if (profile.isSelected) {
        veloColors.emerald
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeBg = if (profile.isSelected) {
        veloColors.emeraldDim
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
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
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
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

            Spacer(modifier = Modifier.width(12.dp))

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
                        color = badgeBg
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeTextColor,
                            maxLines = 1,
                            softWrap = false,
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
                    val detailLine = when {
                        profile.isLocalDnsOnly || profile.rawConfig.isBlank() ->
                            "DNS ${profile.dnsServer}"
                        else ->
                            "${profile.host}:${profile.port}"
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

            Spacer(modifier = Modifier.width(6.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (profile.latencyMs > 0) {
                    Text(
                        text = "${profile.latencyMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = latencyColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (profile.isCustom) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = strings.deleteServer,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (profile.isSelected) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = strings.activeTag,
                            tint = veloColors.emerald,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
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
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text(strings.pasteConfigTab, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_paste_vpn_config")
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text(strings.ikev2ConfigTab, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_ikev2_config")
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
                } else {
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
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedTab == 0) {
                        if (rawConf.isBlank()) {
                            pasteError = strings.importWireGuardError
                        } else {
                            onImportConfig(name.ifBlank { "VPN Profile" }, rawConf)
                        }
                    } else {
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
                },
                enabled = selectedTab == 0 || supportsIkev2,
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
