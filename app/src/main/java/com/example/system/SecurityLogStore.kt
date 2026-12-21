package com.example.system

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class SecurityLogType {
    VPN_ON,
    VPN_OFF,
    OPEN_WIFI,
    FAKE_GPS_ON,
    FAKE_GPS_OFF,
    DNS_RULE_CHANGE,
    QUICK_MODE,
    PANIC_RESET;

    companion object {
        fun fromName(raw: String?): SecurityLogType {
            return entries.firstOrNull { it.name == raw } ?: VPN_OFF
        }
    }
}

data class SecurityLogEntry(
    val timestampMs: Long,
    val type: SecurityLogType,
    val message: String
)

/**
 * Lightweight local security event log with a hard cap of 20 recent entries.
 * Stored in app-private SharedPreferences so it adds zero Room/DB overhead on low-RAM devices.
 */
object SecurityLogStore {
    const val MAX_ENTRIES = 20
    private const val PREFS_NAME = "aegis_security_log"
    private const val KEY_ENTRIES_JSON = "entries_json"

    private val lock = Any()
    private val _entriesFlow = MutableStateFlow<List<SecurityLogEntry>>(emptyList())
    val entriesFlow: StateFlow<List<SecurityLogEntry>> = _entriesFlow.asStateFlow()

    @Volatile
    private var loadedFromDisk = false

    fun ensureLoaded(context: Context) {
        if (loadedFromDisk) return
        synchronized(lock) {
            if (loadedFromDisk) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _entriesFlow.value = decodeEntries(prefs.getString(KEY_ENTRIES_JSON, null))
            loadedFromDisk = true
        }
    }

    fun appendEvent(
        context: Context,
        type: SecurityLogType,
        message: String,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val cleanMsg = message.trim().take(160)
        if (cleanMsg.isEmpty()) return
        synchronized(lock) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!loadedFromDisk) {
                _entriesFlow.value = decodeEntries(prefs.getString(KEY_ENTRIES_JSON, null))
                loadedFromDisk = true
            }
            val updated = trimToCap(
                listOf(SecurityLogEntry(timestampMs, type, cleanMsg)) + _entriesFlow.value
            )
            _entriesFlow.value = updated
            prefs.edit().putString(KEY_ENTRIES_JSON, encodeEntries(updated)).apply()
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            loadedFromDisk = true
            _entriesFlow.value = emptyList()
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_ENTRIES_JSON).apply()
        }
    }

    fun trimToCap(entries: List<SecurityLogEntry>): List<SecurityLogEntry> {
        return if (entries.size > MAX_ENTRIES) entries.take(MAX_ENTRIES) else entries
    }

    fun encodeEntries(entries: List<SecurityLogEntry>): String {
        val array = JSONArray()
        trimToCap(entries).forEach { entry ->
            val obj = JSONObject()
            obj.put("ts", entry.timestampMs)
            obj.put("type", entry.type.name)
            obj.put("msg", entry.message)
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeEntries(raw: String?): List<SecurityLogEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val limit = minOf(array.length(), MAX_ENTRIES)
            val out = ArrayList<SecurityLogEntry>(limit)
            for (i in 0 until limit) {
                val obj = array.optJSONObject(i) ?: continue
                val msg = obj.optString("msg", "").trim()
                if (msg.isEmpty()) continue
                out.add(
                    SecurityLogEntry(
                        timestampMs = obj.optLong("ts", 0L),
                        type = SecurityLogType.fromName(obj.optString("type", "")),
                        message = msg
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }
}
