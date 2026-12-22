package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.VpnProtocol
import com.example.game.GameBoosterShortcutHelper
import com.example.system.OemBatteryHelper
import com.example.ui.components.OemBatteryGuideDialog
import com.example.ui.components.QuickStartOnboardingDialog
import com.example.ui.components.RollbackVersionDialog
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.GameBoosterScreen
import com.example.ui.screens.OpenVpnCredentialsDialog
import com.example.ui.screens.SecurityAuditSettingsScreen
import com.example.ui.screens.ServersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShieldScreen
import com.example.ui.strings.LocalAppStrings
import com.example.ui.strings.stringsFor
import com.example.ui.theme.AegisGuardTheme
import com.example.ui.theme.VeloTheme
import com.example.ui.theme.isVeloDarkTheme
import com.example.ui.viewmodel.AegisViewModel
import com.example.update.AppUpdateStatus
import com.example.vpn.VpnConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val ROUTE_SHIELD = "shield"
private const val ROUTE_GAME_BOOSTER = "game_booster"
private const val ROUTE_SERVERS = "servers"
private const val ROUTE_APPS = "apps"
private const val ROUTE_SECURITY = "security"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_ABOUT = "about"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    private val viewModel: AegisViewModel by viewModels()
    private val pendingShortcutGamePackage = MutableStateFlow<String?>(null)
    private val pendingOpenAboutTab = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureShortcutIntent(intent)
        enableEdgeToEdge()
        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val darkTheme = isVeloDarkTheme(prefs.themeMode)
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
                onDispose {}
            }
            AegisGuardTheme(themeMode = prefs.themeMode) {
                AegisRootApp(
                    viewModel = viewModel,
                    pendingShortcutPackageFlow = pendingShortcutGamePackage,
                    onConsumeShortcutPackage = { pendingShortcutGamePackage.value = null },
                    pendingOpenAboutFlow = pendingOpenAboutTab,
                    onConsumeOpenAbout = { pendingOpenAboutTab.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShortcutIntent(intent)
    }

    private fun captureShortcutIntent(intent: Intent?) {
        if (intent?.action == GameBoosterShortcutHelper.ACTION_LAUNCH_GAME_SHORTCUT) {
            val pkg = intent.getStringExtra(GameBoosterShortcutHelper.EXTRA_SHORTCUT_GAME_PACKAGE)
                ?.trim()
                .orEmpty()
            if (pkg.isNotEmpty()) {
                pendingShortcutGamePackage.value = pkg
            }
        }
        if (intent?.getBooleanExtra(com.example.update.UpdateCheckWorker.EXTRA_OPEN_ABOUT, false) == true) {
            pendingOpenAboutTab.value = true
            intent.removeExtra(com.example.update.UpdateCheckWorker.EXTRA_OPEN_ABOUT)
        }
    }
}

@Composable
fun AegisRootApp(
    viewModel: AegisViewModel,
    pendingShortcutPackageFlow: StateFlow<String?>? = null,
    onConsumeShortcutPackage: () -> Unit = {},
    pendingOpenAboutFlow: StateFlow<Boolean>? = null,
    onConsumeOpenAbout: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDisclosureDialog by remember { mutableStateOf(false) }
    var showOemBatteryGuideDialog by remember { mutableStateOf(false) }

    val vpnState by viewModel.vpnState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val shouldShowOnboarding by viewModel.shouldShowOnboarding.collectAsStateWithLifecycle()
    val servers by viewModel.serverProfiles.collectAsStateWithLifecycle()
    val isIgnoringBatteryOptimizations by viewModel.isIgnoringBatteryOptimizations.collectAsStateWithLifecycle()
    val selectedGameApp by viewModel.selectedGameApp.collectAsStateWithLifecycle()
    val nextRotationServer by viewModel.nextRotationServer.collectAsStateWithLifecycle()
    val appUpdateStatus by viewModel.appUpdateStatus.collectAsStateWithLifecycle()
    val rollbackStatus by viewModel.rollbackStatus.collectAsStateWithLifecycle()
    val pendingIkev2ConsentIntent by viewModel.pendingIkev2ConsentIntent.collectAsStateWithLifecycle()
    val pendingOpenVpnAuthProfile by viewModel.pendingOpenVpnAuthProfile.collectAsStateWithLifecycle()
    val pendingLaunchGamePackage by viewModel.pendingLaunchGamePackage.collectAsStateWithLifecycle()
    val fallbackShortcutFlow = remember { MutableStateFlow<String?>(null) }
    val pendingShortcutPackage by (pendingShortcutPackageFlow ?: fallbackShortcutFlow).collectAsStateWithLifecycle()
    val fallbackOpenAboutFlow = remember { MutableStateFlow(false) }
    val pendingOpenAbout by (pendingOpenAboutFlow ?: fallbackOpenAboutFlow).collectAsStateWithLifecycle()
    var pendingGameBoostItem by remember { mutableStateOf<com.example.data.repository.InstalledAppItem?>(null) }
    var pendingNetworkFirewallToggle by remember { mutableStateOf(false) }
    var pendingExportRulePackJson by remember { mutableStateOf<String?>(null) }
    var pendingExportBackupJson by remember { mutableStateOf<String?>(null) }
    var showWhatsNewDialog by remember { mutableStateOf(false) }
    var diagnosticsTick by remember { mutableStateOf(0) }
    var wifiAuditTick by remember { mutableStateOf(0) }
    var showSplash by rememberSaveable { mutableStateOf(true) }
    var isAppLocked by remember { mutableStateOf(false) }
    var wentToBackground by remember { mutableStateOf(false) }
    var isPromptShowing by remember { mutableStateOf(false) }
    var lastPromptDismissElapsedMs by remember { mutableStateOf(0L) }
    var pendingPinResetAuth by remember { mutableStateOf(false) }
    var didInitialAppLockCheck by remember { mutableStateOf(false) }
    val wireGuardPoolCount = remember(servers) {
        servers.count { !it.isLocalDnsOnly && it.rawConfig.isNotBlank() }
    }
    val selectedServer = remember(servers) {
        servers.firstOrNull { it.isSelected } ?: servers.firstOrNull()
    }

    val keepScreenOnActive = !preferences.gameTurboCompatMode &&
        (vpnState.isGameBoosterActive || vpnState.isGameNetworkFirewallActive) &&
        vpnState.boostedGamePackage.isNotBlank() &&
        preferences.perGameProfiles[vpnState.boostedGamePackage]?.keepScreenOn == true
    DisposableEffect(keepScreenOnActive) {
        val hostWindow = context.findHostActivity()?.window
        if (keepScreenOnActive) {
            hostWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            hostWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            hostWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val appLockAvailability = remember(diagnosticsTick, preferences.appLockEnabled) {
        com.example.system.AppLockHelper.checkAvailability(context)
    }

    val strings = stringsFor(preferences.language)
    val veloColors = VeloTheme.colors

    val canEnforceAppLock: () -> Boolean = {
        preferences.appLockEnabled && (
            com.example.system.AppLockHelper.checkAvailability(context) == com.example.system.AppLockAvailability.READY ||
                preferences.appLockPinHash.isNotBlank()
            )
    }

    val deviceCredentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isPromptShowing = false
        lastPromptDismissElapsedMs = SystemClock.elapsedRealtime()
        if (result.resultCode == Activity.RESULT_OK) {
            if (pendingPinResetAuth) {
                pendingPinResetAuth = false
                viewModel.setAppLockPinHash("")
            }
            isAppLocked = false
        } else {
            pendingPinResetAuth = false
        }
    }

    val triggerAppLockPrompt: () -> Unit = {
        val hostActivity = context.findHostActivity()
        if (hostActivity == null ||
            com.example.system.AppLockHelper.checkAvailability(context) != com.example.system.AppLockAvailability.READY
        ) {
            if (preferences.appLockPinHash.isBlank()) {
                isAppLocked = false
            }
        } else if (!isPromptShowing) {
            isPromptShowing = true
            com.example.system.AppLockHelper.promptAuthenticate(
                activity = hostActivity,
                title = strings.appLockPromptTitle,
                subtitle = strings.appLockPromptSubtitle,
                cancelText = strings.cancelAction,
                onSuccess = {
                    isPromptShowing = false
                    lastPromptDismissElapsedMs = SystemClock.elapsedRealtime()
                    if (pendingPinResetAuth) {
                        pendingPinResetAuth = false
                        viewModel.setAppLockPinHash("")
                    }
                    isAppLocked = false
                },
                onFallbackRequired = {
                    val fallbackIntent = com.example.system.AppLockHelper.buildDeviceCredentialFallbackIntent(
                        context = hostActivity,
                        title = strings.appLockPromptTitle,
                        subtitle = strings.appLockPromptSubtitle
                    )
                    if (fallbackIntent != null && runCatching { deviceCredentialLauncher.launch(fallbackIntent) }.isSuccess) {
                        // keep isPromptShowing = true until result returns
                    } else {
                        isPromptShowing = false
                        lastPromptDismissElapsedMs = SystemClock.elapsedRealtime()
                        pendingPinResetAuth = false
                        if (preferences.appLockPinHash.isBlank()) {
                            isAppLocked = false
                        }
                    }
                },
                onCancelledOrError = {
                    isPromptShowing = false
                    lastPromptDismissElapsedMs = SystemClock.elapsedRealtime()
                    pendingPinResetAuth = false
                }
            )
        }
    }

    LaunchedEffect(preferences.appLockEnabled, preferences.appLockPinHash, showSplash) {
        if (showSplash) return@LaunchedEffect
        if (!didInitialAppLockCheck) {
            didInitialAppLockCheck = true
            if (canEnforceAppLock()) {
                isAppLocked = true
                if (com.example.system.AppLockHelper.checkAvailability(context) == com.example.system.AppLockAvailability.READY) {
                    triggerAppLockPrompt()
                }
            }
        } else if (!preferences.appLockEnabled) {
            isAppLocked = false
            pendingPinResetAuth = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, preferences.appLockEnabled, preferences.appLockPinHash) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.setAppForeground(true)
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.setAppForeground(false)
                    val changingConfig = context.findHostActivity()?.isChangingConfigurations == true
                    val withinPromptGrace = (SystemClock.elapsedRealtime() - lastPromptDismissElapsedMs) < 1200L
                    if (!changingConfig && !isPromptShowing && !withinPromptGrace && canEnforceAppLock()) {
                        wentToBackground = true
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshBatteryOptimizationStatus()
                    viewModel.syncGameBoosterPermissionsOnResume()
                    diagnosticsTick++
                    wifiAuditTick++
                    val withinPromptGrace = (SystemClock.elapsedRealtime() - lastPromptDismissElapsedMs) < 1200L
                    if (wentToBackground) {
                        wentToBackground = false
                        if (!withinPromptGrace && !isPromptShowing && canEnforceAppLock() && !isAppLocked) {
                            isAppLocked = true
                            if (!showSplash &&
                                com.example.system.AppLockHelper.checkAvailability(context) == com.example.system.AppLockAvailability.READY
                            ) {
                                triggerAppLockPrompt()
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val batteryOptLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshBatteryOptimizationStatus()
    }

    val requestIgnoreBatteryOptimization: () -> Unit = {
        launchBatteryOptimizationSettings(
            context = context,
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
            launcher = batteryOptLauncher
        )
    }

    val exportRulePackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val json = pendingExportRulePackJson
        pendingExportRulePackJson = null
        if (uri == null || json.isNullOrBlank()) return@rememberLauncherForActivityResult
        val written = runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.write(json)
            }
            true
        }.getOrDefault(false)
        if (written) {
            scope.launch { snackbarHostState.showSnackbar(strings.exportRulesSuccessMessage) }
        }
    }

    val importRulePackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()
        if (raw.isBlank()) {
            scope.launch { snackbarHostState.showSnackbar(strings.importRulesErrorMessage) }
            return@rememberLauncherForActivityResult
        }
        viewModel.importRulePackJson(raw) { res ->
            res.fold(
                onSuccess = { count ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            String.format(strings.importRulesSuccessFormat, count)
                        )
                    }
                },
                onFailure = {
                    scope.launch { snackbarHostState.showSnackbar(strings.importRulesErrorMessage) }
                }
            )
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val json = pendingExportBackupJson
        pendingExportBackupJson = null
        if (uri == null || json.isNullOrBlank()) return@rememberLauncherForActivityResult
        val written = runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.write(json)
            }
            true
        }.getOrDefault(false)
        if (written) {
            scope.launch { snackbarHostState.showSnackbar(strings.backupExportSuccess) }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()
        if (raw.isBlank()) {
            scope.launch { snackbarHostState.showSnackbar(strings.backupImportError) }
            return@rememberLauncherForActivityResult
        }
        viewModel.importFullBackupJson(raw) { res ->
            res.fold(
                onSuccess = {
                    scope.launch { snackbarHostState.showSnackbar(strings.backupImportSuccess) }
                },
                onFailure = {
                    scope.launch { snackbarHostState.showSnackbar(strings.backupImportError) }
                }
            )
        }
    }

    val diagnosticsSnapshot = remember(
        diagnosticsTick,
        vpnState.connectionState,
        preferences.killSwitchAlertEnabled,
        preferences.ipv6LeakProtection,
        isIgnoringBatteryOptimizations
    ) {
        com.example.system.SystemDiagnosticsHelper.collect(
            context = context,
            isVpnConnected = vpnState.connectionState == VpnConnectionState.CONNECTED,
            killSwitchAlertEnabled = preferences.killSwitchAlertEnabled,
            ipv6ProtectionEnabled = preferences.ipv6LeakProtection,
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations
        )
    }

    val wifiSecuritySnapshot = remember(wifiAuditTick, vpnState.connectionState) {
        com.example.system.WifiSecurityAuditHelper.inspect(
            context = context,
            isVpnActive = vpnState.connectionState == VpnConnectionState.CONNECTED
        )
    }

    LaunchedEffect(preferences.hasCompletedOnboarding, preferences.lastSeenWhatsNewVersion) {
        if (preferences.hasCompletedOnboarding &&
            preferences.lastSeenWhatsNewVersion != com.example.BuildConfig.VERSION_NAME
        ) {
            showWhatsNewDialog = true
        }
    }

    LaunchedEffect(pendingLaunchGamePackage) {
        val gamePkg = pendingLaunchGamePackage ?: return@LaunchedEffect
        viewModel.consumePendingLaunchGame()
        if (!launchGamePackage(context, gamePkg)) {
            snackbarHostState.showSnackbar(strings.gameLaunchFailedMessage)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val pendingGame = pendingGameBoostItem
        val pendingNetFirewall = pendingNetworkFirewallToggle
        pendingGameBoostItem = null
        pendingNetworkFirewallToggle = false
        when {
            pendingGame != null -> viewModel.activateGameNetworkBoost(pendingGame, activity = context.findHostActivity())
            pendingNetFirewall -> viewModel.setGameNetworkFirewallEnabled(true, selectedGameApp)
            else -> viewModel.startVpnService()
        }
    }

    val startVpnAfterPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                val pendingGame = pendingGameBoostItem
                val pendingNetFirewall = pendingNetworkFirewallToggle
                pendingGameBoostItem = null
                pendingNetworkFirewallToggle = false
                when {
                    pendingGame != null -> viewModel.activateGameNetworkBoost(pendingGame, activity = context.findHostActivity())
                    pendingNetFirewall -> viewModel.setGameNetworkFirewallEnabled(true, selectedGameApp)
                    else -> viewModel.startVpnService()
                }
            } else {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            val pendingGame = pendingGameBoostItem
            val pendingNetFirewall = pendingNetworkFirewallToggle
            pendingGameBoostItem = null
            pendingNetworkFirewallToggle = false
            when {
                pendingGame != null -> viewModel.activateGameNetworkBoost(pendingGame, activity = context.findHostActivity())
                pendingNetFirewall -> viewModel.setGameNetworkFirewallEnabled(true, selectedGameApp)
                else -> viewModel.startVpnService()
            }
        }
    }

    val ikev2ConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val granted = result.resultCode == Activity.RESULT_OK
        viewModel.onIkev2ConsentResult(granted)
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar(strings.vpnPermissionDenied)
            }
        }
    }

    LaunchedEffect(pendingIkev2ConsentIntent) {
        val consentIntent = pendingIkev2ConsentIntent ?: return@LaunchedEffect
        runCatching {
            ikev2ConsentLauncher.launch(consentIntent)
        }.onFailure {
            viewModel.onIkev2ConsentResult(false)
            snackbarHostState.showSnackbar(strings.vpnPermissionDenied)
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnAfterPermission()
        } else {
            pendingGameBoostItem = null
            pendingNetworkFirewallToggle = false
            scope.launch {
                snackbarHostState.showSnackbar(strings.vpnPermissionDenied)
            }
        }
    }

    val launchSystemPermissionChain: () -> Unit = {
        val isIkev2Selected = pendingGameBoostItem == null &&
            !pendingNetworkFirewallToggle &&
            selectedServer?.protocol == VpnProtocol.IKEV2.name
        if (isIkev2Selected) {
            startVpnAfterPermission()
        } else {
            val prepareIntent = if (pendingNetworkFirewallToggle || pendingGameBoostItem != null) {
                runCatching { VpnService.prepare(context) }.getOrNull()
            } else {
                runCatching {
                    com.wireguard.android.backend.GoBackend.VpnService.prepare(context)
                }.getOrNull() ?: runCatching { VpnService.prepare(context) }.getOrNull()
            }
            if (prepareIntent != null) {
                runCatching { vpnPermissionLauncher.launch(prepareIntent) }
            } else {
                startVpnAfterPermission()
            }
        }
    }

    val requestToggleVpn: () -> Unit = {
        if (vpnState.connectionState == VpnConnectionState.CONNECTED ||
            vpnState.connectionState == VpnConnectionState.CONNECTING
        ) {
            viewModel.stopVpnService()
        } else {
            val isIkev2Selected = selectedServer?.protocol == VpnProtocol.IKEV2.name
            val needsVpnPrepare = !isIkev2Selected && (runCatching {
                com.wireguard.android.backend.GoBackend.VpnService.prepare(context)
            }.getOrNull() ?: runCatching { VpnService.prepare(context) }.getOrNull()) != null
            val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED

            if (!preferences.hasAcceptedDisclosure || needsVpnPrepare || needsNotifPermission) {
                showDisclosureDialog = true
            } else {
                launchSystemPermissionChain()
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shieldToggleFeedback.collect { feedback ->
            when (feedback) {
                com.example.ui.viewmodel.ShieldToggleFeedback.AutoStartShieldNeeded -> {
                    val isIkev2Selected = selectedServer?.protocol == VpnProtocol.IKEV2.name
                    val prepareIntent = if (isIkev2Selected) {
                        null
                    } else {
                        runCatching {
                            com.wireguard.android.backend.GoBackend.VpnService.prepare(context)
                        }.getOrNull() ?: runCatching { VpnService.prepare(context) }.getOrNull()
                    }
                    val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    when {
                        !preferences.hasAcceptedDisclosure -> showDisclosureDialog = true
                        prepareIntent != null -> runCatching { vpnPermissionLauncher.launch(prepareIntent) }
                        needsNotif -> launchSystemPermissionChain()
                        else -> viewModel.startVpnService()
                    }
                }
                com.example.ui.viewmodel.ShieldToggleFeedback.GameBoosterConflict -> {
                    val isVi = preferences.language == com.example.data.preferences.AppLanguage.VI
                    val msg = if (isVi) {
                        "Đã lưu quy tắc chặn. Game Booster đang giữ VPN — nhấn để chuyển sang Lá chắn."
                    } else {
                        "Block rule saved. Game Booster holds VPN — tap to switch to Shield."
                    }
                    val actionLabel = if (isVi) "Bật Lá chắn" else "Start Shield"
                    val res = snackbarHostState.showSnackbar(
                        message = msg,
                        actionLabel = actionLabel
                    )
                    if (res == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                        requestToggleVpn()
                    }
                }
            }
        }
    }

    val requestRotateIpNow: () -> Unit = {
        val nextIsIkev2 = nextRotationServer?.protocol == VpnProtocol.IKEV2.name
        val needsVpnPrepare = !nextIsIkev2 && (runCatching {
            com.wireguard.android.backend.GoBackend.VpnService.prepare(context)
        }.getOrNull() ?: runCatching { VpnService.prepare(context) }.getOrNull()) != null
        val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED

        if (!preferences.hasAcceptedDisclosure || needsVpnPrepare || needsNotifPermission) {
            nextRotationServer?.let { viewModel.selectServer(it) }
            showDisclosureDialog = true
        } else {
            viewModel.rotateIpNow()
        }
    }

    val requestBoostAndPlayGameWithActivity: (com.example.data.repository.InstalledAppItem, Activity?) -> Unit = { game, hostActivity ->
        val needsVpnPrepare = runCatching { VpnService.prepare(context) }.getOrNull() != null
        val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED

        if (!preferences.hasAcceptedDisclosure || needsVpnPrepare || needsNotifPermission) {
            pendingGameBoostItem = game
            if (!preferences.hasAcceptedDisclosure) {
                showDisclosureDialog = true
            } else {
                launchSystemPermissionChain()
            }
        } else {
            viewModel.activateGameNetworkBoost(game, activity = hostActivity)
        }
    }

    val requestBoostAndPlayGame: (com.example.data.repository.InstalledAppItem) -> Unit = { game ->
        requestBoostAndPlayGameWithActivity(game, context.findHostActivity())
    }

    LaunchedEffect(pendingShortcutPackage) {
        val shortcutPkg = pendingShortcutPackage ?: return@LaunchedEffect
        onConsumeShortcutPackage()
        val item = viewModel.resolveGameItemForPackage(shortcutPkg) ?: return@LaunchedEffect
        val needsVpnPrepare = runCatching { VpnService.prepare(context) }.getOrNull() != null
        val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        if (!preferences.hasAcceptedDisclosure || needsVpnPrepare || needsNotifPermission) {
            requestBoostAndPlayGameWithActivity(item, context.findHostActivity())
        } else {
            viewModel.handleGameShortcutLaunch(shortcutPkg, context.findHostActivity())
        }
    }

    val requestToggleGameNetworkFirewall: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setGameNetworkFirewallEnabled(false, selectedGameApp)
        } else {
            val prepareIntent = runCatching { VpnService.prepare(context) }.getOrNull()
            val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            if (!preferences.hasAcceptedDisclosure || prepareIntent != null || needsNotifPermission) {
                pendingGameBoostItem = null
                pendingNetworkFirewallToggle = true
                if (!preferences.hasAcceptedDisclosure) {
                    showDisclosureDialog = true
                } else if (prepareIntent != null) {
                    runCatching { vpnPermissionLauncher.launch(prepareIntent) }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                viewModel.setGameNetworkFirewallEnabled(true, selectedGameApp)
            }
        }
    }

    CompositionLocalProvider(LocalAppStrings provides strings) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: ROUTE_SHIELD

        val navItems = listOf(
            NavDestinationItem(ROUTE_SHIELD, strings.navShield, Icons.Filled.Shield, Icons.Outlined.Shield, "nav_shield"),
            NavDestinationItem(ROUTE_GAME_BOOSTER, strings.navGameBooster, Icons.Filled.SportsEsports, Icons.Outlined.SportsEsports, "nav_game_booster"),
            NavDestinationItem(ROUTE_SETTINGS, strings.navSettings, Icons.Filled.Tune, Icons.Outlined.Tune, "nav_settings")
        )

        val navigateTo: (String) -> Unit = { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        val hasPendingUpdate = appUpdateStatus is AppUpdateStatus.UpdateAvailable
        var notifiedTag by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(appUpdateStatus) {
            val available = appUpdateStatus as? AppUpdateStatus.UpdateAvailable ?: return@LaunchedEffect
            if (notifiedTag != available.release.tagName && currentRoute != ROUTE_SETTINGS && currentRoute != ROUTE_ABOUT) {
                notifiedTag = available.release.tagName
                val res = snackbarHostState.showSnackbar(
                    message = "${strings.appUpdateAvailableTitle}: ${available.release.tagName}",
                    actionLabel = strings.navSettings,
                    duration = SnackbarDuration.Long
                )
                if (res == SnackbarResult.ActionPerformed) {
                    navigateTo(ROUTE_SETTINGS)
                }
            }
        }
        LaunchedEffect(pendingOpenAbout) {
            if (pendingOpenAbout) {
                onConsumeOpenAbout()
                navigateTo(ROUTE_SETTINGS)
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = if (!isWideScreen) Modifier.padding(bottom = 86.dp) else Modifier
                    )
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (isWideScreen) {
                            NavigationRail(
                                containerColor = veloColors.glassSurfaceElevated
                            ) {
                                navItems.forEach { item ->
                                    val selected = currentRoute == item.route ||
                                        (item.route == ROUTE_SETTINGS && (
                                            currentRoute == ROUTE_SERVERS ||
                                            currentRoute == ROUTE_SECURITY ||
                                            currentRoute == ROUTE_APPS ||
                                            currentRoute == ROUTE_ABOUT
                                        ))
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTo(item.route) },
                                        icon = {
                                            if (item.route == ROUTE_SETTINGS && hasPendingUpdate) {
                                                BadgedBox(badge = { Badge() }) {
                                                    Icon(
                                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                        contentDescription = item.label
                                                    )
                                                }
                                            } else {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = item.label
                                                )
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = item.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier.testTag(item.testTag),
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_SHIELD,
                            modifier = Modifier.weight(1f)
                        ) {
                        composable(ROUTE_SHIELD) {
                            val publicIpInfo by viewModel.publicIpInfo.collectAsStateWithLifecycle()
                            val isFetchingIp by viewModel.isFetchingIp.collectAsStateWithLifecycle()
                            val quickDnsCheckResult by viewModel.quickDnsCheckResult.collectAsStateWithLifecycle()
                            val isCheckingQuickDns by viewModel.isCheckingQuickDns.collectAsStateWithLifecycle()
                            val tunnelSpeedResult by viewModel.tunnelSpeedResult.collectAsStateWithLifecycle()
                            val isRunningSpeedTest by viewModel.isRunningSpeedTest.collectAsStateWithLifecycle()
                            val gamePickerApps by viewModel.gamePickerApps.collectAsStateWithLifecycle()
                            val gamingLatency by viewModel.gamingLatency.collectAsStateWithLifecycle()
                            val isMeasuringGamingLatency by viewModel.isMeasuringGamingLatency.collectAsStateWithLifecycle()
                            val isActivatingGameBooster by viewModel.isActivatingGameBooster.collectAsStateWithLifecycle()
                            val filterRules by viewModel.filterRules.collectAsStateWithLifecycle()
                            val threatLogs by viewModel.threatLogs.collectAsStateWithLifecycle()
                            val dailyStats7Days by viewModel.dailyStats7Days.collectAsStateWithLifecycle()
                            val totalBlockedEver by viewModel.totalBlockedEver.collectAsStateWithLifecycle()
                            val totalSavedBytesLifetime by viewModel.totalSavedBytesLifetime.collectAsStateWithLifecycle()
                            val rotationCountdownSeconds by viewModel.rotationCountdownSeconds.collectAsStateWithLifecycle()
                            val isMeasuringFastestDns by viewModel.isMeasuringFastestDns.collectAsStateWithLifecycle()

                            ShieldScreen(
                                vpnState = vpnState,
                                preferences = preferences,
                                selectedServer = selectedServer,
                                publicIpInfo = publicIpInfo,
                                isFetchingIp = isFetchingIp,
                                quickDnsResult = quickDnsCheckResult,
                                isCheckingQuickDns = isCheckingQuickDns,
                                tunnelSpeedResult = tunnelSpeedResult,
                                isRunningSpeedTest = isRunningSpeedTest,
                                selectedGameApp = selectedGameApp,
                                gamePickerApps = gamePickerApps,
                                gamingLatency = gamingLatency,
                                isMeasuringGamingLatency = isMeasuringGamingLatency,
                                isActivatingGameBooster = isActivatingGameBooster,
                                customRules = filterRules,
                                threatLogs = threatLogs,
                                dailyStats7Days = dailyStats7Days,
                                totalBlockedEver = totalBlockedEver,
                                totalSavedBytesLifetime = totalSavedBytesLifetime,
                                rotationCountdownSeconds = rotationCountdownSeconds,
                                wireGuardPoolCount = wireGuardPoolCount,
                                nextRotationServer = nextRotationServer,
                                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                onToggleVpn = requestToggleVpn,
                                onQuickPause5m = viewModel::quickPause5Minutes,
                                onSelectSnoozeDuration = viewModel::setSnoozeDurationMinutes,
                                onQuickPauseMinutes = viewModel::quickPauseSelectedDuration,
                                onResumeQuickPause = viewModel::resumeQuickPause,
                                onDismissPublicWifiWarning = viewModel::dismissPublicWifiWarning,
                                onRefreshIp = { viewModel.refreshPublicIp() },
                                onRunQuickDnsCheck = viewModel::runQuickDnsLatencyCheck,
                                onQuickConnectionCheck = {
                                    viewModel.runQuickConnectionCheck { latencyMs, providerLabel ->
                                        scope.launch {
                                            val msg = if (latencyMs > 0) {
                                                String.format(strings.shieldCheckResultFormat, latencyMs, providerLabel)
                                            } else {
                                                val isVi = preferences.language == com.example.data.preferences.AppLanguage.VI
                                                if (isVi) "Không thể đo độ trễ DNS lúc này." else "Unable to measure DNS latency right now."
                                            }
                                            snackbarHostState.showSnackbar(msg)
                                        }
                                    }
                                },
                                onRunSpeedBenchmark = viewModel::runTunnelSpeedBenchmark,
                                onSelectGameApp = viewModel::selectGameForBooster,
                                onMeasureGamingLatency = viewModel::measureGamingPingAndJitter,
                                onBoostAndPlayGame = requestBoostAndPlayGame,
                                onRelaunchGame = { game -> viewModel.launchBoostedGame(game.packageName) },
                                onStopGameBooster = viewModel::deactivateGameBooster,
                                onOpenServers = { navigateTo(ROUTE_SERVERS) },
                                onQuickSwitchToWireGuard = {
                                    viewModel.switchToWireGuardAndConnect {
                                        if (wireGuardPoolCount == 0) {
                                            navigateTo(ROUTE_SERVERS)
                                        } else {
                                            requestToggleVpn()
                                        }
                                    }
                                },
                                onFixBatteryOptimization = { showOemBatteryGuideDialog = true },
                                onToggleAutoRotate = viewModel::setAutoIpRotationEnabled,
                                onSelectRotateInterval = viewModel::setAutoIpRotationInterval,
                                onRotateIpNow = requestRotateIpNow,
                                onToggleLanguage = viewModel::setLanguage,
                                onCycleThemeMode = viewModel::setThemeMode,
                                onToggleAdBlock = viewModel::setAdBlockEnabled,
                                onToggleTrackerBlock = viewModel::setTrackerBlockEnabled,
                                onToggleMalwareBlock = viewModel::setMalwareBlockEnabled,
                                onToggleSocialBlock = viewModel::setSocialBlockEnabled,
                                onToggleGamblingBlock = viewModel::setGamblingBlockEnabled,
                                onAddRule = viewModel::addCustomRule,
                                onWhitelistDomain = viewModel::whitelistThreatLogDomain,
                                onDeleteRule = viewModel::deleteRule,
                                onTestFilter = {
                                    viewModel.verifyFilterWithSampleDomain { matched, total ->
                                        val isVi = preferences.language == com.example.data.preferences.AppLanguage.VI
                                        val statusText = if (isVi) {
                                            "Bộ lọc sẵn sàng: $matched/5 nhóm đang bật • $total quy tắc đang nạp"
                                        } else {
                                            "Filter engine ready: $matched/5 categories active • $total rules loaded"
                                        }
                                        scope.launch { snackbarHostState.showSnackbar(statusText) }
                                    }
                                },
                                onClearLogs = viewModel::clearThreatLogs,
                                onExportRulePack = {
                                    viewModel.exportRulePackJson { json ->
                                        pendingExportRulePackJson = json
                                        exportRulePackLauncher.launch("ldp-vpn-rules.json")
                                    }
                                },
                                onImportRulePack = {
                                    importRulePackLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onSelectQuickMode = { mode ->
                                    viewModel.applySecurityQuickMode(mode) {
                                        val label = when (mode) {
                                            com.example.data.preferences.SecurityQuickMode.MAX_SECURITY -> strings.quickModeMaxSecurity
                                            com.example.data.preferences.SecurityQuickMode.GAMING -> strings.quickModeGaming
                                            com.example.data.preferences.SecurityQuickMode.BATTERY_SAVER -> strings.quickModeBatterySaver
                                            com.example.data.preferences.SecurityQuickMode.NONE -> ""
                                        }
                                        if (label.isNotBlank()) {
                                            val isConnected = vpnState.connectionState == VpnConnectionState.CONNECTED
                                            val actionLabel = when {
                                                mode == com.example.data.preferences.SecurityQuickMode.GAMING ->
                                                    strings.quickModeOpenGameAction
                                                !isConnected -> strings.quickModeTurnOnVpnAction
                                                else -> null
                                            }
                                            scope.launch {
                                                val res = snackbarHostState.showSnackbar(
                                                    message = String.format(strings.quickModeAppliedFormat, label),
                                                    actionLabel = actionLabel,
                                                    duration = SnackbarDuration.Short
                                                )
                                                if (res == SnackbarResult.ActionPerformed) {
                                                    if (mode == com.example.data.preferences.SecurityQuickMode.GAMING) {
                                                        navigateTo(ROUTE_GAME_BOOSTER)
                                                    } else if (!isConnected) {
                                                        requestToggleVpn()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                isMeasuringFastestDns = isMeasuringFastestDns,
                                onToggleNetworkAcceleration = viewModel::setNetworkAccelerationEnabled,
                                onSelectMtuMode = viewModel::setPreferredMtuMode,
                                onToggleDnsRace = viewModel::setDnsRaceEnabled,
                                onToggleFastPath = viewModel::setTcpUdpFastPathEnabled,
                                onRetestFastestDns = {
                                    viewModel.measureFastestDnsAndApply { label, ping ->
                                        if (ping > 0) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    String.format(strings.netAccelFastestFormat, label, ping)
                                                )
                                            }
                                        }
                                    }
                                },
                                onClearDnsCache = {
                                    viewModel.clearDnsCache { cleared ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                String.format(strings.dnsCacheClearedFormat, cleared)
                                            )
                                        }
                                    }
                                },
                                onSelectVpnAutoOffMinutes = viewModel::setVpnAutoOffMinutes,
                                onShowMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(ROUTE_GAME_BOOSTER) {
                            val systemTelemetry by viewModel.systemTelemetry.collectAsStateWithLifecycle()
                            val lastBoostExecution by viewModel.lastBoostExecution.collectAsStateWithLifecycle()
                            val gamePickerApps by viewModel.gamePickerApps.collectAsStateWithLifecycle()
                            val allInstalledAppsForGameAdd by viewModel.allInstalledAppsForGameAdd.collectAsStateWithLifecycle()
                            val gamingLatency by viewModel.gamingLatency.collectAsStateWithLifecycle()
                            val livePingMs by viewModel.livePingMs.collectAsStateWithLifecycle()
                            val isMeasuringGamingLatency by viewModel.isMeasuringGamingLatency.collectAsStateWithLifecycle()
                            val isActivatingGameBooster by viewModel.isActivatingGameBooster.collectAsStateWithLifecycle()
                            val preGameCheckResult by viewModel.preGameCheckResult.collectAsStateWithLifecycle()
                            val isRunningPreGameCheck by viewModel.isRunningPreGameCheck.collectAsStateWithLifecycle()
                            val isMeasuringFastestDnsGame by viewModel.isMeasuringFastestDns.collectAsStateWithLifecycle()

                            GameBoosterScreen(
                                preferences = preferences,
                                vpnState = vpnState,
                                systemTelemetry = systemTelemetry,
                                lastBoostExecution = lastBoostExecution,
                                selectedGameApp = selectedGameApp,
                                gamePickerApps = gamePickerApps,
                                allInstalledApps = allInstalledAppsForGameAdd,
                                gamingLatency = gamingLatency,
                                livePingMs = livePingMs,
                                isMeasuringLatency = isMeasuringGamingLatency,
                                isActivatingBooster = isActivatingGameBooster,
                                preGameCheckResult = preGameCheckResult,
                                isRunningPreGameCheck = isRunningPreGameCheck,
                                onRunPreGameCheck = viewModel::runPreGameNetworkCheck,
                                onUpdatePerGameProfile = viewModel::updatePerGameProfile,
                                onToggleHudPositionLocked = viewModel::setHudPositionLocked,
                                onToggleHudAutoFade = viewModel::setHudAutoFadeEnabled,
                                onSelectThermalAlertThreshold = viewModel::setThermalAlertThresholdC,
                                onClearSessionHistory = viewModel::clearGameSessionHistory,
                                onShowMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                                onScreenActiveChanged = viewModel::setGameBoosterScreenVisible,
                                onSelectGame = viewModel::selectGameForBooster,
                                onAddManualGame = { pkg ->
                                    viewModel.addManualGamePackage(pkg) { added ->
                                        if (added) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    String.format(strings.gameManualPackageAddedFormat, pkg)
                                                )
                                            }
                                        }
                                    }
                                },
                                onRemoveManualGame = viewModel::removeManualGamePackage,
                                onToggleGameWhitelistApp = viewModel::toggleGameWhitelistPackage,
                                onMeasureLatency = viewModel::measureGamingPingAndJitter,
                                onCleanRamNow = {
                                    viewModel.cleanRamForGamingNow { freedMb ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                String.format(strings.gameRamCleanedFormat, freedMb)
                                            )
                                        }
                                    }
                                },
                                onToggleDndOptimize = viewModel::setGameOptimizeDndEnabled,
                                onToggleRotationLock = viewModel::setGameOptimizeRotationLockEnabled,
                                onToggleFloatingHud = viewModel::setGameFloatingHudEnabled,
                                onToggleNetworkFirewall = requestToggleGameNetworkFirewall,
                                onToggleGameTurboCompat = viewModel::setGameTurboCompatMode,
                                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                onFixBatteryOptimization = { showOemBatteryGuideDialog = true },
                                onBoostAndPlay = requestBoostAndPlayGameWithActivity,
                                onRelaunchGame = { game -> viewModel.launchBoostedGame(game.packageName) },
                                onStopBooster = viewModel::deactivateGameBooster,
                                onRefreshTelemetry = viewModel::refreshSystemTelemetry,
                                isMeasuringFastestDns = isMeasuringFastestDnsGame,
                                onToggleNetworkAcceleration = viewModel::setNetworkAccelerationEnabled,
                                onToggleLowBandwidthMode = viewModel::setGameLowBandwidthMode,
                                onSelectMtuMode = viewModel::setPreferredMtuMode,
                                onToggleDnsRace = viewModel::setDnsRaceEnabled,
                                onToggleFastPath = viewModel::setTcpUdpFastPathEnabled,
                                onRetestFastestDns = { viewModel.measureFastestDnsAndApply() }
                            )
                        }

                        composable(ROUTE_SERVERS) {
                            val dnsProviderLatencies by viewModel.dnsProviderLatencies.collectAsStateWithLifecycle()
                            val isPingingDnsProviders by viewModel.isPingingDnsProviders.collectAsStateWithLifecycle()
                            val rotationCountdownSeconds by viewModel.rotationCountdownSeconds.collectAsStateWithLifecycle()
                            val isPinging by viewModel.isPingingServers.collectAsStateWithLifecycle()

                            ServersScreen(
                                servers = servers,
                                vpnState = vpnState,
                                selectedDnsProvider = preferences.dnsProvider,
                                dnsLatencies = dnsProviderLatencies,
                                isPingingDns = isPingingDnsProviders,
                                autoRotateEnabled = preferences.autoIpRotationEnabled,
                                rotateIntervalMinutes = preferences.autoIpRotationIntervalMinutes,
                                rotationCountdownSeconds = rotationCountdownSeconds,
                                nextRotationServer = nextRotationServer,
                                isPinging = isPinging,
                                onSelectServer = viewModel::selectServer,
                                onSelectDnsProvider = viewModel::setDnsProvider,
                                onPingAllDns = viewModel::pingAllDnsProviders,
                                onPingAll = viewModel::pingAllServers,
                                onToggleAutoRotate = viewModel::setAutoIpRotationEnabled,
                                onSelectRotateInterval = viewModel::setAutoIpRotationInterval,
                                onRotateIpNow = requestRotateIpNow,
                                onImportVpnConfig = viewModel::importVpnConfigAuto,
                                onSaveIkev2Profile = { name, serverAddr, identity, authType, username, passwordOrPsk, caCertPem, onResult ->
                                    viewModel.saveIkev2Profile(
                                        name = name,
                                        serverAddr = serverAddr,
                                        identity = identity,
                                        authType = authType,
                                        username = username,
                                        passwordOrPsk = passwordOrPsk,
                                        caCertPem = caCertPem,
                                        onResult = onResult
                                    )
                                },
                                onShowMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                                onDeleteServer = viewModel::deleteCustomServer,
                                favoriteServerIds = preferences.favoriteServerIds,
                                onToggleFavoriteServer = viewModel::toggleFavoriteServer,
                                onUpdateCustomServer = viewModel::updateCustomServerProfile,
                                onPingSingleServer = viewModel::pingSingleServer,
                                onSelectFastestServer = viewModel::selectFastestServer,
                                onSaveProxyProfile = viewModel::addCustomProxyServer,
                                customDnsIpv4 = preferences.customDnsIpv4,
                                onSaveCustomDnsIpv4 = { ip, onResult ->
                                    viewModel.saveCustomDnsIpv4(ip) { ok ->
                                        onResult(ok)
                                        if (ok) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    String.format(strings.dnsCustomSavedFormat, ip.trim())
                                                )
                                            }
                                        }
                                    }
                                },
                                onClearDnsCache = {
                                    viewModel.clearDnsCache { cleared ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                String.format(strings.dnsCacheClearedFormat, cleared)
                                            )
                                        }
                                    }
                                },
                                hasFloatingBottomBar = !isWideScreen
                            )
                        }

                        composable(ROUTE_APPS) {
                            val filteredApps by viewModel.filteredApps.collectAsStateWithLifecycle()
                            val appSearchQuery by viewModel.appSearchQuery.collectAsStateWithLifecycle()
                            val selectedSplitCount by viewModel.selectedSplitCount.collectAsStateWithLifecycle()
                            val topTrackingApps by viewModel.topTrackingApps.collectAsStateWithLifecycle()
                            val isGameNetHolding = (preferences.gameBoosterEnabled && vpnState.isGameBoosterActive) ||
                                vpnState.isGameNetworkFirewallActive
                            val activeBoostedLabel = if (isGameNetHolding) {
                                vpnState.boostedGameName
                                    .ifBlank { selectedGameApp?.appName.orEmpty() }
                                    .ifBlank { preferences.gameBoosterAppName }
                                    .ifBlank { preferences.gameBoosterPackage }
                                    .ifBlank { strings.gameOptNetworkFirewallTitle }
                            } else {
                                ""
                            }
                            AppsScreen(
                                apps = filteredApps,
                                searchQuery = appSearchQuery,
                                splitMode = preferences.splitTunnelMode,
                                selectedCount = selectedSplitCount,
                                pendingApply = vpnState.splitTunnelPendingApply,
                                selectedDnsProvider = preferences.dnsProvider,
                                topTrackingApps = topTrackingApps,
                                isIkev2Selected = selectedServer?.protocol == VpnProtocol.IKEV2.name,
                                activeBoostedGameName = activeBoostedLabel,
                                onStopGameBooster = viewModel::deactivateGameBooster,
                                onSearchChange = viewModel::updateAppSearchQuery,
                                onModeChange = viewModel::setSplitTunnelMode,
                                onSelectDnsProvider = viewModel::setDnsProvider,
                                onToggleApp = viewModel::toggleSplitApp,
                                onApplyVpnChanges = viewModel::restartVpnIfConnected,
                                onWhitelistDomain = { domain ->
                                    viewModel.whitelistThreatLogDomain(domain)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            String.format(strings.whitelistAddedMessageFormat, domain)
                                        )
                                    }
                                }
                            )
                        }

                        composable(ROUTE_SECURITY) {
                            val auditReport by viewModel.auditReport.collectAsStateWithLifecycle()
                            val isAuditing by viewModel.isAuditing.collectAsStateWithLifecycle()
                            val quickDnsCheckResult by viewModel.quickDnsCheckResult.collectAsStateWithLifecycle()
                            val isCheckingQuickDns by viewModel.isCheckingQuickDns.collectAsStateWithLifecycle()
                            val permissionAuditEntries by viewModel.permissionAuditEntries.collectAsStateWithLifecycle()
                            val hasScannedPermissions by viewModel.hasScannedPermissions.collectAsStateWithLifecycle()
                            val isScanningPermissions by viewModel.isScanningPermissions.collectAsStateWithLifecycle()
                            val sideloadAuditEntries by viewModel.sideloadAuditEntries.collectAsStateWithLifecycle()
                            val hasScannedSideload by viewModel.hasScannedSideload.collectAsStateWithLifecycle()
                            val isScanningSideload by viewModel.isScanningSideload.collectAsStateWithLifecycle()
                            val securityLogEntries by viewModel.securityLogEntries.collectAsStateWithLifecycle()
                            val filteredApps by viewModel.filteredApps.collectAsStateWithLifecycle()
                            val appSearchQuery by viewModel.appSearchQuery.collectAsStateWithLifecycle()
                            val selectedSplitCount by viewModel.selectedSplitCount.collectAsStateWithLifecycle()
                            val topTrackingApps by viewModel.topTrackingApps.collectAsStateWithLifecycle()

                            val privateDnsSnapshot = remember(
                                context,
                                preferences.dnsProvider,
                                vpnState.connectionState,
                                wifiAuditTick,
                                diagnosticsTick
                            ) {
                                com.example.system.PrivateDnsAuditHelper.evaluateStatus(
                                    context = context,
                                    activeProvider = preferences.dnsProvider,
                                    isVpnConnected = vpnState.connectionState == VpnConnectionState.CONNECTED
                                )
                            }

                            val isGameNetHolding = (preferences.gameBoosterEnabled && vpnState.isGameBoosterActive) ||
                                vpnState.isGameNetworkFirewallActive
                            val activeBoostedLabel = if (isGameNetHolding) {
                                vpnState.boostedGameName
                                    .ifBlank { selectedGameApp?.appName.orEmpty() }
                                    .ifBlank { preferences.gameBoosterAppName }
                                    .ifBlank { preferences.gameBoosterPackage }
                                    .ifBlank { strings.gameOptNetworkFirewallTitle }
                            } else {
                                ""
                            }

                            val hotspotProxyState by viewModel.hotspotProxyState.collectAsStateWithLifecycle()

                            SecurityAuditSettingsScreen(
                                preferences = preferences,
                                auditReport = auditReport,
                                isAuditing = isAuditing,
                                quickDnsResult = quickDnsCheckResult,
                                isCheckingQuickDns = isCheckingQuickDns,
                                onRunQuickDnsCheck = viewModel::runQuickDnsLatencyCheck,
                                onRunAudit = viewModel::runNetworkAudit,
                                onSelectPublicWifiMode = viewModel::setPublicWifiMode,
                                onToggleKillSwitchAlert = viewModel::setKillSwitchAlert,
                                onToggleIpv6Protection = viewModel::setIpv6Protection,
                                onRequestIgnoreBatteryOptimization = requestIgnoreBatteryOptimization,
                                onOpenAlwaysOnVpnSettings = { openAlwaysOnVpnSettings(context) },
                                onSaveMockLocationCoordinates = viewModel::setMockLocationCoordinates,
                                onSaveMockLocationFavorites = viewModel::setMockLocationFavorites,
                                onSelectMockLocationMode = viewModel::setMockLocationMode,
                                onSelectMockJumpInterval = viewModel::setMockJumpIntervalSeconds,
                                onSelectMockJumpRadius = viewModel::setMockJumpRadiusMeters,
                                onToggleMockShuffleSaved = viewModel::setMockShuffleSavedList,
                                onSelectMockAutoOffMinutes = viewModel::setMockAutoOffMinutes,
                                hotspotProxyState = hotspotProxyState,
                                onToggleHotspotProxy = viewModel::toggleHotspotProxy,
                                diagnosticsSnapshot = diagnosticsSnapshot,
                                onRefreshDiagnostics = {
                                    viewModel.refreshBatteryOptimizationStatus()
                                    diagnosticsTick++
                                },
                                onOpenDeveloperOptions = {
                                    runCatching {
                                        context.startActivity(
                                            com.example.location.MockLocationService.buildDeveloperOptionsIntent()
                                        )
                                    }
                                },
                                onOpenNotificationSettings = {
                                    runCatching {
                                        context.startActivity(
                                            com.example.system.SystemDiagnosticsHelper.buildNotificationSettingsIntent(context)
                                        )
                                    }
                                },
                                wifiSecuritySnapshot = wifiSecuritySnapshot,
                                onRefreshWifiSecurity = { wifiAuditTick++ },
                                onProtectWithVpnFromAudit = {
                                    if (vpnState.connectionState != VpnConnectionState.CONNECTED &&
                                        vpnState.connectionState != VpnConnectionState.CONNECTING
                                    ) {
                                        requestToggleVpn()
                                    }
                                },
                                privateDnsSnapshot = privateDnsSnapshot,
                                onOpenNetworkSettings = {
                                    runCatching {
                                        context.startActivity(
                                            com.example.system.PrivateDnsAuditHelper.buildNetworkSettingsIntent()
                                        )
                                    }.onFailure {
                                        runCatching {
                                            context.startActivity(
                                                com.example.system.PrivateDnsAuditHelper.buildFallbackSettingsIntent()
                                            )
                                        }
                                    }
                                },
                                onAddCustomDnsBlock = viewModel::addCustomDnsBlockDomain,
                                onAddCustomDnsAllow = viewModel::addCustomDnsAllowDomain,
                                onRemoveCustomDnsDomain = viewModel::removeCustomDnsDomain,
                                permissionAuditEntries = permissionAuditEntries,
                                hasScannedPermissions = hasScannedPermissions,
                                isScanningPermissions = isScanningPermissions,
                                onScanSensitivePermissions = viewModel::scanSensitivePermissions,
                                onOpenAppPermissionSettings = { pkg ->
                                    runCatching {
                                        context.startActivity(
                                            com.example.system.PermissionAuditHelper.buildAppDetailsIntent(pkg)
                                        )
                                    }
                                },
                                sideloadAuditEntries = sideloadAuditEntries,
                                hasScannedSideload = hasScannedSideload,
                                isScanningSideload = isScanningSideload,
                                onScanSideloadedApps = viewModel::scanSideloadedApps,
                                securityLogEntries = securityLogEntries,
                                onClearSecurityLog = viewModel::clearSecurityLog,
                                selectedSplitCount = selectedSplitCount,
                                splitTunnelContent = {
                                    AppsScreen(
                                        apps = filteredApps,
                                        searchQuery = appSearchQuery,
                                        splitMode = preferences.splitTunnelMode,
                                        selectedCount = selectedSplitCount,
                                        pendingApply = vpnState.splitTunnelPendingApply,
                                        selectedDnsProvider = preferences.dnsProvider,
                                        topTrackingApps = topTrackingApps,
                                        isIkev2Selected = selectedServer?.protocol == VpnProtocol.IKEV2.name,
                                        activeBoostedGameName = activeBoostedLabel,
                                        onStopGameBooster = viewModel::deactivateGameBooster,
                                        onSearchChange = viewModel::updateAppSearchQuery,
                                        onModeChange = viewModel::setSplitTunnelMode,
                                        onSelectDnsProvider = viewModel::setDnsProvider,
                                        onToggleApp = viewModel::toggleSplitApp,
                                        onApplyVpnChanges = viewModel::restartVpnIfConnected,
                                        onWhitelistDomain = { domain ->
                                            viewModel.whitelistThreatLogDomain(domain)
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    String.format(strings.whitelistAddedMessageFormat, domain)
                                                )
                                            }
                                        }
                                    )
                                },
                                onPanicReset = {
                                    viewModel.panicReset {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(strings.securityPanicDoneMessage)
                                        }
                                    }
                                }
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            val hotspotProxyState by viewModel.hotspotProxyState.collectAsStateWithLifecycle()
                            val isMeasuringFastestDns by viewModel.isMeasuringFastestDns.collectAsStateWithLifecycle()
                            val bestDnsName = vpnState.fastestDnsLabel.ifBlank {
                                preferences.fastestDnsProviderName.takeIf { it.isNotBlank() }?.let { raw ->
                                    runCatching { com.example.data.preferences.DnsProvider.valueOf(raw).label }.getOrNull()
                                }.orEmpty()
                            }
                            val bestDnsPing = if (vpnState.fastestDnsPingMs > 0) vpnState.fastestDnsPingMs else preferences.fastestDnsPingMs
                            SettingsScreen(
                                preferences = preferences,
                                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                appLockAvailability = appLockAvailability,
                                appUpdateStatus = appUpdateStatus,
                                onSelectThemeMode = viewModel::setThemeMode,
                                onSelectLanguage = viewModel::setLanguage,
                                onToggleAppLock = viewModel::setAppLockEnabled,
                                onSetAppLockPinHash = viewModel::setAppLockPinHash,
                                onToggleAutoReconnect = viewModel::setAutoReconnectEnabled,
                                onToggleAutoRestoreOnBoot = viewModel::setAutoRestoreOnBootEnabled,
                                onRequestIgnoreBatteryOptimization = requestIgnoreBatteryOptimization,
                                onOpenAlwaysOnVpnSettings = { openAlwaysOnVpnSettings(context) },
                                onOpenAutoStartSettings = { OemBatteryHelper.openOemAutoStartSettings(context) },
                                onExportBackupJson = {
                                    viewModel.exportFullBackupJson { json ->
                                        pendingExportBackupJson = json
                                        exportBackupLauncher.launch("ldp-vpn-backup-v3.json")
                                    }
                                },
                                onImportBackupJson = {
                                    importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onCheckForUpdates = viewModel::checkForAppUpdate,
                                onStartUpdateDownload = viewModel::startUpdateDownload,
                                onOpenUpdateInBrowser = viewModel::openUpdateInBrowser,
                                onCancelUpdateDownload = viewModel::cancelUpdateDownload,
                                onOpenDownloads = viewModel::openSystemDownloads,
                                onOpenRollbackPicker = viewModel::openRollbackVersionPicker,
                                onOpenWhatsNew = { showWhatsNewDialog = true },
                                hotspotProxyState = hotspotProxyState,
                                onToggleHotspotProxy = viewModel::toggleHotspotProxy,
                                fastestDnsName = bestDnsName,
                                fastestDnsPingMs = bestDnsPing,
                                isMeasuringFastestDns = isMeasuringFastestDns,
                                onToggleNetworkAcceleration = viewModel::setNetworkAccelerationEnabled,
                                onRetestFastestDns = {
                                    viewModel.measureFastestDnsAndApply { label, ping ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                String.format(strings.netAccelFastestFormat, label, ping)
                                            )
                                        }
                                    }
                                },
                                onClearDnsCache = {
                                    viewModel.clearDnsCache { cleared ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                String.format(strings.dnsCacheClearedFormat, cleared)
                                            )
                                        }
                                    }
                                },
                                onSelectMtuMode = viewModel::setPreferredMtuMode,
                                onToggleDnsRace = viewModel::setDnsRaceEnabled,
                                onToggleFastPath = viewModel::setTcpUdpFastPathEnabled,
                                onOpenServers = { navigateTo(ROUTE_SERVERS) },
                                onOpenSecurity = { navigateTo(ROUTE_SECURITY) },
                                onOpenAbout = { navigateTo(ROUTE_ABOUT) }
                            )
                        }

                        composable(ROUTE_ABOUT) {
                            val deviceTelemetry by viewModel.deviceTelemetry.collectAsStateWithLifecycle()

                            AboutScreen(
                                deviceTelemetry = deviceTelemetry,
                                appUpdateStatus = appUpdateStatus,
                                onScreenActiveChanged = viewModel::setAboutScreenVisible,
                                onRefreshDeviceTelemetry = viewModel::refreshDeviceTelemetry,
                                onCheckForUpdates = viewModel::checkForAppUpdate,
                                onStartUpdateDownload = viewModel::startUpdateDownload,
                                onOpenUpdateInBrowser = viewModel::openUpdateInBrowser,
                                onCancelUpdateDownload = viewModel::cancelUpdateDownload,
                                onOpenDownloads = viewModel::openSystemDownloads,
                                onOpenRollbackPicker = viewModel::openRollbackVersionPicker,
                                onOpenWhatsNew = { showWhatsNewDialog = true }
                            )
                        }
                    }
                    }

                    if (!isWideScreen) {
                        VeloFloatingBottomBar(
                            items = navItems,
                            currentRoute = currentRoute,
                            hasPendingUpdate = hasPendingUpdate,
                            onSelectRoute = navigateTo,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .widthIn(max = 520.dp)
                                .padding(horizontal = 10.dp)
                                .padding(bottom = 12.dp)
                        )
                    }
                }
            }
        }

        if (shouldShowOnboarding && !showDisclosureDialog) {
            QuickStartOnboardingDialog(
                onConfirm = viewModel::completeOnboarding
            )
        }

        if (showDisclosureDialog) {
            PermissionDisclosureDialog(
                onDismiss = {
                    showDisclosureDialog = false
                    pendingGameBoostItem = null
                    pendingNetworkFirewallToggle = false
                },
                onAgree = {
                    showDisclosureDialog = false
                    viewModel.acceptPermissionDisclosure()
                    launchSystemPermissionChain()
                }
            )
        }

        pendingOpenVpnAuthProfile?.let { profile ->
            OpenVpnCredentialsDialog(
                title = strings.openVpnCredentialsTitle,
                subtitle = "${profile.name}: ${strings.openVpnCredentialsSubtitle}",
                onDismiss = viewModel::dismissOpenVpnCredentialsPrompt,
                onConfirm = { username, password ->
                    viewModel.submitOpenVpnCredentialsAndConnect(profile.id, username, password)
                }
            )
        }

        if (showOemBatteryGuideDialog) {
            OemBatteryGuideDialog(
                language = preferences.language,
                onDismiss = { showOemBatteryGuideDialog = false },
                onRequestIgnoreBattery = requestIgnoreBatteryOptimization,
                onOpenAutoStart = { OemBatteryHelper.openOemAutoStartSettings(context) }
            )
        }

        RollbackVersionDialog(
            status = rollbackStatus,
            onRetryFetch = viewModel::openRollbackVersionPicker,
            onOpenVersionInBrowser = viewModel::openRollbackReleaseInBrowser,
            onBackToList = viewModel::backToRollbackVersionList,
            onDismiss = viewModel::dismissRollbackDialog
        )

        if (showWhatsNewDialog && !shouldShowOnboarding && !showDisclosureDialog && !isAppLocked && !showSplash) {
            com.example.ui.components.WhatsNewDialog(
                onDismiss = {
                    showWhatsNewDialog = false
                    viewModel.markWhatsNewSeen(com.example.BuildConfig.VERSION_NAME)
                }
            )
        }

        if (isAppLocked && !showSplash) {
            com.example.ui.components.AppLockOverlay(
                availability = appLockAvailability,
                pinHash = preferences.appLockPinHash,
                onRequestBiometric = {
                    pendingPinResetAuth = false
                    triggerAppLockPrompt()
                },
                onUnlockedByPin = {
                    isAppLocked = false
                },
                onRequestResetPinViaDeviceAuth = {
                    pendingPinResetAuth = true
                    triggerAppLockPrompt()
                },
                onDisableLockAfterReset = {
                    viewModel.setAppLockPinHash("")
                    viewModel.setAppLockEnabled(false)
                    isAppLocked = false
                }
            )
        }

        if (showSplash) {
            com.example.ui.components.LdpSplashScreen(
                onFinished = { showSplash = false }
            )
        }
    }
}

