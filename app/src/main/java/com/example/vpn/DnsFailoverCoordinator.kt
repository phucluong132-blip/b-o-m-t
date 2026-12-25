package com.example.vpn

import com.example.data.preferences.AppPreferences
import com.example.data.preferences.CustomDnsEntry
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import com.example.data.preferences.DnsServerTarget
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure, unit-testable DNS server selection, consecutive-failure failover, and Strict Fail-Closed policy.
 */
class DnsFailoverCoordinator(
    private val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD
) {
    private val consecutivePrimaryFailures = AtomicInteger(0)

    @Volatile
    var isUsingBackup: Boolean = false
        private set

    fun recordPrimarySuccess() {
        consecutivePrimaryFailures.set(0)
        isUsingBackup = false
    }

    fun recordPrimaryFailure(): Boolean {
        val count = consecutivePrimaryFailures.incrementAndGet()
        if (count >= failureThreshold) {
            isUsingBackup = true
        }
        return isUsingBackup
    }

    fun reset() {
        consecutivePrimaryFailures.set(0)
        isUsingBackup = false
    }

    /**
     * Resolves active (protocol, primary, backup) for the current [NetworkKind]
     * respecting Wi-Fi vs 4G/5G overrides and Custom DNS selections.
     */
    fun resolvePlan(
        prefs: AppPreferences,
        customEntries: List<CustomDnsEntry>,
        networkKind: NetworkKind
    ): Pair<DnsProtocol, List<DnsServerTarget>> {
        val selectedProtocol = if (prefs.networkProfileOverrideEnabled) {
            when (networkKind) {
                NetworkKind.WIFI -> prefs.wifiDnsProtocol
                NetworkKind.CELLULAR -> prefs.cellularDnsProtocol
                NetworkKind.OTHER -> prefs.dnsProtocol
            }
        } else {
            prefs.dnsProtocol
        }

        val primaryTarget = if (prefs.networkProfileOverrideEnabled) {
            when (networkKind) {
                NetworkKind.WIFI -> DnsServerTarget.fromProvider(prefs.wifiDnsProvider)
                NetworkKind.CELLULAR -> DnsServerTarget.fromProvider(prefs.cellularDnsProvider)
                NetworkKind.OTHER -> resolveConfiguredPrimary(prefs, customEntries)
            }
        } else {
            resolveConfiguredPrimary(prefs, customEntries)
        }

        val backupTarget = prefs.secondaryDnsProvider?.let { p ->
            DnsServerTarget.fromProvider(p)
        }?.takeIf { it.primaryIp != primaryTarget.primaryIp }

        val ordered = if (isUsingBackup && backupTarget != null) {
            listOf(backupTarget, primaryTarget)
        } else if (backupTarget != null) {
            listOf(primaryTarget, backupTarget)
        } else {
            listOf(primaryTarget)
        }

        return selectedProtocol to ordered
    }

    companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 2

        fun resolveConfiguredPrimary(
            prefs: AppPreferences,
            customEntries: List<CustomDnsEntry>
        ): DnsServerTarget {
            val customId = prefs.activeCustomDnsId
            if (!customId.isNullOrBlank()) {
                val found = customEntries.firstOrNull { it.id == customId }
                if (found != null) return found.toTarget()
            }
            return DnsServerTarget.fromProvider(prefs.dnsProvider)
        }

        /**
         * Returns true ONLY when unencrypted UDP/53 fallback is permitted.
         * Under Strict Fail-Closed, DoH/DoT MUST NEVER fall back to plaintext UDP/53.
         */
        fun allowPlainUdpFallback(protocol: DnsProtocol, strictFailClosed: Boolean): Boolean {
            if (protocol == DnsProtocol.UDP) return true
            return !strictFailClosed
        }
    }
}
