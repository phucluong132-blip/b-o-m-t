package com.example.browser

import android.content.Context
import android.net.http.SslCertificate
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import com.example.data.preferences.UserSecurityPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.text.DateFormat
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class BrowserSslInfo(
    val isHttps: Boolean = false,
    val hasSslError: Boolean = false,
    val issuedTo: String = "",
    val issuedBy: String = "",
    val validUntil: String = ""
)

data class BrowserTabState(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Velo Private",
    val url: String = "about:blank",
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val blockedCountOnPage: Int = 0,
    val recentBlockedHosts: List<String> = emptyList(),
    val sslInfo: BrowserSslInfo = BrowserSslInfo()
)

data class BrowserSessionUiState(
    val tabs: List<BrowserTabState> = listOf(BrowserTabState()),
    val activeTabIndex: Int = 0,
    val totalSessionBlocked: Int = 0,
    val lastCleanedTabCount: Int = 0
) {
    val activeTab: BrowserTabState
        get() = tabs.getOrNull(activeTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)))
            ?: BrowserTabState()
}

class BrowserSessionManager {
    private val _uiState = MutableStateFlow(BrowserSessionUiState())
    val uiState: StateFlow<BrowserSessionUiState> = _uiState.asStateFlow()

    private val webViewRefs = ConcurrentHashMap<String, WeakReference<WebView>>()

    fun registerWebView(tabId: String, webView: WebView) {
        webViewRefs[tabId] = WeakReference(webView)
    }

    fun getWebView(tabId: String): WebView? = webViewRefs[tabId]?.get()

    fun openNewTab(initialUrl: String = "about:blank") {
        val newTab = BrowserTabState(url = initialUrl)
        _uiState.update { state ->
            val updated = state.tabs + newTab
            state.copy(tabs = updated, activeTabIndex = updated.lastIndex)
        }
    }

    fun selectTab(index: Int) {
        _uiState.update { state ->
            if (index in state.tabs.indices) {
                state.copy(activeTabIndex = index)
            } else {
                state
            }
        }
    }

    fun closeTab(tabId: String) {
        destroyWebView(tabId)
        _uiState.update { state ->
            if (state.tabs.size <= 1) {
                val fresh = BrowserTabState()
                state.copy(tabs = listOf(fresh), activeTabIndex = 0)
            } else {
                val removeIdx = state.tabs.indexOfFirst { it.id == tabId }
                val remaining = state.tabs.filterNot { it.id == tabId }
                val nextIdx = if (removeIdx >= 0) {
                    state.activeTabIndex.coerceAtMost(remaining.lastIndex)
                } else {
                    state.activeTabIndex.coerceIn(0, remaining.lastIndex)
                }
                state.copy(tabs = remaining, activeTabIndex = nextIdx)
            }
        }
    }

    fun updateTabNavigation(
        tabId: String,
        url: String? = null,
        title: String? = null,
        progress: Int? = null,
        isLoading: Boolean? = null,
        canGoBack: Boolean? = null,
        canGoForward: Boolean? = null,
        sslCertificate: SslCertificate? = null,
        hasSslError: Boolean? = null,
        resetPageBlockedCount: Boolean = false
    ) {
        _uiState.update { state ->
            val updated = state.tabs.map { tab ->
                if (tab.id != tabId) return@map tab
                val nextUrl = url ?: tab.url
                val isHttps = nextUrl.startsWith("https://", ignoreCase = true)
                val nextSsl = when {
                    sslCertificate != null -> BrowserSslInfo(
                        isHttps = isHttps,
                        hasSslError = hasSslError ?: tab.sslInfo.hasSslError,
                        issuedTo = sslCertificate.issuedTo?.cName.orEmpty().ifBlank {
                            sslCertificate.issuedTo?.oName.orEmpty()
                        },
                        issuedBy = sslCertificate.issuedBy?.oName.orEmpty().ifBlank {
                            sslCertificate.issuedBy?.cName.orEmpty()
                        },
                        validUntil = sslCertificate.validNotAfterDate?.let {
                            DateFormat.getDateInstance(DateFormat.MEDIUM).format(it)
                        }.orEmpty()
                    )
                    url != null -> BrowserSslInfo(
                        isHttps = isHttps,
                        hasSslError = hasSslError ?: false,
                        issuedTo = if (isHttps && nextUrl == tab.url) tab.sslInfo.issuedTo else "",
                        issuedBy = if (isHttps && nextUrl == tab.url) tab.sslInfo.issuedBy else "",
                        validUntil = if (isHttps && nextUrl == tab.url) tab.sslInfo.validUntil else ""
                    )
                    hasSslError != null -> tab.sslInfo.copy(hasSslError = hasSslError)
                    else -> tab.sslInfo
                }
                tab.copy(
                    url = nextUrl,
                    title = title ?: tab.title,
                    progress = progress ?: tab.progress,
                    isLoading = isLoading ?: tab.isLoading,
                    canGoBack = canGoBack ?: tab.canGoBack,
                    canGoForward = canGoForward ?: tab.canGoForward,
                    blockedCountOnPage = if (resetPageBlockedCount) 0 else tab.blockedCountOnPage,
                    recentBlockedHosts = if (resetPageBlockedCount) emptyList() else tab.recentBlockedHosts,
                    sslInfo = nextSsl
                )
            }
            state.copy(tabs = updated)
        }
    }

