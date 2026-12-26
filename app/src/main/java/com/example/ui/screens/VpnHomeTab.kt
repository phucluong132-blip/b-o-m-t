package com.example.ui.screens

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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.QuickPreset
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.example.data.preferences.WireGuardProfile
import com.example.ui.components.BannerTone
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassSegmentedPill
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.GlassSwitch
import com.example.ui.components.GlassWarningBanner
import com.example.ui.components.LiquidPowerOrb
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.resolveGlassPalette
import com.example.ui.theme.tabularTextStyle
import com.example.ui.viewmodel.MainUiState
import com.example.vpn.AegisVpnService
import com.example.vpn.SelfTestReport
import com.example.vpn.VpnStatus
import kotlinx.coroutines.delay
import java.util.Locale

internal val HomeCardSurface = Color(0xFF0E1624)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnHomeTab(
    state: MainUiState,
    openDnsLogSignal: Int,
    onTogglePower: () -> Unit,
    onEmergencyStop: () -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onOpenPrivateDnsSettings: () -> Unit,
    onOpenVpnSettingsDirect: () -> Unit,
    onSelectMode: (VpnMode) -> Unit,
    @Suppress("UNUSED_PARAMETER") onApplyQuickPreset: (QuickPreset) -> Unit,
    onPauseDns: (Int) -> Unit,
    onResumeDns: () -> Unit,
    onExtendGameFocus30m: () -> Unit,
    onSelectDnsProvider: (DnsProvider) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSelectSecondaryDns: (DnsProvider?) -> Unit,
    onSelectCustomDns: (String?) -> Unit,
    onSaveCustomDns: (String?, String, String, String, String) -> String?,
    onDeleteCustomDns: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleDnsRace: (Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onRaceDnsNow: () -> Unit,
    onSelectDnsProtocol: (DnsProtocol) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleBlockIpv6Leak: (Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onMeasureNetwork: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onCancelDiagnostics: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onTraceDomain: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onCheckLeak: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onStartLivePing: (Int) -> Unit,
    @Suppress("UNUSED_PARAMETER") onStopLivePing: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onRefreshDailyStats: () -> Unit,
    onToggleDnsLogEnabled: (Boolean) -> Unit,
    onSelectDnsLogCapacity: (Int) -> Unit,
    onExportDnsLogTxt: () -> Unit,
    onExportDnsLogCsv: () -> Unit,
    onDnsLogDialogOpenChanged: (Boolean) -> Unit,
    onClearDnsLog: () -> Unit,
    onQuickAllowDomain: (String) -> Unit,
    onQuickBlockDomain: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSelectGameFocusDuration: (GameFocusDuration) -> Unit,
    onImportWgFile: () -> Unit,
    onSaveWgProfile: (String?, String, String, String) -> String?,
    onSelectWgProfile: (String) -> Unit,
    onDuplicateWgProfile: (String) -> Unit,
    onDeleteWgProfile: (String) -> Unit,
    onQuickProbeWg: (String) -> Unit,
    onReconnectWg: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleWgFilterDns: (Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSelectWgFilterDns: (DnsProvider) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleWgKeepAlive: (Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSelectWgMtu: (WgMtuMode) -> Unit,
    onDismissCaptiveHint: () -> Unit,
    onRunSelfTest: () -> Unit,
    onClearSelfTest: () -> Unit,
    onOpenBypassApps: () -> Unit
) {
    val runtime = state.runtime
    val selectedMode = state.prefs.vpnMode
    val activeMode = runtime.activeMode ?: selectedMode
    val palette = resolveGlassPalette(activeMode, runtime.status)
    val accent = palette.primary

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDnsLogDialog by remember { mutableStateOf(false) }
    var showDnsPickerSheet by remember { mutableStateOf(false) }
    var showWgProfilesSheet by remember { mutableStateOf(false) }
    var showCustomDnsDialog by remember { mutableStateOf(false) }
    var editingWgProfile by remember { mutableStateOf<WireGuardProfile?>(null) }
    var showWgEditor by remember { mutableStateOf(false) }

    LaunchedEffect(openDnsLogSignal) {
        if (openDnsLogSignal > 0) showDnsLogDialog = true
    }

    LaunchedEffect(runtime.status, runtime.connectedSinceMs) {
        if (runtime.status == VpnStatus.CONNECTED && runtime.connectedSinceMs > 0L) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val isConnected = runtime.status == VpnStatus.CONNECTED
    val isConnecting = runtime.status == VpnStatus.CONNECTING

    val uptimeText = if (isConnected && runtime.connectedSinceMs > 0L) {
        formatUptime((nowMs - runtime.connectedSinceMs).coerceAtLeast(0L) / 1000L)
    } else "00:00"

    val statusPill = when {
        isConnected -> "Đang bật" to accent
        isConnecting -> "Đang nối..." to LiquidGlassColors.GamePrimary
        runtime.status == VpnStatus.ERROR || !runtime.errorMessage.isNullOrBlank() -> "Lỗi" to LiquidGlassColors.ErrorCoral
        else -> "Đang tắt" to LiquidGlassColors.OffGlow
    }

    val activeDnsName = remember(state.prefs.activeCustomDnsId, state.prefs.dnsProvider, state.customDnsEntries) {
        state.prefs.activeCustomDnsId?.let { id ->
            state.customDnsEntries.firstOrNull { it.id == id }?.label
        } ?: state.prefs.dnsProvider.label
    }

    val subtitleText = when {
        !runtime.errorMessage.isNullOrBlank() -> runtime.errorMessage
        isConnecting -> "Đang thiết lập đường hầm ${activeMode.labelVi}..."
        isConnected && activeMode == VpnMode.DNS_FILTER -> {
            if (runtime.isDnsPaused) {
                val rem = runtime.dnsPausedRemainingSec?.let { formatUptime(it.toLong()) } ?: ""
                "Đang tạm dừng lọc DNS $rem".trim()
            } else {
                "$activeDnsName · ${state.prefs.dnsProtocol.shortLabel}"
            }
        }
        isConnected && activeMode == VpnMode.GAME_FOCUS ->
            "Chặn app nền · ${state.prefs.vpnBypassApps.size} app bỏ qua"
        isConnected && activeMode == VpnMode.WIREGUARD ->
            state.wgProfiles.activeProfile?.name ?: "Đường hầm WireGuard đang chạy"
        selectedMode == VpnMode.DNS_FILTER ->
            "$activeDnsName · ${state.prefs.dnsProtocol.shortLabel} · Sẵn sàng"
        selectedMode == VpnMode.GAME_FOCUS ->
            if (state.prefs.vpnBypassApps.isEmpty()) "Chưa chọn game bỏ qua" else "${state.prefs.vpnBypassApps.size} app bỏ qua · Sẵn sàng"
        else ->
            state.wgProfiles.activeProfile?.let { "Hồ sơ: ${it.name}" } ?: "Chưa nhập tệp WireGuard (.conf)"
    }

    // Strict vs Auto Private DNS detection (max 1 banner shown!)
    val strictHost = runtime.privateDnsConflictHost.ifBlank { state.privateDns.systemPrivateDnsHost }
    val isStrictPrivateDns = state.privateDns.isStrictMode || (runtime.privateDnsConflictActive && strictHost.isNotBlank())
    val isAutoPrivateDns = !isStrictPrivateDns && (state.privateDns.isAutoMode || runtime.privateDnsConflictActive)

    val bannerSpec: Triple<String, BannerTone, Pair<String, () -> Unit>?>? = when {
        !runtime.errorMessage.isNullOrBlank() ->
            Triple(runtime.errorMessage, BannerTone.ERROR, if (isConnected) "Ngắt VPN" to onEmergencyStop else null)
        runtime.zeroDnsPacketWarning && activeMode == VpnMode.DNS_FILTER && isConnected ->
            Triple(AegisVpnService.ZERO_DNS_WARNING_TEXT, BannerTone.WARNING, "Cài đặt" to onOpenPrivateDnsSettings)
        isStrictPrivateDns ->
            Triple(
                "Private DNS đang ép (${strictHost.ifBlank { "Strict" }}) — có thể bỏ qua bộ lọc DNS.",
                BannerTone.WARNING,
                "Tắt ngay" to onOpenPrivateDnsSettings
            )
        runtime.captivePortalDetected ->
            Triple("Wi-Fi yêu cầu đăng nhập trình duyệt (Captive Portal).", BannerTone.WARNING, "Đã hiểu" to onDismissCaptiveHint)
        runtime.lockdownVpnDetected ->
            Triple("Android đang bật Chặn kết nối không qua VPN.", BannerTone.WARNING, "Mở" to onOpenVpnSettingsDirect)
        runtime.isSystemVpnStuck ->
            Triple("Có VPN khác đang giữ kết nối hệ thống.", BannerTone.WARNING, "Mở" to onOpenSystemVpnSettings)
        isAutoPrivateDns ->
            Triple(
                "Private DNS ở chế độ Tự động — hoạt động bình thường nhưng có thể bỏ qua lọc trên một số mạng.",
                BannerTone.INFO,
                "Xem" to onOpenPrivateDnsSettings
            )
        else -> null
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            // 1. Pinned 1-line Glass Header (always clearly below status bar clock)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LDP VPN",
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
                GlassStatusPill(
                    label = statusPill.first,
                    dotColor = statusPill.second,
                    pulseDot = isConnected || isConnecting,
                    isReducedMotion = state.isReducedMotion
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 112.dp + navBarBottom
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 2. Horizontal Glass Segmented Pill (3 modes, NO stacked cards!)
                item(key = "mode_pill") {
                    val modes = listOf(VpnMode.DNS_FILTER, VpnMode.GAME_FOCUS, VpnMode.WIREGUARD)
                    val selectedIdx = modes.indexOf(selectedMode).coerceAtLeast(0)
                    GlassSegmentedPill(
                        labels = listOf("DNS & Lọc", "Game", "WireGuard"),
                        selectedIndex = selectedIdx,
                        accentForIndex = { idx ->
                            when (modes[idx]) {
                                VpnMode.DNS_FILTER -> LiquidGlassColors.DnsPrimary
                                VpnMode.GAME_FOCUS -> LiquidGlassColors.GamePrimary
                                VpnMode.WIREGUARD -> LiquidGlassColors.WgPrimary
                            }
                        },
                        testTags = listOf("mode_dns_filter", "mode_game_focus", "mode_wireguard"),
                        onSelect = { idx -> onSelectMode(modes[idx]) }
                    )
                }

                // 3. Hero Liquid Power Orb + tabular clock + 1-line real status
                item(key = "hero_orb") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LiquidPowerOrb(
                            status = runtime.status,
                            palette = palette,
                            isReducedMotion = state.isReducedMotion,
                            onClick = onTogglePower
                        )
                        Text(
                            text = uptimeText,
                            style = tabularTextStyle(
                                MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            ),
                            color = if (isConnected) LiquidGlassColors.TextPrimary else LiquidGlassColors.TextMuted
                        )
                        Text(
                            text = subtitleText,
                            color = if (!runtime.errorMessage.isNullOrBlank()) LiquidGlassColors.ErrorCoral else LiquidGlassColors.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }

            // 4. Max 1 compact Glass Warning / Info Banner
            if (bannerSpec != null) {
                item(key = "banner") {
                    GlassWarningBanner(
                        message = bannerSpec.first,
                        tone = bannerSpec.second,
                        actionLabel = bannerSpec.third?.first,
                        onAction = bannerSpec.third?.second
                    )
                }
            }

            // 5. Dynamic KPI GlassCard per mode
            item(key = "kpi_card") {
                when (selectedMode) {
                    VpnMode.DNS_FILTER -> DnsKpiGlassCard(
                        received = runtime.receivedDnsPackets,
                        blocked = runtime.totalBlocked,
                        cacheHits = runtime.cacheHits,
                        blockedAds = runtime.blockedAds,
                        blockedGambling = runtime.blockedGambling,
                        blockedAdult = runtime.blockedAdult,
                        blockedPiracy = runtime.blockedPiracy,
                        blockedPhishing = runtime.blockedPhishing,
                        blockedOther = runtime.blockedDynamic + runtime.blockedCustom,
                        accent = LiquidGlassColors.DnsPrimary
                    )
                    VpnMode.GAME_FOCUS -> GameKpiGlassCard(
                        droppedPackets = runtime.droppedBackgroundPackets,
                        bypassedCount = state.prefs.vpnBypassApps.size,
                        remainingSec = runtime.gameFocusRemainingSec,
                        isRunning = isConnected && activeMode == VpnMode.GAME_FOCUS,
                        accent = LiquidGlassColors.GamePrimary,
                        onPickApps = onOpenBypassApps,
                        onExtendOrStop = {
                            if (isConnected && activeMode == VpnMode.GAME_FOCUS) onExtendGameFocus30m()
                            else onTogglePower()
                        },
                        onStop = onTogglePower
                    )
                    VpnMode.WIREGUARD -> WireGuardKpiGlassCard(
                        rxBytes = runtime.wgRxBytes,
                        txBytes = runtime.wgTxBytes,
                        peakRxBps = runtime.wgPeakRxSpeedBps,
                        latestHandshakeMs = runtime.wgLatestHandshakeMs,
                        handshakeWarning = runtime.wgHandshakeWarning,
                        hasProfile = state.wgProfiles.activeProfile != null || state.prefs.wireGuardConfigText.isNotBlank(),
                        isConnectedWg = isConnected && activeMode == VpnMode.WIREGUARD,
                        accent = LiquidGlassColors.WgPrimary,
                        onOpenProfiles = { showWgProfilesSheet = true },
                        onReconnect = onReconnectWg
                    )
                }
            }

            // 6. 1 row of quick-action glass buttons
            item(key = "quick_actions") {
                when (selectedMode) {
                    VpnMode.DNS_FILTER -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassActionButton(
                            text = activeDnsName.substringBefore(' '),
                            icon = Icons.Rounded.Dns,
                            accentColor = accent,
                            onClick = { showDnsPickerSheet = true },
                            modifier = Modifier.weight(1f),
                            testTag = "btn_open_dns_picker"
                        )
                        GlassActionButton(
                            text = if (state.isRunningSelfTest) "Đang thử" else "Kiểm tra chặn",
                            icon = Icons.Rounded.Shield,
                            accentColor = accent,
                            filled = true,
                            isLoading = state.isRunningSelfTest,
                            onClick = onRunSelfTest,
                            modifier = Modifier.weight(1.2f),
                            testTag = "btn_live_self_test"
                        )
                        if (runtime.isActive && activeMode == VpnMode.DNS_FILTER) {
                            GlassActionButton(
                                text = if (runtime.isDnsPaused) "Bật lọc" else "Tạm 15p",
                                icon = if (runtime.isDnsPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                accentColor = if (runtime.isDnsPaused) accent else LiquidGlassColors.WarningAmber,
                                onClick = { if (runtime.isDnsPaused) onResumeDns() else onPauseDns(15) },
                                modifier = Modifier.weight(0.95f),
                                testTag = "btn_pause_resume_dns"
                            )
                        }
                    }
                    VpnMode.GAME_FOCUS -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassActionButton(
                            text = "Chọn game bỏ qua",
                            icon = Icons.Rounded.Apps,
                            accentColor = LiquidGlassColors.GamePrimary,
                            filled = state.prefs.vpnBypassApps.isEmpty(),
                            onClick = onOpenBypassApps,
                            modifier = Modifier.weight(1f),
                            testTag = "open_bypass_apps_button"
                        )
                        GlassActionButton(
                            text = if (isConnected && activeMode == VpnMode.GAME_FOCUS) "Kết thúc" else "Chơi ngay",
                            icon = if (isConnected && activeMode == VpnMode.GAME_FOCUS) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            accentColor = if (isConnected && activeMode == VpnMode.GAME_FOCUS) LiquidGlassColors.ErrorCoral else LiquidGlassColors.GamePrimary,
                            onClick = onTogglePower,
                            modifier = Modifier.weight(1f),
                            testTag = "btn_game_quick_toggle"
                        )
                    }
                    VpnMode.WIREGUARD -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassActionButton(
                            text = "Nhập .conf",
                            icon = Icons.Rounded.UploadFile,
                            accentColor = LiquidGlassColors.WgPrimary,
                            filled = state.wgProfiles.activeProfile == null && state.prefs.wireGuardConfigText.isBlank(),
                            onClick = onImportWgFile,
                            modifier = Modifier.weight(1f),
                            testTag = "wg_empty_import_file"
                        )
                        GlassActionButton(
                            text = if (state.wgProfiles.profiles.isEmpty()) "Dán cấu hình" else "Đổi hồ sơ (${state.wgProfiles.profiles.size})",
                            icon = Icons.Rounded.FolderOpen,
                            accentColor = LiquidGlassColors.WgPrimary,
                            onClick = {
                                if (state.wgProfiles.profiles.isEmpty()) {
                                    editingWgProfile = null
                                    showWgEditor = true
                                } else {
                                    showWgProfilesSheet = true
                                }
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "wg_empty_paste_config"
                        )
                    }
                }
            }

            // Inline honest self-test report when triggered
            state.dnsSelfTestResult?.let { report ->
                item(key = "self_test_report") {
                    SelfTestResultGlassCard(report = report, onDismiss = onClearSelfTest)
                }
            }
            }
        }
    }

    // Glass DNS Server Picker Sheet
    if (showDnsPickerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showDnsPickerSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xEC0D1524),
            scrimColor = LiquidGlassColors.GlassScrim
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Chọn máy chủ DNS",
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                GlassSegmentedPill(
                    labels = DnsProtocol.entries.map { it.shortLabel },
                    selectedIndex = DnsProtocol.entries.indexOf(state.prefs.dnsProtocol).coerceAtLeast(0),
                    accentForIndex = { LiquidGlassColors.DnsPrimary },
                    onSelect = { onSelectDnsProtocol(DnsProtocol.entries[it]) }
                )
                DnsProvider.entries.forEach { provider ->
                    val selected = state.prefs.activeCustomDnsId == null && state.prefs.dnsProvider == provider
                    GlassCard(
                        cornerRadius = 16.dp,
                        accentColor = LiquidGlassColors.DnsPrimary,
                        highlighted = selected,
                        fillColor = if (selected) LiquidGlassColors.DnsPrimary.copy(alpha = 0.14f) else LiquidGlassColors.GlassBase,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectDnsProvider(provider)
                                showDnsPickerSheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = provider.label,
                                    color = LiquidGlassColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${provider.primaryIp} · ${provider.noteVi}",
                                    color = LiquidGlassColors.TextMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Đang chọn", tint = LiquidGlassColors.DnsPrimary)
                            }
                        }
                    }
                }
                if (state.customDnsEntries.isNotEmpty()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    Text("DNS riêng đã lưu", color = LiquidGlassColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    state.customDnsEntries.forEach { entry ->
                        val selected = state.prefs.activeCustomDnsId == entry.id
                        GlassCard(
                            cornerRadius = 16.dp,
                            accentColor = LiquidGlassColors.InfoCyan,
                            highlighted = selected,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectCustomDns(entry.id)
                                    showDnsPickerSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.label, color = LiquidGlassColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text(entry.ipv4, color = LiquidGlassColors.TextMuted, fontSize = 13.sp)
                                }
                                TextButton(onClick = { onDeleteCustomDns(entry.id) }) {
                                    Text("Xóa", color = LiquidGlassColors.ErrorCoral, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
                GlassActionButton(
                    text = "Thêm máy chủ DNS riêng",
                    icon = Icons.Rounded.Add,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    onClick = { showCustomDnsDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Glass WireGuard Profiles Sheet
    if (showWgProfilesSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showWgProfilesSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xEC0D1524),
            scrimColor = LiquidGlassColors.GlassScrim
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Hồ sơ WireGuard",
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                WireGuardProfilesList(
                    profilesState = state.wgProfiles,
                    activeFilterDnsIp = if (state.prefs.wgForceFilterDns) state.prefs.wgFilterDnsProvider.primaryIp else null,
                    isProbing = state.isProbingWg,
                    probeMessage = state.wgProbeMessage,
                    onSelectProfile = {
                        onSelectWgProfile(it)
                        showWgProfilesSheet = false
                    },
                    onAddProfile = {
                        editingWgProfile = null
                        showWgEditor = true
                    },
                    onImportFile = onImportWgFile,
                    onEditProfile = {
                        editingWgProfile = it
                        showWgEditor = true
                    },
                    onDuplicateProfile = onDuplicateWgProfile,
                    onDeleteProfile = onDeleteWgProfile,
                    onQuickProbe = onQuickProbeWg
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showDnsLogDialog) {
        DnsLogDialog(
            enabled = state.prefs.dnsLogEnabled,
            capacity = state.prefs.dnsLogCapacity,
            entries = state.dnsLogEntries,
            topBlocked = state.dnsTopBlocked,
            topQueried = state.dnsTopQueried,
            onDialogOpenChanged = onDnsLogDialogOpenChanged,
            onToggleEnabled = onToggleDnsLogEnabled,
            onSelectCapacity = onSelectDnsLogCapacity,
            onExportTxt = onExportDnsLogTxt,
            onExportCsv = onExportDnsLogCsv,
            onClear = onClearDnsLog,
            onQuickAllow = onQuickAllowDomain,
            onQuickBlock = onQuickBlockDomain,
            onDismiss = { showDnsLogDialog = false }
        )
    }

    if (showWgEditor) {
        WireGuardProfileEditorDialog(
            existing = editingWgProfile,
            onDismiss = { showWgEditor = false; editingWgProfile = null },
            onSave = { name, region, cfg -> onSaveWgProfile(editingWgProfile?.id, name, region, cfg) }
        )
    }

    if (showCustomDnsDialog) {
        CustomDnsEditorDialog(
            existing = null,
            onSave = { name, ipv4, doh, dot -> onSaveCustomDns(null, name, ipv4, doh, dot) },
            onDismiss = { showCustomDnsDialog = false }
        )
    }
}

@Composable
private fun DnsKpiGlassCard(
    received: Long,
    blocked: Long,
    cacheHits: Long,
    blockedAds: Long,
    blockedGambling: Long,
    blockedAdult: Long,
    blockedPiracy: Long,
    blockedPhishing: Long,
    blockedOther: Long,
    accent: Color
) {
    GlassCard(
        cornerRadius = 24.dp,
        accentColor = accent,
        highlighted = blocked > 0L
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiMetricHeader("Đã nhận", received.toString(), LiquidGlassColors.TextPrimary, Modifier.weight(1f))
                KpiMetricHeader("Đã chặn", blocked.toString(), accent, Modifier.weight(1f))
                KpiMetricHeader("Cache", cacheHits.toString(), LiquidGlassColors.InfoCyan, Modifier.weight(1f))
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatGridCell("QC", blockedAds, LiquidGlassColors.DnsPrimary, Modifier.weight(1f))
                StatGridCell("Cá cược", blockedGambling, LiquidGlassColors.GamePrimary, Modifier.weight(1f))
                StatGridCell("18+", blockedAdult, LiquidGlassColors.ErrorCoral, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatGridCell("Lậu/Rác", blockedPiracy, LiquidGlassColors.GameSecondary, Modifier.weight(1f))
                StatGridCell("Lừa đảo", blockedPhishing, Color(0xFFFB7185), Modifier.weight(1f))
                StatGridCell("Khác", blockedOther, LiquidGlassColors.InfoCyan, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GameKpiGlassCard(
    droppedPackets: Long,
    bypassedCount: Int,
    remainingSec: Int?,
    isRunning: Boolean,
    accent: Color,
    onPickApps: () -> Unit,
    onExtendOrStop: () -> Unit,
    onStop: () -> Unit
) {
    val timerLabel = when {
        remainingSec != null && remainingSec > 0 -> formatUptime(remainingSec.toLong())
        isRunning -> "Vô hạn"
        else -> "--:--"
    }
    GlassCard(
        cornerRadius = 24.dp,
        accentColor = accent,
        highlighted = isRunning
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiMetricHeader("Gói nền chặn", droppedPackets.toString(), accent, Modifier.weight(1.2f))
                KpiMetricHeader("App bỏ qua", bypassedCount.toString(), LiquidGlassColors.TextPrimary, Modifier.weight(1f))
                KpiMetricHeader("Hẹn giờ", timerLabel, LiquidGlassColors.GameGlow, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassActionButton(
                    text = "Chọn app",
                    icon = Icons.Rounded.Apps,
                    accentColor = accent,
                    onClick = onPickApps,
                    modifier = Modifier.weight(1f)
                )
                GlassActionButton(
                    text = if (isRunning && remainingSec != null) "+30p" else if (isRunning) "Kết thúc" else "Bắt đầu",
                    icon = if (isRunning && remainingSec != null) Icons.Rounded.Timer else Icons.Rounded.PlayArrow,
                    accentColor = if (isRunning && remainingSec == null) LiquidGlassColors.ErrorCoral else accent,
                    onClick = if (isRunning && remainingSec == null) onStop else onExtendOrStop,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun WireGuardKpiGlassCard(
    rxBytes: Long,
    txBytes: Long,
    peakRxBps: Long,
    latestHandshakeMs: Long,
    handshakeWarning: Boolean,
    hasProfile: Boolean,
    isConnectedWg: Boolean,
    accent: Color,
    onOpenProfiles: () -> Unit,
    onReconnect: () -> Unit
) {
    val hsText = when {
        !isConnectedWg -> "Chưa nối"
        latestHandshakeMs > 0L -> "Đã bắt tay"
        else -> "Đang chờ"
    }
    GlassCard(
        cornerRadius = 24.dp,
        accentColor = accent,
        highlighted = isConnectedWg
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiMetricHeader("Rx / Tx", "${formatBytesCompact(rxBytes)}/${formatBytesCompact(txBytes)}", accent, Modifier.weight(1.25f))
                KpiMetricHeader("Peak", "${formatBytesCompact(peakRxBps)}/s", LiquidGlassColors.WgGlow, Modifier.weight(1f))
                KpiMetricHeader(
                    "Handshake",
                    hsText,
                    if (handshakeWarning) LiquidGlassColors.WarningAmber else LiquidGlassColors.TextPrimary,
                    Modifier.weight(1f)
                )
            }
            if (!hasProfile) {
                Text(
                    text = "Ứng dụng không kèm máy chủ VPN miễn phí. Hãy nhập tệp .conf của riêng bạn.",
                    color = LiquidGlassColors.TextMuted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassActionButton(
                    text = "Hồ sơ",
                    icon = Icons.Rounded.FolderOpen,
                    accentColor = accent,
                    onClick = onOpenProfiles,
                    modifier = Modifier.weight(1f)
                )
                GlassActionButton(
                    text = "Kết nối lại",
                    icon = Icons.Rounded.Refresh,
                    accentColor = accent,
                    enabled = isConnectedWg,
                    onClick = onReconnect,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun KpiMetricHeader(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = tabularTextStyle(
                MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            color = LiquidGlassColors.TextMuted,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatGridCell(
    label: String,
    count: Long,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color(0x66060C16),
        border = BorderStroke(1.dp, if (count > 0L) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.10f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = count.toString(),
                style = tabularTextStyle(
                    MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                ),
                color = if (count > 0L) accent else LiquidGlassColors.TextPrimary
            )
            Text(
                text = label,
                color = LiquidGlassColors.TextMuted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SelfTestResultGlassCard(
    report: SelfTestReport,
    onDismiss: () -> Unit
) {
    val allOk = report.passedCount == report.totalCount
    val tint = if (allOk) LiquidGlassColors.DnsPrimary else LiquidGlassColors.WarningAmber
    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("self_test_result_card"),
        cornerRadius = 20.dp,
        accentColor = tint,
        highlighted = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tự kiểm tra: ${report.passedCount}/${report.totalCount} đạt",
                    style = tabularTextStyle(MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold)),
                    color = tint
                )
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Đóng", color = LiquidGlassColors.TextSecondary, fontSize = 13.sp)
                }
            }
            Text(
                text = "Gói DNS thật đã nhận trong phiên: ${report.receivedDnsPackets}",
                color = LiquidGlassColors.TextMuted,
                fontSize = 13.sp
            )
            report.items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.categoryLabel}: ${item.domain}",
                        color = LiquidGlassColors.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.statusVi,
                        color = if (item.passed) LiquidGlassColors.DnsPrimary else LiquidGlassColors.ErrorCoral,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    accentColor: Color = LiquidGlassColors.DnsPrimary,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = LiquidGlassColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(text = subtitle, color = LiquidGlassColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        GlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            accentColor = accentColor,
            contentDescriptionText = title
        )
    }
}

internal fun formatUptime(totalSec: Long): String {
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes < 1024L) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0fK", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1fM", mb)
}
