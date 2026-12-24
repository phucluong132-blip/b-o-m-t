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
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberEmeraldDim
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MainUiState

@Composable
fun GameAndFiltersTab(
    state: MainUiState,
    onToggleAds: (Boolean) -> Unit,
    onToggleGambling: (Boolean) -> Unit,
    onTogglePhishing: (Boolean) -> Unit,
    onSaveWhitelist: (String) -> Unit,
    onSaveBlacklist: (String) -> Unit,
    onImportWhitelistTxt: () -> Unit,
    onImportBlacklistTxt: () -> Unit,
    onToggleGameFocusApp: (String) -> Unit,
    onToggleBypassApp: (String) -> Unit
) {
    var editingWhitelist by remember { mutableStateOf(false) }
    var editingBlacklist by remember { mutableStateOf(false) }
    var showGameFocusList by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredApps by remember(state.installedApps, searchQuery, showGameFocusList, state.prefs.gameFocusBlockedApps, state.prefs.vpnBypassApps) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            val selectedSet = if (showGameFocusList) state.prefs.gameFocusBlockedApps else state.prefs.vpnBypassApps
            state.installedApps
                .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
                .sortedWith(
                    compareByDescending<com.example.ui.viewmodel.InstalledAppItem> { selectedSet.contains(it.packageName) }
                        .thenBy { it.label.lowercase() }
                )
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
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

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "3 nhóm lọc DNS (không lưu lịch sử duyệt web)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        ToggleSettingRow(
                            title = "Quảng cáo & Theo dõi",
                            subtitle = "${state.filterCounts.adsCount} tên miền • Trả về NXDOMAIN tức thì",
                            checked = state.prefs.blockAdsTrackers,
                            testTag = "toggle_filter_ads",
                            onCheckedChange = onToggleAds
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow(
                            title = "Cá cược & Cờ bạc",
                            subtitle = "${state.filterCounts.gamblingCount} tên miền • Chặn cả subdomain",
                            checked = state.prefs.blockGambling,
                            testTag = "toggle_filter_gambling",
                            onCheckedChange = onToggleGambling
                        )
                        HorizontalDivider(color = SubtleBorderNavy)
                        ToggleSettingRow(
                            title = "Lừa đảo & Mã độc",
                            subtitle = "${state.filterCounts.phishingCount} tên miền • Bảo vệ khỏi link giả",
                            checked = state.prefs.blockPhishingMalware,
                            testTag = "toggle_filter_phishing",
                            onCheckedChange = onTogglePhishing
                        )
                    }
                }
            }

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

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("apps_tab_game_focus")
                                .clickable { showGameFocusList = true },
                            shape = RoundedCornerShape(12.dp),
                            color = if (showGameFocusList) CyberEmeraldDim else DeepSlateSurface,
                            border = BorderStroke(1.dp, if (showGameFocusList) CyberEmerald else SubtleBorderNavy)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Chặn nền Game (${state.prefs.gameFocusBlockedApps.size})",
                                    color = if (showGameFocusList) CyberEmerald else TextPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("apps_tab_bypass")
                                .clickable { showGameFocusList = false },
                            shape = RoundedCornerShape(12.dp),
                            color = if (!showGameFocusList) CyberEmeraldDim else DeepSlateSurface,
                            border = BorderStroke(1.dp, if (!showGameFocusList) CyberEmerald else SubtleBorderNavy)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Bỏ qua VPN (${state.prefs.vpnBypassApps.size})",
                                    color = if (!showGameFocusList) CyberEmerald else TextPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Text(
                        text = if (showGameFocusList) {
                            "Tick các app hay chạy ngầm để chặn mạng khi bật chế độ Tập trung Game (game không được tick sẽ đi thẳng)."
                        } else {
                            "Tick game, ngân hàng hoặc app muốn đi thẳng ngoài VPN (áp dụng cho DNS & Lọc và WireGuard)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    if (showGameFocusList && state.prefs.gameFocusBlockedApps.isEmpty()) {
                        Surface(
                            color = Color(0xFF2B2009),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth().testTag("game_focus_empty_warning")
                        ) {
                            Text(
                                text = "An toàn: Bạn chưa chọn ứng dụng nền nào. LDP VPN sẽ từ chối bật Tập trung Game nếu danh sách trống để tránh chặn nhầm toàn bộ internet.",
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
                }
            }

            if (state.isLoadingApps) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = CyberEmerald, modifier = Modifier.size(28.dp))
                    }
                }
            } else {
                items(filteredApps, key = { it.packageName }) { item ->
                    val checked = if (showGameFocusList) {
                        state.prefs.gameFocusBlockedApps.contains(item.packageName)
                    } else {
                        state.prefs.vpnBypassApps.contains(item.packageName)
                    }
                    Surface(
                        color = DeepSlateSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (checked) CyberEmerald.copy(alpha = 0.45f) else SubtleBorderNavy),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (showGameFocusList) onToggleGameFocusApp(item.packageName)
                                else onToggleBypassApp(item.packageName)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.packageName,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (showGameFocusList) onToggleGameFocusApp(item.packageName)
                                    else onToggleBypassApp(item.packageName)
                                },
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

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (editingWhitelist) {
        DomainListEditorDialog(
            title = "Bỏ chặn (Whitelist)",
            initialText = state.prefs.customWhitelist.sorted().joinToString("\n"),
            onDismiss = { editingWhitelist = false },
            onSave = {
                onSaveWhitelist(it)
                editingWhitelist = false
            }
        )
    }

    if (editingBlacklist) {
        DomainListEditorDialog(
            title = "Chặn riêng (Blacklist)",
            initialText = state.prefs.customBlacklist.sorted().joinToString("\n"),
            onDismiss = { editingBlacklist = false },
            onSave = {
                onSaveBlacklist(it)
                editingBlacklist = false
            }
        )
    }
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
                    text = "Mỗi dòng 1 tên miền. Tự bỏ tiền tố http://, https:// và hỗ trợ khớp cả subdomain.",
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
            TextButton(onClick = { onSave(text) }) {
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
