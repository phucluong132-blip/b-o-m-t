package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.data.preferences.WireGuardProfile
import com.example.system.AppHealthHelper
import com.example.system.PinLockManager
import com.example.ui.theme.AccentDns
import com.example.ui.theme.AccentError
import com.example.ui.theme.AccentGame
import com.example.ui.theme.AccentWireGuard
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.AegisViewModel
import com.example.ui.viewmodel.AppFilterChip
import com.example.ui.viewmodel.InstalledAppItem
import com.example.ui.viewmodel.MainUiState
import com.example.vpn.FocusSchedule
import com.example.vpn.SplitTunnelVerdict
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TAB2_SEGMENTS = listOf("Ứng dụng", "Bộ lọc & Quy tắc", "Hồ sơ Game")

@Composable
fun GameAndFiltersTab(
    state: MainUiState,
    onApplyHighSecurity: () -> Unit,
    onVerifyPin: (String) -> PinLockManager.VerifyOutcome,
    onToggleAds: (Boolean) -> Unit,
    onToggleGambling: (Boolean) -> Unit,
    onToggleAdult: (Boolean) -> Unit,
    onTogglePiracy: (Boolean) -> Unit,
    onTogglePhishing: (Boolean) -> Unit,
    onToggleSafeSearch: (Boolean) -> Unit,
    onToggleAntiRebinding: (Boolean) -> Unit,
    onAddAllowRule: (String) -> Boolean,
    onRemoveAllowRule: (String) -> Unit,
    onAddBlockRule: (String) -> Boolean,
    onRemoveBlockRule: (String) -> Unit,
    onClearCustomRuleError: () -> Unit,
    onApplyBulkPaste: (String, Boolean) -> Unit,
    onExportCustomRulesTxt: (Boolean) -> Unit,
    onImportWhitelistTxt: () -> Unit,
    onImportBlacklistTxt: () -> Unit,
    onAddBlocklistSource: (String, String) -> String?,
    onToggleBlocklistSource: (String, Boolean) -> Unit,
    onRemoveBlocklistSource: (String) -> Unit,
    onUpdateBlocklistsNow: () -> Unit,
    onClearBlocklistCache: () -> Unit,
    onSaveFocusSchedule: (FocusSchedule) -> String?,
    onToggleFocusSchedule: (String, Boolean) -> Unit,
    onDeleteFocusSchedule: (String) -> Unit,
    onToggleBypassApp: (String) -> Unit,
    onClearBypassApps: () -> Unit,
    onCheckSplitApp: (InstalledAppItem) -> Unit,
    onCheckSplitTarget: (String) -> Unit,
    onClearSplitVerdict: () -> Unit,
    onUpsertGameProfile: (InstalledAppItem, GameLaunchMode, String?, GameFocusDuration) -> Unit,
    onRemoveGameProfile: (String) -> Unit,
    onLaunchGame: (GameProfile) -> Unit
) {
    var selectedSegment by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilterChip by rememberSaveable { mutableStateOf(AppFilterChip.ALL) }
    var ruleModeAllow by rememberSaveable { mutableStateOf(true) }
    var ruleInput by remember { mutableStateOf("") }
    var ruleSearchQuery by rememberSaveable { mutableStateOf("") }
    var showBulkPasteDialog by remember { mutableStateOf(false) }
    var showAddBlocklistDialog by remember { mutableStateOf(false) }
    var editingSchedule by remember { mutableStateOf<FocusSchedule?>(null) }
    var showNewScheduleDialog by remember { mutableStateOf(false) }
    var showSplitTunnelDialog by remember { mutableStateOf(false) }
    var showAddGameDialog by remember { mutableStateOf(false) }
    var editingGameItem by remember { mutableStateOf<InstalledAppItem?>(null) }

    // PIN Guard for sensitive filter/rule edits
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun runProtected(action: () -> Unit) {
        if (state.isPinEnabled) pendingPinAction = action else action()
    }

    val filteredApps by remember(state.installedApps, searchQuery, selectedFilterChip, state.prefs.vpnBypassApps) {
        derivedStateOf {
            AegisViewModel.filterAndSortApps(state.installedApps, state.prefs.vpnBypassApps, selectedFilterChip, searchQuery)
        }
    }

    val detectedGames by remember(state.installedApps, state.prefs.gameProfiles) {
        derivedStateOf {
            val savedPkgs = state.prefs.gameProfiles.map { it.packageName }.toSet()
            state.installedApps.filter { it.isGame && !savedPkgs.contains(it.packageName) }.take(4)
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Game & Lọc", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
            }

            // 3-way Segmented Control
            item {
                Surface(color = DeepSlateSurface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TAB2_SEGMENTS.forEachIndexed { index, title ->
                            val selected = selectedSegment == index
                            val accent = if (index == 2) AccentGame else AccentDns
                            Surface(
                                color = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
                                shape = RoundedCornerShape(10.dp),
                                border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.65f)) else null,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("tab2_segment_$index").clickable { selectedSegment = index }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                    Text(title, color = if (selected) accent else TextSecondary, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            when (selectedSegment) {
                0 -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Ứng dụng được bỏ qua", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                TextButton(onClick = { showSplitTunnelDialog = true }, modifier = Modifier.height(48.dp).testTag("open_split_tunnel_button")) {
                                    Text("Kiểm tra luồng", color = AccentWireGuard, fontSize = 11.sp)
                                }
                            }
                            Text(
                                text = "Đang bỏ qua ${state.prefs.vpnBypassApps.size} ứng dụng — các ứng dụng còn lại đều áp dụng",
                                style = MaterialTheme.typography.bodySmall,
                                color = AccentDns,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.testTag("bypass_apps_count_label")
                            )
                            Text("Chỉ dùng addDisallowedApplication(): dùng chung cho DNS & Lọc, WireGuard và Tập trung Game.", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Tìm ứng dụng...") },
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Tìm ứng dụng") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("app_search_input")
                            )
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppFilterChip.entries.forEach { chip ->
                                    val isSelected = selectedFilterChip == chip
                                    val chipColor = if (chip == AppFilterChip.GAME) AccentGame else AccentDns
                                    Surface(
                                        color = if (isSelected) chipColor.copy(alpha = 0.16f) else DeepSlateSurface,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (isSelected) chipColor else SubtleBorderNavy),
                                        modifier = Modifier.height(48.dp).testTag("app_filter_chip_${chip.name.lowercase()}").clickable { selectedFilterChip = chip }
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                            Text(chip.labelVi, color = if (isSelected) chipColor else TextPrimary, fontSize = 12.sp, maxLines = 1)
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = onClearBypassApps,
                                    enabled = state.prefs.vpnBypassApps.isNotEmpty(),
                                    border = BorderStroke(1.dp, if (state.prefs.vpnBypassApps.isNotEmpty()) AccentError.copy(alpha = 0.6f) else SubtleBorderNavy),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    modifier = Modifier.height(48.dp).testTag("clear_bypass_apps_button")
                                ) {
                                    Text("Bỏ chọn hết", color = if (state.prefs.vpnBypassApps.isNotEmpty()) AccentError else TextSecondary, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }

                    if (state.isLoadingApps) {
                        item { Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentDns, modifier = Modifier.size(28.dp)) } }
                    } else if (filteredApps.isEmpty()) {
                        item {
                            Surface(color = DeepSlateSurface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.fillMaxWidth()) {
                                Text("Không có ứng dụng phù hợp với bộ lọc hiện tại.", color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
                            }
                        }
                    } else {
                        items(filteredApps, key = { it.packageName }) { item ->
                            val checked = state.prefs.vpnBypassApps.contains(item.packageName)
                            Surface(
                                color = DeepSlateSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, when { checked -> AccentDns.copy(alpha = 0.6f); item.isProtectedSystem -> AccentGame.copy(alpha = 0.4f); else -> SubtleBorderNavy }),
                                modifier = Modifier.fillMaxWidth().clickable(enabled = !item.isProtectedSystem) { onToggleBypassApp(item.packageName) }
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(item.label, color = if (item.isProtectedSystem) TextSecondary else TextPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                            if (item.isGame) Text("Game", color = AccentGame, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Text(if (item.isProtectedSystem) "${item.packageName} • Tự động bỏ qua" else item.packageName, color = if (item.isProtectedSystem) AccentGame else TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (item.isProtectedSystem) {
                                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Outlined.Lock, contentDescription = "Ứng dụng thiết yếu", tint = AccentGame, modifier = Modifier.size(18.dp))
                                        }
                                    } else {
                                        Checkbox(checked = checked, onCheckedChange = { onToggleBypassApp(item.packageName) }, colors = CheckboxDefaults.colors(checkedColor = AccentDns, checkmarkColor = Color.Black, uncheckedColor = TextSecondary))
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        Button(
                            onClick = onApplyHighSecurity,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentDns.copy(alpha = 0.16f), contentColor = AccentDns),
                            border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("high_security_preset_button")
                        ) {
                            Icon(Icons.Outlined.Security, contentDescription = "Bảo mật cao 1 chạm", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Bảo mật cao (1 chạm): Family + SafeSearch + 5 nhóm lọc", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // 5 built-in categories + SafeSearch + Anti-Rebinding
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("5 nhóm lọc DNS & Bảo vệ nâng cao", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                ToggleSettingRow("Quảng cáo & Theo dõi", "${state.filterCounts.adsCount} tên miền", state.prefs.blockAdsTrackers, "toggle_filter_ads") { v -> runProtected { onToggleAds(v) } }
                                HorizontalDivider(color = SubtleBorderNavy)
                                ToggleSettingRow("Cá cược & Cờ bạc", "${state.filterCounts.gamblingCount} tên miền", state.prefs.blockGambling, "toggle_filter_gambling") { v -> runProtected { onToggleGambling(v) } }
                                HorizontalDivider(color = SubtleBorderNavy)
                                ToggleSettingRow("Nội dung 18+ / Web sex", "${state.filterCounts.adultCount} tên miền", state.prefs.blockAdultNsfw, "toggle_filter_adult") { v -> runProtected { onToggleAdult(v) } }
                                HorizontalDivider(color = SubtleBorderNavy)
                                ToggleSettingRow("Web lậu / Link rác", "${state.filterCounts.piracyCount} tên miền", state.prefs.blockPiracySpam, "toggle_filter_piracy") { v -> runProtected { onTogglePiracy(v) } }
                                HorizontalDivider(color = SubtleBorderNavy)
                                ToggleSettingRow("Lừa đảo & Mã độc", "${state.filterCounts.phishingCount} tên miền", state.prefs.blockPhishingMalware, "toggle_filter_phishing") { v -> runProtected { onTogglePhishing(v) } }
                                HorizontalDivider(color = SubtleBorderNavy)
                                ToggleSettingRow("SafeSearch (Google / YouTube / Bing)", "Ép phân giải qua host an toàn động (không gắn IP cứng)", state.prefs.safeSearchEnabled, "toggle_safesearch") { v -> runProtected { onToggleSafeSearch(v) } }
                                HorizontalDivider(color = SubtleBorderNavy)
                                ToggleSettingRow("Chống DNS Rebinding", "Chặn tên miền công cộng trỏ về IP LAN/nội bộ", state.prefs.antiRebindingEnabled, "toggle_anti_rebinding") { v -> runProtected { onToggleAntiRebinding(v) } }
                            }
                        }
                    }

                    // Dynamic HTTPS Blocklist Manager
                    item {
                        val snap = state.blocklistSnapshot
                        val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.US) }
                        Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Blocklist động (HTTPS, thủ công)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { runProtected { showAddBlocklistDialog = true } }, modifier = Modifier.height(48.dp)) {
                                        Text("+ Thêm URL", color = AccentDns, fontSize = 11.sp)
                                    }
                                }
                                Text(
                                    text = "Tổng chỉ mục: ${snap.totalDomains} miền • ${AppHealthHelper.formatBytes(snap.totalDiskBytes)} / trần 100 MB" +
                                        (if (snap.lastUpdatedMs > 0L) " • ${fmt.format(Date(snap.lastUpdatedMs))}" else ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentDns
                                )
                                snap.sources.forEach { src ->
                                    Surface(color = ElevatedNavySurface, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(src.name, color = TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${src.domainCount} miền • ${src.lastError ?: src.url}", color = if (src.lastError != null) AccentError else TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Switch(
                                                checked = src.enabled,
                                                onCheckedChange = { v -> runProtected { onToggleBlocklistSource(src.id, v) } },
                                                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = AccentDns)
                                            )
                                            IconButton(onClick = { runProtected { onRemoveBlocklistSource(src.id) } }) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa nguồn", tint = AccentError, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onUpdateBlocklistsNow,
                                        enabled = !state.isUpdatingBlocklists,
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentDns.copy(alpha = 0.18f), contentColor = AccentDns),
                                        border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.6f)),
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("update_blocklists_button")
                                    ) {
                                        if (state.isUpdatingBlocklists) CircularProgressIndicator(color = AccentDns, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                        else Icon(Icons.Outlined.Refresh, contentDescription = "Cập nhật ngay", modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (state.isUpdatingBlocklists) "Đang tải..." else "Cập nhật ngay", fontSize = 11.sp, maxLines = 1)
                                    }
                                    OutlinedButton(onClick = { runProtected { onClearBlocklistCache() } }, border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.height(48.dp)) {
                                        Text("Xóa cache", color = TextSecondary, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Focus Schedules (max 3, 0 WorkManager)
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.Schedule, contentDescription = "Khung giờ tập trung", tint = AccentGame, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Khung giờ tập trung (${state.focusSchedules.size}/3)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    }
                                    if (state.focusSchedules.size < 3) {
                                        TextButton(onClick = { runProtected { showNewScheduleDialog = true } }, modifier = Modifier.height(48.dp)) {
                                            Text("+ Thêm", color = AccentGame, fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (state.activeFocusNames.isNotEmpty()) {
                                    Text("Đang áp dụng ngay lúc này: ${state.activeFocusNames.joinToString(", ")}", color = AccentGame, style = MaterialTheme.typography.labelSmall)
                                }
                                if (state.focusSchedules.isEmpty()) {
                                    Text("Chưa có lịch. Tự siết chặt bộ lọc theo khung giờ học/ngủ ngay khi truy vấn DNS đi qua (không chạy nền).", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                } else {
                                    state.focusSchedules.forEach { s ->
                                        Surface(color = ElevatedNavySurface, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.fillMaxWidth().clickable { runProtected { editingSchedule = s } }) {
                                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(s.name, color = TextPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                                    Text("${s.timeRangeLabel()} • ${s.extraCategories.size} nhóm + ${s.extraBlockedDomains.size} miền", color = TextSecondary, fontSize = 10.sp)
                                                }
                                                Switch(checked = s.enabled, onCheckedChange = { v -> runProtected { onToggleFocusSchedule(s.id, v) } }, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = AccentGame))
                                                IconButton(onClick = { runProtected { onDeleteFocusSchedule(s.id) } }) {
                                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa lịch", tint = AccentError, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Custom Domain Rules (search + bulk paste + import/export SAF)
                    item {
                        val activeAll = remember(ruleModeAllow, state.prefs.customWhitelist, state.prefs.customBlacklist) {
                            (if (ruleModeAllow) state.prefs.customWhitelist else state.prefs.customBlacklist).sorted()
                        }
                        val activeList = remember(activeAll, ruleSearchQuery) {
                            val q = ruleSearchQuery.trim().lowercase()
                            if (q.isEmpty()) activeAll else activeAll.filter { it.contains(q) }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Quy tắc tên miền tùy chỉnh", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                Text("Ưu tiên: Luôn cho phép > Luôn chặn > Blocklist động > 5 nhóm lọc.", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(modifier = Modifier.weight(1f).height(48.dp).testTag("custom_rule_mode_allow").clickable { ruleModeAllow = true; onClearCustomRuleError() }, shape = RoundedCornerShape(10.dp), color = if (ruleModeAllow) AccentDns.copy(alpha = 0.16f) else ElevatedNavySurface, border = BorderStroke(1.dp, if (ruleModeAllow) AccentDns else SubtleBorderNavy)) {
                                        Box(contentAlignment = Alignment.Center) { Text("Luôn cho phép (${state.prefs.customWhitelist.size})", color = if (ruleModeAllow) AccentDns else TextSecondary, fontSize = 11.sp, maxLines = 1) }
                                    }
                                    Surface(modifier = Modifier.weight(1f).height(48.dp).testTag("custom_rule_mode_block").clickable { ruleModeAllow = false; onClearCustomRuleError() }, shape = RoundedCornerShape(10.dp), color = if (!ruleModeAllow) AccentError.copy(alpha = 0.18f) else ElevatedNavySurface, border = BorderStroke(1.dp, if (!ruleModeAllow) AccentError else SubtleBorderNavy)) {
                                        Box(contentAlignment = Alignment.Center) { Text("Luôn chặn (${state.prefs.customBlacklist.size})", color = if (!ruleModeAllow) Color(0xFFFCA5A5) else TextSecondary, fontSize = 11.sp, maxLines = 1) }
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(value = ruleInput, onValueChange = { ruleInput = it; if (state.customRuleError != null) onClearCustomRuleError() }, placeholder = { Text("vd: example.com") }, isError = state.customRuleError != null, singleLine = true, modifier = Modifier.weight(1f).testTag("custom_rule_domain_input"))
                                    Button(
                                        onClick = {
                                            runProtected {
                                                val ok = if (ruleModeAllow) onAddAllowRule(ruleInput) else onAddBlockRule(ruleInput)
                                                if (ok) ruleInput = ""
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = if (ruleModeAllow) AccentDns.copy(alpha = 0.18f) else AccentError.copy(alpha = 0.22f), contentColor = if (ruleModeAllow) AccentDns else Color(0xFFFCA5A5)),
                                        border = BorderStroke(1.dp, if (ruleModeAllow) AccentDns.copy(alpha = 0.65f) else AccentError.copy(alpha = 0.65f)),
                                        modifier = Modifier.height(48.dp).testTag("custom_rule_add_button")
                                    ) { Text("Thêm", maxLines = 1) }
                                }
                                state.customRuleError?.let { err -> Text(err, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelSmall) }
                                OutlinedTextField(value = ruleSearchQuery, onValueChange = { ruleSearchQuery = it }, placeholder = { Text("Tìm trong danh sách...") }, leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Tìm quy tắc") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                activeList.take(8).forEach { domain ->
                                    Surface(color = ElevatedNavySurface, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(domain, color = TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            IconButton(onClick = { runProtected { if (ruleModeAllow) onRemoveAllowRule(domain) else onRemoveBlockRule(domain) } }) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa quy tắc $domain", tint = AccentError, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                                if (activeList.size > 8) Text("...và ${activeList.size - 8} tên miền khác.", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { runProtected { if (ruleModeAllow) onImportWhitelistTxt() else onImportBlacklistTxt() } }, border = BorderStroke(1.dp, SubtleBorderNavy), contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                                        Icon(Icons.Outlined.FileOpen, contentDescription = "Nhập .txt", tint = TextPrimary, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Nhập", color = TextPrimary, fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { onExportCustomRulesTxt(ruleModeAllow) }, border = BorderStroke(1.dp, SubtleBorderNavy), contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("export_rules_txt_button")) {
                                        Icon(Icons.Outlined.Upload, contentDescription = "Xuất .txt", tint = TextPrimary, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Xuất", color = TextPrimary, fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { runProtected { showBulkPasteDialog = true } }, border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.55f)), contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1.2f).height(48.dp).testTag("bulk_paste_button")) {
                                        Text("Dán loạt", color = AccentDns, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = DeepSlateSurface), border = BorderStroke(1.dp, SubtleBorderNavy), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.SportsEsports, contentDescription = "Hồ sơ game", tint = AccentGame, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Hồ sơ Game của tôi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    }
                                    OutlinedButton(onClick = { showAddGameDialog = true }, border = BorderStroke(1.dp, AccentGame.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(48.dp).testTag("add_game_profile_button")) {
                                        Icon(Icons.Outlined.Add, contentDescription = "Thêm game", tint = AccentGame, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Thêm", color = AccentGame, fontSize = 12.sp)
                                    }
                                }
                                if (state.prefs.gameProfiles.isEmpty()) {
                                    Text("Chưa có hồ sơ game. Chọn game để mở nhanh 1 chạm kèm hẹn giờ mặc định riêng.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                } else {
                                    state.prefs.gameProfiles.forEach { profile ->
                                        val linkedWgName = profile.wgProfileId?.let { id -> state.wgProfiles.profiles.firstOrNull { it.id == id }?.name }
                                        val chipColor = when (profile.launchMode) {
                                            GameLaunchMode.SAFE_OFF -> AccentDns
                                            GameLaunchMode.GAME_FOCUS -> AccentGame
                                            GameLaunchMode.WIREGUARD -> AccentWireGuard
                                        }
                                        Surface(color = ElevatedNavySurface, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorderNavy), modifier = Modifier.fillMaxWidth()) {
                                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(modifier = Modifier.weight(1f).clickable { editingGameItem = InstalledAppItem(profile.packageName, profile.label, false) }) {
                                                    Text(profile.label, color = TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    val sub = buildString {
                                                        append(profile.launchMode.shortLabel)
                                                        if (profile.launchMode == GameLaunchMode.GAME_FOCUS) append(" • ${profile.defaultDuration.labelVi}")
                                                        if (!linkedWgName.isNullOrBlank()) append(" • $linkedWgName")
                                                    }
                                                    Text(sub, color = chipColor, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                IconButton(onClick = { onRemoveGameProfile(profile.packageName) }, modifier = Modifier.testTag("remove_game_${profile.packageName}")) {
                                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa hồ sơ game", tint = AccentError)
                                                }
                                                Button(onClick = { onLaunchGame(profile) }, colors = ButtonDefaults.buttonColors(containerColor = chipColor.copy(alpha = 0.16f), contentColor = chipColor), border = BorderStroke(1.dp, chipColor.copy(alpha = 0.65f)), contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(48.dp).testTag("launch_game_${profile.packageName}")) {
                                                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Chơi ngay", modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    Text("Chơi", fontSize = 11.sp, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (detectedGames.isNotEmpty()) {
                                    Text("Game phát hiện từ hệ thống:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        detectedGames.take(2).forEach { game ->
                                            OutlinedButton(onClick = { editingGameItem = game }, border = BorderStroke(1.dp, SubtleBorderNavy), contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                                                Text("+ ${game.label}", color = TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    pendingPinAction?.let { action ->
        PinPromptDialog(
            title = "Nhập PIN để thay đổi bộ lọc",
            onVerify = onVerifyPin,
            onSuccess = { pendingPinAction = null; action() },
            onDismiss = { pendingPinAction = null }
        )
    }

    if (showBulkPasteDialog) {
        BulkPasteDialog(
            isAllowlist = ruleModeAllow,
            onApply = { raw -> onApplyBulkPaste(raw, ruleModeAllow) },
            onDismiss = { showBulkPasteDialog = false }
        )
    }

    if (showAddBlocklistDialog) {
        var bName by remember { mutableStateOf("") }
        var bUrl by remember { mutableStateOf("https://") }
        var bErr by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showAddBlocklistDialog = false },
            containerColor = DeepSlateSurface,
            title = { Text("Thêm nguồn Blocklist HTTPS", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bName, onValueChange = { bName = it; bErr = null }, label = { Text("Tên nguồn") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bUrl, onValueChange = { bUrl = it; bErr = null }, label = { Text("URL HTTPS (Hosts/Adblock)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    bErr?.let { Text(it, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelSmall) }
                }
            },
            dismissButton = { TextButton(onClick = { showAddBlocklistDialog = false }, modifier = Modifier.height(48.dp)) { Text("Hủy", color = TextSecondary) } },
            confirmButton = {
                TextButton(onClick = {
                    val err = onAddBlocklistSource(bName, bUrl)
                    if (err == null) showAddBlocklistDialog = false else bErr = err
                }, modifier = Modifier.height(48.dp)) { Text("Thêm", color = AccentDns) }
            }
        )
    }

    if (showNewScheduleDialog) {
        FocusScheduleEditorDialog(existing = null, onSave = onSaveFocusSchedule, onDismiss = { showNewScheduleDialog = false })
    }
    editingSchedule?.let { sch ->
        FocusScheduleEditorDialog(existing = sch, onSave = onSaveFocusSchedule, onDismiss = { editingSchedule = null })
    }

    if (showSplitTunnelDialog) {
        SplitTunnelCheckerDialog(
            apps = state.installedApps,
            verdict = state.splitTunnelVerdict,
            onCheckApp = onCheckSplitApp,
            onCheckTarget = onCheckSplitTarget,
            onClear = onClearSplitVerdict,
            onDismiss = { showSplitTunnelDialog = false }
        )
    }

    if (showAddGameDialog) {
        PickGameDialog(
            apps = state.installedApps.filter { !it.isSystemApp },
            onDismiss = { showAddGameDialog = false },
            onPick = { appItem -> showAddGameDialog = false; editingGameItem = appItem }
        )
    }

    editingGameItem?.let { appItem ->
        val existing = state.prefs.gameProfiles.firstOrNull { it.packageName == appItem.packageName }
        SelectGameLaunchModeDialog(
            item = appItem,
            initialMode = existing?.launchMode ?: GameLaunchMode.SAFE_OFF,
            initialWgProfileId = existing?.wgProfileId,
            initialDuration = existing?.defaultDuration ?: GameFocusDuration.MIN_60,
            wgProfiles = state.wgProfiles.profiles,
            onDismiss = { editingGameItem = null },
            onConfirm = { mode, wgId, dur ->
                onUpsertGameProfile(appItem, mode, wgId, dur)
                editingGameItem = null
            }
        )
    }
}

@Composable
private fun PickGameDialog(
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onPick: (InstalledAppItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(apps, query) {
        val q = query.trim().lowercase()
        apps.filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            .sortedWith(compareByDescending<InstalledAppItem> { it.isGame }.thenBy { it.label.lowercase() })
            .take(40)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text("Chọn game thêm vào hồ sơ", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("Tìm game...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(shown, key = { it.packageName }) { item ->
                        Surface(color = ElevatedNavySurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().clickable { onPick(item) }) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(item.label + if (item.isGame) " • Game" else "", color = TextPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.packageName, color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text("Đóng", color = TextSecondary) } }
    )
}

@Composable
private fun SelectGameLaunchModeDialog(
    item: InstalledAppItem,
    initialMode: GameLaunchMode,
    initialWgProfileId: String?,
    initialDuration: GameFocusDuration,
    wgProfiles: List<WireGuardProfile>,
    onDismiss: () -> Unit,
    onConfirm: (GameLaunchMode, String?, GameFocusDuration) -> Unit
) {
    var selected by remember { mutableStateOf(initialMode) }
    var selectedWgId by remember { mutableStateOf(initialWgProfileId ?: wgProfiles.firstOrNull()?.id) }
    var selectedDuration by remember { mutableStateOf(initialDuration) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text("Chế độ mở ${item.label}", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GameLaunchMode.entries.forEach { mode ->
                    Row(modifier = Modifier.fillMaxWidth().clickable { selected = mode }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected == mode, onClick = { selected = mode }, colors = RadioButtonDefaults.colors(selectedColor = AccentDns, unselectedColor = TextSecondary))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(mode.labelVi, color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (selected == GameLaunchMode.GAME_FOCUS) {
                    HorizontalDivider(color = SubtleBorderNavy)
                    Text("Hẹn giờ mặc định:", style = MaterialTheme.typography.labelMedium, color = AccentGame)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        GameFocusDuration.entries.forEach { d ->
                            val sel = d == selectedDuration
                            Surface(
                                color = if (sel) AccentGame.copy(alpha = 0.2f) else ElevatedNavySurface,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (sel) AccentGame else SubtleBorderNavy),
                                modifier = Modifier.weight(1f).height(48.dp).clickable { selectedDuration = d }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(if (d.minutes == 0) "Vô hạn" else "${d.minutes}p", fontSize = 10.sp, color = if (sel) AccentGame else TextSecondary)
                                }
                            }
                        }
                    }
                }
                if (selected == GameLaunchMode.WIREGUARD && wgProfiles.isNotEmpty()) {
                    HorizontalDivider(color = SubtleBorderNavy)
                    Text("Chọn hồ sơ WireGuard:", style = MaterialTheme.typography.labelMedium, color = AccentWireGuard)
                    wgProfiles.forEach { wg ->
                        Row(modifier = Modifier.fillMaxWidth().clickable { selectedWgId = wg.id }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedWgId == wg.id, onClick = { selectedWgId = wg.id }, colors = RadioButtonDefaults.colors(selectedColor = AccentWireGuard, unselectedColor = TextSecondary))
                            Text(wg.name, color = TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected, if (selected == GameLaunchMode.WIREGUARD) selectedWgId else null, selectedDuration) }, modifier = Modifier.height(48.dp)) {
                Text("Lưu hồ sơ", color = AccentDns)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text("Hủy", color = TextSecondary) }
        }
    )
}
