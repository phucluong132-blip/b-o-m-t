package com.example.ui.screens

import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.QuickPreset
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.example.data.preferences.WireGuardProfile
import com.example.ui.theme.AccentDns
import com.example.ui.theme.AccentError
import com.example.ui.theme.AccentGame
import com.example.ui.theme.AccentWireGuard
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.modeAccentColor
import com.example.ui.viewmodel.MainUiState
import com.example.vpn.DnsTransport
import com.example.vpn.Ipv6Status
import com.example.vpn.PauseTimerController
import com.example.vpn.VpnStatus
import kotlinx.coroutines.delay
import java.util.Locale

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
    onApplyQuickPreset: (QuickPreset) -> Unit,
    onPauseDns: (Int) -> Unit,
    onResumeDns: () -> Unit,
    onSelectDnsProvider: (DnsProvider) -> Unit,
    onSelectSecondaryDns: (DnsProvider?) -> Unit,
    onSelectCustomDns: (String?) -> Unit,
    onSaveCustomDns: (existingId: String?, label: String, ipv4: String, dohUrl: String, dotHost: String) -> String?,
    onDeleteCustomDns: (String) -> Unit,
    onToggleDnsRace: (Boolean) -> Unit,
    onRaceDnsNow: () -> Unit,
    onSelectDnsProtocol: (DnsProtocol) -> Unit,
    onToggleBlockIpv6Leak: (Boolean) -> Unit,
    onMeasureNetwork: () -> Unit,
    onCancelDiagnostics: () -> Unit,
    onTraceDomain: (String) -> Unit,
    onCheckLeak: () -> Unit,
    onStartLivePing: (Int) -> Unit,
    onStopLivePing: () -> Unit,
    onRefreshDailyStats: () -> Unit,
    onToggleDnsLogEnabled: (Boolean) -> Unit,
    onSelectDnsLogCapacity: (Int) -> Unit,
    onExportDnsLogTxt: () -> Unit,
    onExportDnsLogCsv: () -> Unit,
    onDnsLogDialogOpenChanged: (Boolean) -> Unit,
    onClearDnsLog: () -> Unit,
    onQuickAllowDomain: (String) -> Unit,
    onQuickBlockDomain: (String) -> Unit,
    onSelectGameFocusDuration: (GameFocusDuration) -> Unit,
    onImportWgFile: () -> Unit,
    onSaveWgProfile: (existingId: String?, name: String, regionTag: String, configText: String) -> String?,
    onSelectWgProfile: (String) -> Unit,
    onDuplicateWgProfile: (String) -> Unit,
    onDeleteWgProfile: (String) -> Unit,
    onQuickProbeWg: (String) -> Unit,
    onReconnectWg: () -> Unit,
    onToggleWgFilterDns: (Boolean) -> Unit,
    onSelectWgFilterDns: (DnsProvider) -> Unit,
    onToggleWgKeepAlive: (Boolean) -> Unit,
    onSelectWgMtu: (WgMtuMode) -> Unit,
    onDismissCaptiveHint: () -> Unit
) {
    var editingWgProfile by remember { mutableStateOf<WireGuardProfile?>(null) }
    var showAddWgDialog by remember { mutableStateOf(false) }
    var showDnsLogDialog by remember { mutableStateOf(false) }
    var showCustomDnsDialog by remember { mutableStateOf(false) }
    var showTraceDialog by remember { mutableStateOf(false) }

    LaunchedEffect(openDnsLogSignal) {
        if (openDnsLogSignal > 0) showDnsLogDialog = true
    }

    val activeAccent = modeAccentColor(state.runtime.activeMode ?: state.prefs.vpnMode, isDark = true)
    var nowElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(state.runtime.status, state.runtime.sessionStartElapsedMs) {
        if (state.runtime.status == VpnStatus.CONNECTED && state.runtime.sessionStartElapsedMs > 0L) {
            while (true) {
                nowElapsedMs = SystemClock.elapsedRealtime()
                delay(1000L)
            }
        }
    }
    val sessionClockText = if (state.runtime.status == VpnStatus.CONNECTED && state.runtime.sessionStartElapsedMs > 0L) {
        val sec = ((nowElapsedMs - state.runtime.sessionStartElapsedMs) / 1000L).coerceAtLeast(0L).toInt()
        formatSessionClock(sec)
    } else null
    val matchedPreset = remember(state.prefs) { UserPreferencesRepository.matchingPreset(state.prefs) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("LDP VPN", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                        val netLabel = when {
                            state.runtime.isWaitingForNetwork && state.runtime.isActive -> "Đang chờ mạng nền..."
                            state.runtime.networkTransportLabel.isNotBlank() -> state.runtime.networkTransportLabel
                            else -> "Sẵn sàng"
                        }
                        val sub = buildString {
                            append(netLabel)
                            if (sessionClockText != null) append(" • $sessionClockText")
                            if (state.activeFocusNames.isNotEmpty()) append(" • Lịch bật")
                        }
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = if (state.runtime.isWaitingForNetwork && state.runtime.isActive) AccentGame else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    StatusPill(status = state.runtime.status, isDnsPaused = state.runtime.isDnsPaused, accent = activeAccent)
                }
            }

            if (state.runtime.lockdownVpnDetected) {
                item { LockdownVpnBanner(onOpenVpnSettings = onOpenVpnSettingsDirect) }
            }
            if (state.runtime.captivePortalDetected) {
                item { CaptivePortalBanner(onOpenBrowserHint = onDismissCaptiveHint) }
            }
            if (state.runtime.strictFailClosedBlocked) {
                item { FailClosedWarningBanner() }
            }
            if (state.runtime.isSystemVpnStuck && !state.runtime.isActive) {
                item { StuckVpnWarningBanner(onEmergencyStop = onEmergencyStop, onOpenSystemVpnSettings = onOpenSystemVpnSettings) }
            }
            if (state.runtime.privateDnsConflictActive) {
                item { PrivateDnsConflictBanner(host = state.runtime.privateDnsConflictHost, onOpenSettings = onOpenPrivateDnsSettings) }
            }

            item {
                PowerHeroSection(
                    status = state.runtime.status,
                    selectedMode = state.prefs.vpnMode,
                    isDnsPaused = state.runtime.isDnsPaused,
                    reducedMotion = state.isReducedMotion,
                    accent = activeAccent,
                    onClick = onTogglePower
                )
            }

            item {
                TelemetryStripCard(
                    state = state,
                    accent = activeAccent,
                    onPauseDns = onPauseDns,
                    onResumeDns = onResumeDns,
                    onOpenDnsLog = { showDnsLogDialog = true }
                )
            }

            item { ModeSelectorRow(selectedMode = state.prefs.vpnMode, onSelectMode = onSelectMode) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cấu hình nhanh (1 chạm)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickPreset.entries.forEach { preset ->
                            val isSelected = matchedPreset == preset
                            val chipAccent = if (preset == QuickPreset.GAMING) AccentGame else AccentDns
                            Surface(
                                color = if (isSelected) chipAccent.copy(alpha = 0.16f) else DeepSlateSurface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (isSelected) chipAccent else SubtleBorderNavy),
                                modifier = Modifier.height(48.dp).testTag("preset_chip_${preset.name.lowercase()}").clickable { onApplyQuickPreset(preset) }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                    Text(preset.labelVi, color = if (isSelected) chipAccent else TextPrimary, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (state.runtime.activeMode == VpnMode.WIREGUARD && state.runtime.status == VpnStatus.CONNECTED && state.runtime.wgHandshakeWarning) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF281B08)), border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.6f)), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().testTag("wg_handshake_warning_banner")) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.WarningAmber, contentDescription = "Cảnh báo bắt tay WireGuard", tint = AccentGame, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Chưa bắt tay với máy chủ — kiểm tra hồ sơ hoặc mạng.", color = Color(0xFFFCD34D), style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(onClick = onReconnectWg, border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.7f)), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(48.dp).testTag("wg_reconnect_button")) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Kết nối lại", tint = AccentGame, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Kết nối lại", color = AccentGame, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (!state.runtime.errorMessage.isNullOrBlank()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1215)), border = BorderStroke(1.dp, AccentError.copy(alpha = 0.55f)), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(state.runtime.errorMessage, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
                    }
                }
            }

            item {
                when (state.prefs.vpnMode) {
                    VpnMode.DNS_FILTER -> DnsQuickControlsCard(
                        state = state,
                        onSelectDns = onSelectDnsProvider,
                        onSelectProtocol = onSelectDnsProtocol,
                        onToggleRace = onToggleDnsRace,
                        onRaceDnsNow = onRaceDnsNow,
                        onToggleBlockIpv6Leak = onToggleBlockIpv6Leak,
                        onSelectCustomDns = onSelectCustomDns,
                        onAddCustomDns = { showCustomDnsDialog = true },
                        onDeleteCustomDns = onDeleteCustomDns,
                        onSelectSecondary = onSelectSecondaryDns
                    )
                    VpnMode.GAME_FOCUS -> GameFocusControlsCard(
                        selectedBypassCount = state.prefs.vpnBypassApps.size,
                        selectedDuration = state.prefs.gameFocusDuration,
                        remainingSec = state.runtime.gameFocusRemainingSec,
                        isGameFocusActive = state.runtime.activeMode == VpnMode.GAME_FOCUS && state.runtime.status == VpnStatus.CONNECTED,
                        onSelectDuration = onSelectGameFocusDuration
                    )
                    VpnMode.WIREGUARD -> WireGuardControlsCard(
                        state = state,
                        onImportFile = onImportWgFile,
                        onAddProfile = { showAddWgDialog = true },
                        onEditProfile = { editingWgProfile = it },
                        onSelectProfile = onSelectWgProfile,
                        onDuplicateProfile = onDuplicateWgProfile,
                        onDeleteProfile = onDeleteWgProfile,
                        onQuickProbe = onQuickProbeWg,
                        onToggleFilterDns = onToggleWgFilterDns,
                        onSelectFilterDns = onSelectWgFilterDns,
                        onToggleKeepAlive = onToggleWgKeepAlive,
                        onSelectMtu = onSelectWgMtu
                    )
                }
            }

            item { CompactDiagnosticsCard(state = state, accent = activeAccent, onMeasureNetwork = onMeasureNetwork, onCancelDiagnostics = onCancelDiagnostics) }

            item {
                ToolsTraceLeakAndLivePingCard(
                    state = state,
                    accent = activeAccent,
                    onOpenTraceDialog = { showTraceDialog = true },
                    onCheckLeak = onCheckLeak,
                    onStartLivePing = onStartLivePing,
                    onStopLivePing = onStopLivePing
                )
            }

            item { DailyStatsCard(state = state, onRefresh = onRefreshDailyStats) }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (showAddWgDialog) {
        WireGuardProfileEditorDialog(existing = null, onDismiss = { showAddWgDialog = false }, onSave = { name, region, text -> onSaveWgProfile(null, name, region, text) })
    }
    editingWgProfile?.let { profile ->
        WireGuardProfileEditorDialog(existing = profile, onDismiss = { editingWgProfile = null }, onSave = { name, region, text -> onSaveWgProfile(profile.id, name, region, text) })
    }
    if (showCustomDnsDialog) {
        CustomDnsEditorDialog(existing = null, onSave = { n, ip, doh, dot -> onSaveCustomDns(null, n, ip, doh, dot) }, onDismiss = { showCustomDnsDialog = false })
    }
    if (showTraceDialog) {
        DomainTraceDialog(isTracing = state.isTracingDomain, result = state.domainTraceResult, onTrace = onTraceDomain, onDismiss = { showTraceDialog = false })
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
}