    fun recordBlockedRequest(tabId: String, blockedHost: String) {
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { tab ->
                if (tab.id != tabId) return@map tab
                val updatedHosts = if (blockedHost.isNotBlank()) {
                    (listOf(blockedHost) + tab.recentBlockedHosts).distinct().take(12)
                } else {
                    tab.recentBlockedHosts
                }
                tab.copy(
                    blockedCountOnPage = tab.blockedCountOnPage + 1,
                    recentBlockedHosts = updatedHosts
                )
            }
            state.copy(
                tabs = updatedTabs,
                totalSessionBlocked = state.totalSessionBlocked + 1
            )
        }
    }

    fun applyPrivacySettings(webView: WebView, prefs: UserSecurityPreferences) {
        runCatching {
            val settings = webView.settings
            settings.userAgentString = prefs.browserUserAgentMode.userAgentString
            val isDesktop = prefs.browserUserAgentMode.name == "DESKTOP"
            settings.useWideViewPort = isDesktop
            settings.loadWithOverviewMode = isDesktop
            settings.mixedContentMode = if (prefs.browserHttpsOnlyEnabled) {
                WebSettings.MIXED_CONTENT_NEVER_ALLOW
            } else {
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            val isPrivateUa = prefs.browserUserAgentMode.name == "PRIVATE"
            settings.domStorageEnabled = !isPrivateUa
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(!isPrivateUa)
            cm.setAcceptThirdPartyCookies(webView, !prefs.browserBlockThirdPartyCookies && !isPrivateUa)
        }
    }

    fun applyPrivacySettingsToAllWebViews(prefs: UserSecurityPreferences) {
        webViewRefs.values.forEach { ref ->
            ref.get()?.let { wv ->
                wv.post { applyPrivacySettings(wv, prefs) }
            }
        }
    }

    fun clearAllTrackingData(context: Context) {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        webViewRefs.values.forEach { ref ->
            ref.get()?.let { wv ->
                wv.post {
                    runCatching {
                        wv.clearCache(true)
                        wv.clearFormData()
                        wv.clearHistory()
                    }
                }
            }
        }
    }

    /**
     * Releases background WebView tabs & caches when Game Booster optimizes RAM.
     * Returns number of WebView instances released/trimmed.
     */
    fun trimBackgroundTabsForGameBooster(): Int {
        val activeId = _uiState.value.activeTab.id
        var cleaned = 0
        val keys = webViewRefs.keys.toList()
        for (tabId in keys) {
            val wv = webViewRefs[tabId]?.get()
            if (wv != null) {
                cleaned++
                wv.post {
                    runCatching {
                        wv.stopLoading()
                        wv.clearCache(false)
                        if (tabId != activeId) {
                            wv.loadUrl("about:blank")
                            wv.clearHistory()
                            wv.removeAllViews()
                            wv.destroy()
                        }
                    }
                }
            }
            if (tabId != activeId) {
                webViewRefs.remove(tabId)
            }
        }
        _uiState.update { state ->
            val kept = state.tabs.firstOrNull { it.id == activeId } ?: BrowserTabState()
            state.copy(
                tabs = listOf(kept),
                activeTabIndex = 0,
                lastCleanedTabCount = cleaned
            )
        }
        return cleaned
    }

    private fun destroyWebView(tabId: String) {
        val wv = webViewRefs.remove(tabId)?.get() ?: return
        wv.post {
            runCatching {
                wv.stopLoading()
                wv.clearHistory()
                wv.removeAllViews()
                wv.destroy()
            }
        }
    }
}
