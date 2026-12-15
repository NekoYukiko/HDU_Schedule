package com.schedule.hdu.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class HduHelpApiException(message: String) : Exception(message)

data class HduHelpScheduleItem(
    val week: Int,
    val day: Int,
    val period: Int,
    val weeks: List<Int>,
    val sections: List<Int>,
    val courseName: String,
    val teacher: String,
    val location: String,
    val selectCode: String,
    val classId: String,
    val courseId: String,
    val startTime: String?,
    val endTime: String?
)

data class HduHelpSchedulePayload(
    val items: List<HduHelpScheduleItem>,
    val sectionTimes: Map<Int, Pair<String, String>>,
    val schoolYear: String?,
    val semester: Int?,
    val currentWeek: Int?,
    val complete: Boolean
)

data class HduHelpHomeworkItem(
    val id: String,
    val courseName: String,
    val title: String,
    val deadline: LocalDateTime?,
    val submitted: Boolean,
    val kind: String
)

data class HduHelpHomeworkPayload(
    val items: List<HduHelpHomeworkItem>,
    val complete: Boolean,
    val total: Int
)

/**
 * 杭电助手 Neo API 的只读读取。
 * 只带 Authorization: Bearer，不把令牌放进 URL，也不记录请求头。
 */
object HduHelpSyncApi {
    private const val BASE = "https://api.hduhelp.com"
    private const val SCHEDULE_PATH = "/hduhelp-neo/academic/schedule"
    private const val HOMEWORK_PATH = "/hduhelp-neo/academic/homework/chaoxing"
    private const val PAGE_LIMIT = 200

