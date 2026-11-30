package com.schedule.hdu.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 阳光长跑本地缓存：内存 + SharedPreferences（sunrun_cache）。
 * 进入页面先读本地，避免每次启动都显示“正在读取数据”。
 */
object SunrunCache {
    private const val PREFS = "sunrun_cache"
    private const val KEY_DATA = "data"

    var data: SunrunData? = null

    fun load(context: Context): SunrunData? {
        data?.let { return it }
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DATA, null)
            ?: return null
        return runCatching { parse(JSONObject(raw)) }
            .getOrNull()
            ?.also { data = it }
    }

    fun save(context: Context, value: SunrunData) {
        data = value
        val json = JSONObject().apply {
            put("overview", JSONObject().apply {
                put("name", value.overview.name)
                put("code", value.overview.code)
                put("sex", value.overview.sex)
                put("validTimes", value.overview.validTimes)
                put("finalTimes", value.overview.finalTimes)
                put("validMileages", value.overview.validMileages)
                put("totalMileages", value.overview.totalMileages)
                put("speed", value.overview.speed)
                put("days", value.overview.days)
            })
            put("group", JSONObject().apply {
                put("group", value.group.group)
                put("teacher", value.group.teacher)
                put("college", value.group.college)
                put("times", value.group.times)
                put("speed", value.group.speed)
                put("mileage", value.group.mileage)
            })
            put("records", JSONArray().apply {
                value.records.forEach { record ->
                    put(JSONObject().apply {
                        put("date", record.date)
                        put("timeDomain", record.timeDomain)
                        put("mileage", record.mileage)
                        put("speed", record.speed)
                        put("isValid", record.valid)
                        put("comment", record.comment)
                    })
                }
            })
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DATA, json.toString())
            .apply()
    }

    fun clear(context: Context) {
        data = null
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    private fun parse(json: JSONObject): SunrunData {
        val overview = json.optJSONObject("overview")
        val group = json.optJSONObject("group")
        val records = json.optJSONArray("records")
        return SunrunData(
            overview = SunrunOverview(
                name = overview?.optString("name").orEmpty(),
                code = overview?.optString("code").orEmpty(),
                sex = overview?.optString("sex").orEmpty(),
                validTimes = overview?.optInt("validTimes", 0) ?: 0,
                finalTimes = overview?.optInt("finalTimes", 0) ?: 0,
                validMileages = overview?.optInt("validMileages", 0) ?: 0,
                totalMileages = overview?.optInt("totalMileages", 0) ?: 0,
                speed = overview?.optDouble("speed", 0.0) ?: 0.0,
                days = overview?.optInt("days", 0) ?: 0
            ),
            group = SunrunGroup(
                group = group?.optString("group").orEmpty(),
                teacher = group?.optString("teacher").orEmpty(),
                college = group?.optString("college").orEmpty(),
                times = group?.optInt("times", 0) ?: 0,
                speed = group?.optDouble("speed", 0.0) ?: 0.0,
                mileage = group?.optDouble("mileage", 0.0) ?: 0.0
            ),
            records = buildList {
                if (records != null) {
                    for (i in 0 until records.length()) {
                        val item = records.optJSONObject(i) ?: continue
                        add(
                            SunrunRecord(
                                date = item.optString("date"),
                                timeDomain = item.optString("timeDomain"),
                                mileage = item.optInt("mileage", 0),
                                speed = item.optDouble("speed", 0.0),
                                valid = item.optBoolean("isValid", false),
                                comment = item.optString("comment")
                            )
                        )
                    }
                }
            }
        )
    }
}
