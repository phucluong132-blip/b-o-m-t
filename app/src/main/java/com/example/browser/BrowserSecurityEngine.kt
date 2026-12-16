package com.example.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import com.example.data.local.DefaultSecuritySeed
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.preferences.UserSecurityPreferences
import java.io.ByteArrayInputStream
import java.util.Locale

enum class BrowserInterceptAction {
    ALLOW,
    BLOCK_SUBRESOURCE,
    BLOCK_MALWARE_PAGE
}

data class BrowserInterceptDecision(
    val action: BrowserInterceptAction,
    val host: String = "",
    val category: RuleCategory? = null
)

class BrowserSecurityEngine {

    @Volatile
    private var allowlistHosts: Set<String> = emptySet()

    @Volatile
    private var blockHosts: Map<String, RuleCategory> = buildDefaultBlockMap()

    @Volatile
    private var prefsSnapshot: UserSecurityPreferences = UserSecurityPreferences()

    fun updateRules(rules: List<FilterRuleEntity>, preferences: UserSecurityPreferences) {
        prefsSnapshot = preferences
        val allows = HashSet<String>()
        val blocks = buildDefaultBlockMap().toMutableMap()

        for (rule in rules) {
            if (!rule.isEnabled) continue
            val clean = rule.domain.trim().lowercase(Locale.US).trimEnd('.')
            if (clean.isEmpty()) continue
            val cat = runCatching { RuleCategory.valueOf(rule.category) }.getOrNull() ?: continue
            if (cat == RuleCategory.ALLOWLIST) {
                allows.add(clean)
            } else {
                blocks[clean] = cat
            }
        }
        allowlistHosts = allows
        blockHosts = blocks
    }

    fun evaluateRequest(
        requestUrl: String,
        currentPageHost: String,
        isMainFrame: Boolean,
        preferences: UserSecurityPreferences = prefsSnapshot
    ): BrowserInterceptDecision {
        if (!preferences.browserAdBlockEnabled) {
            return BrowserInterceptDecision(BrowserInterceptAction.ALLOW)
        }
        val cleanPageHost = normalizeHost(currentPageHost)
        if (cleanPageHost.isNotEmpty() && isSiteWhitelisted(cleanPageHost, preferences.browserSiteWhitelist)) {
            return BrowserInterceptDecision(BrowserInterceptAction.ALLOW)
        }

        val uri = runCatching { Uri.parse(requestUrl) }.getOrNull() ?: return BrowserInterceptDecision(BrowserInterceptAction.ALLOW)
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "http" && scheme != "https" && scheme != "ws" && scheme != "wss") {
            return BrowserInterceptDecision(BrowserInterceptAction.ALLOW)
        }

        val reqHost = normalizeHost(uri.host.orEmpty())
        if (reqHost.isEmpty()) {
            return BrowserInterceptDecision(BrowserInterceptAction.ALLOW)
        }

        if (matchesHostSet(reqHost, allowlistHosts)) {
            return BrowserInterceptDecision(BrowserInterceptAction.ALLOW, host = reqHost)
        }

        val matchedCategory = findBlockedCategory(reqHost, blockHosts)
        if (matchedCategory != null) {
            val categoryEnabled = when (matchedCategory) {
                RuleCategory.AD -> preferences.adBlockEnabled
                RuleCategory.TRACKER -> preferences.trackerBlockEnabled
                RuleCategory.MALWARE -> preferences.malwareBlockEnabled
                RuleCategory.SOCIAL_TRACKER -> preferences.socialBlockEnabled
                RuleCategory.GAMBLING -> preferences.gamblingBlockEnabled
                RuleCategory.CUSTOM_BLOCK -> true
                RuleCategory.ALLOWLIST -> false
            }
            if (categoryEnabled) {
                if (isMainFrame && (matchedCategory == RuleCategory.MALWARE || matchedCategory == RuleCategory.GAMBLING)) {
                    return BrowserInterceptDecision(
                        action = BrowserInterceptAction.BLOCK_MALWARE_PAGE,
                        host = reqHost,
                        category = matchedCategory
                    )
                }
                if (!isMainFrame || matchedCategory == RuleCategory.CUSTOM_BLOCK) {
                    return BrowserInterceptDecision(
                        action = BrowserInterceptAction.BLOCK_SUBRESOURCE,
                        host = reqHost,
                        category = matchedCategory
                    )
                }
            }
        }

        // Heuristic URL path check ONLY on third-party subresources (never block first-party pages)
        if (!isMainFrame && cleanPageHost.isNotEmpty() && !isSameRegistrableHost(reqHost, cleanPageHost)) {
            val lowerPath = (uri.encodedPath ?: "").lowercase(Locale.US)
            if (AD_URL_PATH_FRAGMENTS.any { lowerPath.contains(it) }) {
                return BrowserInterceptDecision(
                    action = BrowserInterceptAction.BLOCK_SUBRESOURCE,
                    host = reqHost,
                    category = RuleCategory.AD
                )
            }
        }

