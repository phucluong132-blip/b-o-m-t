package com.example.vpn

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class FocusSchedule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val startMinute: Int = 22 * 60, // 22:00
    val endMinute: Int = 6 * 60,    // 06:00 (overnight supported)
    val daysOfWeek: Set<Int> = setOf(
        Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
        Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY
    ),
    val extraCategories: Set<BlockCategory> = setOf(BlockCategory.ADULT_NSFW, BlockCategory.GAMBLING),
    val extraBlockedDomains: Set<String> = emptySet()
) {
    fun timeRangeLabel(): String = "${formatMin(startMinute)}–${formatMin(endMinute)}"

    companion object {
        fun formatMin(minuteOfDay: Int): String {
            val clamped = minuteOfDay.coerceIn(0, 1439)
            return String.format(Locale.US, "%02d:%02d", clamped / 60, clamped % 60)
        }
    }
}

data class ActiveFocusRules(
    val activeScheduleNames: List<String> = emptyList(),
    val extraCategories: Set<BlockCategory> = emptySet(),
    val extraBlockedDomains: Set<String> = emptySet()
) {
    val isAnyActive: Boolean get() = activeScheduleNames.isNotEmpty()
}

/**
 * Pure local Focus / Study / Sleep schedules (max 3, 0 WorkManager, 0 AlarmManager).
 * Evaluated inline against device local [Calendar] whenever DNS queries pass while VPN is ON.
 */
class FocusScheduleStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cached: List<FocusSchedule> = decodeJson(prefs.getString(KEY_SCHEDULES, null))

    fun loadAll(): List<FocusSchedule> = cached

    @Synchronized
    fun saveAll(list: List<FocusSchedule>) {
        val bounded = list.take(MAX_SCHEDULES)
        cached = bounded
        prefs.edit { putString(KEY_SCHEDULES, encodeJson(bounded)) }
    }

    @Synchronized
    fun upsert(schedule: FocusSchedule): Result<List<FocusSchedule>> {
        val cleanName = schedule.name.trim().ifBlank { "Khung giờ tập trung" }
        val normalized = schedule.copy(
            id = schedule.id.ifBlank { UUID.randomUUID().toString() },
            name = cleanName.take(36),
            startMinute = schedule.startMinute.coerceIn(0, 1439),
            endMinute = schedule.endMinute.coerceIn(0, 1439),
            extraBlockedDomains = schedule.extraBlockedDomains.mapNotNull {
                DomainFilterEngine.normalizeDomain(it)
            }.take(100).toSet()
        )
        val current = cached.toMutableList()
        val idx = current.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) {
            current[idx] = normalized
        } else {
            if (current.size >= MAX_SCHEDULES) {
                return Result.failure(IllegalArgumentException("Tối đa $MAX_SCHEDULES khung giờ."))
            }
            current.add(normalized)
        }
        saveAll(current)
        return Result.success(current)
    }

    @Synchronized
    fun delete(id: String): List<FocusSchedule> {
        val next = cached.filterNot { it.id == id }
        saveAll(next)
        return next
    }

    @Synchronized
    fun clear() {
        cached = emptyList()
        prefs.edit { remove(KEY_SCHEDULES) }
    }

    fun evaluateNow(nowMs: Long = System.currentTimeMillis()): ActiveFocusRules {
        return evaluateSchedules(cached, nowMs)
    }

    companion object {
        private const val PREFS_NAME = "ldp_focus_schedules"
        private const val KEY_SCHEDULES = "schedules_json"
        const val MAX_SCHEDULES = 3

        /**
         * Evaluates all enabled schedules at [nowMs] using local Calendar.
         * Properly handles overnight ranges (e.g., 22:00–06:00) checking the starting day of the window.
         */
        fun evaluateSchedules(schedules: List<FocusSchedule>, nowMs: Long): ActiveFocusRules {
            if (schedules.isEmpty()) return ActiveFocusRules()
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            val dayToday = cal.get(Calendar.DAY_OF_WEEK)
            val minuteNow = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val prevDay = if (dayToday == Calendar.SUNDAY) Calendar.SATURDAY else dayToday - 1
            return evaluateAt(schedules, dayToday, prevDay, minuteNow)
        }

        fun evaluateAt(
            schedules: List<FocusSchedule>,
            dayToday: Int,
            prevDay: Int,
            minuteNow: Int
        ): ActiveFocusRules {
            val activeNames = mutableListOf<String>()
            val cats = mutableSetOf<BlockCategory>()
            val domains = mutableSetOf<String>()
            for (s in schedules) {
                if (!s.enabled || s.daysOfWeek.isEmpty()) continue
                val start = s.startMinute.coerceIn(0, 1439)
                val end = s.endMinute.coerceIn(0, 1439)
                val isActive = when {
                    start == end -> dayToday in s.daysOfWeek // 24h window
                    start < end -> dayToday in s.daysOfWeek && minuteNow in start until end
                    else -> {
                        // Overnight wrap (e.g., 22:00 -> 06:00)
                        (minuteNow >= start && dayToday in s.daysOfWeek) ||
                            (minuteNow < end && prevDay in s.daysOfWeek)
                    }
                }
                if (isActive) {
                    activeNames.add(s.name)
                    cats.addAll(s.extraCategories)
                    domains.addAll(s.extraBlockedDomains)
                }
            }
            return ActiveFocusRules(activeNames, cats, domains)
        }

        fun encodeJson(list: List<FocusSchedule>): String {
            val arr = JSONArray()
            for (s in list) {
                arr.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("enabled", s.enabled)
                        put("startMinute", s.startMinute)
                        put("endMinute", s.endMinute)
                        put("days", JSONArray(s.daysOfWeek.sorted()))
                        put("categories", JSONArray(s.extraCategories.map { it.name }))
                        put("domains", JSONArray(s.extraBlockedDomains.sorted()))
                    }
                )
            }
            return arr.toString()
        }

        fun decodeJson(raw: String?): List<FocusSchedule> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                val out = ArrayList<FocusSchedule>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val daysArr = o.optJSONArray("days")
                    val days = mutableSetOf<Int>()
                    if (daysArr != null) {
                        for (j in 0 until daysArr.length()) days.add(daysArr.optInt(j))
                    }
                    val catArr = o.optJSONArray("categories")
                    val cats = mutableSetOf<BlockCategory>()
                    if (catArr != null) {
                        for (j in 0 until catArr.length()) {
                            val name = catArr.optString(j)
                            BlockCategory.entries.firstOrNull { it.name == name }?.let { cats.add(it) }
                        }
                    }
                    val domArr = o.optJSONArray("domains")
                    val doms = mutableSetOf<String>()
                    if (domArr != null) {
                        for (j in 0 until domArr.length()) {
                            DomainFilterEngine.normalizeDomain(domArr.optString(j))?.let { doms.add(it) }
                        }
                    }
                    out.add(
                        FocusSchedule(
                            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                            name = o.optString("name").ifBlank { "Khung giờ" },
                            enabled = o.optBoolean("enabled", true),
                            startMinute = o.optInt("startMinute", 22 * 60),
                            endMinute = o.optInt("endMinute", 6 * 60),
                            daysOfWeek = days,
                            extraCategories = cats,
                            extraBlockedDomains = doms
                        )
                    )
                }
                out.take(MAX_SCHEDULES)
            }.getOrDefault(emptyList())
        }
    }
}
