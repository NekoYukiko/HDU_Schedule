package com.schedule.hdu.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class SunrunOverview(
    val name: String = "",
    val code: String = "",
    val sex: String = "",
    val validTimes: Int = 0,
    val finalTimes: Int = 0,
    val validMileages: Int = 0,
    val totalMileages: Int = 0,
    val speed: Double = 0.0,
    val days: Int = 0
)

data class SunrunGroup(
    val group: String = "",
    val teacher: String = "",
    val college: String = "",
    val times: Int = 0,
    val speed: Double = 0.0,
    val mileage: Double = 0.0
)

data class SunrunRecord(
    val date: String = "",
    val timeDomain: String = "",
    val mileage: Int = 0,
    val speed: Double = 0.0,
    val valid: Boolean = false,
    val comment: String = ""
)

data class SunrunData(
    val overview: SunrunOverview,
    val group: SunrunGroup,
    val records: List<SunrunRecord>
)

/** 杭电助手阳光长跑只读接口。需要账号已保存阳光长跑服务授权。 */
object HduHelpSunrunApi {
    private const val BASE = "https://api.hduhelp.com/hduhelp-neo/subscription/sunrun"

    suspend fun fetch(token: String): SunrunData = withContext(Dispatchers.IO) {
        val overviewJson = request("$BASE/overview", token)
        val groupJson = request("$BASE/group", token)
        val detailJson = request("$BASE/detail?start=1&end=20", token)
        SunrunData(
            overview = parseOverview(overviewJson.optJSONObject("data")),
            group = parseGroup(groupJson.optJSONObject("data")),
            records = parseRecords(detailJson)
        )
    }

    private fun request(url: String, token: String): JSONObject {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "HDUS/1.2")
            }
            val http = connection.responseCode
            val stream = if (http in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
            when {
                http == 401 -> throw HduHelpApiException("令牌无效或已过期")
                http == 403 -> throw HduHelpApiException("令牌缺少阳光长跑权限")
                http !in 200..299 || json.optInt("code", -1) != 0 ->
                    throw HduHelpApiException(
                        "阳光长跑接口失败：HTTP $http" +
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

    private fun parseOverview(obj: JSONObject?): SunrunOverview = SunrunOverview(
        name = obj?.optString("name").orEmpty(),
        code = obj?.optString("code").orEmpty(),
        sex = obj?.optString("sex").orEmpty(),
        validTimes = obj?.optInt("validTimes", 0) ?: 0,
        finalTimes = obj?.optInt("finalTimes", 0) ?: 0,
        validMileages = obj?.optInt("validMileages", 0) ?: 0,
        totalMileages = obj?.optInt("totalMileages", 0) ?: 0,
        speed = obj?.optDouble("speed", 0.0) ?: 0.0,
        days = obj?.optInt("days", 0) ?: 0
    )

    private fun parseGroup(obj: JSONObject?): SunrunGroup = SunrunGroup(
        group = obj?.optString("group").orEmpty(),
        teacher = obj?.optString("teacher").orEmpty(),
        college = obj?.optString("college").orEmpty(),
        times = obj?.optInt("times", 0) ?: 0,
        speed = obj?.optDouble("speed", 0.0) ?: 0.0,
        mileage = obj?.optDouble("mileage", 0.0) ?: 0.0
    )

    private fun parseRecords(json: JSONObject): List<SunrunRecord> {
        val array = json.optJSONArray("data") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            SunrunRecord(
                date = item.optString("date"),
                timeDomain = item.optString("timeDomain"),
                mileage = item.optInt("mileage", 0),
                speed = item.optDouble("speed", 0.0),
                valid = item.optBoolean("isValid", false),
                comment = item.optString("comment")
            )
        }
    }
}
