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
    private val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD,
    private val retryPrimaryCooldownMs: Long = DEFAULT_RETRY_PRIMARY_COOLDOWN_MS,
    private val nowElapsedMs: () -> Long = {
        runCatching { android.os.SystemClock.elapsedRealtime() }.getOrElse { System.nanoTime() / 1_000_000L }
    }
) {
    private val consecutivePrimaryFailures = AtomicInteger(0)

    @Volatile
    var isUsingBackup: Boolean = false
        private set

    @Volatile
    private var backupSinceElapsedMs: Long = 0L

    @Volatile
    private var lastPrimaryRetryElapsedMs: Long = 0L

    fun recordPrimarySuccess() {
        consecutivePrimaryFailures.set(0)
        isUsingBackup = false
        backupSinceElapsedMs = 0L
        lastPrimaryRetryElapsedMs = 0L
    }

    fun recordPrimaryFailure(): Boolean {
        val count = consecutivePrimaryFailures.incrementAndGet()
        if (count >= failureThreshold) {
            val now = nowElapsedMs()
            if (!isUsingBackup) {
                backupSinceElapsedMs = now
            }
            lastPrimaryRetryElapsedMs = now
            isUsingBackup = true
        }
        return isUsingBackup
    }

    fun shouldRetryPrimaryNow(): Boolean {
        if (!isUsingBackup) return false
        val reference = maxOf(backupSinceElapsedMs, lastPrimaryRetryElapsedMs)
        if (reference <= 0L) return true
        return (nowElapsedMs() - reference) >= retryPrimaryCooldownMs
    }

    fun reset() {
        consecutivePrimaryFailures.set(0)
        isUsingBackup = false
        backupSinceElapsedMs = 0L
        lastPrimaryRetryElapsedMs = 0L
    }

    /**
     * Resolves active (protocol, primary, backup) for the current [NetworkKind]
     * respecting Wi-Fi vs 4G/5G overrides, Custom DNS selections, and primary retry cooldown.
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

        val retryPrimary = shouldRetryPrimaryNow()
        val ordered = when {
            isUsingBackup && backupTarget != null && !retryPrimary ->
                listOf(backupTarget, primaryTarget)
            backupTarget != null ->
                listOf(primaryTarget, backupTarget)
            else ->
                listOf(primaryTarget)
        }

        return selectedProtocol to ordered
    }

    companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 2
        const val DEFAULT_RETRY_PRIMARY_COOLDOWN_MS = 90_000L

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
