package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.LiquidEffectLevel
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WireGuardProfile
import com.example.ui.components.BannerTone
import com.example.ui.components.DraggableGlassSegmentedBar
import com.example.ui.components.FLOATING_TAB_BAR_CLEARANCE
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCompactActionButton
import com.example.ui.components.GlassHeaderBar
import com.example.ui.components.GlassInsetGroup
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.GlassSwitch
import com.example.ui.components.LiquidPowerOrb
import com.example.ui.components.LocalLiquidEffectLevel
import com.example.ui.components.LocalLiquidMotionAllowed
import com.example.ui.components.drawSpecularMeniscus
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.resolveGlassPalette
import com.example.ui.theme.tabularTextStyle
import com.example.ui.viewmodel.MainUiState
import com.example.vpn.AegisVpnService
import com.example.vpn.SelfTestReport
import com.example.vpn.VpnStatus
import com.example.vpn.WireGuardConfigParser
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnHomeTab(
    state: MainUiState,
    openDnsLogSignal: Int,
    actions: HomeTabActions
) {
    val runtime = state.runtime
    val selectedMode = state.prefs.vpnMode
    val activeMode = runtime.activeMode ?: selectedMode
    val palette = resolveGlassPalette(activeMode, runtime.status)
    val accent = palette.primary
    val motionAllowed = LocalLiquidMotionAllowed.current && !state.isReducedMotion
    val effectLevel = LocalLiquidEffectLevel.current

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
            Triple(runtime.errorMessage, BannerTone.ERROR, if (isConnected) "Ngắt VPN" to actions.onEmergencyStop else null)
        runtime.zeroDnsPacketWarning && activeMode == VpnMode.DNS_FILTER && isConnected ->
            Triple(AegisVpnService.ZERO_DNS_WARNING_TEXT, BannerTone.WARNING, "Cài đặt" to actions.onOpenPrivateDnsSettings)
        isStrictPrivateDns ->
            Triple(
                "Private DNS đang ép (${strictHost.ifBlank { "Strict" }}) — có thể bỏ qua bộ lọc DNS.",
                BannerTone.WARNING,
                "Tắt ngay" to actions.onOpenPrivateDnsSettings
            )
        runtime.captivePortalDetected ->
            Triple("Wi-Fi yêu cầu đăng nhập trình duyệt (Captive Portal).", BannerTone.WARNING, "Đã hiểu" to actions.onDismissCaptiveHint)
        runtime.lockdownVpnDetected ->
            Triple("Android đang bật Chặn kết nối không qua VPN.", BannerTone.WARNING, "Mở" to actions.onOpenVpnSettingsDirect)
        runtime.isSystemVpnStuck ->
            Triple("Có VPN khác đang giữ kết nối hệ thống.", BannerTone.WARNING, "Mở" to actions.onOpenSystemVpnSettings)
        isAutoPrivateDns ->
            Triple(
                "Private DNS ở chế độ Tự động — hoạt động bình thường nhưng có thể bỏ qua lọc trên một số mạng.",
                BannerTone.INFO,
                "Xem" to actions.onOpenPrivateDnsSettings
            )
        else -> null
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val homeListState = rememberLazyListState()
    val isHomeScrolled by remember {
        derivedStateOf { homeListState.firstVisibleItemIndex > 0 || homeListState.firstVisibleItemScrollOffset > 8 }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            // 1. Pinned slim 1-line Glass Header (always clearly below status bar clock)
            GlassHeaderBar(
                accentColor = accent,
                isScrolled = isHomeScrolled,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 7.dp)
            ) {
                Text(
                    text = "LDP VPN",
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp
                )
                GlassStatusPill(
                    label = statusPill.first,
                    dotColor = statusPill.second,
                    pulseDot = isConnected || isConnecting,
                    isReducedMotion = !motionAllowed
                )
            }

            LazyColumn(
                state = homeListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = FLOATING_TAB_BAR_CLEARANCE + navBarBottom
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 2. Draggable 38dp Glass Mode Bar (DNS & Lọc | Game | WireGuard)
                item(key = "mode_pill") {
                    val modes = listOf(VpnMode.DNS_FILTER, VpnMode.GAME_FOCUS, VpnMode.WIREGUARD)
                    val selectedIdx = modes.indexOf(selectedMode).coerceAtLeast(0)
                    DraggableGlassSegmentedBar(
                        labels = listOf("DNS & Lọc", "Game", "WireGuard"),
                        selectedIndex = selectedIdx,
                        accentForIndex = { idx ->
                            when (modes[idx]) {
                                VpnMode.DNS_FILTER -> LiquidGlassColors.DnsPrimary
                                VpnMode.GAME_FOCUS -> LiquidGlassColors.GamePrimary
                                VpnMode.WIREGUARD -> LiquidGlassColors.WgPrimary
                            }
                        },
                        height = 38.dp,
                        hapticEnabled = state.prefs.hapticEnabled,
                        isReducedMotion = !motionAllowed,
                        showSlidingDropletAccent = effectLevel != LiquidEffectLevel.MINIMAL,
                        isEnergeticAccent = isConnected || isConnecting,
                        testTags = listOf("mode_dns_filter", "mode_game_focus", "mode_wireguard"),
                        onSelect = { idx -> actions.onSelectMode(modes[idx]) }
                    )
                }

                // 3. Compact 164dp Hero Liquid Power Orb + tabular clock + 1-line real status
                item(key = "hero_orb") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        LiquidPowerOrb(
                            status = runtime.status,
                            palette = palette,
                            isReducedMotion = !motionAllowed,
                            hapticEnabled = state.prefs.hapticEnabled,
                            onClick = actions.onTogglePower
                        )
                        Text(
                            text = uptimeText,
                            style = tabularTextStyle(
                                MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                            ),
                            color = if (isConnected) LiquidGlassColors.TextPrimary else LiquidGlassColors.TextMuted
                        )
                        Text(
                            text = subtitleText,
                            color = if (!runtime.errorMessage.isNullOrBlank()) LiquidGlassColors.ErrorCoral else LiquidGlassColors.TextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }

                // 4. Max 1 compact 38–42dp Glass Warning / Private DNS Banner
                if (bannerSpec != null) {
                    item(key = "banner") {
                        CompactWarningBanner(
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
                        droppedPerMin = runtime.droppedBgPerMin,
                        bypassedCount = state.prefs.vpnBypassApps.size,
                        remainingSec = runtime.gameFocusRemainingSec,
                        isPaused = runtime.isGamePaused,
                        pausedRemainingSec = runtime.gamePausedRemainingSec,
                        isRunning = isConnected && activeMode == VpnMode.GAME_FOCUS,
                        accent = LiquidGlassColors.GamePrimary,
                        onPickApps = actions.onOpenBypassApps,
                        onPause5m = actions.onPauseGame5m,
                        onResumeNow = actions.onResumeGameNow,
                        onExtendOrStop = {
                            if (isConnected && activeMode == VpnMode.GAME_FOCUS) actions.onExtendGameFocus30m()
                            else actions.onTogglePower()
                        },
                        onStop = actions.onTogglePower
                    )
                    VpnMode.WIREGUARD -> WireGuardKpiGlassCard(
                        rxBytes = runtime.wgRxBytes,
                        txBytes = runtime.wgTxBytes,
                        rxSpeedBps = runtime.wgRxSpeedBps,
                        txSpeedBps = runtime.wgTxSpeedBps,
                        peakRxBps = runtime.wgPeakRxSpeedBps,
                        speedHistoryRx = runtime.wgSpeedHistoryRx,
                        latestHandshakeMs = runtime.wgLatestHandshakeMs,
                        nowMs = nowMs,
                        handshakeWarning = runtime.wgHandshakeWarning,
                        hasProfile = state.wgProfiles.activeProfile != null || state.prefs.wireGuardConfigText.isNotBlank(),
                        isConnectedWg = isConnected && activeMode == VpnMode.WIREGUARD,
                        accent = LiquidGlassColors.WgPrimary,
                        onOpenProfiles = { showWgProfilesSheet = true },
                        onReconnect = actions.onReconnectWg
                    )
                }
            }

            // 6. Compact 38dp quick-action row
            item(key = "quick_actions") {
                when (selectedMode) {
                    VpnMode.DNS_FILTER -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassCompactActionButton(
                            text = activeDnsName.substringBefore(' '),
                            icon = Icons.Rounded.Dns,
                            accentColor = accent,
                            onClick = { showDnsPickerSheet = true },
                            modifier = Modifier.weight(0.95f),
                            testTag = "btn_open_dns_picker"
                        )
                        GlassCompactActionButton(
                            text = if (state.isRunningSelfTest) "Đang thử" else "Kiểm tra chặn",
                            icon = Icons.Rounded.Shield,
                            accentColor = accent,
                            filled = true,
                            isLoading = state.isRunningSelfTest,
                            onClick = actions.onRunSelfTest,
                            modifier = Modifier.weight(1.25f),
                            testTag = "btn_live_self_test"
                        )
                        GlassCompactActionButton(
                            text = if (runtime.isDnsPaused) "Bật lọc" else "Tạm 15p",
                            icon = if (runtime.isDnsPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            accentColor = if (runtime.isDnsPaused) accent else LiquidGlassColors.WarningAmber,
                            enabled = runtime.isActive && activeMode == VpnMode.DNS_FILTER,
                            onClick = { if (runtime.isDnsPaused) actions.onResumeDns() else actions.onPauseDns(15) },
                            modifier = Modifier.weight(0.95f),
                            testTag = "btn_pause_resume_dns"
                        )
                    }
                    VpnMode.GAME_FOCUS -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassCompactActionButton(
                            text = "Chọn game bỏ qua",
                            icon = Icons.Rounded.Apps,
                            accentColor = LiquidGlassColors.GamePrimary,
                            filled = state.prefs.vpnBypassApps.isEmpty(),
                            onClick = actions.onOpenBypassApps,
                            modifier = Modifier.weight(1f),
                            testTag = "open_bypass_apps_button"
                        )
                        GlassCompactActionButton(
                            text = if (isConnected && activeMode == VpnMode.GAME_FOCUS) "Kết thúc" else "Chơi ngay",
                            icon = if (isConnected && activeMode == VpnMode.GAME_FOCUS) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            accentColor = if (isConnected && activeMode == VpnMode.GAME_FOCUS) LiquidGlassColors.ErrorCoral else LiquidGlassColors.GamePrimary,
                            onClick = actions.onTogglePower,
                            modifier = Modifier.weight(1f),
                            testTag = "btn_game_quick_toggle"
                        )
                    }
                    VpnMode.WIREGUARD -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassCompactActionButton(
                            text = "Nhập .conf",
                            icon = Icons.Rounded.UploadFile,
                            accentColor = LiquidGlassColors.WgPrimary,
                            filled = state.wgProfiles.activeProfile == null && state.prefs.wireGuardConfigText.isBlank(),
                            onClick = actions.onImportWgFile,
                            modifier = Modifier.weight(1f),
                            testTag = "wg_empty_import_file"
                        )
                        GlassCompactActionButton(
                            text = if (state.wgProfiles.profiles.isEmpty()) "Dán cấu hình" else "Hồ sơ (${state.wgProfiles.profiles.size})",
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
                    SelfTestResultGlassCard(report = report, onDismiss = actions.onClearSelfTest)
                }
            }
            }
        }
    }

    // Glass DNS Server Picker Sheet (unified GlassModalSheet)
    if (showDnsPickerSheet) {
        GlassModalSheet(
            title = "Chọn máy chủ DNS",
            subtitle = "${state.prefs.dnsProtocol.shortLabel} · $activeDnsName",
            accentColor = LiquidGlassColors.DnsPrimary,
            onDismiss = { showDnsPickerSheet = false }
        ) {
            DraggableGlassSegmentedBar(
                labels = DnsProtocol.entries.map { it.shortLabel },
                selectedIndex = DnsProtocol.entries.indexOf(state.prefs.dnsProtocol).coerceAtLeast(0),
                accentForIndex = { LiquidGlassColors.DnsPrimary },
                height = 38.dp,
                hapticEnabled = state.prefs.hapticEnabled,
                isReducedMotion = state.isReducedMotion,
                onSelect = { actions.onSelectDnsProtocol(DnsProtocol.entries[it]) }
            )
            DnsProvider.entries.forEach { provider ->
                val selected = state.prefs.activeCustomDnsId == null && state.prefs.dnsProvider == provider
                GlassCard(
                    cornerRadius = 16.dp,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    highlighted = selected,
                    fillColor = if (selected) LiquidGlassColors.DnsPrimary.copy(alpha = 0.16f) else LiquidGlassColors.GlassBase,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            actions.onSelectDnsProvider(provider)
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
                HorizontalDivider(thickness = 0.5.dp, color = LiquidGlassColors.GlassHairline)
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
                                actions.onSelectCustomDns(entry.id)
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
                            TextButton(onClick = { actions.onDeleteCustomDns(entry.id) }) {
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
        }
    }

    // Glass WireGuard Profiles Sheet (unified GlassModalSheet)
    if (showWgProfilesSheet) {
        GlassModalSheet(
            title = "Hồ sơ WireGuard",
            subtitle = "${state.wgProfiles.profiles.size} hồ sơ đã lưu",
            accentColor = LiquidGlassColors.WgPrimary,
            onDismiss = { showWgProfilesSheet = false }
        ) {
            WireGuardProfilesList(
                profilesState = state.wgProfiles,
                activeFilterDnsIp = if (state.prefs.wgForceFilterDns) state.prefs.wgFilterDnsProvider.primaryIp else null,
                isProbing = state.isProbingWg,
                probeMessage = state.wgProbeMessage,
                onSelectProfile = {
                    actions.onSelectWgProfile(it)
                    showWgProfilesSheet = false
                },
                onAddProfile = {
                    editingWgProfile = null
                    showWgEditor = true
                },
                onImportFile = actions.onImportWgFile,
                onEditProfile = {
                    editingWgProfile = it
                    showWgEditor = true
                },
                onDuplicateProfile = actions.onDuplicateWgProfile,
                onRenameProfile = actions.onRenameWgProfile,
                onExportProfile = actions.onExportWgConfig,
                onDeleteProfile = actions.onDeleteWgProfile,
                onQuickProbe = actions.onQuickProbeWg
            )
        }
    }

    if (showDnsLogDialog) {
        DnsLogDialog(
            enabled = state.prefs.dnsLogEnabled,
            capacity = state.prefs.dnsLogCapacity,
            entries = state.dnsLogEntries,
            topBlocked = state.dnsTopBlocked,
            topQueried = state.dnsTopQueried,
            onDialogOpenChanged = actions.onDnsLogDialogOpenChanged,
            onToggleEnabled = actions.onToggleDnsLogEnabled,
            onSelectCapacity = actions.onSelectDnsLogCapacity,
            onExportTxt = actions.onExportDnsLogTxt,
            onExportCsv = actions.onExportDnsLogCsv,
            onClear = actions.onClearDnsLog,
            onQuickAllow = actions.onQuickAllowDomain,
            onQuickBlock = actions.onQuickBlockDomain,
            onDismiss = { showDnsLogDialog = false }
        )
    }

    if (showWgEditor) {
        WireGuardProfileEditorDialog(
            existing = editingWgProfile,
            onDismiss = { showWgEditor = false; editingWgProfile = null },
            onSave = { name, region, cfg -> actions.onSaveWgProfile(editingWgProfile?.id, name, region, cfg) }
        )
    }

    if (showCustomDnsDialog) {
        CustomDnsEditorDialog(
            existing = null,
            onSave = { name, ipv4, doh, dot -> actions.onSaveCustomDns(null, name, ipv4, doh, dot) },
            onDismiss = { showCustomDnsDialog = false }
        )
    }
}

@Composable
private fun CompactWarningBanner(
    message: String,
    tone: BannerTone,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    val accent = when (tone) {
        BannerTone.ERROR -> LiquidGlassColors.ErrorCoral
        BannerTone.WARNING -> LiquidGlassColors.WarningAmber
        BannerTone.INFO -> LiquidGlassColors.InfoCyan
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.13f))
            .drawWithContent {
                drawContent()
                drawSpecularMeniscus(
                    cornerRadiusPx = 12.dp.toPx(),
                    accentColor = accent,
                    highlighted = tone != BannerTone.INFO,
                    strokeWidthPx = 0.75.dp.toPx(),
                    topHighlightAlpha = 0.22f,
                    rimTopLeftAlpha = 0.34f,
                    rimMidAlpha = 0.05f,
                    rimBottomRightAlpha = 0.34f
                )
            }
            .testTag("home_warning_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(accent, RoundedCornerShape(50))
            )
            Text(
                text = message,
                color = LiquidGlassColors.TextPrimary.copy(alpha = 0.94f),
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 32.dp)
                ) {
                    Text(
                        text = actionLabel,
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Seamless 3x3 bento glass KPI grid divided by 0.5dp hairlines (zero nested dark boxes).
 */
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
    val hairline = Color.White.copy(alpha = 0.08f)
    GlassInsetGroup(
        accentColor = accent,
        borderColor = if (blocked > 0L) accent.copy(alpha = 0.42f) else Color.Transparent,
        cornerRadius = 20.dp
    ) {
        // Row 1: Primary metrics
        BentoRow(hairline = hairline) {
            BentoCell("Đã nhận", received.toString(), LiquidGlassColors.TextPrimary, Modifier.weight(1f), primary = true)
            BentoVerticalDivider(hairline)
            BentoCell("Đã chặn", blocked.toString(), accent, Modifier.weight(1f), primary = true)
            BentoVerticalDivider(hairline)
            BentoCell("Cache", cacheHits.toString(), LiquidGlassColors.InfoCyan, Modifier.weight(1f), primary = true)
        }
        HorizontalDivider(thickness = 0.5.dp, color = hairline)
        // Row 2: Categories 1-3
        BentoRow(hairline = hairline) {
            BentoCell("QC", blockedAds.toString(), if (blockedAds > 0L) LiquidGlassColors.DnsPrimary else LiquidGlassColors.TextPrimary, Modifier.weight(1f))
            BentoVerticalDivider(hairline)
            BentoCell("Cá cược", blockedGambling.toString(), if (blockedGambling > 0L) LiquidGlassColors.GamePrimary else LiquidGlassColors.TextPrimary, Modifier.weight(1f))
            BentoVerticalDivider(hairline)
            BentoCell("18+", blockedAdult.toString(), if (blockedAdult > 0L) LiquidGlassColors.ErrorCoral else LiquidGlassColors.TextPrimary, Modifier.weight(1f))
        }
        HorizontalDivider(thickness = 0.5.dp, color = hairline)
        // Row 3: Categories 4-5 + Other
        BentoRow(hairline = hairline) {
            BentoCell("Lậu/Rác", blockedPiracy.toString(), if (blockedPiracy > 0L) LiquidGlassColors.GameSecondary else LiquidGlassColors.TextPrimary, Modifier.weight(1f))
            BentoVerticalDivider(hairline)
            BentoCell("Lừa đảo", blockedPhishing.toString(), if (blockedPhishing > 0L) Color(0xFFFB7185) else LiquidGlassColors.TextPrimary, Modifier.weight(1f))
            BentoVerticalDivider(hairline)
            BentoCell("Khác", blockedOther.toString(), if (blockedOther > 0L) LiquidGlassColors.InfoCyan else LiquidGlassColors.TextPrimary, Modifier.weight(1f))
        }
    }
}

@Composable
private fun GameKpiGlassCard(
    droppedPackets: Long,
    droppedPerMin: Int,
    bypassedCount: Int,
    remainingSec: Int?,
    isPaused: Boolean,
    pausedRemainingSec: Int?,
    isRunning: Boolean,
    accent: Color,
    onPickApps: () -> Unit,
    onPause5m: () -> Unit,
    onResumeNow: () -> Unit,
    onExtendOrStop: () -> Unit,
    onStop: () -> Unit
) {
    val hairline = Color.White.copy(alpha = 0.08f)
    val timerLabel = when {
        isPaused && pausedRemainingSec != null -> "Nghỉ ${formatUptime(pausedRemainingSec.toLong())}"
        remainingSec != null && remainingSec > 0 -> formatUptime(remainingSec.toLong())
        isRunning -> "Vô hạn"
        else -> "--:--"
    }
    GlassInsetGroup(
        accentColor = if (isPaused) LiquidGlassColors.WarningAmber else accent,
        borderColor = when {
            isPaused -> LiquidGlassColors.WarningAmber.copy(alpha = 0.50f)
            isRunning -> accent.copy(alpha = 0.44f)
            else -> Color.Transparent
        },
        cornerRadius = 20.dp
    ) {
        BentoRow(hairline = hairline) {
            BentoCell(
                label = if (isRunning) "${droppedPerMin} gói nền/p" else "Gói nền chặn",
                value = droppedPackets.toString(),
                valueColor = accent,
                modifier = Modifier.weight(1.15f),
                primary = true
            )
            BentoVerticalDivider(hairline)
            BentoCell("App bỏ qua", bypassedCount.toString(), LiquidGlassColors.TextPrimary, Modifier.weight(0.9f), primary = true)
            BentoVerticalDivider(hairline)
            BentoCell(
                if (isPaused) "Tạm nghỉ" else "Hẹn giờ",
                timerLabel,
                if (isPaused) LiquidGlassColors.WarningAmber else LiquidGlassColors.GameGlow,
                Modifier.weight(1.1f),
                primary = true
            )
        }
        if (bypassedCount == 1) {
            HorizontalDivider(thickness = 0.5.dp, color = hairline)
            Text(
                text = "Gợi ý: Bạn chỉ mới bỏ qua 1 app. Thêm Discord, Zalo hoặc Messenger để không mất liên lạc khi chơi.",
                color = LiquidGlassColors.WarningAmber,
                fontSize = 11.sp,
                lineHeight = 14.5.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isRunning) {
                GlassCompactActionButton(
                    text = if (isPaused) "Khóa lại" else "Tạm nghỉ 5p",
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    accentColor = if (isPaused) accent else LiquidGlassColors.WarningAmber,
                    filled = isPaused,
                    onClick = if (isPaused) onResumeNow else onPause5m,
                    modifier = Modifier.weight(1.05f),
                    testTag = "btn_game_pause_resume"
                )
            } else {
                GlassCompactActionButton(
                    text = "Chọn app",
                    icon = Icons.Rounded.Apps,
                    accentColor = accent,
                    onClick = onPickApps,
                    modifier = Modifier.weight(1f)
                )
            }
            GlassCompactActionButton(
                text = if (isRunning && remainingSec != null) "+30p" else if (isRunning) "Kết thúc" else "Bắt đầu",
                icon = if (isRunning && remainingSec != null) Icons.Rounded.Timer else Icons.Rounded.PlayArrow,
                accentColor = if (isRunning && remainingSec == null) LiquidGlassColors.ErrorCoral else accent,
                onClick = if (isRunning && remainingSec == null) onStop else onExtendOrStop,
                modifier = Modifier.weight(0.95f)
            )
        }
    }
}

@Composable
private fun WireGuardKpiGlassCard(
    rxBytes: Long,
    txBytes: Long,
    rxSpeedBps: Long,
    txSpeedBps: Long,
    peakRxBps: Long,
    speedHistoryRx: List<Long>,
    latestHandshakeMs: Long,
    nowMs: Long,
    handshakeWarning: Boolean,
    hasProfile: Boolean,
    isConnectedWg: Boolean,
    accent: Color,
    onOpenProfiles: () -> Unit,
    onReconnect: () -> Unit
) {
    val hairline = Color.White.copy(alpha = 0.08f)
    val hsText = if (!isConnectedWg) {
        "Chưa nối"
    } else {
        WireGuardConfigParser.formatHandshakeAgeVi(latestHandshakeMs, nowMs)
    }
    GlassInsetGroup(
        accentColor = if (handshakeWarning && isConnectedWg) LiquidGlassColors.WarningAmber else accent,
        borderColor = when {
            handshakeWarning && isConnectedWg -> LiquidGlassColors.WarningAmber.copy(alpha = 0.50f)
            isConnectedWg -> accent.copy(alpha = 0.44f)
            else -> Color.Transparent
        },
        cornerRadius = 20.dp
    ) {
        BentoRow(hairline = hairline) {
            BentoCell("Rx / Tx", "${formatBytesCompact(rxBytes)}/${formatBytesCompact(txBytes)}", accent, Modifier.weight(1.25f), primary = true)
            BentoVerticalDivider(hairline)
            BentoCell("Peak", "${formatBytesCompact(peakRxBps)}/s", LiquidGlassColors.WgGlow, Modifier.weight(0.95f), primary = true)
            BentoVerticalDivider(hairline)
            BentoCell(
                "Bắt tay",
                hsText,
                if (handshakeWarning && isConnectedWg) LiquidGlassColors.WarningAmber else LiquidGlassColors.TextPrimary,
                Modifier.weight(1.05f),
                primary = true
            )
        }
        if (isConnectedWg) {
            HorizontalDivider(thickness = 0.5.dp, color = hairline)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "↓ ${formatBytesCompact(rxSpeedBps)}/s  ·  ↑ ${formatBytesCompact(txSpeedBps)}/s",
                        style = tabularTextStyle(MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium)),
                        color = LiquidGlassColors.TextSecondary
                    )
                    if (handshakeWarning) {
                        Box(
                            modifier = Modifier
                                .background(LiquidGlassColors.WarningAmber.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Mất bắt tay >3p",
                                color = LiquidGlassColors.WarningAmber,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                WgMiniSparkline(
                    samples = speedHistoryRx,
                    accent = if (handshakeWarning) LiquidGlassColors.WarningAmber else accent,
                    modifier = Modifier.fillMaxWidth().height(26.dp)
                )
            }
        }
        if (!hasProfile) {
            HorizontalDivider(thickness = 0.5.dp, color = hairline)
            Text(
                text = "Không kèm máy chủ miễn phí — hãy nhập tệp .conf của riêng bạn.",
                color = LiquidGlassColors.TextMuted,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassCompactActionButton(
                text = "Hồ sơ",
                icon = Icons.Rounded.FolderOpen,
                accentColor = accent,
                onClick = onOpenProfiles,
                modifier = Modifier.weight(1f)
            )
            GlassCompactActionButton(
                text = "Kết nối lại",
                icon = Icons.Rounded.Refresh,
                accentColor = if (handshakeWarning && isConnectedWg) LiquidGlassColors.WarningAmber else accent,
                filled = handshakeWarning && isConnectedWg,
                enabled = isConnectedWg,
                onClick = onReconnect,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun WgMiniSparkline(
    samples: List<Long>,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val norm = remember(samples) { WireGuardConfigParser.computeSparklineNormalized(samples) }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val padY = 2.dp.toPx()
        val usableH = (h - padY * 2f).coerceAtLeast(1f)
        if (norm.size < 2) {
            drawLine(
                color = accent.copy(alpha = 0.30f),
                start = Offset(0f, h - padY),
                end = Offset(w, h - padY),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            return@Canvas
        }
        val stepX = w / (norm.size - 1).toFloat()
        val linePath = Path()
        val fillPath = Path()
        norm.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = h - padY - (v.coerceIn(0f, 1f) * usableH)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.02f))
            )
        )
        drawPath(
            path = linePath,
            color = accent.copy(alpha = 0.92f),
            style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun BentoRow(
    @Suppress("UNUSED_PARAMETER") hairline: Color,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun BentoVerticalDivider(color: Color) {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .height(34.dp)
            .background(color)
    )
}

@Composable
private fun BentoCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = value,
            style = tabularTextStyle(
                MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (primary) 16.5.sp else 15.sp,
                    fontWeight = FontWeight.Bold
                )
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            color = LiquidGlassColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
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
    hapticEnabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = LiquidGlassColors.TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(text = subtitle, color = LiquidGlassColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        GlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            accentColor = accentColor,
            hapticEnabled = hapticEnabled,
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
