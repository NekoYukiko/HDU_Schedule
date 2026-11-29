package com.schedule.hdu.data.secondclass

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 通过学校 CAS 登录后拿到的 Admin-Token 调用二课活动接口。
 *
 * 只读：拉取活动列表，不报名、不签到、不提交数据。
 * 只带 authorization 头，不带 cookie；token 不加 Bearer 前缀。
 */
class HduSecondClassSource(
    private val context: Context
) : SecondClassSource {

    override suspend fun query(
        date: LocalDate,
        start: LocalTime,
        end: LocalTime
    ): SecondClassQueryResult = withContext(Dispatchers.IO) {
        val token = ErkeAuth.token(context)
            ?: return@withContext SecondClassQueryResult.Unavailable("请先登录二课账号，再选择空闲时间。")
        try {
            val all = fetchAllActivities(token, ACTIVITY_STATUSES)
            val slotStart = date.atTime(start)
            val slotEnd = date.atTime(end)
            val matches = all
                .filter { activity ->
                    val activityStart = activity.start ?: return@filter false
                    val activityEnd = activity.end ?: return@filter false
                    activityStart.toLocalDate() == date &&
                        activityStart < slotEnd &&
                        activityEnd > slotStart
                }
                .sortedBy { it.start }
            SecondClassQueryResult.Success(matches)
        } catch (e: AuthExpiredException) {
            ErkeAuth.clear(context)
            SecondClassQueryResult.Unavailable("二课登录已过期，请重新登录。")
        } catch (e: Exception) {
            SecondClassQueryResult.Unavailable(
                "二课接口请求失败：${e.message ?: "网络异常"}"
            )
        }
    }

    /**
     * 拉取可报名/即将开始的活动，用于添加到日程的二课列表。
     */
    suspend fun fetchAvailableActivities(): SecondClassQueryResult = withContext(Dispatchers.IO) {
        val token = ErkeAuth.token(context)
            ?: return@withContext SecondClassQueryResult.Unavailable("请先登录二课账号。")
        try {
            SecondClassQueryResult.Success(
                fetchAllActivities(token, ACTIVITY_STATUSES)
                    .sortedBy { it.start }
            )
        } catch (e: AuthExpiredException) {
            ErkeAuth.clear(context)
            SecondClassQueryResult.Unavailable("二课登录已过期，请重新登录。")
        } catch (e: Exception) {
            SecondClassQueryResult.Unavailable(
                "二课接口请求失败：${e.message ?: "网络异常"}"
            )
        }
    }

    /**
     * 拉取“已参加”的活动。RuoYi 列表接口没有单独的我的活动接口时，
     * 用全状态列表 + isApply/activityMemberStatus/memberId 判断当前用户是否参加。
     */
    suspend fun fetchJoinedActivities(): SecondClassQueryResult = withContext(Dispatchers.IO) {
        val token = ErkeAuth.token(context)
            ?: return@withContext SecondClassQueryResult.Unavailable("请先登录二课账号。")
        try {
            val all = fetchAllActivities(token, ALL_ACTIVITY_STATUSES)
            SecondClassQueryResult.Success(all.filter { it.joined })
        } catch (e: AuthExpiredException) {
            ErkeAuth.clear(context)
            SecondClassQueryResult.Unavailable("二课登录已过期，请重新登录。")
        } catch (e: Exception) {
            SecondClassQueryResult.Unavailable(
                "二课接口请求失败：${e.message ?: "网络异常"}"
            )
        }
    }

    private fun fetchAllActivities(
        token: String,
        statuses: String
    ): List<SecondClassActivity> {
        val result = mutableListOf<SecondClassActivity>()
        var page = 1
        var total = Int.MAX_VALUE
        while (page <= 30 && result.size < total) {
            val url = URL(
                "https://erke.hdu.edu.cn/prod-api/wechat/activityList" +
                    "?pageSize=100&pageNum=$page"
            )
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("authorization", token)
                setRequestProperty("Content-Type", "application/json;charset=UTF-8")
            }
            try {
                val body = """{"activityStatuses":$statuses,"activityContentArray":[],"hostName":""}"""
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                if (code in 300..399) throw AuthExpiredException()
                val text = (if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                })?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                if (text.trimStart().startsWith("<")) throw AuthExpiredException()
                val json = JSONObject(text)
                val apiCode = json.optInt("code", -1)
                if (apiCode == 401) throw AuthExpiredException()
                if (apiCode != 200) {
                    throw IOException(json.optString("msg", "HTTP $code"))
                }
                total = json.optInt("total", 0)
                val rows = json.optJSONArray("rows") ?: break
                if (rows.length() == 0) break
                for (i in 0 until rows.length()) {
                    val item = rows.getJSONObject(i)
                    result.add(parseActivity(item))
                }
                if (result.size >= total || rows.length() < 100) break
                page++
            } finally {
                connection.disconnect()
            }
        }
        return result.distinctBy { it.id }
    }

    private fun parseActivity(item: JSONObject): SecondClassActivity {
        val startText = item.optString("activityStartTime")
        val endText = item.optString("activityEndTime")
        val start = parseDateTime(startText)
        val end = parseDateTime(endText)
        val location = item.optString("position").trim()
        val host = item.optString("hostName").trim()
        val status = item.optString("activityStatus")
        // 前端以 isApply == 1 显示“已参与/未参与”，这是判断当前用户是否参加的唯一可靠字段。
        val joined = item.optString("isApply") == "1"
        val timeLabel = when {
            start != null && end != null ->
                "${start.format(DISPLAY_TIME)}—${end.format(DISPLAY_TIME)}"
            start != null -> start.format(DISPLAY_TIME)
            else -> ""
        }
        return SecondClassActivity(
            id = item.optString("activityId"),
            title = item.optString("activityName").trim().ifBlank { "未命名活动" },
            location = location,
            detail = listOf(timeLabel, host).filter { it.isNotBlank() }.joinToString(" · "),
            start = start,
            end = end,
            hostName = host,
            status = status,
            joined = joined
        )
    }

    private fun parseDateTime(value: String): LocalDateTime? {
        if (value.isBlank()) return null
        return runCatching { LocalDateTime.parse(value, DATE_TIME) }.getOrNull()
    }

    private class AuthExpiredException : Exception()

    companion object {
        private const val ACTIVITY_STATUSES = "[8,9]"
        private const val ALL_ACTIVITY_STATUSES = "[5,8,9,10,11,12]"
        private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val DISPLAY_TIME = DateTimeFormatter.ofPattern("HH:mm")
    }
}
