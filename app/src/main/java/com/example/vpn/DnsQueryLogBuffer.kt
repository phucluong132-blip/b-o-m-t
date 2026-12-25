package com.example.vpn

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class DnsLogOutcome(val labelVi: String) {
    ALLOWED("Cho phép"),
    BLOCKED_FILTER("Chặn lọc"),
    BLOCKED_CUSTOM("Tự chặn"),
    BLOCKED_CNAME("CNAME"),
    BLOCKED_REBINDING("Rebinding"),
    SAFESEARCH("SafeSearch"),
    ALLOWED_CUSTOM("Tự cho phép"),
    CACHE_HIT("Cache"),
    CACHE_STALE("Cache (stale)")
}

enum class DnsLogFilter(val labelVi: String) {
    ALL("Tất cả"),
    BLOCKED("Bị chặn"),
    ALLOWED("Cho phép"),
    CUSTOM("Quy tắc riêng")
}

data class DnsLogEntry(
    val id: Long,
    val timestampMs: Long,
    val domain: String,
    val qTypeName: String,
    val outcome: DnsLogOutcome,
    val detailVi: String,
    val protocolLabel: String,
    val latencyMs: Int
)

data class DomainCount(
    val domain: String,
    val count: Int
)

/**
 * Pure RAM-only bounded Ring Buffer for optional DNS debugging.
 * - Supports dynamic capacity: 300 / 1,000 / 3,000 entries.
 * - Never writes any queried domain to disk.
 * - Disabled by default; cleared immediately when VPN stops or when user taps "Xóa nhật ký".
 */
class DnsQueryLogBuffer(initialMaxEntries: Int = DEFAULT_MAX_ENTRIES) {

    private val lock = Any()
    private var maxEntries: Int = normalizeCapacity(initialMaxEntries)
    private val entries = ArrayDeque<DnsLogEntry>(maxEntries.coerceAtLeast(1))
    private val idSeq = AtomicLong(0L)
    private val versionSeq = AtomicLong(0L)

    @Volatile
    var enabled: Boolean = false

    val version: Long get() = versionSeq.get()

    fun getMaxEntries(): Int = synchronized(lock) { maxEntries }

    fun setMaxEntries(capacity: Int) {
        val normalized = normalizeCapacity(capacity)
        synchronized(lock) {
            maxEntries = normalized
            while (entries.size > maxEntries) {
                entries.removeFirst()
            }
        }
        versionSeq.incrementAndGet()
    }

    fun record(
        domain: String,
        qType: Int,
        outcome: DnsLogOutcome,
        detailVi: String,
        protocolLabel: String,
        latencyMs: Int,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        if (!enabled || domain.isBlank()) return
        val entry = DnsLogEntry(
            id = idSeq.incrementAndGet(),
            timestampMs = timestampMs,
            domain = domain.lowercase(),
            qTypeName = qTypeToLabel(qType),
            outcome = outcome,
            detailVi = detailVi,
            protocolLabel = protocolLabel,
            latencyMs = latencyMs.coerceAtLeast(0)
        )
        synchronized(lock) {
            while (entries.size >= maxEntries) {
                entries.removeFirst()
            }
            entries.addLast(entry)
        }
        versionSeq.incrementAndGet()
    }

    /** Returns entries ordered newest-first. */
    fun snapshot(): List<DnsLogEntry> = synchronized(lock) {
        entries.asReversed().toList()
    }

    fun topBlocked(limit: Int = 10): List<DomainCount> = synchronized(lock) {
        computeTopDomains(
            entries.filter { isBlockedOutcome(it.outcome) },
            limit
        )
    }

    fun topQueried(limit: Int = 10): List<DomainCount> = synchronized(lock) {
        computeTopDomains(entries, limit)
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
        versionSeq.incrementAndGet()
    }

    fun size(): Int = synchronized(lock) { entries.size }

    fun formatExport(csv: Boolean): String {
        val list = snapshot()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            if (csv) {
                appendLine("time,domain,type,outcome,protocol,latency_ms,detail")
                for (e in list) {
                    val safeDetail = e.detailVi.replace("\"", "\"\"")
                    val safeDomain = e.domain.replace("\"", "\"\"")
                    appendLine("\"${fmt.format(Date(e.timestampMs))}\",\"$safeDomain\",${e.qTypeName},${e.outcome.labelVi},${e.protocolLabel},${e.latencyMs},\"$safeDetail\"")
                }
            } else {
                appendLine("# LDP VPN — Nhật ký DNS phiên hiện tại (RAM)")
                appendLine("# Tổng dòng: ${list.size}")
                for (e in list) {
                    appendLine("${fmt.format(Date(e.timestampMs))} | ${e.outcome.labelVi} | ${e.qTypeName} | ${e.domain} | ${e.protocolLabel} ${e.latencyMs}ms | ${e.detailVi}")
                }
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 300
        val ALLOWED_CAPACITIES = listOf(300, 1000, 3000)

        fun normalizeCapacity(raw: Int): Int = when {
            raw >= 3000 -> 3000
            raw >= 1000 -> 1000
            else -> 300
        }

        fun isBlockedOutcome(outcome: DnsLogOutcome): Boolean =
            outcome == DnsLogOutcome.BLOCKED_FILTER ||
                outcome == DnsLogOutcome.BLOCKED_CUSTOM ||
                outcome == DnsLogOutcome.BLOCKED_CNAME ||
                outcome == DnsLogOutcome.BLOCKED_REBINDING

        fun computeTopDomains(list: Iterable<DnsLogEntry>, limit: Int = 10): List<DomainCount> {
            val counts = HashMap<String, Int>()
            for (e in list) {
                counts[e.domain] = (counts[e.domain] ?: 0) + 1
            }
            return counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(limit.coerceAtLeast(1))
                .map { DomainCount(it.key, it.value) }
        }

        fun qTypeToLabel(qType: Int): String = when (qType) {
            1 -> "A"
            2 -> "NS"
            5 -> "CNAME"
            12 -> "PTR"
            15 -> "MX"
            16 -> "TXT"
            28 -> "AAAA"
            33 -> "SRV"
            64 -> "SVCB"
            65 -> "HTTPS"
            else -> "T$qType"
        }

        fun filterEntries(
            entries: List<DnsLogEntry>,
            filter: DnsLogFilter,
            query: String
        ): List<DnsLogEntry> {
            val q = query.trim().lowercase()
            return entries.filter { entry ->
                val matchesFilter = when (filter) {
                    DnsLogFilter.ALL -> true
                    DnsLogFilter.BLOCKED -> isBlockedOutcome(entry.outcome)
                    DnsLogFilter.ALLOWED -> !isBlockedOutcome(entry.outcome)
                    DnsLogFilter.CUSTOM ->
                        entry.outcome == DnsLogOutcome.ALLOWED_CUSTOM ||
                            entry.outcome == DnsLogOutcome.BLOCKED_CUSTOM
                }
                if (!matchesFilter) return@filter false
                q.isEmpty() || entry.domain.contains(q)
            }
        }
    }
}
