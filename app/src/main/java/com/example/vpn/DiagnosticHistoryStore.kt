package com.example.vpn

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

data class DiagnosticHistoryEntry(
    val measuredAtMs: Long,
    val networkTypeLabel: String,
    val dnsLabel: String,
    val avgLatencyMs: Int?,
    val jitterMs: Int?,
    val packetLossPercent: Int,
    val ipv6StatusLabel: String
)

/**
 * Persists the last 10 pre-match diagnostic summaries (numeric metrics only, zero domains).
 */
class DiagnosticHistoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadAll(): List<DiagnosticHistoryEntry> = decodeJson(prefs.getString(KEY_HISTORY, null))

    @Synchronized
    fun append(report: MultiLayerDiagnosticReport): List<DiagnosticHistoryEntry> {
        val entry = DiagnosticHistoryEntry(
            measuredAtMs = report.measuredAtMs,
            networkTypeLabel = report.networkTypeLabel,
            dnsLabel = report.targetDnsLabel,
            avgLatencyMs = report.avgLatencyMs,
            jitterMs = report.jitterMs,
            packetLossPercent = report.packetLossPercent,
            ipv6StatusLabel = report.ipv6Status.labelVi
        )
        val updated = (listOf(entry) + loadAll()).take(MAX_ENTRIES)
        prefs.edit { putString(KEY_HISTORY, encodeJson(updated)) }
        return updated
    }

    @Synchronized
    fun clear() {
        prefs.edit { remove(KEY_HISTORY) }
    }

    companion object {
        private const val PREFS_NAME = "ldp_diag_history"
        private const val KEY_HISTORY = "history_json"
        const val MAX_ENTRIES = 10

        fun encodeJson(list: List<DiagnosticHistoryEntry>): String {
            val arr = JSONArray()
            for (e in list) {
                arr.put(
                    JSONObject().apply {
                        put("ts", e.measuredAtMs)
                        put("net", e.networkTypeLabel)
                        put("dns", e.dnsLabel)
                        put("avg", e.avgLatencyMs ?: -1)
                        put("jit", e.jitterMs ?: -1)
                        put("loss", e.packetLossPercent)
                        put("v6", e.ipv6StatusLabel)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeJson(raw: String?): List<DiagnosticHistoryEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                val out = ArrayList<DiagnosticHistoryEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val avg = o.optInt("avg", -1).takeIf { it >= 0 }
                    val jit = o.optInt("jit", -1).takeIf { it >= 0 }
                    out.add(
                        DiagnosticHistoryEntry(
                            measuredAtMs = o.optLong("ts", 0L),
                            networkTypeLabel = o.optString("net"),
                            dnsLabel = o.optString("dns"),
                            avgLatencyMs = avg,
                            jitterMs = jit,
                            packetLossPercent = o.optInt("loss", 0),
                            ipv6StatusLabel = o.optString("v6")
                        )
                    )
                }
                out.take(MAX_ENTRIES)
            }.getOrDefault(emptyList())
        }
    }
}
