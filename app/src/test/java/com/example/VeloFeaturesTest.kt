package com.example

import com.example.browser.BrowserInterceptAction
import com.example.browser.BrowserSecurityEngine
import com.example.data.local.FilterRuleEntity
import com.example.data.local.RuleCategory
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.UserSecurityPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeloFeaturesTest {

    @Test
    fun browserSecurityEngine_blocksAdsAndMalwareAndHonorsSiteWhitelist() {
        val engine = BrowserSecurityEngine()
        val prefs = UserSecurityPreferences(
            browserAdBlockEnabled = true,
            adBlockEnabled = true,
            trackerBlockEnabled = true,
            malwareBlockEnabled = true
        )
        engine.updateRules(
            rules = listOf(
                FilterRuleEntity(domain = "evil-phish.example", category = RuleCategory.MALWARE.name)
            ),
            preferences = prefs
        )

        val adDecision = engine.evaluateRequest(
            requestUrl = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            currentPageHost = "news.example.com",
            isMainFrame = false,
            preferences = prefs
        )
        assertEquals(BrowserInterceptAction.BLOCK_SUBRESOURCE, adDecision.action)

        val malwareDecision = engine.evaluateRequest(
            requestUrl = "https://evil-phish.example/login",
            currentPageHost = "evil-phish.example",
            isMainFrame = true,
            preferences = prefs
        )
        assertEquals(BrowserInterceptAction.BLOCK_MALWARE_PAGE, malwareDecision.action)

        val whitelistedPrefs = prefs.copy(browserSiteWhitelist = setOf("news.example.com"))
        val allowedOnWhitelistedSite = engine.evaluateRequest(
            requestUrl = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            currentPageHost = "www.news.example.com",
            isMainFrame = false,
            preferences = whitelistedPrefs
        )
        assertEquals(BrowserInterceptAction.ALLOW, allowedOnWhitelistedSite.action)
    }

    @Test
    fun browserSecurityEngine_httpsOnlyUpgradesPublicHttpAndSkipsLocalAddresses() {
        assertEquals(
            "https://example.com/path?x=1",
            BrowserSecurityEngine.upgradeToHttpsIfNeeded("http://example.com/path?x=1", httpsOnlyEnabled = true)
        )
        assertEquals(
            "http://192.168.1.1/admin",
            BrowserSecurityEngine.upgradeToHttpsIfNeeded("http://192.168.1.1/admin", httpsOnlyEnabled = true)
        )
        assertEquals(
            "http://localhost:8080/test",
            BrowserSecurityEngine.upgradeToHttpsIfNeeded("http://localhost:8080/test", httpsOnlyEnabled = true)
        )
    }

    @Test
    fun browserSecurityEngine_normalizesDomainsAndSearchQueries() {
        assertEquals(
            "https://vnexpress.net",
            BrowserSecurityEngine.normalizeNavigableInput("vnexpress.net", httpsOnlyEnabled = true)
        )
        val searchUrl = BrowserSecurityEngine.normalizeNavigableInput("privacy test", httpsOnlyEnabled = true)
        assertTrue(searchUrl.startsWith("https://duckduckgo.com/?q="))
    }

    @Test
    fun dnsProviders_includeDefaultAndStandardDohResolvers() {
        assertTrue(DnsProvider.DEFAULT.dohUrl.isBlank())
        assertTrue(DnsProvider.CLOUDFLARE.dohUrl.startsWith("https://"))
        assertTrue(DnsProvider.ADGUARD.dohUrl.startsWith("https://"))
        assertTrue(DnsProvider.GOOGLE.dohUrl.startsWith("https://"))
    }

    @Test
    fun vpnStateHolder_tracksAndResetsGameNetworkFirewallAndWifiLock() {
        val stateHolder = com.example.vpn.VpnStateHolder()
        val defaults = UserSecurityPreferences()
        assertEquals(false, defaults.gameNetworkFirewallEnabled)
        assertEquals(false, stateHolder.state.value.isGameNetworkFirewallActive)
        assertEquals(false, stateHolder.state.value.isWifiLowLatencyLocked)

        stateHolder.setGameNetworkFirewallState(
            active = true,
            wifiLocked = true,
            blockedPackets = 42L
        )
        assertTrue(stateHolder.state.value.isGameNetworkFirewallActive)
        assertTrue(stateHolder.state.value.isWifiLowLatencyLocked)
        assertEquals(42L, stateHolder.state.value.gameFirewallBlockedPackets)

        stateHolder.clearGameBoosterState()
        assertEquals(false, stateHolder.state.value.isGameNetworkFirewallActive)
        assertEquals(false, stateHolder.state.value.isWifiLowLatencyLocked)
        assertEquals(0L, stateHolder.state.value.gameFirewallBlockedPackets)
    }

    @Test
    fun firewallAndGameWhitelist_includeCustomChatAppsAndFirewallEnum() {
        val modes = com.example.data.preferences.SplitTunnelMode.entries
        assertTrue(modes.contains(com.example.data.preferences.SplitTunnelMode.FIREWALL_BLOCK_SELECTED))

        val whitelist = com.example.data.repository.SecurityDataRepository.buildGameFocusWhitelist(
            gamePackage = "com.dts.freefireth",
            extraWhitelistPackages = setOf("com.zing.zalo", "com.facebook.orca")
        )
        assertTrue(whitelist.contains("com.dts.freefireth"))
        assertTrue(whitelist.contains("com.zing.zalo"))
        assertTrue(whitelist.contains("com.facebook.orca"))
        assertTrue(whitelist.contains("com.google.android.gms"))

        val ipInfo = com.example.vpn.PublicIpInfo(
            ip = "203.0.113.10",
            country = "Vietnam",
            countryCode = "VN",
            isp = "VNPT"
        )
        assertEquals("VNPT", ipInfo.isp)
        val report = com.example.vpn.NetworkAuditReport(
            overallScore = 95,
            publicIp = "203.0.113.10 (Vietnam)",
            transportLabel = "Wi-Fi + VPN",
            dnsServers = listOf("94.140.14.14"),
            vpnActive = true,
            items = emptyList(),
            publicIpInfo = ipInfo
        )
        assertEquals("VNPT", report.isp)
    }
}