@Composable
private fun PrivateDnsConflictBanner(host: String, onOpenSettings: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF281B08)), border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.65f)), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().testTag("private_dns_conflict_banner")) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Dns, contentDescription = "Xung đột Private DNS", tint = AccentGame, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("DNS riêng hệ thống đang bật", color = AccentGame, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text("${host.ifBlank { "Tự động" }} có thể bỏ qua bộ lọc LDP VPN.", color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
            OutlinedButton(onClick = onOpenSettings, border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(48.dp).testTag("banner_open_private_dns_button")) {
                Text("Mở", color = AccentGame, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StuckVpnWarningBanner(onEmergencyStop: () -> Unit, onOpenSystemVpnSettings: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF281B08)), border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.65f)), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().testTag("stuck_vpn_warning_banner")) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = "Cảnh báo VPN kẹt", tint = AccentGame, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Phát hiện VPN hệ thống đang kẹt", color = AccentGame, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Text("App đang tắt nhưng Android vẫn giữ giao diện VPN. Hãy ngắt khẩn cấp hoặc tắt trong Cài đặt VPN hệ thống.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onEmergencyStop, colors = ButtonDefaults.buttonColors(containerColor = AccentError.copy(alpha = 0.22f), contentColor = Color(0xFFFCA5A5)), border = BorderStroke(1.dp, AccentError.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("emergency_stop_vpn_button")) {
                    Text("Ngắt khẩn cấp VPN", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onOpenSystemVpnSettings, border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("open_system_vpn_settings_button")) {
                    Text("Cài đặt VPN", color = AccentGame, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(status: VpnStatus, isDnsPaused: Boolean, accent: Color) {
    val (bg, fg, label) = when {
        status == VpnStatus.CONNECTED && isDnsPaused -> Triple(AccentGame.copy(alpha = 0.16f), AccentGame, "Tạm dừng")
        status == VpnStatus.CONNECTED -> Triple(accent.copy(alpha = 0.16f), accent, "Đang bật")
        status == VpnStatus.CONNECTING -> Triple(AccentGame.copy(alpha = 0.16f), AccentGame, "Đang kết nối")
        status == VpnStatus.ERROR -> Triple(AccentError.copy(alpha = 0.18f), AccentError, "Lỗi")
        else -> Triple(ElevatedNavySurface, TextSecondary, "Đã tắt")
    }
    Surface(color = bg, shape = RoundedCornerShape(999.dp), border = BorderStroke(1.dp, fg.copy(alpha = 0.45f))) {
        Text(label, color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun PowerHeroSection(status: VpnStatus, selectedMode: VpnMode, isDnsPaused: Boolean, reducedMotion: Boolean, accent: Color, onClick: () -> Unit) {
    val isConnected = status == VpnStatus.CONNECTED
    val isConnecting = status == VpnStatus.CONNECTING
    val isError = status == VpnStatus.ERROR
    val pulseScale = if (isConnecting && !reducedMotion) {
        rememberInfiniteTransition(label = "connecting_pulse").animateFloat(
            initialValue = 0.96f, targetValue = 1.05f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "scale"
        ).value
    } else 1f
    val ringColor = when { isError -> AccentError; isConnecting -> AccentGame; isConnected && isDnsPaused -> AccentGame; isConnected -> accent; else -> TextSecondary }
    val fill = when { isError -> AccentError.copy(alpha = 0.14f); isConnecting -> AccentGame.copy(alpha = 0.14f); isConnected && isDnsPaused -> AccentGame.copy(alpha = 0.14f); isConnected -> accent.copy(alpha = 0.16f); else -> DeepSlateSurface }
    val actionDesc = if (isConnected || isConnecting) "Tắt VPN" else "Bật ${selectedMode.labelVi}"

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier.size(126.dp).scale(pulseScale).testTag("vpn_power_button").semantics { contentDescription = actionDesc }.clickable(onClick = onClick),
            shape = CircleShape, color = fill,
            border = BorderStroke(2.5.dp, ringColor.copy(alpha = if (isConnected || isError) 0.9f else 0.45f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isConnecting) CircularProgressIndicator(color = AccentGame, strokeWidth = 3.dp, modifier = Modifier.size(48.dp))
                else Icon(Icons.Outlined.PowerSettingsNew, contentDescription = actionDesc, tint = ringColor, modifier = Modifier.size(52.dp))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                isConnected && isDnsPaused -> "Đang tạm dừng lọc • Chạm để tắt hẳn"
                isConnected -> "Chạm để tắt & trả về mạng gốc"
                isConnecting -> "Đang thiết lập..."
                isError -> "Lỗi kết nối — chạm để thử lại"
                else -> "Chạm để bật ${selectedMode.labelVi}"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (isConnected || isError) ringColor else TextSecondary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TelemetryStripCard(state: MainUiState, accent: Color, onPauseDns: (Int) -> Unit, onResumeDns: () -> Unit, onOpenDnsLog: () -> Unit) {
    val runtime = state.runtime
    val displayMode = runtime.activeMode ?: state.prefs.vpnMode
    Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Số liệu trực tiếp", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                OutlinedButton(onClick = onOpenDnsLog, border = BorderStroke(1.dp, if (state.prefs.dnsLogEnabled) accent.copy(alpha = 0.65f) else SubtleBorderNavy), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(48.dp).testTag("open_dns_log_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = "Mở Nhật ký DNS", tint = if (state.prefs.dnsLogEnabled) accent else TextSecondary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nhật ký DNS", color = if (state.prefs.dnsLogEnabled) accent else TextPrimary, fontSize = 12.sp, maxLines = 1)
                }
            }
            if (runtime.isWaitingForNetwork && runtime.isActive) {
                Surface(color = Color(0xFF281B08), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth().testTag("waiting_network_banner")) {
                    Text("Đang chờ mạng nền... Sẽ tự chuyển mượt khi có Wi-Fi/4G.", color = Color(0xFFFCD34D), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(10.dp))
                }
            }
            when (displayMode) {
                VpnMode.DNS_FILTER -> {
                    val transportText = when (runtime.activeTransport) { DnsTransport.DOH -> "DoH"; DnsTransport.DOT -> "DoT"; DnsTransport.UDP_53 -> "UDP/53"; DnsTransport.TCP_53 -> "TCP/53"; DnsTransport.NONE -> state.prefs.dnsProtocol.shortLabel }
                    val dnsSuffix = if (runtime.failoverActive) " (Dự phòng)" else ""
                    InfoRow("DNS", "${runtime.activeDnsLabel.ifBlank { state.prefs.dnsProvider.label }}$dnsSuffix • $transportText")
                    InfoRow("Chặn phiên / Cache", "${runtime.totalBlocked} chặn • ${runtime.cacheHits}/${runtime.totalQueries} RAM")
                    BlockCounterGrid(runtime.blockedAds, runtime.blockedGambling, runtime.blockedAdult, runtime.blockedPiracy, runtime.blockedPhishing, runtime.blockedDynamic, runtime.blockedCustom, accent)
                    if (runtime.status == VpnStatus.CONNECTED && runtime.activeMode == VpnMode.DNS_FILTER) {
                        HorizontalDivider(color = SubtleBorderNavy)
                        if (runtime.isDnsPaused) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Tạm dừng — còn ${PauseTimerController.formatMmSs(runtime.dnsPausedRemainingSec ?: 0)}", color = AccentGame, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("dns_pause_countdown_text"))
                                Button(onClick = onResumeDns, colors = ButtonDefaults.buttonColors(containerColor = AccentDns.copy(alpha = 0.2f), contentColor = AccentDns), border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(48.dp).testTag("resume_dns_now_button")) {
                                    Icon(Icons.Outlined.PlayCircleOutline, contentDescription = "Bật lại ngay", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Bật lại", fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Outlined.PauseCircleOutline, contentDescription = "Tạm dừng lọc DNS", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                Text("Tạm dừng:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                listOf(5, 15, 30).forEach { min ->
                                    OutlinedButton(onClick = { onPauseDns(min) }, border = BorderStroke(1.dp, SubtleBorderNavy), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(48.dp).testTag("pause_dns_${min}m_button")) {
                                        Text("${min}p", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
                VpnMode.GAME_FOCUS -> {
                    val bypassCount = if (runtime.status == VpnStatus.CONNECTED) runtime.bypassedAppsCount else state.prefs.vpnBypassApps.size
                    InfoRow("Ứng dụng bỏ qua", "$bypassCount app (các app khác bị chặn)")
                    runtime.gameFocusRemainingSec?.let { InfoRow("Hẹn giờ còn lại", PauseTimerController.formatMmSs(it)) }
                }
                VpnMode.WIREGUARD -> {
                    InfoRow("Hồ sơ", runtime.wgProfileName.ifBlank { state.wgProfiles.activeProfile?.name ?: "Chưa chọn" })
                    InfoRow("Tốc độ (↓ / ↑)", "${formatSpeed(runtime.wgRxSpeedBps)} / ${formatSpeed(runtime.wgTxSpeedBps)}")
                    InfoRow("Tổng (Rx / Tx)", "${formatBytes(runtime.wgRxBytes)} / ${formatBytes(runtime.wgTxBytes)}")
                    InfoRow("Bắt tay gần nhất", formatHandshake(runtime.wgLatestHandshakeMs))
                }
            }
        }
    }
}

@Composable
private fun ModeSelectorRow(selectedMode: VpnMode, onSelectMode: (VpnMode) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VpnMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val accent = modeAccentColor(mode, isDark = true)
            val icon = when (mode) { VpnMode.DNS_FILTER -> Icons.Outlined.Dns; VpnMode.GAME_FOCUS -> Icons.Outlined.SportsEsports; VpnMode.WIREGUARD -> Icons.Outlined.VpnKey }
            Surface(
                modifier = Modifier.weight(1f).height(54.dp).testTag("mode_chip_${mode.name.lowercase()}").clickable { onSelectMode(mode) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) accent.copy(alpha = 0.16f) else DeepSlateSurface,
                border = BorderStroke(1.dp, if (selected) accent else SubtleBorderNavy)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, contentDescription = mode.labelVi, tint = if (selected) accent else TextSecondary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(mode.labelVi, color = if (selected) accent else TextPrimary, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun BlockCounterGrid(ads: Long, gambling: Long, adult: Long, piracy: Long, phishing: Long, dynamicCount: Long, custom: Long, accent: Color) {
    val cells = buildList {
        add("QC" to ads); add("Cá cược" to gambling); add("18+" to adult)
        add("Lậu/Rác" to piracy); add("Lừa đảo" to phishing)
        if (dynamicCount > 0L) add("Động" to dynamicCount)
        if (custom > 0L) add("Tự chặn" to custom)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().testTag("block_counter_grid")) {
        cells.chunked(3).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowItems.forEach { (label, count) ->
                    Surface(color = ElevatedNavySurface, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(count.toString(), color = if (count > 0L) accent else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(label, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(3 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DnsQuickControlsCard(
    state: MainUiState,
    onSelectDns: (DnsProvider) -> Unit,
    onSelectProtocol: (DnsProtocol) -> Unit,
    onToggleRace: (Boolean) -> Unit,
    onRaceDnsNow: () -> Unit,
    onToggleBlockIpv6Leak: (Boolean) -> Unit,
    onSelectCustomDns: (String?) -> Unit,
    onAddCustomDns: () -> Unit,
    onDeleteCustomDns: (String) -> Unit,
    onSelectSecondary: (DnsProvider?) -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Giao thức & Máy chủ DNS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                OutlinedButton(onClick = onRaceDnsNow, enabled = !state.runtime.isRacingDns, border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.6f)), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(48.dp).testTag("race_dns_button")) {
                    if (state.runtime.isRacingDns) CircularProgressIndicator(color = AccentDns, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else Icon(Icons.Outlined.Speed, contentDescription = "Đua DNS", tint = AccentDns, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (state.runtime.isRacingDns) "Đang đo..." else "Đua DNS", color = AccentDns, fontSize = 12.sp, maxLines = 1)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DnsProtocol.entries.forEach { proto ->
                    val selected = proto == state.prefs.dnsProtocol
                    Surface(modifier = Modifier.weight(1f).height(48.dp).testTag("dns_protocol_${proto.name.lowercase()}").clickable { onSelectProtocol(proto) }, shape = RoundedCornerShape(10.dp), color = if (selected) AccentDns.copy(alpha = 0.16f) else ElevatedNavySurface, border = BorderStroke(1.dp, if (selected) AccentDns else SubtleBorderNavy)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(proto.labelVi, color = if (selected) AccentDns else TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (!state.runtime.lastDnsRaceSummary.isNullOrBlank()) {
                Text(state.runtime.lastDnsRaceSummary, style = MaterialTheme.typography.labelSmall, color = AccentDns)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DnsProvider.entries.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { provider ->
                            val selected = state.prefs.activeCustomDnsId == null && provider == state.prefs.dnsProvider
                            Surface(modifier = Modifier.weight(1f).height(56.dp).testTag("dns_provider_${provider.name.lowercase()}").clickable { onSelectDns(provider) }, shape = RoundedCornerShape(12.dp), color = if (selected) AccentDns.copy(alpha = 0.16f) else ElevatedNavySurface, border = BorderStroke(1.dp, if (selected) AccentDns else SubtleBorderNavy)) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
                                    Text(provider.label, color = if (selected) AccentDns else TextPrimary, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(provider.primaryIp + if (provider.isFamilySafe) " • Family" else "", color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            CustomAndBackupDnsSection(
                customEntries = state.customDnsEntries,
                activeCustomDnsId = state.prefs.activeCustomDnsId,
                secondaryProvider = state.prefs.secondaryDnsProvider,
                onSelectCustomDns = onSelectCustomDns,
                onAddCustomDns = onAddCustomDns,
                onDeleteCustomDns = onDeleteCustomDns,
                onSelectSecondary = onSelectSecondary
            )
            HorizontalDivider(color = SubtleBorderNavy)
            ToggleSettingRow("Chống rò rỉ DNS IPv6 (AAAA)", "Trả NODATA tức thì cho AAAA tránh treo hoặc rò DNS", state.prefs.blockIpv6DnsLeak, "toggle_block_ipv6_leak", onToggleBlockIpv6Leak)
            ToggleSettingRow("Tự chọn DNS nhanh nhất (DNS Race)", "Ghi nhớ riêng theo Wi-Fi và 4G/5G", state.prefs.dnsRaceEnabled, "toggle_dns_race", onToggleRace)
        }
    }
}

@Composable
private fun GameFocusControlsCard(selectedBypassCount: Int, selectedDuration: GameFocusDuration, remainingSec: Int?, isGameFocusActive: Boolean, onSelectDuration: (GameFocusDuration) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bolt, contentDescription = "Tập trung Game", tint = AccentGame, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Bỏ qua $selectedBypassCount app — các app còn lại bị chặn mạng", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }
            if (selectedBypassCount == 0 && !isGameFocusActive) {
                Surface(color = Color(0xFF281B08), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.55f)), modifier = Modifier.fillMaxWidth()) {
                    Text("Hãy chọn ít nhất 1 game/ứng dụng để bỏ qua trước khi bật Tập trung Game.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFCD34D), modifier = Modifier.padding(10.dp))
                }
            }
            Text("Hẹn giờ tự mở lại mạng cho toàn máy:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GameFocusDuration.entries.forEach { d ->
                    val selected = d == selectedDuration
                    Surface(modifier = Modifier.weight(1f).height(48.dp).testTag("game_timer_${d.minutes}").clickable { onSelectDuration(d) }, shape = RoundedCornerShape(10.dp), color = if (selected) AccentGame.copy(alpha = 0.16f) else ElevatedNavySurface, border = BorderStroke(1.dp, if (selected) AccentGame else SubtleBorderNavy)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(if (d.minutes == 0) "Vô hạn" else "${d.minutes}p", color = if (selected) AccentGame else TextPrimary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
            if (remainingSec != null && remainingSec > 0) {
                Text("Còn ${PauseTimerController.formatMmSs(remainingSec)} trước khi tự mở lại mạng.", style = MaterialTheme.typography.labelSmall, color = AccentGame)
            }
        }
    }
}

@Composable
private fun WireGuardControlsCard(
    state: MainUiState,
    onImportFile: () -> Unit,
    onAddProfile: () -> Unit,
    onEditProfile: (WireGuardProfile) -> Unit,
    onSelectProfile: (String) -> Unit,
    onDuplicateProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onQuickProbe: (String) -> Unit,
    onToggleFilterDns: (Boolean) -> Unit,
    onSelectFilterDns: (DnsProvider) -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onSelectMtu: (WgMtuMode) -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Hồ sơ WireGuard (${state.wgProfiles.profiles.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            WireGuardProfilesList(
                profilesState = state.wgProfiles,
                activeFilterDnsIp = state.prefs.dnsProvider.primaryIp,
                isProbing = state.isProbingWg,
                probeMessage = state.wgProbeMessage,
                onSelectProfile = onSelectProfile,
                onAddProfile = onAddProfile,
                onImportFile = onImportFile,
                onEditProfile = onEditProfile,
                onDuplicateProfile = onDuplicateProfile,
                onDeleteProfile = onDeleteProfile,
                onQuickProbe = onQuickProbe
            )
            HorizontalDivider(color = SubtleBorderNavy)
            ToggleSettingRow("Ép DNS lọc trong WireGuard", "Chặn quảng cáo/18+/cá cược/mã độc qua Family DNS hoặc Quad9", state.prefs.wgForceFilterDns, "toggle_wg_filter_dns", onToggleFilterDns)
            if (state.prefs.wgForceFilterDns) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserPreferencesRepository.WG_FILTER_DNS_OPTIONS.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { p ->
                                val selected = p == state.prefs.wgFilterDnsProvider
                                Surface(modifier = Modifier.weight(1f).height(48.dp).clickable { onSelectFilterDns(p) }, shape = RoundedCornerShape(10.dp), color = if (selected) AccentWireGuard.copy(alpha = 0.16f) else ElevatedNavySurface, border = BorderStroke(1.dp, if (selected) AccentWireGuard else SubtleBorderNavy)) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                        Text(p.label, color = if (selected) AccentWireGuard else TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            ToggleSettingRow("Tự chèn PersistentKeepalive = 25s", "Chống rớt mạng qua 4G CGNAT khi đổi mạng hoặc tắt màn", state.prefs.wgKeepAlive25s, "toggle_wg_keepalive_25s", onToggleKeepAlive)
            Text("MTU WireGuard", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WgMtuMode.entries.forEach { m ->
                    val selected = m == state.prefs.wgMtuMode
                    Surface(modifier = Modifier.weight(1f).height(48.dp).testTag("wg_mtu_${m.name.lowercase()}").clickable { onSelectMtu(m) }, shape = RoundedCornerShape(10.dp), color = if (selected) AccentWireGuard.copy(alpha = 0.16f) else ElevatedNavySurface, border = BorderStroke(1.dp, if (selected) AccentWireGuard else SubtleBorderNavy)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(m.labelVi, color = if (selected) AccentWireGuard else TextPrimary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactDiagnosticsCard(state: MainUiState, accent: Color, onMeasureNetwork: () -> Unit, onCancelDiagnostics: () -> Unit) {
    val runtime = state.runtime
    val report = runtime.diagnosticReport
    val quality = runtime.networkQuality
    Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Chẩn đoán mạng đa tầng (${report?.targetDnsIp ?: quality?.targetDns ?: state.prefs.dnsProvider.primaryIp})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val summary = when {
                        runtime.isMeasuringNetwork -> "Đang đo đa tầng (≤ 6 giây)..."
                        report != null && !report.responded -> "Không phản hồi (mất gói 100%)"
                        report != null -> "${report.avgLatencyMs} ms • Jitter ${report.jitterMs} ms • Mất ${report.packetLossPercent}%"
                        quality == null -> "Chưa đo"
                        !quality.responded -> "Không phản hồi (mất gói 100%)"
                        else -> "${quality.avgLatencyMs} ms • Jitter ${quality.jitterMs} ms • Mất ${quality.packetLossPercent}%"
                    }
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = if (report == null && quality == null) TextMuted else AccentDns)
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (runtime.isMeasuringNetwork) {
                    OutlinedButton(onClick = onCancelDiagnostics, border = BorderStroke(1.dp, AccentError.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(48.dp).testTag("cancel_diagnostics_button")) {
                        Text("Hủy", color = AccentError, maxLines = 1)
                    }
                } else {
                    OutlinedButton(onClick = onMeasureNetwork, border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(48.dp).testTag("measure_network_button")) {
                        Icon(Icons.Outlined.NetworkCheck, contentDescription = "Chẩn đoán mạng", tint = accent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Đo", color = accent, maxLines = 1)
                    }
                }
            }
            if (report != null && !runtime.isMeasuringNetwork) {
                Surface(color = ElevatedNavySurface, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.fillMaxWidth().testTag("diagnostic_report_card")) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InfoRow("Mạng nền", "${report.networkTypeLabel} • ${report.linkInfoLabel}")
                        InfoRow("Gateway", report.gatewayLabel)
                        InfoRow("Giao thức", "UDP ${report.udpLatencyMs?.let { "${it}ms" } ?: "lỗi"} • DoH ${report.dohLatencyMs?.let { "${it}ms" } ?: "lỗi"} • DoT ${report.dotLatencyMs?.let { "${it}ms" } ?: "lỗi"}")
                        val ipv6Color = when (report.ipv6Status) { Ipv6Status.GOOD -> AccentDns; Ipv6Status.BROKEN_ROUTE -> AccentGame; Ipv6Status.IPV4_ONLY -> TextSecondary }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("IPv6", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Text(report.ipv6Status.labelVi, style = MaterialTheme.typography.bodySmall, color = ipv6Color, fontWeight = FontWeight.Medium)
                        }
                        Text(report.verdictVi, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
fun ToggleSettingRow(title: String, subtitle: String, checked: Boolean, testTag: String, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(testTag), colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = AccentDns, uncheckedThumbColor = TextSecondary, uncheckedTrackColor = ElevatedNavySurface))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Spacer(modifier = Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatSessionClock(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%02d:%02d", m, sec)
}

private fun formatHandshake(epochMs: Long): String {
    if (epochMs <= 0L) return "Chưa bắt tay"
    val agoSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when { agoSec < 60 -> "$agoSec giây trước"; agoSec < 3600 -> "${agoSec / 60} phút trước"; else -> "${agoSec / 3600} giờ trước" }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

private fun formatSpeed(bps: Long): String = if (bps <= 0L) "0 B/s" else "${formatBytes(bps)}/s"