        return BrowserInterceptDecision(BrowserInterceptAction.ALLOW, host = reqHost)
    }

    companion object {
        private val EXTRA_WEB_AD_TRACKER_DOMAINS = listOf(
            "googlesyndication.com" to RuleCategory.AD,
            "googletagservices.com" to RuleCategory.AD,
            "2mdn.net" to RuleCategory.AD,
            "adsrvr.org" to RuleCategory.AD,
            "adroll.com" to RuleCategory.AD,
            "quantcount.com" to RuleCategory.TRACKER,
            "bounceexchange.com" to RuleCategory.TRACKER,
            "chartbeat.com" to RuleCategory.TRACKER,
            "static.chartbeat.com" to RuleCategory.TRACKER,
            "newrelic.com" to RuleCategory.TRACKER,
            "nr-data.net" to RuleCategory.TRACKER,
            "sentry.io" to RuleCategory.TRACKER,
            "bugsnag.com" to RuleCategory.TRACKER,
            "intercom.io" to RuleCategory.TRACKER,
            "crisp.chat" to RuleCategory.TRACKER,
            "yimg.com" to RuleCategory.TRACKER,
            "ads.linkedin.com" to RuleCategory.TRACKER,
            "platform.twitter.com" to RuleCategory.SOCIAL_TRACKER,
            "syndication.twitter.com" to RuleCategory.SOCIAL_TRACKER,
            "analytics.yahoo.com" to RuleCategory.TRACKER,
            "adobedtm.com" to RuleCategory.TRACKER,
            "assets.adobedtm.com" to RuleCategory.TRACKER,
            "kissmetrics.com" to RuleCategory.TRACKER,
            "optimizely.com" to RuleCategory.TRACKER,
            "logx.optimizely.com" to RuleCategory.TRACKER,
            "cdn.mxpnl.com" to RuleCategory.TRACKER,
            "pagead.l.doubleclick.net" to RuleCategory.AD,
            "stats.g.doubleclick.net" to RuleCategory.TRACKER,
            "cm.g.doubleclick.net" to RuleCategory.TRACKER,
            "ad.doubleclick.net" to RuleCategory.AD,
            "m.adnxs.com" to RuleCategory.AD,
            "ib.adnxs.com" to RuleCategory.AD,
            "securepubads.g.doubleclick.net" to RuleCategory.AD,
            "fundingchoicesmessages.google.com" to RuleCategory.AD,
            "ep1.adtrafficquality.google" to RuleCategory.TRACKER,
            "ep2.adtrafficquality.google" to RuleCategory.TRACKER,
            "imasdk.googleapis.com" to RuleCategory.AD,
            "s0.2mdn.net" to RuleCategory.AD,
            "zalo-ads-td.zadn.vn" to RuleCategory.AD,
            "adx.kul.vn" to RuleCategory.AD,
            "track.omguk.com" to RuleCategory.TRACKER,
            "p.adsymptotic.com" to RuleCategory.TRACKER
        )

        private val AD_URL_PATH_FRAGMENTS = listOf(
            "/pagead/",
            "/adsense/",
            "/adserver/",
            "/adservice/",
            "/doubleclick/",
            "/pixel?",
            "/gtm.js",
            "/gtag/js",
            "/fbevents.js",
            "/analytics.js"
        )

        private val PRIVATE_HOST_REGEX = Regex(
            "^(localhost|127\\.\\d+\\.\\d+\\.\\d+|10\\.\\d+\\.\\d+\\.\\d+|192\\.168\\.\\d+\\.\\d+|172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+)$"
        )

        // Blocks WebRTC ICE/STUN local & public IP leaks and enforces privacy headers inside WebView
        const val WEBRTC_BLOCK_JS = """
            (function() {
                try {
                    var blockedFn = function() {
                        throw new DOMException('WebRTC disabled by Velo VPN Privacy Guard', 'SecurityError');
                    };
                    var props = ['RTCPeerConnection', 'webkitRTCPeerConnection', 'mozRTCPeerConnection', 'RTCDataChannel'];
                    for (var i = 0; i < props.length; i++) {
                        try {
                            Object.defineProperty(window, props[i], {
                                configurable: false,
                                writable: false,
                                value: blockedFn
                            });
                        } catch (e) {}
                    }
                    if (navigator && navigator.mediaDevices) {
                        try {
                            Object.defineProperty(navigator.mediaDevices, 'getUserMedia', {
                                configurable: false,
                                writable: false,
                                value: function() { return Promise.reject(new DOMException('Media access blocked by Velo Privacy Guard', 'NotAllowedError')); }
                            });
                        } catch (e) {}
                    }
                    try {
                        Object.defineProperty(navigator, 'doNotTrack', { value: '1', configurable: true });
                        Object.defineProperty(navigator, 'globalPrivacyControl', { value: true, configurable: true });
                    } catch (e) {}
                } catch (err) {}
            })();
        """

        private fun buildDefaultBlockMap(): Map<String, RuleCategory> {
            val map = HashMap<String, RuleCategory>()
            for (rule in DefaultSecuritySeed.defaultFilterRules()) {
                val cat = runCatching { RuleCategory.valueOf(rule.category) }.getOrNull() ?: continue
                if (cat != RuleCategory.ALLOWLIST) {
                    map[rule.domain.lowercase(Locale.US)] = cat
                }
            }
            for ((domain, cat) in EXTRA_WEB_AD_TRACKER_DOMAINS) {
                map.putIfAbsent(domain.lowercase(Locale.US), cat)
            }
            return map
        }

        fun normalizeHost(rawHost: String): String {
            return rawHost.trim().lowercase(Locale.US).removePrefix("www.").trimEnd('.')
        }

        fun extractHost(url: String): String {
            val parsed = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
            return normalizeHost(parsed)
        }

        fun isSiteWhitelisted(pageHost: String, whitelist: Set<String>): Boolean {
            val clean = normalizeHost(pageHost)
            if (clean.isEmpty()) return false
            return whitelist.any { normalizeHost(it) == clean }
        }

        fun upgradeToHttpsIfNeeded(url: String, httpsOnlyEnabled: Boolean): String {
            if (!httpsOnlyEnabled) return url
            val trimmed = url.trim()
            if (!trimmed.startsWith("http://", ignoreCase = true)) return trimmed
            val host = extractHost(trimmed)
            if (host.isEmpty() || PRIVATE_HOST_REGEX.matches(host)) {
                return trimmed
            }
            return "https://" + trimmed.substring(7)
        }

        fun normalizeNavigableInput(rawInput: String, httpsOnlyEnabled: Boolean): String {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return "about:blank"
            if (trimmed.equals("about:blank", ignoreCase = true)) return "about:blank"
            if (trimmed.startsWith("https://", ignoreCase = true)) return trimmed
            if (trimmed.startsWith("http://", ignoreCase = true)) {
                return upgradeToHttpsIfNeeded(trimmed, httpsOnlyEnabled)
            }
            val looksLikeHost = !trimmed.contains(' ') && trimmed.contains('.') && !trimmed.endsWith(".")
            return if (looksLikeHost) {
                val scheme = if (httpsOnlyEnabled) "https://" else "http://"
                "$scheme$trimmed"
            } else {
                val encoded = Uri.encode(trimmed)
                "https://duckduckgo.com/?q=$encoded"
            }
        }

        fun emptyBlockedResponse(): WebResourceResponse {
            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }

        fun generateMalwareBlockHtml(blockedHost: String, isVietnamese: Boolean): String {
            val safeHost = blockedHost.replace("<", "").replace(">", "")
            val title = if (isVietnamese) "Đã chặn trang web nguy hiểm" else "Dangerous Site Blocked"
            val body = if (isVietnamese) {
                "Velo VPN đã ngăn truy cập vào <b>$safeHost</b> vì tên miền này nằm trong danh sách lừa đảo, mã độc hoặc đánh cắp dữ liệu."
            } else {
                "Velo VPN blocked navigation to <b>$safeHost</b> because this domain is flagged for phishing, malware, or malicious tracking."
            }
            val tip = if (isVietnamese) {
                "Nhấn Quay lại trên thanh công cụ để tiếp tục duyệt web an toàn."
            } else {
                "Tap Back on the browser bar to return safely."
            }
            return """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <style>
                        body { font-family: -apple-system, sans-serif; background: #0B111E; color: #F1F5F9; margin: 0; padding: 32px 22px; }
                        .card { background: #141E30; border: 1px solid #FF4D6D55; border-radius: 18px; padding: 22px; max-width: 480px; margin: 24px auto; }
                        .badge { display: inline-block; background: #FF4D6D26; color: #FF4D6D; font-weight: 700; font-size: 12px; padding: 5px 10px; border-radius: 8px; margin-bottom: 12px; }
                        h1 { font-size: 20px; margin: 0 0 10px 0; color: #FFFFFF; }
                        p { font-size: 14px; line-height: 1.55; color: #CBD5E1; margin: 0 0 12px 0; }
                        .tip { font-size: 12px; color: #94A3B8; }
                    </style>
                </head>
                <body>
                    <div class="card">
                        <div class="badge">VELO SHIELD</div>
                        <h1>$title</h1>
                        <p>$body</p>
                        <div class="tip">$tip</div>
                    </div>
                </body>
                </html>
            """.trimIndent()
        }

        private fun matchesHostSet(domain: String, set: Set<String>): Boolean {
            if (set.isEmpty()) return false
            var current = domain
            while (current.isNotEmpty()) {
                if (set.contains(current)) return true
                val dotIdx = current.indexOf('.')
                if (dotIdx == -1) break
                current = current.substring(dotIdx + 1)
            }
            return false
        }

        private fun findBlockedCategory(domain: String, map: Map<String, RuleCategory>): RuleCategory? {
            var current = domain
            while (current.isNotEmpty()) {
                val cat = map[current]
                if (cat != null) return cat
                val dotIdx = current.indexOf('.')
                if (dotIdx == -1) break
                current = current.substring(dotIdx + 1)
            }
            return null
        }

        private fun isSameRegistrableHost(a: String, b: String): Boolean {
            return a == b || a.endsWith(".$b") || b.endsWith(".$a")
        }
    }
}
