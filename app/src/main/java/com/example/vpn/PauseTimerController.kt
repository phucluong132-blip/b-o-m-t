package com.example.vpn

/**
 * Pure monotonic countdown controller driven by SystemClock.elapsedRealtime()
 * (injectable clock for deterministic JVM unit tests).
 * Supports quick pause (5/15/30 min), Game Focus timers, +30m extension, resume, and cancel.
 */
class PauseTimerController(
    private val nowElapsedMs: () -> Long
) {
    @Volatile
    private var endElapsedMs: Long = 0L

    @Volatile
    private var fiveMinWarnSent: Boolean = false

    val isActive: Boolean
        get() = endElapsedMs > 0L && nowElapsedMs() < endElapsedMs

    fun startMinutes(minutes: Int) {
        val safeMin = minutes.coerceAtLeast(1)
        val now = nowElapsedMs()
        endElapsedMs = now + safeMin * 60_000L
        fiveMinWarnSent = safeMin <= 5
    }

    fun extendMinutes(minutes: Int): Boolean {
        if (endElapsedMs <= 0L) return false
        val safeMin = minutes.coerceAtLeast(1)
        val base = maxOf(endElapsedMs, nowElapsedMs())
        endElapsedMs = base + safeMin * 60_000L
        if (remainingSeconds() > FIVE_MIN_SEC) {
            fiveMinWarnSent = false
        }
        return true
    }

    fun cancel() {
        endElapsedMs = 0L
        fiveMinWarnSent = false
    }

    fun remainingSeconds(atElapsedMs: Long = nowElapsedMs()): Int {
        val end = endElapsedMs
        if (end <= 0L) return 0
        val remMs = end - atElapsedMs
        if (remMs <= 0L) return 0
        return ((remMs + 999L) / 1000L).toInt().coerceAtLeast(0)
    }

    fun isExpired(atElapsedMs: Long = nowElapsedMs()): Boolean {
        return endElapsedMs > 0L && atElapsedMs >= endElapsedMs
    }

    /** Returns true once when remaining time drops to <= 5 minutes (only if timer started > 5 min). */
    fun consumeFiveMinuteWarning(atElapsedMs: Long = nowElapsedMs()): Boolean {
        if (endElapsedMs <= 0L || fiveMinWarnSent) return false
        val rem = remainingSeconds(atElapsedMs)
        if (rem in 1..FIVE_MIN_SEC) {
            fiveMinWarnSent = true
            return true
        }
        return false
    }

    companion object {
        const val FIVE_MIN_SEC = 300

        fun formatMmSs(totalSeconds: Int): String {
            val safe = totalSeconds.coerceAtLeast(0)
            val m = safe / 60
            val s = safe % 60
            return String.format(java.util.Locale.US, "%02d:%02d", m, s)
        }
    }
}
