package com.schedule.hdu.data

import android.content.Context

/**
 * 手动刷新限频：学习通同步和课表刷新各自一分钟最多一次。
 * 用 SharedPreferences 持久化，重启 App 也不能绕过。
 */
class RefreshRateLimiter(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("refresh_rate_limit", Context.MODE_PRIVATE)

    fun tryAcquire(key: String, cooldownMs: Long = COOLDOWN_MS): Boolean {
        val now = System.currentTimeMillis()
        val last = prefs.getLong(key, 0L)
        if (last > 0L && now - last < cooldownMs) return false
        prefs.edit().putLong(key, now).apply()
        return true
    }

    fun remainingSeconds(key: String, cooldownMs: Long = COOLDOWN_MS): Int {
        val last = prefs.getLong(key, 0L)
        if (last <= 0L) return 0
        val remaining = cooldownMs - (System.currentTimeMillis() - last)
        return ((remaining.coerceAtLeast(0L) + 999L) / 1000L).toInt()
    }

    companion object {
        const val KEY_TIMETABLE = "timetable"
        const val KEY_XUEXITONG = "xuexitong"
        const val COOLDOWN_MS = 60_000L
    }
}
