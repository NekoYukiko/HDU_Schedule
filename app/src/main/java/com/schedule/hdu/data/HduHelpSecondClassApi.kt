package com.schedule.hdu.data

import com.schedule.hdu.data.secondclass.SecondClassActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class SecondClassApplyResult(
    val ok: Boolean,
    val registered: Boolean,
    val message: String
)

/** 杭电助手 Neo API 的二课只读列表与报名。 */
object HduHelpSecondClassApi {
    private const val BASE = "https://api.hduhelp.com"
    private const val PATH = "/hduhelp-neo/campuslife/activities"

    suspend fun listOpen(token: String): List<SecondClassActivity> = withContext(Dispatchers.IO) {
        val json = request("$BASE$PATH?status=8&page=1&pageSize=100", token)
        parseList(json)
    }

    suspend fun listMine(token: String): List<SecondClassActivity> = withContext(Dispatchers.IO) {
        val json = request("$BASE$PATH/mine?status=0&page=1&pageSize=100", token)
        parseList(json).map { it.copy(joined = true) }
    }

    suspend fun getDetail(token: String, activityId: String): SecondClassActivity =
        withContext(Dispatchers.IO) {
            val json = request("$BASE$PATH/$activityId", token)
            val activity = json.optJSONObject("data")?.optJSONObject("activity")
                ?: throw HduHelpApiException("活动详情为空")
            parseActivity(activity)
        }

    private fun parseList(json: JSONObject): List<SecondClassActivity> {
        val data = json.optJSONObject("data") ?: return emptyList()
        val items = data.optJSONArray("items") ?: JSONArray()
        return (0 until items.length()).mapNotNull { index ->
            items.optJSONObject(index)?.let(::parseActivity)
        }
    }

    suspend fun registration(token: String, activityId: String): Boolean =
        withContext(Dispatchers.IO) {
            val json = request("$BASE$PATH/$activityId/registration", token)
            json.optJSONObject("data")?.optBoolean("registered", false) == true
        }

    suspend fun apply(token: String, activityId: String): SecondClassApplyResult =
        withContext(Dispatchers.IO) {
            val json = request("$BASE$PATH/$activityId/registration", token, "POST")
            val data = json.optJSONObject("data")
            val success = data?.optBoolean("success", false) == true
            val registered = data?.optBoolean("registered", false) == true ||
                data?.optBoolean("verified", false) == true
            val message = data?.optString("message").orEmpty()
            SecondClassApplyResult(
                ok = success || registered,
                registered = registered,
                message = message.ifBlank {
                    if (success || registered) "报名成功" else "报名未成功"
                }
            )
        }

    suspend fun cancel(token: String, activityId: String): SecondClassApplyResult =
        withContext(Dispatchers.IO) {
            val json = request("$BASE$PATH/$activityId/registration", token, "DELETE")
            val data = json.optJSONObject("data")
            val success = data?.optBoolean("success", false) == true
            val registered = data?.optBoolean("registered", false) == true
            val message = data?.optString("message").orEmpty()
            SecondClassApplyResult(
                ok = success || !registered,
                registered = registered,
                message = message.ifBlank {
                    if (success || !registered) "已取消报名" else "取消报名失败"
                }
            )
        }

    private fun request(
        url: String,
        token: String,
        method: String = "GET"
    ): JSONObject {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "HDUS/1.2")
                if (method == "POST") {
                    doOutput = true
                    setFixedLengthStreamingMode(0)
                    setRequestProperty("Content-Type", "application/json")
                }
            }
            val http = connection.responseCode
            val stream = if (http in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
            when {
                http == 401 -> throw HduHelpApiException("令牌无效或已过期")
                http == 403 -> throw HduHelpApiException("令牌缺少二课权限")
                http !in 200..299 || json.optInt("code", -1) != 0 ->
                    throw HduHelpApiException(
                        "二课接口失败：HTTP $http" +
                            " / code ${json.optInt("code", -1)}" +
                            " / ${json.optString("msg").ifBlank { "无返回说明" }}"
                    )
            }
            json
        } catch (error: HduHelpApiException) {
            throw error
        } catch (error: Exception) {
            throw HduHelpApiException("网络错误：${error.message ?: "无法连接"}")
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseActivity(item: JSONObject): SecondClassActivity {
        val start = parseTime(item.optString("activityStartTime"))
        val end = parseTime(item.optString("activityEndTime"))
        val host = item.optString("hostName").trim()
        val rawDescription = item.optString("description")
            .ifBlank { item.optString("activityContent") }
            .trim()
        val description = rawDescription.takeIf {
            it.length >= 4 && !it.matches(Regex("""\d+"""))
        }.orEmpty()
        return SecondClassActivity(
            id = item.optString("activityID"),
            title = item.optString("activityName").trim().ifBlank { "未命名活动" },
            location = item.optString("position").trim(),
            detail = description,
            start = start,
            end = end,
            hostName = host,
            status = item.optString("activityStatus"),
            joined = false
        )
    }

    private fun parseTime(value: String): LocalDateTime? {
        if (value.isBlank()) return null
        val patterns = listOf(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ISO_LOCAL_DATE_TIME
        )
        patterns.forEach { formatter ->
            runCatching { LocalDateTime.parse(value, formatter) }.getOrNull()?.let { return it }
        }
        return null
    }
}
