package com.schedule.hdu.data.xuexitong

import com.schedule.hdu.model.HomeworkKind
import com.schedule.hdu.model.HomeworkTask
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 解析学习通 `gas/taskmsg` 的任务列表。
 *
 * 真实字段名以 P3 实测为准；这里把「字段名 → 含义」集中在一处，
 * 接口变了只改这个文件，不动同步和界面。
 */
object HomeworkParser {

    data class Outcome(
        val tasks: List<HomeworkTask>,
        val rawCount: Int,
        val skippedNoDeadline: Int = 0,
        val resultCode: Int = -1,
        val message: String = ""
    )

    private val DEADLINE_PATTERNS = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
    )

    /**
     * @param json 接口原始响应体
     */
    fun parseTaskFeed(json: String, now: LocalDateTime = LocalDateTime.now()): Outcome {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return Outcome(emptyList(), 0, message = "返回内容不是 JSON")
        val code = root.optInt("result", root.optInt("code", -1))
        if (code != 1 && code != 200) {
            return Outcome(
                emptyList(),
                0,
                resultCode = code,
                message = root.optString("msg").ifBlank { root.optString("errorMsg") }
            )
        }
        val array: JSONArray = root.optJSONArray("data") ?: root.optJSONArray("rows") ?: JSONArray()
        val tasks = mutableListOf<HomeworkTask>()
        var skipped = 0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val task = parseItem(item)
            if (task == null) {
                skipped++
                continue
            }
            tasks.add(task)
        }
        return Outcome(tasks, array.length(), skipped, code, "")
    }

    private fun parseItem(item: JSONObject): HomeworkTask? {
        val deadline = parseDeadline(item.optString("taskendtime"))
            ?: return null
        val title = item.optString("title").trim().ifBlank { "未命名任务" }
        val course = item.optString("coursename").trim()
        val courseId = item.optString("courseid").trim().ifBlank { "0" }
        val taskId = item.optString("id").trim().ifBlank {
            item.optString("taskrefid").trim()
        }
        if (taskId.isBlank()) return null
        return HomeworkTask(
            externalId = "cx:$courseId:$taskId",
            courseName = course,
            title = title,
            deadline = deadline,
            submitted = isSubmitted(item),
            kind = kindOf(item.optString("type")),
            detailUrl = item.optString("dotaskurl").trim()
        )
    }

    /**
     * 学习通 `status` 的取值在不同接口里不统一（0/1/2、true/false、字符串"已完成"）。
     * 这里做兼容：认到已完成为提交，其余都当未提交（宁可多提醒，也不漏一条截止）。
     * P3 实测后再收紧。
     */
    private fun isSubmitted(item: JSONObject): Boolean {
        if (item.optBoolean("finish", false)) return true
        val raw = item.opt("status")
        val text = when (raw) {
            null, JSONObject.NULL -> ""
            is Boolean -> if (raw) "true" else ""
            else -> raw.toString().trim()
        }.lowercase()
        return text == "2" || text == "true" || text.contains("已完成") ||
            text.contains("已提交") || text.contains("finished")
    }

    fun kindOf(type: String): HomeworkKind = when (type.trim().lowercase()) {
        "exam", "2" -> HomeworkKind.EXAM
        "work", "0", "1" -> HomeworkKind.WORK
        "course", "video", "courseware", "" -> HomeworkKind.COURSEWARE
        else -> HomeworkKind.WORK
    }

    /** 截止时间可能是毫秒时间戳，也可能是 "yyyy-MM-dd HH:mm:ss"。 */
    fun parseDeadline(raw: String): LocalDateTime? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        text.toLongOrNull()?.let { millis ->
            if (millis <= 0L) return null
            val fixed = if (millis < 100_000_000_000L) millis * 1000 else millis
            return runCatching {
                LocalDateTime.ofInstant(Instant.ofEpochMilli(fixed), ZoneId.systemDefault())
            }.getOrNull()
        }
        DEADLINE_PATTERNS.forEach { formatter ->
            runCatching { return LocalDateTime.parse(text, formatter) }
        }
        return null
    }
}