@Composable
private fun VeloFloatingBottomBar(
    items: List<NavDestinationItem>,
    currentRoute: String,
    hasPendingUpdate: Boolean,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val veloColors = VeloTheme.colors

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = veloColors.floatingBarSurface,
        border = BorderStroke(1.dp, veloColors.floatingBarBorder),
        shadowElevation = if (veloColors.isLight) 8.dp else 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val selected = currentRoute == item.route ||
                    (item.route == ROUTE_SETTINGS && (
                        currentRoute == ROUTE_SERVERS ||
                        currentRoute == ROUTE_SECURITY ||
                        currentRoute == ROUTE_APPS ||
                        currentRoute == ROUTE_ABOUT
                    ))
                val showUpdateBadge = item.route == ROUTE_SETTINGS && hasPendingUpdate
                val iconTint = if (selected) {
                    veloColors.emerald
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                val labelColor = if (selected) {
                    veloColors.emerald
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelectRoute(item.route) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag(item.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (selected) Modifier.background(veloColors.emeraldDim)
                                else Modifier
                            )
                            .padding(horizontal = 16.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val iconVector = if (selected) item.selectedIcon else item.unselectedIcon
                        if (showUpdateBadge) {
                            BadgedBox(badge = { Badge() }) {
                                Icon(
                                    imageVector = iconVector,
                                    contentDescription = item.label,
                                    tint = iconTint,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = item.label,
                                tint = iconTint,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = (-0.1).sp
                        ),
                        color = labelColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionDisclosureDialog(
    onDismiss: () -> Unit,
    onAgree: () -> Unit
) {
    val strings = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = strings.disclosureTitle,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = strings.disclosureIntro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Filled.VpnKey,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = strings.disclosureVpnTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.disclosureVpnBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = strings.disclosureNotifTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.disclosureNotifBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAgree,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("disclosure_accept_button")
            ) {
                Text(strings.disclosureAgreeButton)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("disclosure_decline_button")
            ) {
                Text(strings.disclosureDeclineButton)
            }
        }
    )
}

@SuppressLint("BatteryLife") // Explicitly requested by user to keep LDP VPN persistent across OEM skins
private fun launchBatteryOptimizationSettings(
    context: Context,
    isIgnoringBatteryOptimizations: Boolean,
    launcher: androidx.activity.result.ActivityResultLauncher<Intent>
) {
    val directIntent = OemBatteryHelper.buildBatteryOptimizationIntent(context, isIgnoringBatteryOptimizations)
    val launched = runCatching { launcher.launch(directIntent) }.isSuccess
    if (!launched) {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        if (runCatching { launcher.launch(fallback) }.isFailure) {
            OemBatteryHelper.openAppDetailsSettings(context)
        }
    }
}

private fun openAlwaysOnVpnSettings(context: Context) {
    val vpnIntent = Intent(Settings.ACTION_VPN_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(vpnIntent) }.isSuccess) return
    val wirelessFallback = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(wirelessFallback) }.isSuccess) return
    OemBatteryHelper.openAppDetailsSettings(context)
}

private fun launchGamePackage(context: Context, packageName: String): Boolean {
    if (packageName.isBlank()) return false
    val launchIntent = runCatching {
        context.packageManager.getLaunchIntentForPackage(packageName)
    }.getOrNull() ?: return false
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    return runCatching {
        context.startActivity(launchIntent)
        true
    }.getOrDefault(false)
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
