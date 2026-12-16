package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.BrowserInterceptAction
import com.example.browser.BrowserSecurityEngine
import com.example.browser.BrowserSessionManager
import com.example.browser.BrowserSessionUiState
import com.example.browser.BrowserTabState
import com.example.data.local.RuleCategory
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.BrowserUserAgentMode
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.UserSecurityPreferences
import com.example.ui.components.VeloAmbientBackdrop
import com.example.ui.components.VeloGlassCard
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import java.util.concurrent.atomic.AtomicReference

private data class QuickBookmark(
    val title: String,
    val url: String
)

private val PRIVATE_BOOKMARKS = listOf(
    QuickBookmark("DuckDuckGo", "https://duckduckgo.com"),
    QuickBookmark("Wikipedia", "https://en.m.wikipedia.org"),
    QuickBookmark("VnExpress", "https://vnexpress.net"),
    QuickBookmark("GitHub", "https://github.com")
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(
    browserState: BrowserSessionUiState,
    preferences: UserSecurityPreferences,
    browserSecurityEngine: BrowserSecurityEngine,
    browserSessionManager: BrowserSessionManager,
    onRequestBlocked: (tabId: String, host: String, category: RuleCategory) -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleWebRtcBlock: (Boolean) -> Unit,
    onToggleHttpsOnly: (Boolean) -> Unit,
    onToggleThirdPartyCookies: (Boolean) -> Unit,
    onSelectUserAgentMode: (BrowserUserAgentMode) -> Unit,
    onSelectDnsProvider: (DnsProvider) -> Unit,
    onToggleSiteAdBlock: (host: String, blockAdsOnSite: Boolean) -> Unit,
    onClearTrackingData: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val focusManager = LocalFocusManager.current

    val activeTab = browserState.activeTab
    var addressInput by remember(activeTab.id) {
        mutableStateOf(if (activeTab.url == "about:blank") "" else activeTab.url)
    }
    LaunchedEffect(activeTab.id, activeTab.url) {
        addressInput = if (activeTab.url == "about:blank") "" else activeTab.url
    }

    var showSecuritySheet by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }

    val preferencesRef = remember { AtomicReference(preferences) }
    val currentHostRef = remember { AtomicReference(BrowserSecurityEngine.extractHost(activeTab.url)) }
    SideEffect {
        preferencesRef.set(preferences)
        currentHostRef.set(BrowserSecurityEngine.extractHost(activeTab.url))
        browserSessionManager.applyPrivacySettingsToAllWebViews(preferences)
    }

    val navigateToInput: (String) -> Unit = { raw ->
        focusManager.clearFocus()
        val normalized = BrowserSecurityEngine.normalizeNavigableInput(
            rawInput = raw,
            httpsOnlyEnabled = preferences.browserHttpsOnlyEnabled
        )
        currentHostRef.set(BrowserSecurityEngine.extractHost(normalized))
        browserSessionManager.updateTabNavigation(
            tabId = activeTab.id,
            url = normalized,
            isLoading = normalized != "about:blank",
            resetPageBlockedCount = true
        )
        if (normalized != "about:blank") {
            browserSessionManager.getWebView(activeTab.id)?.loadUrl(normalized)
        }
    }

    BackHandler(enabled = activeTab.url != "about:blank") {
        val wv = browserSessionManager.getWebView(activeTab.id)
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            browserSessionManager.updateTabNavigation(
                tabId = activeTab.id,
                url = "about:blank",
                title = strings.browserHomeTitle,
                isLoading = false,
                canGoBack = false,
                canGoForward = wv?.canGoForward() ?: false,
                resetPageBlockedCount = true
            )
        }
    }

    VeloAmbientBackdrop(
        accentColor = veloColors.cyan,
        intensity = 0.45f,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
                    .imePadding()
            ) {
                // Minimalist Address & Security Bar
                VeloGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    borderColor = when {
                        activeTab.sslInfo.hasSslError -> veloColors.crimson.copy(alpha = 0.7f)
                        activeTab.sslInfo.isHttps -> veloColors.emerald.copy(alpha = 0.45f)
                        else -> veloColors.glassBorder
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { showSecuritySheet = true },
                            modifier = Modifier.testTag("browser_security_status_button")
                        ) {
                            val (secIcon, secTint) = when {
                                activeTab.sslInfo.hasSslError -> Icons.Filled.WarningAmber to veloColors.crimson
                                activeTab.sslInfo.isHttps -> Icons.Filled.Lock to veloColors.emerald
                                activeTab.url == "about:blank" -> Icons.Filled.Shield to veloColors.cyan
                                else -> Icons.Filled.WarningAmber to veloColors.amber
                            }
                            Icon(
                                imageVector = secIcon,
                                contentDescription = strings.browserSiteSecurityTitle,
                                tint = secTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (addressInput.isEmpty()) {
                                Text(
                                    text = strings.browserAddressHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = addressInput,
                                onValueChange = { addressInput = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(veloColors.cyan),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(
                                    onGo = { navigateToInput(addressInput) }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("browser_address_input")
                            )
                        }

                        // Real-time blocked ads & trackers badge
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = veloColors.emeraldDim,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showSecuritySheet = true }
                                .testTag("browser_blocked_counter_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = strings.browserAdBlockTitle,
                                    tint = veloColors.emerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${activeTab.blockedCountOnPage}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = veloColors.emerald
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                val wv = browserSessionManager.getWebView(activeTab.id)
                                if (activeTab.isLoading) {
                                    wv?.stopLoading()
                                    browserSessionManager.updateTabNavigation(activeTab.id, isLoading = false)
                                } else if (activeTab.url == "about:blank") {
                                    if (addressInput.isNotBlank()) navigateToInput(addressInput)
                                } else {
                                    wv?.reload()
                                }
                            },
                            modifier = Modifier.testTag("browser_reload_stop_button")
                        ) {
                            Icon(
                                imageVector = if (activeTab.isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
                                contentDescription = if (activeTab.isLoading) strings.closeAction else "Reload",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (activeTab.isLoading) {
                    LinearProgressIndicator(
                        progress = { (activeTab.progress.coerceIn(5, 100)) / 100f },
                        color = veloColors.cyan,
                        trackColor = veloColors.cyanDim,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .height(2.dp)
                    )
                }

                // Main Content: Privacy Home or Live WebView
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (activeTab.url == "about:blank") {
                        PrivacyBrowserHomeContent(
                            browserState = browserState,
                            preferences = preferences,
                            onNavigateUrl = navigateToInput,
                            onOpenPrivacySheet = { showPrivacySheet = true },
                            onClearData = {
                                onClearTrackingData()
                                onShowMessage(strings.browserClearDataSuccess)
                            }
                        )
                    } else {
                        androidx.compose.runtime.key(activeTab.id) {
                            PrivacyWebViewContainer(
                                tab = activeTab,
                                preferencesRef = preferencesRef,
                                currentHostRef = currentHostRef,
                                isVietnamese = preferences.language == AppLanguage.VI,
                                browserSecurityEngine = browserSecurityEngine,
                                browserSessionManager = browserSessionManager,
                                onRequestBlocked = onRequestBlocked
                            )
                        }
                    }
                }

                // Compact Bottom Browser Control Bar
                Surface(
                    color = veloColors.glassSurfaceElevated,
                    border = BorderStroke(1.dp, veloColors.glassBorder.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val wv = browserSessionManager.getWebView(activeTab.id)
                                if (wv != null && wv.canGoBack()) {
                                    wv.goBack()
                                } else if (activeTab.url != "about:blank") {
                                    browserSessionManager.updateTabNavigation(
                                        tabId = activeTab.id,
                                        url = "about:blank",
                                        title = strings.browserHomeTitle,
                                        isLoading = false,
                                        canGoBack = false,
                                        resetPageBlockedCount = true
                                    )
                                }
                            },
                            enabled = activeTab.canGoBack || activeTab.url != "about:blank",
                            modifier = Modifier.testTag("browser_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }

                        IconButton(
                            onClick = { browserSessionManager.getWebView(activeTab.id)?.goForward() },
                            enabled = activeTab.canGoForward,
                            modifier = Modifier.testTag("browser_forward_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Forward"
                            )
                        }

                        IconButton(
                            onClick = {
                                browserSessionManager.updateTabNavigation(
                                    tabId = activeTab.id,
                                    url = "about:blank",
                                    title = strings.browserHomeTitle,
                                    isLoading = false,
                                    canGoBack = false,
                                    resetPageBlockedCount = true
                                )
                            },
                            modifier = Modifier.testTag("browser_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Home,
                                contentDescription = strings.browserHomeTitle
                            )
                        }

                        IconButton(
                            onClick = { showTabsSheet = true },
                            modifier = Modifier.testTag("browser_tabs_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Tab,
                                    contentDescription = strings.browserTabsTitle
                                )
                                Text(
                                    text = "${browserState.tabs.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(top = 1.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                onClearTrackingData()
                                onShowMessage(strings.browserClearDataSuccess)
                            },
                            modifier = Modifier.testTag("browser_quick_clean_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CleaningServices,
                                contentDescription = strings.browserClearDataButton,
                                tint = veloColors.amber
                            )
                        }

                        IconButton(
                            onClick = { showPrivacySheet = true },
                            modifier = Modifier.testTag("browser_privacy_sheet_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = strings.browserPrivacySettingsTitle,
                                tint = veloColors.cyan
                            )
                        }
                    }
                }
            }
        }
    }

    // Sheet 1: Site Security & SSL Certificate Inspector
    if (showSecuritySheet) {
        val currentHost = BrowserSecurityEngine.extractHost(activeTab.url)
        val isSiteAdBlockOn = if (currentHost.isNotBlank()) {
            !BrowserSecurityEngine.isSiteWhitelisted(currentHost, preferences.browserSiteWhitelist)
        } else {
            true
        }
        ModalBottomSheet(
            onDismissRequest = { showSecuritySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = strings.browserSiteSecurityTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                val (badgeLabel, badgeTint, badgeBg) = when {
                    activeTab.sslInfo.hasSslError -> Triple(
                        strings.browserSslErrorBadge,
                        veloColors.crimson,
                        veloColors.crimsonDim
                    )
                    activeTab.sslInfo.isHttps -> Triple(
                        strings.browserSslVerifiedBadge,
                        veloColors.emerald,
                        veloColors.emeraldDim
                    )
                    else -> Triple(
                        strings.browserHttpInsecureBadge,
                        veloColors.amber,
                        veloColors.amberDim
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeBg)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (activeTab.sslInfo.isHttps && !activeTab.sslInfo.hasSslError) {
                            Icons.Filled.Lock
                        } else {
                            Icons.Filled.WarningAmber
                        },
                        contentDescription = badgeLabel,
                        tint = badgeTint
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = badgeTint
                        )
                        if (currentHost.isNotBlank()) {
                            Text(
                                text = currentHost,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                VeloGlassCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeTab.sslInfo.issuedTo.isNotBlank() || activeTab.sslInfo.issuedBy.isNotBlank()) {
                            SslDetailRow(strings.browserSslIssuedToLabel, activeTab.sslInfo.issuedTo.ifBlank { currentHost })
                            SslDetailRow(strings.browserSslIssuedByLabel, activeTab.sslInfo.issuedBy.ifBlank { "-" })
                            SslDetailRow(strings.browserSslValidUntilLabel, activeTab.sslInfo.validUntil.ifBlank { "-" })
                        } else {
                            Text(
                                text = strings.browserSslNoneLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                VeloGlassCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = String.format(strings.browserBlockedOnPageFormat, activeTab.blockedCountOnPage),
                                style = MaterialTheme.typography.titleSmall,
                                color = veloColors.emerald
                            )
                            Text(
                                text = String.format(strings.browserBlockedTotalFormat, browserState.totalSessionBlocked),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (activeTab.recentBlockedHosts.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                activeTab.recentBlockedHosts.take(8).forEach { host ->
                                    AssistChip(
                                        onClick = {},
                                        label = {
                                            Text(
                                                text = host,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        if (currentHost.isNotBlank()) {
                            HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onToggleSiteAdBlock(currentHost, !isSiteAdBlockOn)
                                        browserSessionManager.getWebView(activeTab.id)?.reload()
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.browserSiteAdBlockSwitchTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = strings.browserSiteAdBlockSwitchDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = isSiteAdBlockOn,
                                    onCheckedChange = { checked ->
                                        onToggleSiteAdBlock(currentHost, checked)
                                        browserSessionManager.getWebView(activeTab.id)?.reload()
                                    },
                                    modifier = Modifier.testTag("browser_site_adblock_switch"),
                                    colors = SwitchDefaults.colors(checkedTrackColor = veloColors.emerald)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    // Sheet 2: Privacy, Anti-Leak, User-Agent & Quick DoH Selector
    if (showPrivacySheet) {
        ModalBottomSheet(
            onDismissRequest = { showPrivacySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = strings.browserPrivacySettingsTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                PrivacySheetSwitchRow(
                    icon = Icons.Filled.Security,
                    title = strings.browserAdBlockTitle,
                    subtitle = strings.browserAdBlockDesc,
                    checked = preferences.browserAdBlockEnabled,
                    accent = veloColors.emerald,
                    onCheckedChange = onToggleAdBlock,
                    testTag = "sheet_browser_adblock"
                )
                PrivacySheetSwitchRow(
                    icon = Icons.Filled.VisibilityOff,
                    title = strings.browserWebRtcTitle,
                    subtitle = strings.browserWebRtcDesc,
                    checked = preferences.browserWebRtcBlockEnabled,
                    accent = veloColors.cyan,
                    onCheckedChange = onToggleWebRtcBlock,
                    testTag = "sheet_browser_webrtc"
                )
                PrivacySheetSwitchRow(
                    icon = Icons.Filled.Https,
                    title = strings.browserHttpsOnlyTitle,
                    subtitle = strings.browserHttpsOnlyDesc,
                    checked = preferences.browserHttpsOnlyEnabled,
                    accent = veloColors.emerald,
                    onCheckedChange = onToggleHttpsOnly,
                    testTag = "sheet_browser_https_only"
                )
                PrivacySheetSwitchRow(
                    icon = Icons.Filled.Cookie,
                    title = strings.browserCookies3pTitle,
                    subtitle = strings.browserCookies3pDesc,
                    checked = preferences.browserBlockThirdPartyCookies,
                    accent = veloColors.amber,
                    onCheckedChange = onToggleThirdPartyCookies,
                    testTag = "sheet_browser_cookies"
                )

                HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))

                Text(
                    text = strings.browserUserAgentTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrowserUserAgentMode.entries.forEach { mode ->
                        val label = when (mode) {
                            BrowserUserAgentMode.ANDROID -> strings.browserUaAndroid
                            BrowserUserAgentMode.DESKTOP -> strings.browserUaDesktop
                            BrowserUserAgentMode.PRIVATE -> strings.browserUaPrivate
                        }
                        FilterChip(
                            selected = preferences.browserUserAgentMode == mode,
                            onClick = {
                                onSelectUserAgentMode(mode)
                                browserSessionManager.getWebView(activeTab.id)?.reload()
                            },
                            label = {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sheet_ua_${mode.name}")
                        )
                    }
                }

                HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))

                Text(
                    text = strings.browserActiveDnsLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DnsProvider.entries.forEach { provider ->
                        val selected = preferences.dnsProvider == provider
                        val label = if (provider == DnsProvider.DEFAULT) strings.dnsDefaultLabel else provider.label
                        val sub = if (provider == DnsProvider.DEFAULT) strings.dnsDefaultDesc else provider.dohUrl
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) veloColors.emeraldDim
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                )
                                .clickable { onSelectDnsProvider(provider) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) veloColors.emerald else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = veloColors.emerald,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        onClearTrackingData()
                        onShowMessage(strings.browserClearDataSuccess)
                    },
                    border = BorderStroke(1.dp, veloColors.crimson.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CleaningServices,
                        contentDescription = strings.browserClearDataButton,
                        tint = veloColors.crimson,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.browserClearDataButton, color = veloColors.crimson)
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    // Sheet 3: Multi-tab Switcher
    if (showTabsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTabsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.browserTabsTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Button(
                        onClick = {
                            browserSessionManager.openNewTab()
                            showTabsSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = veloColors.emerald),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = strings.browserNewTabButton, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.browserNewTabButton)
                    }
                }

                browserState.tabs.forEachIndexed { idx, tab ->
                    val isSelected = idx == browserState.activeTabIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) veloColors.cyanDim
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            )
                            .clickable {
                                browserSessionManager.selectTab(idx)
                                showTabsSheet = false
                            }
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = if (isSelected) veloColors.cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tab.title.ifBlank { strings.browserHomeTitle },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tab.url,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { browserSessionManager.closeTab(tab.id) }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = strings.closeAction,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrivacyBrowserHomeContent(
    browserState: BrowserSessionUiState,
    preferences: UserSecurityPreferences,
    onNavigateUrl: (String) -> Unit,
    onOpenPrivacySheet: () -> Unit,
    onClearData: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val dnsLabel = if (preferences.dnsProvider == DnsProvider.DEFAULT) {
        strings.dnsDefaultLabel
    } else {
        preferences.dnsProvider.label
    }
    val uaLabel = when (preferences.browserUserAgentMode) {
        BrowserUserAgentMode.ANDROID -> strings.browserUaAndroid
        BrowserUserAgentMode.DESKTOP -> strings.browserUaDesktop
        BrowserUserAgentMode.PRIVATE -> strings.browserUaPrivate
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VeloGlassCard(borderColor = veloColors.cyan.copy(alpha = 0.45f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(veloColors.emeraldDim),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = strings.browserHomeTitle,
                            tint = veloColors.emerald
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = strings.browserHomeTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.browserHomeSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = veloColors.glassBorder.copy(alpha = 0.5f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatMiniPill(
                        label = String.format(strings.browserBlockedTotalFormat, browserState.totalSessionBlocked),
                        color = veloColors.emerald
                    )
                    StatMiniPill(
                        label = dnsLabel,
                        color = veloColors.cyan
                    )
                    StatMiniPill(
                        label = uaLabel,
                        color = veloColors.violet
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenPrivacySheet,
                        border = BorderStroke(1.dp, veloColors.cyan.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = veloColors.cyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.browserPrivacySettingsTitle,
                            color = veloColors.cyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onClearData,
                        border = BorderStroke(1.dp, veloColors.amber.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(0.75f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null, tint = veloColors.amber, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.browserUaPrivate,
                            color = veloColors.amber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PRIVATE_BOOKMARKS.forEach { bm ->
                VeloGlassCard(
                    onClick = { onNavigateUrl(bm.url) },
                    modifier = Modifier
                        .widthIn(min = 148.dp)
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = bm.title,
                            tint = veloColors.cyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = bm.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PrivacyWebViewContainer(
    tab: BrowserTabState,
    preferencesRef: AtomicReference<UserSecurityPreferences>,
    currentHostRef: AtomicReference<String>,
    isVietnamese: Boolean,
    browserSecurityEngine: BrowserSecurityEngine,
    browserSessionManager: BrowserSessionManager,
    onRequestBlocked: (tabId: String, host: String, category: RuleCategory) -> Unit
) {
    val tabId = tab.id
    val context = LocalContext.current

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.setSupportZoom(true)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    settings.safeBrowsingEnabled = true
                }
                browserSessionManager.applyPrivacySettings(this, preferencesRef.get())
                CookieManager.getInstance().setAcceptThirdPartyCookies(
                    this,
                    !preferencesRef.get().browserBlockThirdPartyCookies &&
                        preferencesRef.get().browserUserAgentMode != BrowserUserAgentMode.PRIVATE
                )

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        browserSessionManager.updateTabNavigation(
                            tabId = tabId,
                            progress = newProgress,
                            isLoading = newProgress < 100
                        )
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) {
                            browserSessionManager.updateTabNavigation(tabId = tabId, title = title)
                        }
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val rawUrl = request?.url?.toString().orEmpty()
                        val prefs = preferencesRef.get()
                        val upgraded = BrowserSecurityEngine.upgradeToHttpsIfNeeded(
                            rawUrl,
                            prefs.browserHttpsOnlyEnabled
                        )
                        if (upgraded != rawUrl) {
                            view?.loadUrl(upgraded)
                            return true
                        }
                        return false
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val req = request ?: return null
                        val reqUrl = req.url?.toString().orEmpty()
                        val decision = browserSecurityEngine.evaluateRequest(
                            requestUrl = reqUrl,
                            currentPageHost = currentHostRef.get(),
                            isMainFrame = req.isForMainFrame,
                            preferences = preferencesRef.get()
                        )
                        return when (decision.action) {
                            BrowserInterceptAction.ALLOW -> null
                            BrowserInterceptAction.BLOCK_SUBRESOURCE -> {
                                onRequestBlocked(
                                    tabId,
                                    decision.host,
                                    decision.category ?: RuleCategory.AD
                                )
                                BrowserSecurityEngine.emptyBlockedResponse()
                            }
                            BrowserInterceptAction.BLOCK_MALWARE_PAGE -> {
                                onRequestBlocked(
                                    tabId,
                                    decision.host,
                                    decision.category ?: RuleCategory.MALWARE
                                )
                                val warningHtml = BrowserSecurityEngine.generateMalwareBlockHtml(
                                    blockedHost = decision.host,
                                    isVietnamese = isVietnamese
                                )
                                view?.post {
                                    view.loadDataWithBaseURL(
                                        null,
                                        warningHtml,
                                        "text/html",
                                        "utf-8",
                                        null
                                    )
                                }
                                BrowserSecurityEngine.emptyBlockedResponse()
                            }
                        }
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        val nextUrl = url ?: return
                        currentHostRef.set(BrowserSecurityEngine.extractHost(nextUrl))
                        browserSessionManager.updateTabNavigation(
                            tabId = tabId,
                            url = nextUrl,
                            isLoading = true,
                            resetPageBlockedCount = true
                        )
                        if (preferencesRef.get().browserWebRtcBlockEnabled) {
                            view?.evaluateJavascript(BrowserSecurityEngine.WEBRTC_BLOCK_JS, null)
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val doneUrl = url ?: currentHostRef.get()
                        currentHostRef.set(BrowserSecurityEngine.extractHost(doneUrl))
                        if (preferencesRef.get().browserWebRtcBlockEnabled) {
                            view?.evaluateJavascript(BrowserSecurityEngine.WEBRTC_BLOCK_JS, null)
                        }
                        browserSessionManager.updateTabNavigation(
                            tabId = tabId,
                            url = url,
                            title = view?.title,
                            progress = 100,
                            isLoading = false,
                            canGoBack = view?.canGoBack() ?: false,
                            canGoForward = view?.canGoForward() ?: false,
                            sslCertificate = view?.certificate
                        )
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?
                    ) {
                        browserSessionManager.updateTabNavigation(
                            tabId = tabId,
                            hasSslError = true
                        )
                        handler?.cancel()
                    }
                }

                browserSessionManager.registerWebView(tabId, this)
                if (tab.url != "about:blank") {
                    loadUrl(tab.url)
                }
            }
        },
        update = { webView ->
            browserSessionManager.registerWebView(tabId, webView)
            browserSessionManager.applyPrivacySettings(webView, preferencesRef.get())
        },
        onRelease = { webView ->
            runCatching {
                webView.stopLoading()
                webView.removeAllViews()
                webView.destroy()
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun StatMiniPill(label: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SslDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PrivacySheetSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(checkedTrackColor = accent)
        )
    }
}
