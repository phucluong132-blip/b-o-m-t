package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NoAdultContent
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.GameFocusDuration
import com.example.data.preferences.GameLaunchMode
import com.example.data.preferences.GameProfile
import com.example.system.AppHealthHelper
import com.example.system.PinLockManager
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCollapsibleCard
import com.example.ui.components.GlassSegmentedPill
import com.example.ui.components.GlassSwitch
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.tabularTextStyle
import com.example.ui.viewmodel.AegisViewModel
import com.example.ui.viewmodel.AppFilterChip
import com.example.ui.viewmodel.InstalledAppItem
import com.example.ui.viewmodel.MainUiState
import com.example.vpn.BulkPasteReport
import com.example.vpn.FocusSchedule
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GameAndFiltersTab(
    state: MainUiState,
    openAppsSubTabSignal: Int,
    @Suppress("UNUSED_PARAMETER") onApplyHighSecurity: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onVerifyPin: (String) -> PinLockManager.VerifyOutcome,
    onToggleAds: (Boolean) -> Unit,
    onToggleGambling: (Boolean) -> Unit,
    onToggleAdult: (Boolean) -> Unit,
    onTogglePiracy: (Boolean) -> Unit,
    onTogglePhishing: (Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleSafeSearch: (Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleAntiRebinding: (Boolean) -> Unit,
    onAddAllowRule: (String) -> Boolean,
    onRemoveAllowRule: (String) -> Unit,
    onAddBlockRule: (String) -> Boolean,
    onRemoveBlockRule: (String) -> Unit,
    onClearCustomRuleError: () -> Unit,
    onApplyBulkPaste: (String, Boolean) -> BulkPasteReport,
    onExportCustomRulesTxt: (Boolean) -> Unit,
    onImportWhitelistTxt: () -> Unit,
    onImportBlacklistTxt: () -> Unit,
    onAddBlocklistSource: (String, String) -> String?,
    onToggleBlocklistSource: (String, Boolean) -> Unit,
    onRemoveBlocklistSource: (String) -> Unit,
    onUpdateBlocklistsNow: () -> Unit,
    onDownloadBigBlocklists: () -> Unit,
    onClearBlocklistCache: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onSaveFocusSchedule: (FocusSchedule) -> String?,
    @Suppress("UNUSED_PARAMETER") onToggleFocusSchedule: (String, Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onDeleteFocusSchedule: (String) -> Unit,
    onSelectGameFocusDuration: (GameFocusDuration) -> Unit,
    onToggleBypassApp: (String) -> Unit,
    onClearBypassApps: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onCheckSplitApp: (InstalledAppItem) -> Unit,
    @Suppress("UNUSED_PARAMETER") onCheckSplitTarget: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onClearSplitVerdict: () -> Unit,
    onUpsertGameProfile: (InstalledAppItem, GameLaunchMode, String?, GameFocusDuration) -> Unit,
    onRemoveGameProfile: (String) -> Unit,
    onLaunchGame: (GameProfile) -> Unit
) {
    // ONLY 2 sub-tabs: 0 = Bộ lọc, 1 = Ứng dụng
    var subTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedChip by rememberSaveable { mutableStateOf(AppFilterChip.ALL) }

    var rulesExpanded by rememberSaveable { mutableStateOf(false) }
    var sourcesExpanded by rememberSaveable { mutableStateOf(false) }
    var gameProfilesExpanded by rememberSaveable { mutableStateOf(false) }
    var ruleModeAllow by rememberSaveable { mutableStateOf(true) }
    var newRuleText by remember { mutableStateOf("") }
    var showBulkPaste by remember { mutableStateOf(false) }
    var showAddSource by remember { mutableStateOf(false) }
    var sourceName by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }
    var sourceError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(openAppsSubTabSignal) {
        if (openAppsSubTabSignal > 0) subTab = 1
    }

    val filteredApps = remember(state.installedApps, state.prefs.vpnBypassApps, searchQuery, selectedChip) {
        AegisViewModel.filterAndSortApps(
            apps = state.installedApps,
            bypassedSet = state.prefs.vpnBypassApps,
            filterChip = selectedChip,
            query = searchQuery
        )
    }

    val games = remember(state.installedApps) { state.installedApps.filter { it.isGame } }
    val snap = state.blocklistSnapshot
    val builtInTotal = state.filterCounts.adsCount + state.filterCounts.gamblingCount +
        state.filterCounts.adultCount + state.filterCounts.piracyCount + state.filterCounts.phishingCount
    val combinedTotal = builtInTotal + snap.totalDomains
    val lastUpdatedText = remember(snap.lastUpdatedMs) {
        if (snap.lastUpdatedMs > 0L) {
            SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(snap.lastUpdatedMs))
        } else "Chưa tải nguồn động"
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 112.dp + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header_subtabs") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Lọc & App",
                        color = LiquidGlassColors.TextPrimary,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold
                    )
                    GlassSegmentedPill(
                        labels = listOf("Bộ lọc", "Ứng dụng (${state.prefs.vpnBypassApps.size})"),
                        selectedIndex = subTab,
                        accentForIndex = { idx ->
                            if (idx == 0) LiquidGlassColors.DnsPrimary else LiquidGlassColors.GamePrimary
                        },
                        testTags = listOf("subtab_filters", "subtab_apps"),
                        onSelect = { subTab = it }
                    )
                }
            }

            if (subTab == 0) {
                // Prominent Update Blocklists Glass Card
                item(key = "update_blocklists") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        accentColor = LiquidGlassColors.DnsPrimary,
                        highlighted = true
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Cập nhật danh sách chặn",
                                    color = LiquidGlassColors.TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$combinedTotal domain",
                                    style = tabularTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold)),
                                    color = LiquidGlassColors.DnsPrimary
                                )
                            }
                            Text(
                                text = "Tích hợp: $builtInTotal · Nguồn động: ${snap.totalDomains} (${AppHealthHelper.formatBytes(snap.totalDiskBytes)}) · $lastUpdatedText",
                                style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)),
                                color = LiquidGlassColors.TextSecondary,
                                lineHeight = 18.sp
                            )
                            GlassActionButton(
                                text = if (state.isUpdatingBlocklists) "Đang tải danh sách..." else "Cập nhật danh sách chặn",
                                icon = Icons.Rounded.CloudDownload,
                                accentColor = LiquidGlassColors.DnsPrimary,
                                filled = true,
                                isLoading = state.isUpdatingBlocklists,
                                onClick = onDownloadBigBlocklists,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "btn_download_big_blocklists"
                            )
                        }
                    }
                }

                // 5 BIG Liquid Glass Filter Switch Cards
                item(key = "filter_ads") {
                    BigFilterGlassCard(
                        title = "Quảng cáo",
                        icon = Icons.Rounded.Block,
                        loadedCount = state.filterCounts.adsCount,
                        blockedCount = state.runtime.blockedAds,
                        checked = state.prefs.blockAdsTrackers,
                        accent = LiquidGlassColors.DnsPrimary,
                        testTag = "toggle_filter_ads",
                        onCheckedChange = onToggleAds
                    )
                }
                item(key = "filter_gambling") {
                    BigFilterGlassCard(
                        title = "Cá cược",
                        icon = Icons.Rounded.Casino,
                        loadedCount = state.filterCounts.gamblingCount,
                        blockedCount = state.runtime.blockedGambling,
                        checked = state.prefs.blockGambling,
                        accent = LiquidGlassColors.GamePrimary,
                        testTag = "toggle_filter_gambling",
                        onCheckedChange = onToggleGambling
                    )
                }
                item(key = "filter_adult") {
                    BigFilterGlassCard(
                        title = "Phim 18+",
                        icon = Icons.Rounded.NoAdultContent,
                        loadedCount = state.filterCounts.adultCount,
                        blockedCount = state.runtime.blockedAdult,
                        checked = state.prefs.blockAdultNsfw,
                        accent = LiquidGlassColors.ErrorCoral,
                        testTag = "toggle_filter_adult",
                        onCheckedChange = onToggleAdult
                    )
                }
                item(key = "filter_piracy") {
                    BigFilterGlassCard(
                        title = "Lậu / Rác",
                        icon = Icons.Rounded.WarningAmber,
                        loadedCount = state.filterCounts.piracyCount,
                        blockedCount = state.runtime.blockedPiracy,
                        checked = state.prefs.blockPiracySpam,
                        accent = LiquidGlassColors.GameSecondary,
                        testTag = "toggle_filter_piracy",
                        onCheckedChange = onTogglePiracy
                    )
                }
                item(key = "filter_phishing") {
                    BigFilterGlassCard(
                        title = "Lừa đảo",
                        icon = Icons.Rounded.Security,
                        loadedCount = state.filterCounts.phishingCount,
                        blockedCount = state.runtime.blockedPhishing,
                        checked = state.prefs.blockPhishingMalware,
                        accent = Color(0xFFFB7185),
                        testTag = "toggle_filter_phishing",
                        onCheckedChange = onTogglePhishing
                    )
                }

                // 1-line honest note
                item(key = "honest_note") {
                    Text(
                        text = "Lưu ý thật: lọc DNS không chặn được quảng cáo video cùng tên miền trên YouTube hoặc TikTok.",
                        color = LiquidGlassColors.TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                // ONLY 2 collapsed glass accordions: Quy tắc riêng & Nguồn Blocklist tùy chỉnh
                item(key = "acc_custom_rules") {
                    GlassCollapsibleCard(
                        title = "Quy tắc riêng",
                        subtitle = "${state.prefs.customWhitelist.size} cho phép · ${state.prefs.customBlacklist.size} luôn chặn",
                        expanded = rulesExpanded,
                        accentColor = LiquidGlassColors.DnsPrimary,
                        testTag = "accordion_custom_rules",
                        onToggle = { rulesExpanded = !rulesExpanded }
                    ) {
                        GlassSegmentedPill(
                            labels = listOf("Cho phép (${state.prefs.customWhitelist.size})", "Luôn chặn (${state.prefs.customBlacklist.size})"),
                            selectedIndex = if (ruleModeAllow) 0 else 1,
                            accentForIndex = { if (it == 0) LiquidGlassColors.DnsPrimary else LiquidGlassColors.ErrorCoral },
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
                        state.customRuleError?.let {
                            Text(it, color = LiquidGlassColors.ErrorCoral, fontSize = 13.sp)
                        }
                        val currentList = (if (ruleModeAllow) state.prefs.customWhitelist else state.prefs.customBlacklist).sorted()
                        if (currentList.isEmpty()) {
                            Text("Chưa có tên miền nào.", color = LiquidGlassColors.TextMuted, fontSize = 13.sp)
                        } else {
                            currentList.take(25).forEach { domain ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = domain,
                                        color = LiquidGlassColors.TextPrimary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = {
                                        if (ruleModeAllow) onRemoveAllowRule(domain) else onRemoveBlockRule(domain)
                                    }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa $domain", tint = LiquidGlassColors.TextMuted)
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            GlassActionButton(
                                text = "Nhập .txt",
                                onClick = { if (ruleModeAllow) onImportWhitelistTxt() else onImportBlacklistTxt() },
                                modifier = Modifier.weight(1f)
                            )
                            GlassActionButton(
                                text = "Xuất .txt",
                                onClick = { onExportCustomRulesTxt(ruleModeAllow) },
                                modifier = Modifier.weight(1f)
                            )
                            GlassActionButton(
                                text = "Dán loạt",
                                accentColor = LiquidGlassColors.DnsPrimary,
                                onClick = { showBulkPaste = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "acc_custom_sources") {
                    GlassCollapsibleCard(
                        title = "Nguồn Blocklist tùy chỉnh",
                        subtitle = "${snap.sources.count { it.enabled }}/${snap.sources.size} nguồn đang bật",
                        expanded = sourcesExpanded,
                        accentColor = LiquidGlassColors.InfoCyan,
                        testTag = "accordion_custom_sources",
                        onToggle = { sourcesExpanded = !sourcesExpanded }
                    ) {
                        snap.sources.forEach { src ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(src.name, color = LiquidGlassColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = src.lastError ?: "${src.domainCount} domain",
                                        color = if (src.lastError != null) LiquidGlassColors.ErrorCoral else LiquidGlassColors.TextMuted,
                                        fontSize = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                GlassSwitch(
                                    checked = src.enabled,
                                    accentColor = LiquidGlassColors.DnsPrimary,
                                    onCheckedChange = { onToggleBlocklistSource(src.id, it) }
                                )
                                IconButton(onClick = { onRemoveBlocklistSource(src.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa nguồn ${src.name}", tint = LiquidGlassColors.TextMuted)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            GlassActionButton(
                                text = if (showAddSource) "Đóng biểu mẫu" else "+ Thêm URL",
                                accentColor = LiquidGlassColors.InfoCyan,
                                onClick = { showAddSource = !showAddSource },
                                modifier = Modifier.weight(1f)
                            )
                            if (snap.totalDomains > 0) {
                                GlassActionButton(
                                    text = "Xóa cache",
                                    accentColor = LiquidGlassColors.ErrorCoral,
                                    onClick = onClearBlocklistCache,
                                    modifier = Modifier.weight(0.8f)
                                )
                            }
                        }
                        if (showAddSource) {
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
                            sourceError?.let { Text(it, color = LiquidGlassColors.ErrorCoral, fontSize = 13.sp) }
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
                                        showAddSource = false
                                        onUpdateBlocklistsNow()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                // SUB-TAB 2: ỨNG DỤNG (1 danh sách bỏ qua duy nhất — addDisallowedApplication)
                item(key = "apps_controls") {
                    GlassCard(cornerRadius = 22.dp, accentColor = LiquidGlassColors.GamePrimary) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "App được tích sẽ KHÔNG bị VPN chặn / không đi qua hầm.",
                                color = LiquidGlassColors.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Tìm ứng dụng hoặc game...", fontSize = 14.sp) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = LiquidGlassColors.TextMuted) },
                                singleLine = true,
                                colors = glassTextFieldColors(LiquidGlassColors.GamePrimary),
                                modifier = Modifier.fillMaxWidth().testTag("apps_search_input")
                            )
                            // 3 filter chips ONLY: Tất cả | Đã bỏ qua | Game
                            val chipItems = listOf(AppFilterChip.ALL, AppFilterChip.BYPASSED, AppFilterChip.GAME)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                chipItems.forEach { chip ->
                                    val isSel = selectedChip == chip
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clickable { selectedChip = chip }
                                            .testTag("app_chip_${chip.name.lowercase()}"),
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSel) LiquidGlassColors.GamePrimary.copy(alpha = 0.22f) else Color(0x55060C16),
                                        border = BorderStroke(1.dp, if (isSel) LiquidGlassColors.GamePrimary else Color.White.copy(alpha = 0.14f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                            Text(
                                                text = chip.labelVi,
                                                color = if (isSel) LiquidGlassColors.GameGlow else LiquidGlassColors.TextSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                            if (state.prefs.vpnBypassApps.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Đã ghim ${state.prefs.vpnBypassApps.size} app bỏ qua lên đầu",
                                        color = LiquidGlassColors.GameGlow,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    TextButton(onClick = onClearBypassApps, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text("Bỏ chọn hết", color = LiquidGlassColors.TextSecondary, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Compact Game Profile accordion (30p/60p/90p/Vô hạn, Chơi ngay)
                item(key = "acc_game_profiles") {
                    GlassCollapsibleCard(
                        title = "Hồ sơ Game",
                        subtitle = "${state.prefs.gameProfiles.size} hồ sơ · Hẹn giờ mặc định: ${if (state.prefs.gameFocusDuration.minutes == 0) "Vô hạn" else "${state.prefs.gameFocusDuration.minutes}p"}",
                        expanded = gameProfilesExpanded,
                        accentColor = LiquidGlassColors.GamePrimary,
                        testTag = "accordion_game_profiles",
                        onToggle = { gameProfilesExpanded = !gameProfilesExpanded }
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(
                                GameFocusDuration.MIN_30 to "30p",
                                GameFocusDuration.MIN_60 to "60p",
                                GameFocusDuration.MIN_90 to "90p",
                                GameFocusDuration.UNLIMITED to "Vô hạn"
                            ).forEach { (dur, label) ->
                                val sel = state.prefs.gameFocusDuration == dur
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clickable { onSelectGameFocusDuration(dur) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (sel) LiquidGlassColors.GamePrimary.copy(alpha = 0.24f) else Color(0x55060C16),
                                    border = BorderStroke(1.dp, if (sel) LiquidGlassColors.GamePrimary else Color.White.copy(alpha = 0.14f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            color = if (sel) LiquidGlassColors.GameGlow else LiquidGlassColors.TextSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        if (state.prefs.gameProfiles.isNotEmpty()) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                            state.prefs.gameProfiles.forEach { gp ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(gp.label, color = LiquidGlassColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(gp.launchMode.shortLabel, color = LiquidGlassColors.GameGlow, fontSize = 13.sp)
                                    }
                                    GlassActionButton(
                                        text = "Chơi ngay",
                                        icon = Icons.Rounded.PlayArrow,
                                        accentColor = LiquidGlassColors.GamePrimary,
                                        filled = true,
                                        onClick = { onLaunchGame(gp) }
                                    )
                                    IconButton(onClick = { onRemoveGameProfile(gp.packageName) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa ${gp.label}", tint = LiquidGlassColors.TextMuted)
                                    }
                                }
                            }
                        }
                        if (games.isNotEmpty()) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                            games.take(8).forEach { game ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = game.label,
                                        color = LiquidGlassColors.TextPrimary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { onUpsertGameProfile(game, GameLaunchMode.GAME_FOCUS, null, state.prefs.gameFocusDuration) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("+ Lưu", color = LiquidGlassColors.GamePrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.isLoadingApps) {
                    item(key = "apps_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = LiquidGlassColors.GamePrimary)
                        }
                    }
                } else {
                    items(items = filteredApps, key = { it.packageName }) { item ->
                        val bypassed = state.prefs.vpnBypassApps.contains(item.packageName)
                        GlassCard(
                            cornerRadius = 18.dp,
                            accentColor = LiquidGlassColors.GamePrimary,
                            highlighted = bypassed,
                            fillColor = if (bypassed) LiquidGlassColors.GamePrimary.copy(alpha = 0.12f) else LiquidGlassColors.GlassBase,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleBypassApp(item.packageName) }
                                .testTag("app_bypass_row_${item.packageName}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = item.label,
                                            color = LiquidGlassColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (item.isGame) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = LiquidGlassColors.GamePrimary.copy(alpha = 0.20f)
                                            ) {
                                                Text(
                                                    text = "Game",
                                                    color = LiquidGlassColors.GameGlow,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (bypassed) "Đã bỏ qua VPN" else item.packageName,
                                        color = if (bypassed) LiquidGlassColors.GameGlow else LiquidGlassColors.TextMuted,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                GlassSwitch(
                                    checked = bypassed,
                                    accentColor = LiquidGlassColors.GamePrimary,
                                    onCheckedChange = { onToggleBypassApp(item.packageName) },
                                    contentDescriptionText = "Bỏ qua ${item.label}"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBulkPaste) {
        BulkPasteDialog(
            isAllowlist = ruleModeAllow,
            onApply = { raw -> onApplyBulkPaste(raw, ruleModeAllow) },
            onDismiss = { showBulkPaste = false }
        )
    }
}

@Composable
private fun BigFilterGlassCard(
    title: String,
    icon: ImageVector,
    loadedCount: Int,
    blockedCount: Long,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    GlassCard(
        cornerRadius = 20.dp,
        accentColor = accent,
        highlighted = checked,
        fillColor = if (checked) accent.copy(alpha = 0.10f) else LiquidGlassColors.GlassBase,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = if (checked) 0.24f else 0.10f),
                border = BorderStroke(1.dp, accent.copy(alpha = if (checked) 0.55f else 0.20f))
            ) {
                Box(modifier = Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = if (checked) accent else LiquidGlassColors.TextMuted, modifier = Modifier.size(22.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Đang nạp $loadedCount domain · Chặn $blockedCount lần",
                    style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)),
                    color = if (checked) LiquidGlassColors.TextSecondary else LiquidGlassColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlassSwitch(
                checked = checked,
                accentColor = accent,
                onCheckedChange = onCheckedChange,
                contentDescriptionText = title
            )
        }
    }
}

@Composable
internal fun glassTextFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = accent,
    unfocusedBorderColor = Color.White.copy(alpha = 0.20f),
    focusedTextColor = LiquidGlassColors.TextPrimary,
    unfocusedTextColor = LiquidGlassColors.TextPrimary,
    focusedLabelColor = accent,
    unfocusedLabelColor = LiquidGlassColors.TextMuted,
    focusedContainerColor = LiquidGlassColors.GlassInput,
    unfocusedContainerColor = LiquidGlassColors.GlassInput,
    cursorColor = accent
)

@Composable
internal fun CollapsibleCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    testTag: String,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    GlassCollapsibleCard(
        title = title,
        subtitle = subtitle,
        expanded = expanded,
        testTag = testTag,
        onToggle = onToggle
    ) {
        content()
    }
}
