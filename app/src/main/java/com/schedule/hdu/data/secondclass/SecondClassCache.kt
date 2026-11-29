package com.schedule.hdu.data.secondclass

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 二课活动列表的本机缓存。默认 1 小时内直接复用；手动刷新会先清空再重新拉取。
 * 缓存与当前 token 绑定，换账号不会串数据。
 */
object SecondClassCache {
    private const val PREFS = "erke_second_class_cache"
    private const val KEY_JSON = "activities_json"
    private const val KEY_TIME = "fetched_at"
    private const val KEY_TOKEN = "token_fingerprint"
    const val TTL_MILLIS = 60 * 60 * 1000L

    data class Cached(
        val activities: List<SecondClassActivity>,
        val fetchedAt: Long
    ) {
        fun isFresh(now: Long = System.currentTimeMillis()): Boolean =
            now - fetchedAt in 0 until TTL_MILLIS
    }

    fun load(context: Context): Cached? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = ErkeAuth.token(context) ?: return null
        if (prefs.getString(KEY_TOKEN, null) != fingerprint(token)) return null
        val json = prefs.getString(KEY_JSON, null) ?: return null
        val fetchedAt = prefs.getLong(KEY_TIME, 0L)
        if (fetchedAt <= 0L) return null
        val activities = runCatching {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                parseActivity(item)
            }
        }.getOrNull() ?: return null
        return Cached(activities, fetchedAt)
    }

    fun save(context: Context, activities: List<SecondClassActivity>) {
        val token = ErkeAuth.token(context) ?: return
        val array = JSONArray()
        activities.forEach { activity ->
            array.put(
                JSONObject()
                    .put("id", activity.id)
                    .put("title", activity.title)
                    .put("location", activity.location)
                    .put("detail", activity.detail)
                    .put("start", activity.start?.format(DATE_TIME) ?: JSONObject.NULL)
                    .put("end", activity.end?.format(DATE_TIME) ?: JSONObject.NULL)
                    .put("host", activity.hostName)
                    .put("status", activity.status)
                    .put("joined", activity.joined)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, array.toString())
            .putLong(KEY_TIME, System.currentTimeMillis())
            .putString(KEY_TOKEN, fingerprint(token))
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    private fun parseActivity(item: JSONObject): SecondClassActivity =
        SecondClassActivity(
            id = item.optString("id"),
            title = item.optString("title"),
            location = item.optString("location"),
            detail = item.optString("detail"),
            start = parseDateTime(item.optString("start")),
            end = parseDateTime(item.optString("end")),
            hostName = item.optString("host"),
            status = item.optString("status"),
            joined = item.optBoolean("joined", false)
        )

    private fun parseDateTime(value: String): LocalDateTime? {
        if (value.isBlank()) return null
        return runCatching { LocalDateTime.parse(value, DATE_TIME) }.getOrNull()
    }

    private fun fingerprint(token: String): String = token.hashCode().toString()

    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
}
