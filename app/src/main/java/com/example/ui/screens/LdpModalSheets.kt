package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.system.AppHealthHelper
import com.example.ui.components.DraggableGlassSegmentedBar
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCompactActionButton
import com.example.ui.components.GlassCompactSwitch
import com.example.ui.components.GlassInsetDivider
import com.example.ui.components.GlassInsetGroup
import com.example.ui.components.GlassSheetPanel
import com.example.ui.components.LiquidGlassSlider
import com.example.ui.components.LiquidSheetDragHandle
import com.example.ui.components.LocalGlassAccentColor
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.tabularTextStyle
import com.example.ui.viewmodel.InstalledAppItem
import com.example.vpn.BlocklistUpdateStatus
import com.example.vpn.DynamicBlocklistSnapshot
import com.example.vpn.SelfTestReport

/**
 * Shared dark Liquid Glass ModalBottomSheet wrapper with a clean header & close button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassModalSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    accentColor: Color = LocalGlassAccentColor.current,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        scrimColor = LiquidGlassColors.GlassScrim,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null
    ) {
        GlassSheetPanel(accentColor = accentColor) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    LiquidSheetDragHandle(accentColor = accentColor)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = LiquidGlassColors.TextPrimary,
                            fontSize = 17.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                color = LiquidGlassColors.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng",
                            tint = LiquidGlassColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun UpdateBlocklistsSheet(
    builtInTotal: Int,
    snap: DynamicBlocklistSnapshot,
    lastUpdatedText: String,
    isUpdating: Boolean,
    onDownloadBigBlocklists: () -> Unit,
    onClearBlocklistCache: () -> Unit,
    onDismiss: () -> Unit
) {
    val combinedTotal = builtInTotal + snap.totalDomains
    GlassModalSheet(
        title = "Cập nhật danh sách chặn",
        subtitle = "Tổng $combinedTotal domain · $lastUpdatedText",
        onDismiss = onDismiss
    ) {
        GlassInsetGroup(cornerRadius = 16.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Tích hợp sẵn (5 nhóm)", color = LiquidGlassColors.TextSecondary, fontSize = 13.5.sp)
                Text(
                    "$builtInTotal domain",
                    style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)),
                    color = LiquidGlassColors.TextPrimary
                )
            }
            GlassInsetDivider(indentStart = 14.dp)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Nguồn động đã tải", color = LiquidGlassColors.TextSecondary, fontSize = 13.5.sp)
                Text(
                    "${snap.totalDomains} (${AppHealthHelper.formatBytes(snap.totalDiskBytes)})",
                    style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)),
                    color = LiquidGlassColors.DnsPrimary
                )
            }
            GlassInsetDivider(indentStart = 14.dp)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Cập nhật lần cuối", color = LiquidGlassColors.TextSecondary, fontSize = 13.5.sp)
                Text(lastUpdatedText, color = LiquidGlassColors.TextPrimary, fontSize = 13.5.sp)
            }
            GlassInsetDivider(indentStart = 14.dp)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Trạng thái nguồn", color = LiquidGlassColors.TextSecondary, fontSize = 13.5.sp)
                Text(
                    snap.buildStatusSummaryVi(),
                    color = LiquidGlassColors.InfoCyan,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        GlassActionButton(
            text = if (isUpdating) "Đang tải danh sách..." else "Cập nhật ngay",
            icon = Icons.Rounded.CloudDownload,
            accentColor = LiquidGlassColors.DnsPrimary,
            filled = true,
            isLoading = isUpdating,
            onClick = onDownloadBigBlocklists,
            modifier = Modifier.fillMaxWidth(),
            testTag = "btn_download_big_blocklists"
        )
        if (snap.totalDomains > 0) {
            GlassActionButton(
                text = "Xóa cache danh sách động",
                accentColor = LiquidGlassColors.ErrorCoral,
                onClick = onClearBlocklistCache,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun CustomSourcesSheet(
    snap: DynamicBlocklistSnapshot,
    hapticEnabled: Boolean,
    onAddBlocklistSource: (String, String) -> String?,
    onToggleBlocklistSource: (String, Boolean) -> Unit,
    onRemoveBlocklistSource: (String) -> Unit,
    onUpdateBlocklistsNow: () -> Unit,
    onClearBlocklistCache: () -> Unit,
    onDismiss: () -> Unit
) {
    var showAddForm by remember { mutableStateOf(snap.sources.isEmpty()) }
    var sourceName by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }
    var sourceError by remember { mutableStateOf<String?>(null) }

    GlassModalSheet(
        title = "Nguồn Blocklist (HTTPS)",
        subtitle = "${snap.sources.count { it.enabled }}/${snap.sources.size} nguồn đang bật",
        onDismiss = onDismiss
    ) {
        if (snap.sources.isNotEmpty()) {
            GlassInsetGroup(cornerRadius = 16.dp) {
                snap.sources.forEachIndexed { idx, src ->
                    if (idx > 0) GlassInsetDivider(indentStart = 14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(src.name, color = LiquidGlassColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            val statusColor = when (src.lastStatus) {
                                BlocklistUpdateStatus.UPDATED -> LiquidGlassColors.DnsPrimary
                                BlocklistUpdateStatus.NOT_MODIFIED -> LiquidGlassColors.InfoCyan
                                BlocklistUpdateStatus.ERROR -> LiquidGlassColors.ErrorCoral
                                BlocklistUpdateStatus.NEVER -> LiquidGlassColors.TextMuted
                            }
                            val statusLine = if (src.lastError != null) {
                                "${src.lastStatus.labelVi}: ${src.lastError}"
                            } else {
                                "${src.domainCount} domain · ${src.lastStatus.labelVi}"
                            }
                            Text(
                                text = statusLine,
                                color = statusColor,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        GlassCompactSwitch(
                            checked = src.enabled,
                            accentColor = LiquidGlassColors.DnsPrimary,
                            hapticEnabled = hapticEnabled,
                            contentDescriptionText = "Bật nguồn ${src.name}",
                            onCheckedChange = { onToggleBlocklistSource(src.id, it) }
                        )
                        IconButton(onClick = { onRemoveBlocklistSource(src.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Xóa nguồn ${src.name}",
                                tint = LiquidGlassColors.TextMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassCompactActionButton(
                text = if (showAddForm) "Đóng biểu mẫu" else "+ Thêm URL",
                accentColor = LiquidGlassColors.InfoCyan,
                onClick = { showAddForm = !showAddForm },
                modifier = Modifier.weight(1f)
            )
            if (snap.totalDomains > 0) {
                GlassCompactActionButton(
                    text = "Xóa cache",
                    accentColor = LiquidGlassColors.ErrorCoral,
                    onClick = onClearBlocklistCache,
                    modifier = Modifier.weight(0.8f)
                )
            }
        }
        if (showAddForm) {
            OutlinedTextField(
                value = sourceName,
                onValueChange = { sourceName = it; sourceError = null },
                label = { Text("Tên nguồn", fontSize = 13.sp) },
                singleLine = true,
                colors = glassTextFieldColors(LiquidGlassColors.InfoCyan),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = sourceUrl,
                onValueChange = { sourceUrl = it; sourceError = null },
                label = { Text("URL HTTPS (hosts / adblock)", fontSize = 13.sp) },
                singleLine = true,
                colors = glassTextFieldColors(LiquidGlassColors.InfoCyan),
                modifier = Modifier.fillMaxWidth()
            )
            sourceError?.let { Text(it, color = LiquidGlassColors.ErrorCoral, fontSize = 12.5.sp) }
            GlassActionButton(
                text = "Lưu & tải nguồn",
                filled = true,
                accentColor = LiquidGlassColors.InfoCyan,
                onClick = {
                    val err = onAddBlocklistSource(sourceName, sourceUrl)
                    if (err != null) sourceError = err
                    else {
                        sourceName = ""
                        sourceUrl = ""
                        showAddForm = false
                        onUpdateBlocklistsNow()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun CustomRulesSheet(
    allowList: Set<String>,
    blockList: Set<String>,
    ruleError: String?,
    hapticEnabled: Boolean,
    isReducedMotion: Boolean,
    onAddAllowRule: (String) -> Boolean,
    onRemoveAllowRule: (String) -> Unit,
    onAddBlockRule: (String) -> Boolean,
    onRemoveBlockRule: (String) -> Unit,
    onClearCustomRuleError: () -> Unit,
    onImportWhitelistTxt: () -> Unit,
    onImportBlacklistTxt: () -> Unit,
    onExportCustomRulesTxt: (Boolean) -> Unit,
    onOpenBulkPaste: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var ruleModeAllow by rememberSaveable { mutableStateOf(true) }
    var newRuleText by remember { mutableStateOf("") }
    var ruleSearchQuery by remember { mutableStateOf("") }
    val currentList = remember(ruleModeAllow, allowList, blockList, ruleSearchQuery) {
        val base = (if (ruleModeAllow) allowList else blockList).sorted()
        val q = ruleSearchQuery.trim().lowercase()
        if (q.isEmpty()) base else base.filter { it.lowercase().contains(q) }
    }

    GlassModalSheet(
        title = "Quy tắc riêng",
        subtitle = "${allowList.size} cho phép · ${blockList.size} luôn chặn",
        onDismiss = onDismiss
    ) {
        DraggableGlassSegmentedBar(
            labels = listOf("Cho phép (${allowList.size})", "Luôn chặn (${blockList.size})"),
            selectedIndex = if (ruleModeAllow) 0 else 1,
            accentForIndex = { if (it == 0) LiquidGlassColors.DnsPrimary else LiquidGlassColors.ErrorCoral },
            height = 38.dp,
            hapticEnabled = hapticEnabled,
            isReducedMotion = isReducedMotion,
            testTags = listOf("rules_allow_tab", "rules_block_tab"),
            onSelect = { ruleModeAllow = it == 0 }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newRuleText,
                onValueChange = { newRuleText = it; onClearCustomRuleError() },
                label = { Text("Tên miền (vd: ads.site.com)", fontSize = 13.sp) },
                singleLine = true,
                colors = glassTextFieldColors(LiquidGlassColors.DnsPrimary),
                modifier = Modifier.weight(1f)
            )
            GlassActionButton(
                text = "Thêm",
                filled = true,
                accentColor = if (ruleModeAllow) LiquidGlassColors.DnsPrimary else LiquidGlassColors.ErrorCoral,
                onClick = {
                    val ok = if (ruleModeAllow) onAddAllowRule(newRuleText) else onAddBlockRule(newRuleText)
                    if (ok) newRuleText = ""
                },
                modifier = Modifier.heightIn(min = 52.dp)
            )
        }
        ruleError?.let {
            Text(it, color = LiquidGlassColors.ErrorCoral, fontSize = 12.5.sp)
        }
        if ((if (ruleModeAllow) allowList else blockList).isNotEmpty()) {
            OutlinedTextField(
                value = ruleSearchQuery,
                onValueChange = { ruleSearchQuery = it },
                placeholder = { Text("Tìm nhanh quy tắc...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Tìm quy tắc", tint = LiquidGlassColors.TextMuted) },
                singleLine = true,
                colors = glassTextFieldColors(LiquidGlassColors.InfoCyan),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (currentList.isEmpty()) {
            Text(
                text = if (ruleSearchQuery.isBlank()) "Chưa có tên miền nào." else "Không tìm thấy quy tắc khớp \"$ruleSearchQuery\".",
                color = LiquidGlassColors.TextMuted,
                fontSize = 13.sp
            )
        } else {
            GlassInsetGroup(cornerRadius = 16.dp) {
                currentList.take(40).forEachIndexed { idx, domain ->
                    if (idx > 0) GlassInsetDivider(indentStart = 14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = domain,
                            color = LiquidGlassColors.TextPrimary,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            if (ruleModeAllow) onRemoveAllowRule(domain) else onRemoveBlockRule(domain)
                        }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Xóa $domain",
                                tint = LiquidGlassColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            GlassCompactActionButton(
                text = "Nhập .txt",
                onClick = { if (ruleModeAllow) onImportWhitelistTxt() else onImportBlacklistTxt() },
                modifier = Modifier.weight(1f)
            )
            GlassCompactActionButton(
                text = "Xuất .txt",
                onClick = { onExportCustomRulesTxt(ruleModeAllow) },
                modifier = Modifier.weight(1f)
            )
            GlassCompactActionButton(
                text = "Dán loạt",
                accentColor = LiquidGlassColors.DnsPrimary,
                onClick = { onOpenBulkPaste(ruleModeAllow) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun SelfTestSheet(
    report: SelfTestReport?,
    isRunning: Boolean,
    onRunSelfTest: () -> Unit,
    onClearSelfTest: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalSheet(
        title = "Tự kiểm tra chặn (5 nhóm)",
        subtitle = "Thử nghiệm 5 nhóm chặn + 1 tên miền sạch",
        accentColor = LiquidGlassColors.DnsPrimary,
        onDismiss = onDismiss
    ) {
        GlassActionButton(
            text = if (isRunning) "Đang kiểm tra..." else "Chạy kiểm tra ngay",
            icon = Icons.Rounded.Shield,
            accentColor = LiquidGlassColors.DnsPrimary,
            filled = true,
            isLoading = isRunning,
            onClick = onRunSelfTest,
            modifier = Modifier.fillMaxWidth(),
            testTag = "sheet_btn_run_selftest"
        )
        if (report != null) {
            val allOk = report.passedCount == report.totalCount
            val tint = if (allOk) LiquidGlassColors.DnsPrimary else LiquidGlassColors.WarningAmber
            GlassInsetGroup(cornerRadius = 16.dp, borderColor = tint.copy(alpha = 0.35f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Kết quả: ${report.passedCount}/${report.totalCount} đạt",
                        color = tint,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "DNS nhận: ${report.receivedDnsPackets}",
                        color = LiquidGlassColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
                report.items.forEach { item ->
                    GlassInsetDivider(indentStart = 14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.categoryLabel, color = LiquidGlassColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            Text(item.domain, color = LiquidGlassColors.TextMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = item.statusVi,
                            color = if (item.passed) LiquidGlassColors.DnsPrimary else LiquidGlassColors.ErrorCoral,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            TextButton(onClick = onClearSelfTest, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Xóa kết quả cũ", color = LiquidGlassColors.TextMuted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
internal fun GameProfilesSheet(
    profiles: List<GameProfile>,
    games: List<InstalledAppItem>,
    selectedDuration: GameFocusDuration,
    customMinutes: Int,
    onSelectGameFocusDuration: (GameFocusDuration) -> Unit,
    onSetCustomGameFocusMinutes: (Int) -> Unit,
    onUpsertGameProfile: (InstalledAppItem, GameLaunchMode, String?, GameFocusDuration) -> Unit,
    onRemoveGameProfile: (String) -> Unit,
    onLaunchGame: (GameProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var customMinutesInput by remember(customMinutes) { mutableStateOf(customMinutes.toString()) }

    GlassModalSheet(
        title = "Hồ sơ Game & Hẹn giờ",
        subtitle = "${profiles.size} hồ sơ đã lưu",
        accentColor = LiquidGlassColors.GamePrimary,
        onDismiss = onDismiss
    ) {
        Text("Thời lượng Tập trung Game mặc định", color = LiquidGlassColors.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        val durations = remember {
            listOf(
                GameFocusDuration.MIN_30,
                GameFocusDuration.MIN_60,
                GameFocusDuration.MIN_90,
                GameFocusDuration.CUSTOM,
                GameFocusDuration.UNLIMITED
            )
        }
        val durationLabels = remember { listOf("30p", "60p", "90p", "Tự chỉnh", "Vô hạn") }
        LiquidGlassSlider(
            valueIndex = durations.indexOf(selectedDuration).coerceAtLeast(0),
            stepLabels = durationLabels,
            onValueIndexChange = { idx ->
                durations.getOrNull(idx)?.let(onSelectGameFocusDuration)
            },
            accentColor = LiquidGlassColors.GamePrimary,
            testTagPrefix = "game_focus_duration_slider"
        )
        if (selectedDuration == GameFocusDuration.CUSTOM) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = customMinutesInput,
                    onValueChange = { raw ->
                        customMinutesInput = raw.filter { it.isDigit() }.take(3)
                    },
                    label = { Text("Số phút (5–360)", fontSize = 13.sp) },
                    singleLine = true,
                    colors = glassTextFieldColors(LiquidGlassColors.GamePrimary),
                    modifier = Modifier.weight(1f)
                )
                GlassActionButton(
                    text = "Áp dụng",
                    filled = true,
                    accentColor = LiquidGlassColors.GamePrimary,
                    onClick = {
                        val parsed = customMinutesInput.toIntOrNull()?.coerceIn(5, 360) ?: 45
                        customMinutesInput = parsed.toString()
                        onSetCustomGameFocusMinutes(parsed)
                    },
                    modifier = Modifier.heightIn(min = 52.dp)
                )
            }
        }
        if (profiles.isNotEmpty()) {
            Text("Hồ sơ đã lưu", color = LiquidGlassColors.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            GlassInsetGroup(cornerRadius = 16.dp) {
                profiles.forEachIndexed { idx, gp ->
                    if (idx > 0) GlassInsetDivider(indentStart = 14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(gp.label, color = LiquidGlassColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(gp.launchMode.shortLabel, color = LiquidGlassColors.GameGlow, fontSize = 11.5.sp)
                        }
                        GlassCompactActionButton(
                            text = "Chơi ngay",
                            icon = Icons.Rounded.PlayArrow,
                            accentColor = LiquidGlassColors.GamePrimary,
                            filled = true,
                            onClick = { onLaunchGame(gp); onDismiss() }
                        )
                        IconButton(onClick = { onRemoveGameProfile(gp.packageName) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa ${gp.label}", tint = LiquidGlassColors.TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        if (games.isNotEmpty()) {
            Text("Game đã cài trên máy", color = LiquidGlassColors.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            GlassInsetGroup(cornerRadius = 16.dp) {
                games.take(12).forEachIndexed { idx, game ->
                    if (idx > 0) GlassInsetDivider(indentStart = 14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = game.label,
                            color = LiquidGlassColors.TextPrimary,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { onUpsertGameProfile(game, GameLaunchMode.GAME_FOCUS, null, selectedDuration) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("+ Lưu", color = LiquidGlassColors.GamePrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Text("Không phát hiện ứng dụng loại Game nào trên thiết bị.", color = LiquidGlassColors.TextMuted, fontSize = 12.5.sp)
        }
    }
}
