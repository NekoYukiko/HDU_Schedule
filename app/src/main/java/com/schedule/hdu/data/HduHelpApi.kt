package com.schedule.hdu.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class HduHelpTestResult(
    val ok: Boolean,
    val message: String
)

/**
 * 只做连接测试：用 PAT 请求课表 1 条，再试学习通作业 1 条。
 * 不导入、不写待办、不提交任何学校数据。
 */
object HduHelpApi {
    private const val BASE = "https://api.hduhelp.com"
    private const val SCHEDULE_PATH = "/hduhelp-neo/academic/schedule"
    private const val HOMEWORK_PATH = "/hduhelp-neo/academic/homework/chaoxing"

    suspend fun testToken(token: String): HduHelpTestResult = withContext(Dispatchers.IO) {
        val clean = token.trim()
        if (!clean.startsWith("hduhelp_pat_")) {
            return@withContext HduHelpTestResult(
                false,
                "令牌格式不对：应以 hduhelp_pat_ 开头"
            )
        }

        val schedule = request(
            "$BASE$SCHEDULE_PATH?timestamp=${Instant.now().epochSecond}&limit=1",
            clean
        )
        if (schedule.httpCode == 401) {
            return@withContext HduHelpTestResult(false, "令牌无效或已过期")
        }
        if (schedule.httpCode == 403) {
            return@withContext HduHelpTestResult(
                false,
                "令牌缺少课表权限，请勾选 academic:schedule:read"
            )
        }
        if (schedule.httpCode !in 200..299 || schedule.bizCode != 0) {
            return@withContext HduHelpTestResult(
                false,
                "课表接口失败：${schedule.describe()}"
            )
        }

        val homework = request(
            "$BASE$HOMEWORK_PATH?page=0&limit=1&pendingOnly=true",
            clean
        )
        val detail = when {
            homework.httpCode == 200 && homework.bizCode == 0 ->
                "课表和学通作业接口都可用"
            homework.bizCode == 40932 ->
                "课表可用；学习通尚未服务授权，请到 neo.hduhelp.com/account/security 授权"
            homework.httpCode == 403 ->
                "课表可用；令牌缺少 academic:homework:read"
            homework.httpCode == 401 ->
                "课表可用；学习通接口鉴权失败"
            else ->
                "课表可用；学习通接口返回 ${homework.describe()}"
        }

        val secondClass = request(
            "$BASE/hduhelp-neo/campuslife/activities?status=8&page=1&pageSize=1",
            clean
        )
        val sunrun = request(
            "$BASE/hduhelp-neo/subscription/sunrun/overview",
            clean
        )
        val secondPart = when {
            secondClass.httpCode in 200..299 && secondClass.bizCode == 0 -> "二课接口可用"
            secondClass.httpCode == 403 -> "二课缺少权限"
            secondClass.httpCode == 401 -> "二课鉴权失败"
            else -> "二课接口返回 ${secondClass.describe()}"
        }
        val sunrunPart = when {
            sunrun.httpCode in 200..299 && sunrun.bizCode == 0 -> "阳光长跑接口可用"
            sunrun.bizCode == 40920 -> "阳光长跑未服务授权"
            sunrun.httpCode == 403 -> "阳光长跑缺少权限"
            sunrun.httpCode == 401 -> "阳光长跑鉴权失败"
            else -> "阳光长跑接口返回 ${sunrun.describe()}"
        }
        HduHelpTestResult(true, "$detail；$secondPart；$sunrunPart")
    }

    private data class ApiCall(
        val httpCode: Int,
        val bizCode: Int,
        val message: String
    ) {
        fun describe(): String {
            val codePart = if (bizCode != 0) " / code $bizCode" else ""
            val messagePart = if (message.isNotBlank()) " / $message" else ""
            return "HTTP $httpCode$codePart$messagePart"
        }
    }

    private fun request(url: String, token: String): ApiCall {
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
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            ApiCall(
                httpCode = code,
                bizCode = json?.optInt("code", -1) ?: -1,
                message = json?.optString("msg").orEmpty()
            )
        } catch (error: Exception) {
            ApiCall(0, 0, error.message ?: "网络错误")
        } finally {
            connection?.disconnect()
        }
    }
}
