package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.preferences.AppThemeMode
import com.example.ui.screens.GameAndFiltersTab
import com.example.ui.screens.SettingsTab
import com.example.ui.screens.VpnHomeTab
import com.example.ui.theme.AegisGuardTheme
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberEmeraldDim
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.AegisViewModel
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

private data class NavTabItem(
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

private val MAIN_TABS = listOf(
    NavTabItem("VPN & Tốc độ", Icons.Outlined.Home, "nav_tab_home"),
    NavTabItem("Game & Lọc", Icons.Outlined.Shield, "nav_tab_filters"),
    NavTabItem("Cài đặt", Icons.Outlined.Settings, "nav_tab_settings")
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashView -> splashView.remove() }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            AegisGuardTheme(themeMode = AppThemeMode.DARK) {
                LdpMainShell()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as? AegisApplication)?.refreshSystemVpnState()
    }
}

@Composable
private fun LdpMainShell(vm: AegisViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vm.toggleVpn()
        } else {
            vm.notifyMessage("Đã hủy cấp quyền VPN — giữ nguyên mạng gốc.")
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare != null) vpnPrepareLauncher.launch(prepare) else vm.toggleVpn()
    }

    val wgFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
                }.orEmpty()
                val displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "WireGuard.conf" }
                    ?: "WireGuard.conf"
                vm.saveWireGuardConfig(displayName, text)
            }
        }
    }

    val whitelistPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
                }.orEmpty()
                vm.importDomainsIntoList(text, isWhitelist = true)
            }
        }
    }

    val blacklistPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).readText()
                }.orEmpty()
                vm.importDomainsIntoList(text, isWhitelist = false)
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.refreshSystemVpnState()
    }

    LaunchedEffect(state.messageBanner) {
        val msg = state.messageBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearBanner()
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 2) vm.refreshSystemChecks()
        else if (selectedTab == 0) vm.refreshSystemVpnState()
    }

    fun onTogglePowerClick() {
        if (state.runtime.isActive) {
            vm.toggleVpn()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare != null) {
            vpnPrepareLauncher.launch(prepare)
        } else {
            vm.toggleVpn()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = Color(0xFF0A0A0A), tonalElevation = 0.dp) {
                        MAIN_TABS.forEachIndexed { index, item ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyberEmerald,
                                    selectedTextColor = CyberEmerald,
                                    indicatorColor = CyberEmeraldDim,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = Color(0xFF0A0A0A)) {
                        MAIN_TABS.forEachIndexed { index, item ->
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyberEmerald,
                                    selectedTextColor = CyberEmerald,
                                    indicatorColor = CyberEmeraldDim,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> VpnHomeTab(
                        state = state,
                        onTogglePower = ::onTogglePowerClick,
                        onEmergencyStop = vm::emergencyStopVpn,
                        onOpenSystemVpnSettings = vm::openSystemVpnSettings,
                        onApplyHighSecurity = vm::applyHighSecurityPreset,
                        onSelectMode = vm::selectMode,
                        onSelectDnsProvider = vm::selectDnsProvider,
                        onToggleDnsRace = vm::setDnsRaceEnabled,
                        onRaceDnsNow = vm::raceDnsNow,
                        onTogglePreferDoh = vm::setPreferDoh,
                        onToggleBlockIpv6Leak = vm::setBlockIpv6DnsLeak,
                        onMeasureNetwork = vm::measureNetworkNow,
                        onSelectGameFocusDuration = vm::setGameFocusDuration,
                        onImportWgFile = { wgFilePicker.launch(arrayOf("*/*")) },
                        onSaveWgPaste = vm::saveWireGuardConfig,
                        onClearWgConfig = vm::clearWireGuardConfig,
                        onReconnectWg = vm::reconnectWireGuard,
                        onToggleWgFilterDns = vm::setWgForceFilterDns,
                        onSelectWgFilterDns = vm::setWgFilterDnsProvider,
                        onToggleWgKeepAlive = vm::setWgKeepAlive25s,
                        onSelectWgMtu = vm::setWgMtuMode
                    )
                    1 -> GameAndFiltersTab(
                        state = state,
                        onToggleAds = vm::setBlockAds,
                        onToggleGambling = vm::setBlockGambling,
                        onToggleAdult = vm::setBlockAdult,
                        onTogglePiracy = vm::setBlockPiracy,
                        onTogglePhishing = vm::setBlockPhishing,
                        onSaveWhitelist = vm::saveWhitelistText,
                        onSaveBlacklist = vm::saveBlacklistText,
                        onImportWhitelistTxt = { whitelistPicker.launch(arrayOf("text/plain", "*/*")) },
                        onImportBlacklistTxt = { blacklistPicker.launch(arrayOf("text/plain", "*/*")) },
                        onToggleBypassApp = vm::toggleVpnBypassApp,
                        onClearBypassApps = vm::clearVpnBypassApps,
                        onToggleShowSystemApps = vm::toggleShowSystemApps,
                        onUpsertGameProfile = vm::upsertGameProfile,
                        onRemoveGameProfile = vm::removeGameProfile,
                        onLaunchGame = vm::launchGameWithProfile
                    )
                    else -> SettingsTab(
                        state = state,
                        onOpenPrivateDnsSettings = vm::openPrivateDnsSettings,
                        onOpenDndSettings = vm::openDndSettings,
                        onOpenBatteryOptimization = vm::openBatteryOptimization,
                        onOpenOemAutoStart = vm::openOemAutoStart
                    )
                }
            }
        }
    }
}
