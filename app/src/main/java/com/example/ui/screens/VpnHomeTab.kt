package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.preferences.VpnMode
import com.example.data.preferences.WgMtuMode
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberEmeraldDim
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MainUiState
import com.example.vpn.DnsTransport
import com.example.vpn.VpnStatus
import java.util.Locale

@Composable
fun VpnHomeTab(
    state: MainUiState,
    onTogglePower: () -> Unit,
    onEmergencyStop: () -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onApplyHighSecurity: () -> Unit,
    onSelectMode: (VpnMode) -> Unit,
    onSelectDnsProvider: (DnsProvider) -> Unit,
    onToggleDnsRace: (Boolean) -> Unit,
    onRaceDnsNow: () -> Unit,
    onTogglePreferDoh: (Boolean) -> Unit,
    onToggleBlockIpv6Leak: (Boolean) -> Unit,
    onMeasureNetwork: () -> Unit,
    onSelectGameFocusDuration: (GameFocusDuration) -> Unit,
    onImportWgFile: () -> Unit,
    onSaveWgPaste: (String, String) -> Boolean,
    onClearWgConfig: () -> Unit,
    onReconnectWg: () -> Unit,
    onToggleWgFilterDns: (Boolean) -> Unit,
    onSelectWgFilterDns: (DnsProvider) -> Unit,
    onToggleWgKeepAlive: (Boolean) -> Unit,
    onSelectWgMtu: (WgMtuMode) -> Unit
) {
    var showPasteWgDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "LDP VPN",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        val netLabel = state.runtime.networkTransportLabel.ifBlank { "Sẵn sàng" }
                        Text(
                            text = "AMOLED • $netLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    StatusPill(status = state.runtime.status)
                }
            }

            if (state.runtime.isSystemVpnStuck && !state.runtime.isActive) {
                item {
                    StuckVpnWarningBanner(
                        onEmergencyStop = onEmergencyStop,
                        onOpenSystemVpnSettings = onOpenSystemVpnSettings
                    )
                }
            }

            item {
                PowerHeroSection(
                    status = state.runtime.status,
                    selectedMode = state.prefs.vpnMode,
                    onClick = onTogglePower
                )
            }

            item {
                ModeSelectorRow(
                    selectedMode = state.prefs.vpnMode,
                    onSelectMode = onSelectMode
                )
            }

            item {
                Button(
                    onClick = onApplyHighSecurity,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberEmeraldDim,
                        contentColor = CyberEmerald
                    ),
                    border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("high_security_preset_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = "Bảo mật cao 1 chạm",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Bảo mật cao (1 chạm): Family DNS + DoH + 5 nhóm lọc",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (state.runtime.activeMode == VpnMode.WIREGUARD &&
                state.runtime.status == VpnStatus.CONNECTED &&
                state.runtime.wgHandshakeWarning
            ) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF2B2009)),
                        border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("wg_handshake_warning_banner")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = "Cảnh báo bắt tay WireGuard",
                                    tint = CyberAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Chưa bắt tay với máy chủ — kiểm tra file .conf hoặc mạng.",
                                    color = Color(0xFFFCD34D),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onReconnectWg,
                                border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.height(48.dp).testTag("wg_reconnect_button")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Kết nối lại", tint = CyberAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Kết nối lại", color = CyberAmber, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (!state.runtime.errorMessage.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1414)),
                        border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.runtime.errorMessage,
                            color = Color(0xFFFCA5A5),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            item {
                LiveStatusCard(
                    state = state,
                    onMeasureNetwork = onMeasureNetwork
                )
            }

            item {
                when (state.prefs.vpnMode) {
                    VpnMode.DNS_FILTER -> DnsQuickControlsCard(
                        selectedProvider = state.prefs.dnsProvider,
                        dnsRaceEnabled = state.prefs.dnsRaceEnabled,
                        isRacingDns = state.runtime.isRacingDns,
                        lastDnsRaceSummary = state.runtime.lastDnsRaceSummary,
                        preferDoh = state.prefs.preferDoh,
                        blockIpv6Leak = state.prefs.blockIpv6DnsLeak,
                        onSelectDns = onSelectDnsProvider,
                        onToggleRace = onToggleDnsRace,
                        onRaceDnsNow = onRaceDnsNow,
                        onToggleDoh = onTogglePreferDoh,
                        onToggleBlockIpv6Leak = onToggleBlockIpv6Leak
                    )
                    VpnMode.GAME_FOCUS -> GameFocusControlsCard(
                        selectedBypassCount = state.prefs.vpnBypassApps.size,
                        selectedDuration = state.prefs.gameFocusDuration,
                        remainingSec = state.runtime.gameFocusRemainingSec,
                        isGameFocusActive = state.runtime.activeMode == VpnMode.GAME_FOCUS &&
                            state.runtime.status == VpnStatus.CONNECTED,
                        onSelectDuration = onSelectGameFocusDuration
                    )
                    VpnMode.WIREGUARD -> WireGuardControlsCard(
                        profileName = state.prefs.wireGuardProfileName,
                        hasConfig = state.prefs.wireGuardConfigText.isNotBlank(),
                        bypassCount = state.prefs.vpnBypassApps.size,
                        forceFilterDns = state.prefs.wgForceFilterDns,
                        filterDnsProvider = state.prefs.wgFilterDnsProvider,
                        keepAlive25s = state.prefs.wgKeepAlive25s,
                        mtuMode = state.prefs.wgMtuMode,
                        onImportFile = onImportWgFile,
                        onOpenPaste = { showPasteWgDialog = true },
                        onClear = onClearWgConfig,
                        onToggleFilterDns = onToggleWgFilterDns,
                        onSelectFilterDns = onSelectWgFilterDns,
                        onToggleKeepAlive = onToggleWgKeepAlive,
                        onSelectMtu = onSelectWgMtu
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (showPasteWgDialog) {
        PasteWireGuardDialog(
            initialName = state.prefs.wireGuardProfileName,
            initialText = state.prefs.wireGuardConfigText,
            onDismiss = { showPasteWgDialog = false },
            onSave = { name, text ->
                if (onSaveWgPaste(name, text)) {
                    showPasteWgDialog = false
                }
            }
        )
    }
}

@Composable
private fun StuckVpnWarningBanner(
    onEmergencyStop: () -> Unit,
    onOpenSystemVpnSettings: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2B2009)),
        border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.65f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("stuck_vpn_warning_banner")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = "Cảnh báo VPN kẹt",
                    tint = CyberAmber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Phát hiện VPN hệ thống đang kẹt",
                    color = CyberAmber,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "App đang tắt nhưng Android vẫn giữ giao diện VPN (Always-on hoặc tun0 cũ). Hãy ngắt khẩn cấp hoặc tắt trong Cài đặt VPN hệ thống.",
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onEmergencyStop,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlertCrimson.copy(alpha = 0.22f),
                        contentColor = Color(0xFFFCA5A5)
                    ),
                    border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("emergency_stop_vpn_button")
                ) {
                    Text("Ngắt khẩn cấp VPN", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenSystemVpnSettings,
                    border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("open_system_vpn_settings_button")
                ) {
                    Text("Cài đặt VPN", color = CyberAmber, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(status: VpnStatus) {
    val (bg, fg, label) = when (status) {
        VpnStatus.CONNECTED -> Triple(CyberEmeraldDim, CyberEmerald, "Đang bật")
        VpnStatus.CONNECTING -> Triple(Color(0xFF261E0D), CyberAmber, "Đang kết nối")
        VpnStatus.ERROR -> Triple(Color(0xFF2A1414), AlertCrimson, "Lỗi")
        VpnStatus.DISCONNECTED -> Triple(ElevatedNavySurface, TextSecondary, "Đã tắt")
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun PowerHeroSection(
    status: VpnStatus,
    selectedMode: VpnMode,
    onClick: () -> Unit
) {
    val isConnected = status == VpnStatus.CONNECTED
    val isConnecting = status == VpnStatus.CONNECTING
    val accent = when {
        isConnected -> CyberEmerald
        isConnecting -> CyberAmber
        else -> TextSecondary
    }
    val fill = when {
        isConnected -> CyberEmeraldDim
        isConnecting -> Color(0xFF261E0D)
        else -> DeepSlateSurface
    }
    val actionDesc = if (isConnected || isConnecting) "Tắt VPN" else "Bật ${selectedMode.labelVi}"

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier
                .size(132.dp)
                .testTag("vpn_power_button")
                .semantics { contentDescription = actionDesc }
                .clickable(onClick = onClick),
            shape = CircleShape,
            color = fill,
            border = BorderStroke(2.5.dp, accent.copy(alpha = if (isConnected) 0.9f else 0.45f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        color = CyberAmber,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(48.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PowerSettingsNew,
                        contentDescription = actionDesc,
                        tint = accent,
                        modifier = Modifier.size(54.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                isConnected -> "Chạm để tắt & trả về mạng gốc"
                isConnecting -> "Đang thiết lập..."
                else -> "Chạm để bật ${selectedMode.labelVi}"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (isConnected) CyberEmerald else TextSecondary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ModeSelectorRow(
    selectedMode: VpnMode,
    onSelectMode: (VpnMode) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VpnMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val icon = when (mode) {
                VpnMode.DNS_FILTER -> Icons.Outlined.Dns
                VpnMode.GAME_FOCUS -> Icons.Outlined.SportsEsports
                VpnMode.WIREGUARD -> Icons.Outlined.VpnKey
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .testTag("mode_chip_${mode.name.lowercase()}")
                    .clickable { onSelectMode(mode) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) CyberEmeraldDim else DeepSlateSurface,
                border = BorderStroke(1.dp, if (selected) CyberEmerald else SubtleBorderNavy)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = mode.labelVi,
                        tint = if (selected) CyberEmerald else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = mode.labelVi,
                        color = if (selected) CyberEmerald else TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveStatusCard(
    state: MainUiState,
    onMeasureNetwork: () -> Unit
) {
    val runtime = state.runtime
    val quality = runtime.networkQuality

    Card(
        colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
        border = BorderStroke(1.dp, SubtleBorderNavy),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Trạng thái thực tế",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            when (runtime.activeMode ?: state.prefs.vpnMode) {
                VpnMode.DNS_FILTER -> {
                    val transportText = when (runtime.activeTransport) {
                        DnsTransport.DOH -> "DoH (Mã hóa)"
                        DnsTransport.UDP_53 -> "UDP/53 (Dự phòng)"
                        DnsTransport.NONE -> "Chưa chạy"
                    }
                    InfoRow("DNS đang dùng", "${runtime.activeDnsLabel.ifBlank { state.prefs.dnsProvider.label }} (${runtime.activeDnsIp.ifBlank { state.prefs.dnsProvider.primaryIp }})")
                    InfoRow("Giao thức", transportText)
                    InfoRow("Tổng chặn phiên này", "${runtime.totalBlocked} truy vấn (NXDOMAIN)")
                    Text(
                        text = "QC ${runtime.blockedAds} • Cờ bạc ${runtime.blockedGambling} • 18+ ${runtime.blockedAdult} • Lậu/Rác ${runtime.blockedPiracy} • Lừa đảo ${runtime.blockedPhishing}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    InfoRow("Cache RAM hit", "${runtime.cacheHits} / ${runtime.totalQueries}")
                }
                VpnMode.GAME_FOCUS -> {
                    val bypassCount = if (runtime.status == VpnStatus.CONNECTED) {
                        runtime.bypassedAppsCount
                    } else {
                        state.prefs.vpnBypassApps.size
                    }
                    InfoRow("Ứng dụng được bỏ qua", "$bypassCount app")
                    InfoRow("Ứng dụng còn lại", "Chặn mạng (0.0.0.0/0, ::/0)")
                    runtime.gameFocusRemainingSec?.let { sec ->
                        InfoRow("Tự tắt sau", "${(sec + 59) / 60} phút")
                    }
                    Text(
                        text = "Đang chặn mạng tất cả ứng dụng khác — chỉ các ứng dụng đã bỏ qua được truy cập internet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (runtime.status == VpnStatus.CONNECTED) CyberAmber else TextSecondary
                    )
                }
                VpnMode.WIREGUARD -> {
                    val bypassCount = if (runtime.status == VpnStatus.CONNECTED) {
                        runtime.bypassedAppsCount
                    } else {
                        state.prefs.vpnBypassApps.size
                    }
                    InfoRow("Định tuyến", "Tất cả app (bỏ qua $bypassCount app)")
                    InfoRow("Endpoint", runtime.wgEndpoint.ifBlank { "Chưa kết nối" })
                    InfoRow("Bắt tay gần nhất", formatHandshake(runtime.wgLatestHandshakeMs))
                    InfoRow("Lưu lượng (Rx / Tx)", "${formatBytes(runtime.wgRxBytes)} / ${formatBytes(runtime.wgTxBytes)}")
                    if (runtime.activeDnsIp.isNotBlank()) {
                        InfoRow("DNS hầm WG", runtime.activeDnsIp)
                    }
                }
            }

            HorizontalDivider(color = SubtleBorderNavy)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kiểm tra mạng trước trận (${quality?.targetDns ?: state.prefs.dnsProvider.primaryIp})",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    val summary = when {
                        runtime.isMeasuringNetwork -> "Đang gửi truy vấn đo thật..."
                        quality == null -> "Chưa đo"
                        !quality.responded -> "Không phản hồi (mất gói 100%)"
                        else -> "${quality.avgLatencyMs} ms • Jitter ${quality.jitterMs} ms • Mất ${quality.packetLossPercent}%"
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = when {
                            quality == null -> TextMuted
                            !quality.responded || quality.packetLossPercent >= 20 -> AlertCrimson
                            (quality.jitterMs ?: 0) >= 35 -> CyberAmber
                            else -> CyberEmerald
                        }
                    )
                    if (quality != null && quality.verdictVi.isNotBlank() && !runtime.isMeasuringNetwork) {
                        Text(
                            text = quality.verdictVi,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onMeasureNetwork,
                    enabled = !runtime.isMeasuringNetwork,
                    border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.height(48.dp).testTag("measure_network_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NetworkCheck,
                        contentDescription = "Kiểm tra mạng trước trận",
                        tint = CyberEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kiểm tra", color = CyberEmerald, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DnsQuickControlsCard(
    selectedProvider: DnsProvider,
    dnsRaceEnabled: Boolean,
    isRacingDns: Boolean,
    lastDnsRaceSummary: String?,
    preferDoh: Boolean,
    blockIpv6Leak: Boolean,
    onSelectDns: (DnsProvider) -> Unit,
    onToggleRace: (Boolean) -> Unit,
    onRaceDnsNow: () -> Unit,
    onToggleDoh: (Boolean) -> Unit,
    onToggleBlockIpv6Leak: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
        border = BorderStroke(1.dp, SubtleBorderNavy),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Máy chủ DNS & Family DNS",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                OutlinedButton(
                    onClick = onRaceDnsNow,
                    enabled = !isRacingDns,
                    border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.height(48.dp).testTag("race_dns_button")
                ) {
                    if (isRacingDns) {
                        CircularProgressIndicator(color = CyberEmerald, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Outlined.Speed, contentDescription = "Đua DNS", tint = CyberEmerald, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRacingDns) "Đang đo..." else "Đua DNS", color = CyberEmerald, fontSize = 12.sp, maxLines = 1)
                }
            }
            if (!lastDnsRaceSummary.isNullOrBlank()) {
                Text(text = lastDnsRaceSummary, style = MaterialTheme.typography.labelSmall, color = CyberEmerald)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DnsProvider.entries.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { provider ->
                            val selected = provider == selectedProvider
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .testTag("dns_provider_${provider.name.lowercase()}")
                                    .clickable { onSelectDns(provider) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CyberEmeraldDim else ElevatedNavySurface,
                                border = BorderStroke(1.dp, if (selected) CyberEmerald else SubtleBorderNavy)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = provider.label,
                                        color = if (selected) CyberEmerald else TextPrimary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = provider.primaryIp + if (provider.isFamilySafe) " • 18+" else "",
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            HorizontalDivider(color = SubtleBorderNavy)
            ToggleSettingRow(
                title = "Ưu tiên DNS mã hóa (DoH)",
                subtitle = "Tự chuyển UDP/53 nếu TLS/mạng yếu hoặc Android 5–7 lỗi chứng chỉ",
                checked = preferDoh,
                testTag = "toggle_prefer_doh",
                onCheckedChange = onToggleDoh
            )
            ToggleSettingRow(
                title = "Chống rò rỉ DNS IPv6 (AAAA)",
                subtitle = "Trả NODATA tức thì cho AAAA để tránh rò rỉ DNS IPv6 và treo trình duyệt",
                checked = blockIpv6Leak,
                testTag = "toggle_block_ipv6_leak",
                onCheckedChange = onToggleBlockIpv6Leak
            )
            ToggleSettingRow(
                title = "Tự chọn DNS nhanh nhất (DNS Race)",
                subtitle = "Ghi nhớ máy chủ nhanh riêng cho Wi-Fi và 4G/5G",
                checked = dnsRaceEnabled,
                testTag = "toggle_dns_race",
                onCheckedChange = onToggleRace
            )
        }
    }
}

@Composable
private fun GameFocusControlsCard(
    selectedBypassCount: Int,
    selectedDuration: GameFocusDuration,
    remainingSec: Int?,
    isGameFocusActive: Boolean,
    onSelectDuration: (GameFocusDuration) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
        border = BorderStroke(1.dp, SubtleBorderNavy),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bolt, contentDescription = "Tập trung Game", tint = CyberEmerald, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Đang bỏ qua $selectedBypassCount ứng dụng — các ứng dụng còn lại bị chặn mạng",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }
            if (selectedBypassCount == 0 && !isGameFocusActive) {
                Surface(
                    color = Color(0xFF2B2009),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Hãy chọn ít nhất 1 game/ứng dụng để bỏ qua trước khi bật Tập trung Game (tránh mất mạng toàn máy)",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCD34D),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else if (isGameFocusActive) {
                Surface(
                    color = Color(0xFF2B2009),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().testTag("game_focus_active_warning")
                ) {
                    Text(
                        text = "Đang chặn mạng tất cả ứng dụng khác — chỉ các ứng dụng đã bỏ qua được truy cập internet",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCD34D),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Text(
                text = "Hẹn giờ tự mở lại mạng cho toàn máy (chống quên):",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GameFocusDuration.entries.forEach { d ->
                    val selected = d == selectedDuration
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("game_timer_${d.minutes}")
                            .clickable { onSelectDuration(d) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) CyberEmeraldDim else ElevatedNavySurface,
                        border = BorderStroke(1.dp, if (selected) CyberEmerald else SubtleBorderNavy)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                text = if (d.minutes == 0) "Vô hạn" else "${d.minutes}p",
                                color = if (selected) CyberEmerald else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (remainingSec != null && remainingSec > 0) {
                Text(
                    text = "Phiên hiện tại còn ${(remainingSec + 59) / 60} phút trước khi tự mở lại mạng.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyberEmerald
                )
            }
            Text(
                text = "Thông báo thường trực có nút 'Kết thúc game — Mở lại mạng' để trả mạng ngay cho Zalo/Chrome.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun WireGuardControlsCard(
    profileName: String,
    hasConfig: Boolean,
    bypassCount: Int,
    forceFilterDns: Boolean,
    filterDnsProvider: DnsProvider,
    keepAlive25s: Boolean,
    mtuMode: WgMtuMode,
    onImportFile: () -> Unit,
    onOpenPaste: () -> Unit,
    onClear: () -> Unit,
    onToggleFilterDns: (Boolean) -> Unit,
    onSelectFilterDns: (DnsProvider) -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onSelectMtu: (WgMtuMode) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
        border = BorderStroke(1.dp, SubtleBorderNavy),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Hồ sơ WireGuard (.conf)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = if (hasConfig) "Đã nạp: ${profileName.ifBlank { "WireGuard.conf" }}" else "Chưa có tệp cấu hình WireGuard.",
                style = MaterialTheme.typography.bodySmall,
                color = if (hasConfig) CyberEmerald else TextSecondary
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onImportFile,
                    colors = ButtonDefaults.buttonColors(containerColor = CyberEmeraldDim, contentColor = CyberEmerald),
                    border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("wg_import_file_button")
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = "Nhập tệp .conf", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Chọn .conf", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenPaste,
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("wg_paste_button")
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = "Dán cấu hình", tint = TextPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Dán chữ", color = TextPrimary, maxLines = 1)
                }
            }
            if (hasConfig) {
                TextButton(
                    onClick = onClear,
                    modifier = Modifier.height(48.dp).testTag("wg_clear_button")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa cấu hình", tint = AlertCrimson, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Xóa cấu hình đã lưu", color = AlertCrimson)
                }
            }

            HorizontalDivider(color = SubtleBorderNavy)
            Text(
                text = "Định tuyến thống nhất: Áp dụng tất cả ứng dụng — đang bỏ qua $bypassCount ứng dụng (chỉnh tại tab Game & Lọc).",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            HorizontalDivider(color = SubtleBorderNavy)
            ToggleSettingRow(
                title = "Ép DNS lọc trong WireGuard",
                subtitle = "Chặn quảng cáo/18+/cá cược/mã độc bằng Family DNS hoặc Quad9",
                checked = forceFilterDns,
                testTag = "toggle_wg_filter_dns",
                onCheckedChange = onToggleFilterDns
            )
            if (forceFilterDns) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserPreferencesRepository.WG_FILTER_DNS_OPTIONS.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { p ->
                                val selected = p == filterDnsProvider
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clickable { onSelectFilterDns(p) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) CyberEmeraldDim else ElevatedNavySurface,
                                    border = BorderStroke(1.dp, if (selected) CyberEmerald else SubtleBorderNavy)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                        Text(
                                            text = p.label,
                                            color = if (selected) CyberEmerald else TextPrimary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            ToggleSettingRow(
                title = "Tự chèn PersistentKeepalive = 25s",
                subtitle = "Chống rớt mạng WireGuard qua 4G CGNAT khi đổi mạng hoặc tắt màn",
                checked = keepAlive25s,
                testTag = "toggle_wg_keepalive_25s",
                onCheckedChange = onToggleKeepAlive
            )

            Text(text = "MTU WireGuard", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WgMtuMode.entries.forEach { m ->
                    val selected = m == mtuMode
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("wg_mtu_${m.name.lowercase()}")
                            .clickable { onSelectMtu(m) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) CyberEmeraldDim else ElevatedNavySurface,
                        border = BorderStroke(1.dp, if (selected) CyberEmerald else SubtleBorderNavy)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                text = m.labelVi,
                                color = if (selected) CyberEmerald else TextPrimary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Text(
                text = "Lưu ý trung thực: WireGuard chỉ đổi tuyến/giảm ping thật khi file .conf trỏ tới máy chủ VPS có đường truyền tốt tới cụm server game (app không kèm sẵn VPS trung gian riêng).",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun PasteWireGuardDialog(
    initialName: String,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName.ifBlank { "WireGuard.conf" }) }
    var text by remember { mutableStateOf(initialText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text("Dán cấu hình WireGuard", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tên hồ sơ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("[Interface] ... [Peer] ...") },
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "PrivateKey chỉ lưu cục bộ trên máy, không bao giờ ghi log.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), text.trim()) }) {
                Text("Lưu", color = CyberEmerald)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Medium)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = CyberEmerald,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ElevatedNavySurface
            )
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatHandshake(epochMs: Long): String {
    if (epochMs <= 0L) return "Chưa bắt tay"
    val agoSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        agoSec < 60 -> "$agoSec giây trước"
        agoSec < 3600 -> "${agoSec / 60} phút trước"
        else -> "${agoSec / 3600} giờ trước"
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
