package com.schedule.hdu.data.xuexitong

import android.content.Context

/** 只记录"上次什么时候同步、结果如何"，用于待办页显示，不影响数据本身。 */
object HomeworkSyncRecord {
    private const val PREFS = "xuexitong_sync"
    private const val KEY_AT = "last_sync_at"
    private const val KEY_TEXT = "last_sync_text"

    data class Snapshot(val lastSyncAt: Long, val lastText: String)

    fun load(context: Context): Snapshot? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val at = prefs.getLong(KEY_AT, 0L)
        if (at <= 0L) return null
        return Snapshot(at, prefs.getString(KEY_TEXT, "").orEmpty())
    }

    fun save(context: Context, text: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_AT, System.currentTimeMillis())
            .putString(KEY_TEXT, text)
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
