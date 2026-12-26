package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.NoAdultContent
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.system.PinLockManager
import com.example.ui.components.DraggableGlassSegmentedBar
import com.example.ui.components.GlassCollapsibleCard
import com.example.ui.components.GlassCompactSwitch
import com.example.ui.components.GlassInsetDivider
import com.example.ui.components.GlassInsetGroup
import com.example.ui.components.GlassMenuRow
import com.example.ui.components.GlassSectionHeader
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.viewmodel.AegisViewModel
import com.example.ui.viewmodel.AppFilterChip
import com.example.ui.viewmodel.InstalledAppItem
import com.example.ui.viewmodel.MainUiState
import com.example.vpn.BulkPasteReport
import com.example.vpn.FocusSchedule
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FilterSheetType {
    UPDATE_BLOCKLISTS,
    CUSTOM_SOURCES,
    CUSTOM_RULES,
    SELF_TEST,
    GAME_PROFILES
}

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
    onLaunchGame: (GameProfile) -> Unit,
    onRunSelfTest: () -> Unit,
    onClearSelfTest: () -> Unit
) {
    // ONLY 2 sub-tabs: 0 = Bộ lọc, 1 = Ứng dụng
    var subTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedChip by rememberSaveable { mutableStateOf(AppFilterChip.ALL) }
    var activeSheet by remember { mutableStateOf<FilterSheetType?>(null) }
    var showBulkPaste by remember { mutableStateOf(false) }
    var bulkPasteAllow by remember { mutableStateOf(true) }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            // Slim 1-line header + draggable segmented bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Lọc & App",
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                )
                DraggableGlassSegmentedBar(
                    labels = listOf("Bộ lọc", "Ứng dụng (${state.prefs.vpnBypassApps.size})"),
                    selectedIndex = subTab,
                    accentForIndex = { idx ->
                        if (idx == 0) LiquidGlassColors.DnsPrimary else LiquidGlassColors.GamePrimary
                    },
                    height = 38.dp,
                    hapticEnabled = state.prefs.hapticEnabled,
                    isReducedMotion = state.isReducedMotion,
                    testTags = listOf("subtab_filters", "subtab_apps"),
                    onSelect = { subTab = it }
                )
            }

            AnimatedContent(
                targetState = subTab,
                transitionSpec = {
                    if (state.isReducedMotion) {
                        fadeIn() togetherWith fadeOut()
                    } else {
                        val forward = targetState > initialState
                        (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                            (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
                    }
                },
                label = "filterAppsSubTab"
            ) { tabIdx ->
                if (tabIdx == 0) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 92.dp + navBarBottom
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Group 1: BẢO VỆ MẶC ĐỊNH
                        item(key = "group_default_protection") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GlassSectionHeader("Bảo vệ mặc định")
                                GlassInsetGroup {
                                    FilterSwitchRow(
                                        title = "Quảng cáo",
                                        subtitle = "Nạp ${state.filterCounts.adsCount} · Chặn ${state.runtime.blockedAds}",
                                        icon = Icons.Rounded.Block,
                                        iconTint = LiquidGlassColors.DnsPrimary,
                                        checked = state.prefs.blockAdsTrackers,
                                        hapticEnabled = state.prefs.hapticEnabled,
                                        testTag = "toggle_filter_ads",
                                        onCheckedChange = onToggleAds
                                    )
                                    GlassInsetDivider()
                                    FilterSwitchRow(
                                        title = "Cá cược",
                                        subtitle = "Nạp ${state.filterCounts.gamblingCount} · Chặn ${state.runtime.blockedGambling}",
                                        icon = Icons.Rounded.Casino,
                                        iconTint = LiquidGlassColors.GamePrimary,
                                        checked = state.prefs.blockGambling,
                                        hapticEnabled = state.prefs.hapticEnabled,
                                        testTag = "toggle_filter_gambling",
                                        onCheckedChange = onToggleGambling
                                    )
                                    GlassInsetDivider()
                                    FilterSwitchRow(
                                        title = "Phim 18+",
                                        subtitle = "Nạp ${state.filterCounts.adultCount} · Chặn ${state.runtime.blockedAdult}",
                                        icon = Icons.Rounded.NoAdultContent,
                                        iconTint = LiquidGlassColors.ErrorCoral,
                                        checked = state.prefs.blockAdultNsfw,
                                        hapticEnabled = state.prefs.hapticEnabled,
                                        testTag = "toggle_filter_adult",
                                        onCheckedChange = onToggleAdult
                                    )
                                    GlassInsetDivider()
                                    FilterSwitchRow(
                                        title = "Lậu / Rác",
                                        subtitle = "Nạp ${state.filterCounts.piracyCount} · Chặn ${state.runtime.blockedPiracy}",
                                        icon = Icons.Rounded.WarningAmber,
                                        iconTint = LiquidGlassColors.GameSecondary,
                                        checked = state.prefs.blockPiracySpam,
                                        hapticEnabled = state.prefs.hapticEnabled,
                                        testTag = "toggle_filter_piracy",
                                        onCheckedChange = onTogglePiracy
                                    )
                                    GlassInsetDivider()
                                    FilterSwitchRow(
                                        title = "Lừa đảo",
                                        subtitle = "Nạp ${state.filterCounts.phishingCount} · Chặn ${state.runtime.blockedPhishing}",
                                        icon = Icons.Rounded.Security,
                                        iconTint = Color(0xFFFB7185),
                                        checked = state.prefs.blockPhishingMalware,
                                        hapticEnabled = state.prefs.hapticEnabled,
                                        testTag = "toggle_filter_phishing",
                                        onCheckedChange = onTogglePhishing
                                    )
                                }
                            }
                        }

                        // Group 2: DANH SÁCH & CẬP NHẬT
                        item(key = "group_lists_update") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GlassSectionHeader("Danh sách & cập nhật")
                                GlassInsetGroup {
                                    GlassMenuRow(
                                        title = "Cập nhật danh sách chặn",
                                        subtitle = lastUpdatedText,
                                        value = "$combinedTotal domain",
                                        icon = Icons.Rounded.CloudDownload,
                                        iconTint = LiquidGlassColors.DnsPrimary,
                                        testTag = "menu_update_blocklists",
                                        onClick = { activeSheet = FilterSheetType.UPDATE_BLOCKLISTS }
                                    )
                                    GlassInsetDivider()
                                    GlassMenuRow(
                                        title = "Nguồn Blocklist tùy chỉnh",
                                        subtitle = "HTTPS (hosts / adblock)",
                                        value = "${snap.sources.count { it.enabled }}/${snap.sources.size} bật",
                                        icon = Icons.AutoMirrored.Rounded.ListAlt,
                                        iconTint = LiquidGlassColors.InfoCyan,
                                        testTag = "accordion_custom_sources",
                                        onClick = { activeSheet = FilterSheetType.CUSTOM_SOURCES }
                                    )
                                }
                            }
                        }

                        // Group 3: QUY TẮC & KIỂM TRA
                        item(key = "group_rules_test") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GlassSectionHeader("Quy tắc & kiểm tra")
                                GlassInsetGroup {
                                    GlassMenuRow(
                                        title = "Quy tắc riêng",
                                        value = "${state.prefs.customWhitelist.size} cho · ${state.prefs.customBlacklist.size} chặn",
                                        icon = Icons.AutoMirrored.Rounded.Rule,
                                        iconTint = LiquidGlassColors.DnsPrimary,
                                        testTag = "accordion_custom_rules",
                                        onClick = { activeSheet = FilterSheetType.CUSTOM_RULES }
                                    )
                                    GlassInsetDivider()
                                    val testValue = state.dnsSelfTestResult?.let { "${it.passedCount}/${it.totalCount} đạt" } ?: "Chạy ngay"
                                    GlassMenuRow(
                                        title = "Tự kiểm tra chặn (5 nhóm)",
                                        value = testValue,
                                        icon = Icons.Rounded.VerifiedUser,
                                        iconTint = LiquidGlassColors.DnsGlow,
                                        testTag = "menu_self_test",
                                        onClick = { activeSheet = FilterSheetType.SELF_TEST }
                                    )
                                }
                            }
                        }

                        item(key = "honest_note") {
                            Text(
                                text = "Lưu ý: lọc DNS không chặn quảng cáo video cùng tên miền trên YouTube/TikTok.",
                                color = LiquidGlassColors.TextMuted,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 92.dp + navBarBottom
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Group 1: TẬP TRUNG GAME
                        item(key = "group_game_focus") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GlassSectionHeader("Tập trung Game")
                                GlassInsetGroup {
                                    val durText = if (state.prefs.gameFocusDuration.minutes == 0) "Vô hạn" else "${state.prefs.gameFocusDuration.minutes}p"
                                    GlassMenuRow(
                                        title = "Hồ sơ Game & Hẹn giờ",
                                        subtitle = "Mặc định: $durText",
                                        value = "${state.prefs.gameProfiles.size} hồ sơ",
                                        icon = Icons.Rounded.SportsEsports,
                                        iconTint = LiquidGlassColors.GamePrimary,
                                        testTag = "accordion_game_profiles",
                                        onClick = { activeSheet = FilterSheetType.GAME_PROFILES }
                                    )
                                    GlassInsetDivider(indentStart = 14.dp)
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            placeholder = { Text("Tìm ứng dụng hoặc game...", fontSize = 13.5.sp) },
                                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = LiquidGlassColors.TextMuted) },
                                            singleLine = true,
                                            colors = glassTextFieldColors(LiquidGlassColors.GamePrimary),
                                            modifier = Modifier.fillMaxWidth().testTag("apps_search_input")
                                        )
                                        val chipItems = listOf(AppFilterChip.ALL, AppFilterChip.BYPASSED, AppFilterChip.GAME)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                            chipItems.forEach { chip ->
                                                val isSel = selectedChip == chip
                                                Surface(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp)
                                                        .clickable { selectedChip = chip }
                                                        .testTag("app_chip_${chip.name.lowercase()}"),
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isSel) LiquidGlassColors.GamePrimary.copy(alpha = 0.22f) else Color(0x55060C16),
                                                    border = BorderStroke(0.85.dp, if (isSel) LiquidGlassColors.GamePrimary else Color.White.copy(alpha = 0.14f))
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                                        Text(
                                                            text = chip.labelVi,
                                                            color = if (isSel) LiquidGlassColors.GameGlow else LiquidGlassColors.TextSecondary,
                                                            fontSize = 12.5.sp,
                                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Group 2: ỨNG DỤNG ĐƯỢC BỎ QUA
                        item(key = "group_bypass_apps") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GlassSectionHeader(
                                    title = "Ứng dụng được bỏ qua",
                                    trailingText = if (state.prefs.vpnBypassApps.isNotEmpty()) "Bỏ chọn hết" else null,
                                    trailingColor = LiquidGlassColors.GameGlow,
                                    onTrailingClick = if (state.prefs.vpnBypassApps.isNotEmpty()) onClearBypassApps else null
                                )
                                Text(
                                    text = "Tích chọn = bỏ qua VPN & không bị chặn nền",
                                    color = LiquidGlassColors.TextMuted,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                )
                                if (state.isLoadingApps) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = LiquidGlassColors.GamePrimary)
                                    }
                                } else {
                                    GlassInsetGroup {
                                        if (filteredApps.isEmpty()) {
                                            Text(
                                                text = "Không tìm thấy ứng dụng phù hợp.",
                                                color = LiquidGlassColors.TextMuted,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        } else {
                                            filteredApps.forEachIndexed { idx, item ->
                                                if (idx > 0) GlassInsetDivider(indentStart = 14.dp)
                                                val bypassed = state.prefs.vpnBypassApps.contains(item.packageName)
                                                BypassAppRow(
                                                    item = item,
                                                    bypassed = bypassed,
                                                    hapticEnabled = state.prefs.hapticEnabled,
                                                    onToggle = { onToggleBypassApp(item.packageName) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    when (activeSheet) {
        FilterSheetType.UPDATE_BLOCKLISTS -> UpdateBlocklistsSheet(
            builtInTotal = builtInTotal,
            snap = snap,
            lastUpdatedText = lastUpdatedText,
            isUpdating = state.isUpdatingBlocklists,
            onDownloadBigBlocklists = onDownloadBigBlocklists,
            onClearBlocklistCache = onClearBlocklistCache,
            onDismiss = { activeSheet = null }
        )
        FilterSheetType.CUSTOM_SOURCES -> CustomSourcesSheet(
            snap = snap,
            hapticEnabled = state.prefs.hapticEnabled,
            onAddBlocklistSource = onAddBlocklistSource,
            onToggleBlocklistSource = onToggleBlocklistSource,
            onRemoveBlocklistSource = onRemoveBlocklistSource,
            onUpdateBlocklistsNow = onUpdateBlocklistsNow,
            onClearBlocklistCache = onClearBlocklistCache,
            onDismiss = { activeSheet = null }
        )
        FilterSheetType.CUSTOM_RULES -> CustomRulesSheet(
            allowList = state.prefs.customWhitelist,
            blockList = state.prefs.customBlacklist,
            ruleError = state.customRuleError,
            hapticEnabled = state.prefs.hapticEnabled,
            isReducedMotion = state.isReducedMotion,
            onAddAllowRule = onAddAllowRule,
            onRemoveAllowRule = onRemoveAllowRule,
            onAddBlockRule = onAddBlockRule,
            onRemoveBlockRule = onRemoveBlockRule,
            onClearCustomRuleError = onClearCustomRuleError,
            onImportWhitelistTxt = onImportWhitelistTxt,
            onImportBlacklistTxt = onImportBlacklistTxt,
            onExportCustomRulesTxt = onExportCustomRulesTxt,
            onOpenBulkPaste = { allow -> bulkPasteAllow = allow; showBulkPaste = true },
            onDismiss = { activeSheet = null }
        )
        FilterSheetType.SELF_TEST -> SelfTestSheet(
            report = state.dnsSelfTestResult,
            isRunning = state.isRunningSelfTest,
            onRunSelfTest = onRunSelfTest,
            onClearSelfTest = onClearSelfTest,
            onDismiss = { activeSheet = null }
        )
        FilterSheetType.GAME_PROFILES -> GameProfilesSheet(
            profiles = state.prefs.gameProfiles,
            games = games,
            selectedDuration = state.prefs.gameFocusDuration,
            onSelectGameFocusDuration = onSelectGameFocusDuration,
            onUpsertGameProfile = onUpsertGameProfile,
            onRemoveGameProfile = onRemoveGameProfile,
            onLaunchGame = onLaunchGame,
            onDismiss = { activeSheet = null }
        )
        null -> Unit
    }

    if (showBulkPaste) {
        BulkPasteDialog(
            isAllowlist = bulkPasteAllow,
            onApply = { raw -> onApplyBulkPaste(raw, bulkPasteAllow) },
            onDismiss = { showBulkPaste = false }
        )
    }
}

@Composable
private fun FilterSwitchRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    checked: Boolean,
    hapticEnabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    GlassMenuRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        iconTint = if (checked) iconTint else LiquidGlassColors.TextMuted,
        showChevron = false,
        testTag = testTag,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            GlassCompactSwitch(
                checked = checked,
                accentColor = iconTint,
                hapticEnabled = hapticEnabled,
                contentDescriptionText = title,
                onCheckedChange = onCheckedChange
            )
        }
    )
}

@Composable
private fun BypassAppRow(
    item: InstalledAppItem,
    bypassed: Boolean,
    hapticEnabled: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onToggle)
            .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
            .testTag("app_bypass_row_${item.packageName}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = item.label,
                    color = LiquidGlassColors.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isGame) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = LiquidGlassColors.GamePrimary.copy(alpha = 0.20f)
                    ) {
                        Text(
                            text = "Game",
                            color = LiquidGlassColors.GameGlow,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = if (bypassed) "Đã bỏ qua VPN" else item.packageName,
                color = if (bypassed) LiquidGlassColors.GameGlow else LiquidGlassColors.TextMuted,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        GlassCompactSwitch(
            checked = bypassed,
            accentColor = LiquidGlassColors.GamePrimary,
            hapticEnabled = hapticEnabled,
            contentDescriptionText = "Bỏ qua ${item.label}",
            onCheckedChange = { onToggle() }
        )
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
