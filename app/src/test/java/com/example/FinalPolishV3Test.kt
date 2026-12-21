package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SecurityQuickMode
import com.example.system.PrivateDnsAuditHelper
import com.example.system.PrivateDnsStatusSnapshot
import com.example.system.SecurityLogEntry
import com.example.system.SecurityLogStore
import com.example.system.SecurityLogType
import com.example.system.SideloadAuditHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FinalPolishV3Test {

    @Test
    fun securityLogStore_capsAtTwentyAndRoundTripsJson() {
        val sample = (1..26).map { i ->
            SecurityLogEntry(
                timestampMs = 1_700_000_000_000L + i,
                type = if (i % 2 == 0) SecurityLogType.VPN_ON else SecurityLogType.DNS_RULE_CHANGE,
                message = "Event $i"
            )
        }
        val trimmed = SecurityLogStore.trimToCap(sample)
        assertEquals(SecurityLogStore.MAX_ENTRIES, trimmed.size)
        assertEquals("Event 1", trimmed.first().message)

        val encoded = SecurityLogStore.encodeEntries(sample)
        val decoded = SecurityLogStore.decodeEntries(encoded)
        assertEquals(SecurityLogStore.MAX_ENTRIES, decoded.size)
        assertEquals(SecurityLogType.DNS_RULE_CHANGE, decoded[0].type)
        assertEquals("Event 20", decoded.last().message)
    }

    @Test
    fun securityLogStore_appendAndClearPersistsSafely() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        SecurityLogStore.clear(context)
        assertTrue(SecurityLogStore.entriesFlow.value.isEmpty())

        for (i in 1..25) {
            SecurityLogStore.appendEvent(
                context = context,
                type = SecurityLogType.QUICK_MODE,
                message = "Mode #$i",
                timestampMs = 1000L + i
            )
        }
        val entries = SecurityLogStore.entriesFlow.value
        assertEquals(SecurityLogStore.MAX_ENTRIES, entries.size)
        assertEquals("Mode #25", entries.first().message)

        SecurityLogStore.clear(context)
        assertTrue(SecurityLogStore.entriesFlow.value.isEmpty())
    }

    @Test
    fun sideloadAuditHelper_distinguishesPlayStoreAndApkInstallers() {
        assertFalse(SideloadAuditHelper.isSideloadedInstaller(SideloadAuditHelper.PLAY_STORE_INSTALLER))
        assertTrue(SideloadAuditHelper.isSideloadedInstaller(null))
        assertTrue(SideloadAuditHelper.isSideloadedInstaller(""))
        assertTrue(SideloadAuditHelper.isSideloadedInstaller("com.google.android.packageinstaller"))
        assertTrue(SideloadAuditHelper.isSideloadedInstaller("com.miui.packageinstaller"))

        assertEquals(
            "Trình cài đặt tệp APK",
            SideloadAuditHelper.formatInstallerDisplayName("com.android.packageinstaller", isVi = true)
        )
        assertEquals(
            "Unknown source (APK)",
            SideloadAuditHelper.formatInstallerDisplayName(null, isVi = false)
        )
    }

    @Test
    fun privateDnsSnapshot_isEncryptedWhenSystemOrDohActive() {
        assertFalse(
            PrivateDnsStatusSnapshot(
                systemPrivateDnsActive = false,
                appDohActive = false
            ).isEncrypted
        )
        assertTrue(
            PrivateDnsStatusSnapshot(
                systemPrivateDnsActive = true,
                systemPrivateDnsHost = "dns.google",
                appDohActive = false
            ).isEncrypted
        )
        assertTrue(
            PrivateDnsStatusSnapshot(
                systemPrivateDnsActive = false,
                appDohActive = true,
                appDohProviderLabel = DnsProvider.CLOUDFLARE.label
            ).isEncrypted
        )

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val status = PrivateDnsAuditHelper.evaluateStatus(
            context = context,
            activeProvider = DnsProvider.CLOUDFLARE,
            isVpnConnected = true
        )
        assertTrue(status.appDohActive)
        assertTrue(status.isEncrypted)
    }

    @Test
    fun securityQuickModes_includeAllExpectedPresets() {
        val modes = SecurityQuickMode.entries
        assertTrue(modes.contains(SecurityQuickMode.MAX_SECURITY))
        assertTrue(modes.contains(SecurityQuickMode.GAMING))
        assertTrue(modes.contains(SecurityQuickMode.BATTERY_SAVER))
    }
}
