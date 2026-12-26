package com.example.vpn

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyStatEntry(
    val dateKey: String, // yyyy-MM-dd
    val totalQueries: Long = 0L,
    val totalBlocked: Long = 0L,
    val wgRxBytes: Long = 0L,
    val wgTxBytes: Long = 0L
)

/**
 * Stores ONLY compact daily aggregate counters (max 30 days).
 * NEVER stores any domain history or personal browsing activity.
 */
class DailyStatsStore(
    context: Context? = null,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val byDay = LinkedHashMap<String, DailyStatEntry>()

    private var lastFlushMs: Long = 0L

    init {
        if (prefs != null) {
            for (e in decodeJson(prefs.getString(KEY_STATS, null))) {
                byDay[e.dateKey] = e
            }
        }
    }

    fun recordDns(queriesDelta: Long = 1L, blockedDelta: Long = 0L, forceFlush: Boolean = false) {
        if (queriesDelta <= 0L && blockedDelta <= 0L) return
        val key = dateKeyFor(nowMsProvider())
        synchronized(lock) {
            val prev = byDay[key] ?: DailyStatEntry(key)
            byDay[key] = prev.copy(
                totalQueries = prev.totalQueries + queriesDelta.coerceAtLeast(0L),
                totalBlocked = prev.totalBlocked + blockedDelta.coerceAtLeast(0L)
            )
            trimLocked()
            maybeFlushLocked(forceFlush)
        }
    }

    fun recordWireGuardBytes(rxDelta: Long, txDelta: Long, forceFlush: Boolean = false) {
        if (rxDelta <= 0L && txDelta <= 0L) return
        val key = dateKeyFor(nowMsProvider())
        synchronized(lock) {
            val prev = byDay[key] ?: DailyStatEntry(key)
            byDay[key] = prev.copy(
                wgRxBytes = prev.wgRxBytes + rxDelta.coerceAtLeast(0L),
                wgTxBytes = prev.wgTxBytes + txDelta.coerceAtLeast(0L)
            )
            trimLocked()
            maybeFlushLocked(forceFlush)
        }
    }

    fun flush() {
        synchronized(lock) {
            prefs?.edit { putString(KEY_STATS, encodeJson(byDay.values.toList())) }
            lastFlushMs = nowMsProvider()
        }
    }

    /** Returns chronological list of exactly [days] (7 or 30) entries ending today. */
    fun getSeries(days: Int): List<DailyStatEntry> {
        val count = if (days >= 30) 30 else 7
        val cal = Calendar.getInstance().apply { timeInMillis = nowMsProvider() }
        val keys = ArrayList<String>(count)
        for (i in (count - 1) downTo 0) {
            val c = cal.clone() as Calendar
            c.add(Calendar.DAY_OF_YEAR, -i)
            keys.add(dateKeyFor(c.timeInMillis))
        }
        return synchronized(lock) {
            keys.map { k -> byDay[k] ?: DailyStatEntry(k) }
        }
    }

    fun clear() {
        synchronized(lock) {
            byDay.clear()
            prefs?.edit { remove(KEY_STATS) }
        }
    }

    fun diskBytesEstimate(): Long =
        prefs?.getString(KEY_STATS, null)?.toByteArray()?.size?.toLong() ?: 0L

    private fun trimLocked() {
        if (byDay.size <= MAX_DAYS) return
        val sortedKeys = byDay.keys.sorted()
        val dropCount = sortedKeys.size - MAX_DAYS
        for (i in 0 until dropCount) byDay.remove(sortedKeys[i])
    }

    private fun maybeFlushLocked(force: Boolean) {
        val now = nowMsProvider()
        if (force || (now - lastFlushMs) >= FLUSH_INTERVAL_MS) {
            prefs?.edit { putString(KEY_STATS, encodeJson(byDay.values.toList())) }
            lastFlushMs = now
        }
    }

    companion object {
        private const val PREFS_NAME = "ldp_daily_stats"
        private const val KEY_STATS = "daily_aggregates_json"
        const val MAX_DAYS = 30
        private const val FLUSH_INTERVAL_MS = 15_000L

        fun dateKeyFor(timeMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            return fmt.format(Date(timeMs))
        }

        fun encodeJson(list: List<DailyStatEntry>): String {
            val arr = JSONArray()
            for (e in list) {
                arr.put(
                    JSONObject().apply {
                        put("dateKey", e.dateKey)
                        put("q", e.totalQueries)
                        put("b", e.totalBlocked)
                        put("rx", e.wgRxBytes)
                        put("tx", e.wgTxBytes)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeJson(raw: String?): List<DailyStatEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                val out = ArrayList<DailyStatEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val key = o.optString("dateKey")
                    if (key.isBlank()) continue
                    out.add(
                        DailyStatEntry(
                            dateKey = key,
                            totalQueries = o.optLong("q", 0L).coerceAtLeast(0L),
                            totalBlocked = o.optLong("b", 0L).coerceAtLeast(0L),
                            wgRxBytes = o.optLong("rx", 0L).coerceAtLeast(0L),
                            wgTxBytes = o.optLong("tx", 0L).coerceAtLeast(0L)
                        )
                    )
                }
                out
            }.getOrDefault(emptyList())
        }
    }
}