    suspend fun fetchSchedule(token: String): HduHelpSchedulePayload = withContext(Dispatchers.IO) {
        val first = request(
            "$BASE$SCHEDULE_PATH?timestamp=${Instant.now().epochSecond}&limit=$PAGE_LIMIT&offset=0",
            token
        )
        requireOk(first, "课表")
        val items = mutableListOf<HduHelpScheduleItem>()
        var sectionTimes = parseSectionTimes(first.body)
        var schoolYear: String? = null
        var semester: Int? = null
        var currentWeek: Int? = null
        var complete = true
        var page = first
        var offset = 0
        var pages = 0
        while (true) {
            val array = page.body.optJSONArray("data") ?: JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                schoolYear = schoolYear ?: obj.optString("schoolYear").ifBlank { null }
                if (semester == null && obj.has("semester")) semester = obj.optInt("semester")
                if (currentWeek == null && obj.optInt("week", 0) in 1..30) {
                    currentWeek = obj.optInt("week")
                }
                items.add(parseScheduleItem(obj))
            }
            if (sectionTimes.isEmpty()) sectionTimes = parseSectionTimes(page.body)
            val pagination = page.body.optJSONObject("pagination")
            val hasMore = pagination?.optBoolean("hasMore", false) == true
            complete = complete && !hasMore
            val next = pagination?.optInt("nextOffset", 0) ?: 0
            pages++
            if (!hasMore || pages >= 20 || next <= offset) break
            offset = next
            page = request(
                "$BASE$SCHEDULE_PATH?timestamp=${Instant.now().epochSecond}" +
                    "&limit=$PAGE_LIMIT&offset=$offset",
                token
            )
            requireOk(page, "课表")
        }
        HduHelpSchedulePayload(
            items = items,
            sectionTimes = sectionTimes,
            schoolYear = schoolYear,
            semester = semester,
            currentWeek = currentWeek,
            complete = complete
        )
    }

    suspend fun fetchHomework(token: String): HduHelpHomeworkPayload = withContext(Dispatchers.IO) {
        val items = mutableListOf<HduHelpHomeworkItem>()
        var complete = true
        var total = 0
        var pageNo = 0
        var pages = 0
        while (true) {
            val response = request(
                "$BASE$HOMEWORK_PATH?page=$pageNo&limit=100&pendingOnly=false",
                token
            )
            requireOk(response, "学习通作业")
            val data = response.body.optJSONObject("data")
                ?: throw HduHelpApiException("学习通返回为空")
            complete = complete && data.optBoolean("complete", true)
            total = data.optInt("total", total)
            val array = data.optJSONArray("items") ?: JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                items.add(
                    HduHelpHomeworkItem(
                        id = obj.optString("id"),
                        courseName = obj.optString("courseName"),
                        title = obj.optString("title"),
                        deadline = parseDeadline(obj.optString("deadline")),
                        submitted = obj.optString("submission") == "submitted",
                        kind = obj.optString("kind", "work")
                    )
                )
            }
            val pageSize = data.optInt("limit", 100)
            pages++
            if (array.length() < pageSize || pages >= 20) break
            pageNo++
        }
        HduHelpHomeworkPayload(items = items, complete = complete, total = total)
    }

    private data class ApiResponse(
        val httpCode: Int,
        val bizCode: Int,
        val message: String,
        val body: JSONObject
    )

    private fun request(url: String, token: String): ApiResponse {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 25_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "HDUS/1.2")
            }
            val http = connection.responseCode
            val stream = if (http in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
            ApiResponse(
                httpCode = http,
                bizCode = json.optInt("code", -1),
                message = json.optString("msg").orEmpty(),
                body = json
            )
        } catch (error: Exception) {
            throw HduHelpApiException("网络错误：${error.message ?: "无法连接"}")
        } finally {
            connection?.disconnect()
        }
    }

    private fun requireOk(response: ApiResponse, label: String) {
        when {
            response.httpCode == 401 ->
                throw HduHelpApiException("令牌无效或已过期")
            response.httpCode == 403 ->
                throw HduHelpApiException("令牌缺少权限：$label")
            response.bizCode == 40932 ->
                throw HduHelpApiException("学习通尚未服务授权，请到 neo.hduhelp.com/account/security 授权")
            response.httpCode !in 200..299 || response.bizCode != 0 ->
                throw HduHelpApiException(
                    "$label 接口失败：HTTP ${response.httpCode}" +
                        if (response.bizCode != 0) " / code ${response.bizCode}" else ""
                )
        }
    }

    private fun parseScheduleItem(obj: JSONObject): HduHelpScheduleItem {
        val weeks = obj.optJSONArray("weeks").toIntList()
        val sections = obj.optJSONArray("sections").toIntList()
        return HduHelpScheduleItem(
            week = obj.optInt("week", 0),
            day = obj.optInt("day", 0),
            period = obj.optInt("period", 0),
            weeks = weeks,
            sections = sections,
            courseName = obj.optString("courseName")
                .ifBlank { obj.optString("className") },
            teacher = obj.optString("teacher")
                .ifBlank { obj.optString("teacherName") },
            location = obj.optString("location")
                .ifBlank {
                    listOf(
                        obj.optString("buildingName"),
                        obj.optString("locationName")
                    ).filter { it.isNotBlank() }.joinToString("")
                },
            selectCode = obj.optString("selectCode"),
            classId = obj.optString("classId"),
            courseId = obj.optString("courseId"),
            startTime = obj.optString("startTime").ifBlank { null },
            endTime = obj.optString("endTime").ifBlank { null }
        )
    }

    private fun parseSectionTimes(body: JSONObject): Map<Int, Pair<String, String>> {
        val array = body.optJSONArray("sectionTimes") ?: return emptyMap()
        val result = mutableMapOf<Int, Pair<String, String>>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val section = obj.optInt("section", 0)
            val start = obj.optString("startTime")
            val end = obj.optString("endTime")
            if (section > 0 && start.isNotBlank() && end.isNotBlank()) {
                result[section] = start to end
            }
        }
        return result
    }

    private fun parseDeadline(value: String): LocalDateTime? {
        if (value.isBlank()) return null
        return runCatching {
            OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                .atZoneSameInstant(ZoneId.of("Asia/Shanghai"))
                .toLocalDateTime()
        }.getOrNull() ?: runCatching {
            LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
        }.getOrNull()
    }

    private fun JSONArray?.toIntList(): List<Int> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { runCatching { getInt(it) }.getOrNull() }
    }
}
