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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SportsEsports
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberEmeraldDim
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.AegisViewModel
import com.example.ui.viewmodel.InstalledAppItem
import com.example.ui.viewmodel.MainUiState

@Composable
fun GameAndFiltersTab(
    state: MainUiState,
    onToggleAds: (Boolean) -> Unit,
    onToggleGambling: (Boolean) -> Unit,
    onToggleAdult: (Boolean) -> Unit,
    onTogglePiracy: (Boolean) -> Unit,
    onTogglePhishing: (Boolean) -> Unit,
    onSaveWhitelist: (String) -> Unit,
    onSaveBlacklist: (String) -> Unit,
    onImportWhitelistTxt: () -> Unit,
    onImportBlacklistTxt: () -> Unit,
    onToggleBypassApp: (String) -> Unit,
    onClearBypassApps: () -> Unit,
    onToggleShowSystemApps: () -> Unit,
    onUpsertGameProfile: (InstalledAppItem, GameLaunchMode) -> Unit,
    onRemoveGameProfile: (String) -> Unit,
    onLaunchGame: (GameProfile) -> Unit
) {
    var editingWhitelist by remember { mutableStateOf(false) }
    var editingBlacklist by remember { mutableStateOf(false) }
    var showAddGameDialog by remember { mutableStateOf(false) }
    var editingGameItem by remember { mutableStateOf<InstalledAppItem?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val suggestedGames by remember(state.installedApps, state.prefs.gameProfiles) {
        derivedStateOf {
            val savedPkgs = state.prefs.gameProfiles.map { it.packageName }.toSet()
            state.installedApps
                .filter { !it.isSystemApp && AegisViewModel.isLikelyGame(it) && !savedPkgs.contains(it.packageName) }
                .take(4)
        }
    }

    val filteredApps by remember(
        state.installedApps,
        searchQuery,
        state.showSystemApps,
        state.prefs.vpnBypassApps
    ) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            val selectedSet = state.prefs.vpnBypassApps
            state.installedApps
                .filter { state.showSystemApps || !it.isSystemApp || selectedSet.contains(it.packageName) }
                .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
                .sortedWith(
                    compareByDescending<InstalledAppItem> { selectedSet.contains(it.packageName) }
                        .thenBy { it.label.lowercase() }
                )
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Game & Bộ lọc",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }

            // Game Profiles Card
            item {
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.SportsEsports, contentDescription = "Hồ sơ game", tint = CyberEmerald, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Hồ sơ Game của tôi",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                            OutlinedButton(
                                onClick = { showAddGameDialog = true },
                                border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.6f)),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.height(48.dp).testTag("add_game_profile_button")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Thêm game", tint = CyberEmerald, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Thêm game", color = CyberEmerald, fontSize = 12.sp)
                            }
                        }

                        if (state.prefs.gameProfiles.isEmpty()) {
                            Text(
                                text = "Chưa lưu hồ sơ game nào. Chọn game để mở nhanh 1 chạm ở chế độ An toàn (tắt sạch VPN chống anti-cheat), Tập trung Game (tự bỏ qua game đang mở) hoặc Qua WireGuard.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else {
                            state.prefs.gameProfiles.forEach { profile ->
                                Surface(
                                    color = ElevatedNavySurface,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, SubtleBorderNavy),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    editingGameItem = InstalledAppItem(profile.packageName, profile.label, false)
                                                }
                                        ) {
                                            Text(profile.label, color = TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(profile.launchMode.labelVi, color = CyberEmerald, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(
                                            onClick = { onRemoveGameProfile(profile.packageName) },
                                            modifier = Modifier.testTag("remove_game_${profile.packageName}")
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa hồ sơ game", tint = AlertCrimson)
                                        }
                                        Button(
                                            onClick = { onLaunchGame(profile) },
                                            colors = ButtonDefaults.buttonColors(containerColor = CyberEmeraldDim, contentColor = CyberEmerald),
                                            border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.6f)),
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                            modifier = Modifier.height(48.dp).testTag("launch_game_${profile.packageName}")
                                        ) {
                                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Mở game", modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text("Mở", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }

                        if (suggestedGames.isNotEmpty()) {
                            Text("Gợi ý game đã cài:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                suggestedGames.take(2).forEach { game ->
                                    OutlinedButton(
                                        onClick = { editingGameItem = game },
                                        border = BorderStroke(1.dp, SubtleBorderNavy),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Text("+ ${game.label}", color = TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5-Category DNS Filter Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "5 nhóm lọc DNS độc lập (trả NXDOMAIN)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        ToggleSettingRow(
                            title = "Quảng cáo & Theo dõi",
                            subtitle = "${state.filterCounts.adsCount} tên miền • Ads / Trackers",
                            checked = state.prefs.blockAdsTrackers,
                            testTag = "toggle_filter_ads",
                            onCheckedChange = onToggleAds
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow(
                            title = "Cá cược & Cờ bạc",
                            subtitle = "${state.filterCounts.gamblingCount} tên miền • Gambling",
                            checked = state.prefs.blockGambling,
                            testTag = "toggle_filter_gambling",
                            onCheckedChange = onToggleGambling
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow(
                            title = "Nội dung 18+ / Web sex",
                            subtitle = "${state.filterCounts.adultCount} tên miền • Adult / NSFW",
                            checked = state.prefs.blockAdultNsfw,
                            testTag = "toggle_filter_adult",
                            onCheckedChange = onToggleAdult
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow(
                            title = "Web lậu / Link rút gọn / Rác",
                            subtitle = "${state.filterCounts.piracyCount} tên miền • Piracy & Spam",
                            checked = state.prefs.blockPiracySpam,
                            testTag = "toggle_filter_piracy",
                            onCheckedChange = onTogglePiracy
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow(
                            title = "Lừa đảo & Mã độc",
                            subtitle = "${state.filterCounts.phishingCount} tên miền • Phishing / Malware",
                            checked = state.prefs.blockPhishingMalware,
                            testTag = "toggle_filter_phishing",
                            onCheckedChange = onTogglePhishing
                        )
                        Text(
                            text = "Lọc DNS theo tên miền (không tách banner cùng domain). Các web lậu/cờ bạc/18+ đổi tên miền thường xuyên nên kết hợp Family DNS + nhập danh sách .txt cập nhật sẽ hiệu quả nhất.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Custom Rules Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Quy tắc tên miền tùy chỉnh",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        CustomRuleRow(
                            title = "Bỏ chặn (Whitelist)",
                            count = state.prefs.customWhitelist.size,
                            editTag = "edit_whitelist_button",
                            importTag = "import_whitelist_button",
                            onEdit = { editingWhitelist = true },
                            onImport = onImportWhitelistTxt
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        CustomRuleRow(
                            title = "Chặn riêng (Blacklist)",
                            count = state.prefs.customBlacklist.size,
                            editTag = "edit_blacklist_button",
                            importTag = "import_blacklist_button",
                            onEdit = { editingBlacklist = true },
                            onImport = onImportBlacklistTxt
                        )
                    }
                }
            }

            // Unified single app bypass list
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Ứng dụng được bỏ qua",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Đang bỏ qua ${state.prefs.vpnBypassApps.size} ứng dụng — các ứng dụng còn lại đều áp dụng",
                        style = MaterialTheme.typography.bodySmall,
                        color = CyberEmerald,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("bypass_apps_count_label")
                    )
                    Text(
                        text = "Dùng chung cho cả 3 chế độ (chỉ addDisallowedApplication): DNS & Lọc / WireGuard áp dụng tất cả trừ app đã chọn; Tập trung Game chặn mạng tất cả trừ app đã chọn và nhóm app thiết yếu của hệ thống.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    if (state.prefs.vpnBypassApps.isEmpty()) {
                        Surface(
                            color = Color(0xFF2B2009),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth().testTag("bypass_empty_notice")
                        ) {
                            Text(
                                text = "Lưu ý: DNS & Lọc và WireGuard vẫn chạy bình thường (áp dụng toàn máy). Riêng chế độ Tập trung Game yêu cầu chọn ít nhất 1 game/ứng dụng để bỏ qua nhằm tránh mất mạng toàn máy.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFCD34D),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Tìm ứng dụng...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Tìm ứng dụng") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("app_search_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onClearBypassApps,
                            enabled = state.prefs.vpnBypassApps.isNotEmpty(),
                            border = BorderStroke(
                                1.dp,
                                if (state.prefs.vpnBypassApps.isNotEmpty()) AlertCrimson.copy(alpha = 0.6f) else SubtleBorderNavy
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(48.dp).testTag("clear_bypass_apps_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Bỏ chọn hết",
                                tint = if (state.prefs.vpnBypassApps.isNotEmpty()) AlertCrimson else TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Bỏ chọn hết",
                                color = if (state.prefs.vpnBypassApps.isNotEmpty()) AlertCrimson else TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = onToggleShowSystemApps,
                            border = BorderStroke(1.dp, if (state.showSystemApps) CyberEmerald else SubtleBorderNavy),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("toggle_system_apps_button")
                        ) {
                            Text(
                                text = if (state.showSystemApps) "Ẩn ứng dụng hệ thống" else "Hiện ứng dụng hệ thống",
                                color = if (state.showSystemApps) CyberEmerald else TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (state.isLoadingApps) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CyberEmerald, modifier = Modifier.size(28.dp))
                    }
                }
            } else {
                items(filteredApps, key = { it.packageName }) { item ->
                    val checked = state.prefs.vpnBypassApps.contains(item.packageName)
                    Surface(
                        color = DeepSlateSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            when {
                                checked -> CyberEmerald.copy(alpha = 0.55f)
                                item.isProtectedSystem -> CyberAmber.copy(alpha = 0.35f)
                                else -> SubtleBorderNavy
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !item.isProtectedSystem) {
                                onToggleBypassApp(item.packageName)
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label + if (item.isSystemApp) " (HT)" else "",
                                    color = if (item.isProtectedSystem) TextSecondary else TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (item.isProtectedSystem) "${item.packageName} • Luôn tự động bỏ qua" else item.packageName,
                                    color = if (item.isProtectedSystem) CyberAmber else TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (item.isProtectedSystem) {
                                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = "Ứng dụng thiết yếu luôn tự động bỏ qua",
                                        tint = CyberAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggleBypassApp(item.packageName) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = CyberEmerald,
                                        checkmarkColor = Color.Black,
                                        uncheckedColor = TextSecondary
                                    )
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (editingWhitelist) {
        DomainListEditorDialog(
            title = "Bỏ chặn (Whitelist)",
            initialText = state.prefs.customWhitelist.sorted().joinToString("\n"),
            onDismiss = { editingWhitelist = false },
            onSave = { onSaveWhitelist(it); editingWhitelist = false }
        )
    }

    if (editingBlacklist) {
        DomainListEditorDialog(
            title = "Chặn riêng (Blacklist)",
            initialText = state.prefs.customBlacklist.sorted().joinToString("\n"),
            onDismiss = { editingBlacklist = false },
            onSave = { onSaveBlacklist(it); editingBlacklist = false }
        )
    }

    if (showAddGameDialog) {
        PickGameDialog(
            apps = state.installedApps.filter { !it.isSystemApp },
            onDismiss = { showAddGameDialog = false },
            onPick = { appItem ->
                showAddGameDialog = false
                editingGameItem = appItem
            }
        )
    }

    editingGameItem?.let { appItem ->
        val existingMode = state.prefs.gameProfiles.firstOrNull { it.packageName == appItem.packageName }?.launchMode
            ?: GameLaunchMode.SAFE_OFF
        SelectGameLaunchModeDialog(
            item = appItem,
            initialMode = existingMode,
            onDismiss = { editingGameItem = null },
            onConfirm = { mode ->
                onUpsertGameProfile(appItem, mode)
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
            .sortedByDescending { AegisViewModel.isLikelyGame(it) }
            .take(40)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text("Chọn game thêm vào hồ sơ", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Tìm game...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(shown, key = { it.packageName }) { item ->
                        Surface(
                            color = ElevatedNavySurface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { onPick(item) }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(item.label, color = TextPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.packageName, color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Đóng", color = TextSecondary) }
        }
    )
}

@Composable
private fun SelectGameLaunchModeDialog(
    item: InstalledAppItem,
    initialMode: GameLaunchMode,
    onDismiss: () -> Unit,
    onConfirm: (GameLaunchMode) -> Unit
) {
    var selected by remember { mutableStateOf(initialMode) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text("Chế độ mở ${item.label}", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GameLaunchMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { selected = mode }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected == mode,
                            onClick = { selected = mode },
                            colors = RadioButtonDefaults.colors(selectedColor = CyberEmerald, unselectedColor = TextSecondary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(mode.labelVi, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            val desc = when (mode) {
                                GameLaunchMode.SAFE_OFF -> "Đo mạng + dọn cache DNS rồi ngắt sạch VPN (tun0) trước khi mở game."
                                GameLaunchMode.GAME_FOCUS -> "Đo mạng + tự bỏ qua chính game này trong phiên Tập trung Game rồi mở game."
                                GameLaunchMode.WIREGUARD -> "Bật WireGuard (áp dụng tất cả ứng dụng, chỉ bỏ qua các ứng dụng đã chọn) rồi mở game."
                            }
                            Text(desc, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }) { Text("Lưu hồ sơ", color = CyberEmerald) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy", color = TextSecondary) }
        }
    )
}

@Composable
private fun CustomRuleRow(
    title: String,
    count: Int,
    editTag: String,
    importTag: String,
    onEdit: () -> Unit,
    onImport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(text = "$count tên miền", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(
            onClick = onImport,
            border = BorderStroke(1.dp, SubtleBorderNavy),
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier.height(48.dp).testTag(importTag)
        ) {
            Icon(Icons.Outlined.FileOpen, contentDescription = "Nhập .txt", tint = TextPrimary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(".txt", color = TextPrimary)
        }
        Spacer(modifier = Modifier.width(6.dp))
        OutlinedButton(
            onClick = onEdit,
            border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.5f)),
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier.height(48.dp).testTag(editTag)
        ) {
            Icon(Icons.Outlined.Edit, contentDescription = "Sửa danh sách", tint = CyberEmerald, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Sửa", color = CyberEmerald)
        }
    }
}

@Composable
private fun DomainListEditorDialog(
    title: String,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text(title, color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Mỗi dòng 1 tên miền. Tự bỏ BOM, http://, https:// và hỗ trợ khớp cả subdomain.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("example.com") },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("Lưu", color = CyberEmerald) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy", color = TextSecondary) }
        }
    )
}
