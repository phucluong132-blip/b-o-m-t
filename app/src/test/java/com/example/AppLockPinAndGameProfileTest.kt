package com.example

import com.example.data.preferences.DnsProvider
import com.example.data.preferences.GameProfileMode
import com.example.data.preferences.PerGameProfile
import com.example.game.GameNetworkVpnService
import com.example.system.AppLockHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockPinAndGameProfileTest {

    @Test
    fun pinValidation_enforcesFourToSixDigits() {
        assertFalse(AppLockHelper.isValidPin(""))
        assertFalse(AppLockHelper.isValidPin("123"))
        assertFalse(AppLockHelper.isValidPin("1234567"))
        assertFalse(AppLockHelper.isValidPin("12a4"))
        assertTrue(AppLockHelper.isValidPin("1234"))
        assertTrue(AppLockHelper.isValidPin("98765"))
        assertTrue(AppLockHelper.isValidPin("004422"))
    }

    @Test
    fun pinHashAndVerify_roundTripsAndRejectsWrongPin() {
        val hash = AppLockHelper.hashPin("2468")
        assertTrue(hash.length == 64)
        assertNotEquals("2468", hash)
        assertTrue(AppLockHelper.verifyPin("2468", hash))
        assertFalse(AppLockHelper.verifyPin("2469", hash))
        assertFalse(AppLockHelper.verifyPin("", hash))
        assertFalse(AppLockHelper.verifyPin("2468", ""))
    }

    @Test
    fun gameNetworkTuning_weakSignalOverridesToLowPingMtu1280() {
        val tuning = GameNetworkVpnService.resolveNetworkTuning(
            profileMode = GameProfileMode.BATTERY_SAVER,
            lowBandwidthOverride = true,
            preferredFastestDns = DnsProvider.QUAD9
        )
        assertEquals(1280, tuning.mtu)
        assertEquals("1.1.1.1", tuning.primaryDns)
        assertEquals("8.8.8.8", tuning.secondaryDns)
        assertTrue(tuning.lowBandwidthMode)
    }

    @Test
    fun gameNetworkTuning_respectsProfileModesWhenOverrideOff() {
        val balanced = GameNetworkVpnService.resolveNetworkTuning(
            profileMode = GameProfileMode.BALANCED,
            lowBandwidthOverride = false,
            preferredFastestDns = DnsProvider.QUAD9
        )
        assertEquals(1400, balanced.mtu)
        assertEquals(DnsProvider.QUAD9.ipAddress, balanced.primaryDns)
        assertFalse(balanced.lowBandwidthMode)

        val battery = GameNetworkVpnService.resolveNetworkTuning(
            profileMode = GameProfileMode.BATTERY_SAVER,
            lowBandwidthOverride = false,
            preferredFastestDns = DnsProvider.CLOUDFLARE
        )
        assertEquals(1400, battery.mtu)
        assertTrue(battery.lowBandwidthMode)

        val explicitWifi = GameNetworkVpnService.resolveNetworkTuning(
            profileMode = GameProfileMode.BALANCED,
            lowBandwidthOverride = false,
            preferredFastestDns = DnsProvider.CLOUDFLARE,
            preferredMtuMode = 1500
        )
        assertEquals(1500, explicitWifi.mtu)

        val lowPing = GameNetworkVpnService.resolveNetworkTuning(
            profileMode = GameProfileMode.LOW_PING,
            lowBandwidthOverride = false,
            preferredFastestDns = DnsProvider.GOOGLE
        )
        assertEquals(1280, lowPing.mtu)
        assertEquals("8.8.8.8", lowPing.primaryDns)
        assertEquals("1.1.1.1", lowPing.secondaryDns)
        assertFalse(lowPing.lowBandwidthMode)
    }

    @Test
    fun perGameProfile_defaultProfileModeIsBalanced() {
        val profile = PerGameProfile(packageName = "com.example.game")
        assertEquals(GameProfileMode.BALANCED, profile.profileMode)
    }
}
