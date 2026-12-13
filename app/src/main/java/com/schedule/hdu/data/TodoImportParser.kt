package com.schedule.hdu.data

import com.schedule.hdu.model.TodoDraft
import com.schedule.hdu.model.TodoImportance
import java.time.LocalDate
import java.time.LocalTime

/**
 * 待办文本/截图 OCR 的解析规则。
 *
 * 支持从一条聊天消息里拆多个事项：
 * - 按句号/分号分段，每段至少有一个时间才作为待办；
 * - 支持 15:15、15:15-15:55、1点半、上午9点、下午1点半；
 * - 支持 今天/明天/后天/大后天、9月18日、2026-09-18；
 * - 一条消息里的日期会作为后续没有日期的事件的默认日期；
 * - 普通无时间的文本仍按一行一条处理，默认今天 23:59。
 */
object TodoImportParser {
    private val isoDate = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")
    private val cnDate = Regex("""(\d{1,2})月(\d{1,2})[日号]""")
    private val shortDate = Regex("""(?<![\d年])(\d{1,2})[.．](\d{1,2})(?![\d日])""")
    private val relativeDate = Regex("""大后天|后天|明天|今天""")
    private val nextWeek = Regex("""下(?:个)?周([一二三四五六日天])""")
    private val thisWeek = Regex("""(?:本|这)周([一二三四五六日天])""")
    private val colonRange = Regex("""\d{1,2}[:：]\d{2}\s*[-~—至到]\s*\d{1,2}[:：]\d{2}""")
    private val colonTime = Regex("""(\d{1,2})[:：](\d{2})""")
    private val chineseTime = Regex(
        """(?:(上午|中午|下午|傍晚|晚上|凌晨)\s*)?(\d{1,2}|[零〇一二两三四五六七八九十]{1,3})\s*[点時时](?:\s*(半|\d{1,2})\s*分?)?"""
    )
    private val periodNear = Regex("""(上午|中午|下午|傍晚|晚上|凌晨)[^，。；]{0,8}$""")
    private val priorityWords = Regex(
        """紧急|重要|优先|尽快|马上|可选|低优先|urgent|important|asap|low""",
        RegexOption.IGNORE_CASE
    )

    private data class MutableTodo(
        var title: String,
        var date: LocalDate,
        var time: LocalTime,
        var importance: TodoImportance
    )

    fun parse(raw: String, today: LocalDate = LocalDate.now()): List<TodoDraft> {
        return raw.lines()
            .map { it.trim().trimStart('•', '-', '*', '·', '□', '☐').trim() }
            .filter { it.isNotBlank() }
            .flatMap { parseLine(it, today, skipUntimed = false) }
            .distinctBy { "${it.title}|${it.date}|${it.time}" }
    }

    /**
     * 截图 OCR 专用：OCR 会把一句完整的话折成多行，先按空行分块，再把块内换行拼回空格。
     * 截图里没有时间的纯说明文字不单独生成待办。
     */
    fun parseScreenshot(raw: String, today: LocalDate = LocalDate.now()): List<TodoDraft> {
        return screenshotBlocks(raw)
            .map { block ->
                block.lines()
                    .joinToString("") { it.trim() }
                    .replace(Regex("""\s+"""), " ")
                    .trim()
            }
            .filter { it.isNotBlank() }
            .flatMap { parseLine(it, today, skipUntimed = true) }
            .distinctBy { "${it.title}|${it.date}|${it.time}" }
    }

    private fun screenshotBlocks(raw: String): List<String> {
        val blocks = mutableListOf<String>()
        val current = StringBuilder()

        fun flush() {
            if (current.isNotBlank()) blocks.add(current.toString())
            current.clear()
        }

        raw.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isBlank()) {
                flush()
                return@forEach
            }
            if (line.startsWith("@全体成员") || line.startsWith("@所有人") ||
                line.startsWith("各位同学") || line.startsWith("同学们")
            ) {
                flush()
            }
            if (current.isNotEmpty()) current.append('\n')
            current.append(line)
        }
        flush()
        return blocks
    }

    private fun parseLine(rawLine: String, today: LocalDate, skipUntimed: Boolean): List<TodoDraft> {
        val line = rawLine.trim().trimStart('•', '-', '*', '·', '□', '☐').trim()
        if (line.isBlank()) return emptyList()

        val drafts = mutableListOf<MutableTodo>()
        val lineDate = parseDate(line, today)
        val clauses = line
            .split(Regex("""[。；;]+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val timedClauses = clauses.filter { parseTime(it) != null }

        if (timedClauses.isEmpty()) {
            if (skipUntimed) return emptyList()
            val title = cleanTitle(line)
            if (title.isNotBlank() && title.any { it.isLetterOrDigit() }) {
                drafts.add(
                    MutableTodo(
                        title = title,
                        date = lineDate ?: today,
                        time = LocalTime.of(23, 59),
                        importance = importanceOf(line)
                    )
                )
            }
        } else {
            timedClauses.forEach { clause ->
                val time = parseTime(clause) ?: return@forEach
                val title = cleanTitle(clause)
                if (title.isBlank()) return@forEach
                drafts.add(
                    MutableTodo(
                        title = title,
                        date = parseDate(clause, today) ?: lineDate ?: today,
                        time = time,
                        importance = importanceOf(clause)
                    )
                )
            }
        }
        return drafts.map { TodoDraft(it.title, it.date, it.time, it.importance) }
    }

    private fun parseDate(text: String, today: LocalDate): LocalDate? {
        isoDate.find(text)?.let { match ->
            return runCatching {
                LocalDate.of(
                    match.groupValues[1].toInt(),
                    match.groupValues[2].toInt(),
                    match.groupValues[3].toInt()
                )
            }.getOrNull()
        }
        cnDate.find(text)?.let { match ->
            return runCatching {
                LocalDate.of(
                    today.year,
                    match.groupValues[1].toInt(),
                    match.groupValues[2].toInt()
                )
            }.getOrNull()
        }
        shortDate.find(text)?.let { match ->
            return runCatching {
                LocalDate.of(
                    today.year,
                    match.groupValues[1].toInt(),
                    match.groupValues[2].toInt()
                )
            }.getOrNull()
        }
        nextWeek.find(text)?.let { match ->
            return runCatching {
                val monday = today.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY))
                monday.plusDays(weekdayIndex(match.groupValues[1]).toLong())
            }.getOrNull()
        }
        thisWeek.find(text)?.let { match ->
            return runCatching {
                val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                monday.plusDays(weekdayIndex(match.groupValues[1]).toLong())
            }.getOrNull()
        }
        relativeDate.find(text)?.let { match ->
            return when (match.value) {
                "明天" -> today.plusDays(1)
                "后天" -> today.plusDays(2)
                "大后天" -> today.plusDays(3)
                else -> today
            }
        }
        return null
    }

    private fun weekdayIndex(raw: String): Int = when (raw) {
        "一" -> 0
        "二" -> 1
        "三" -> 2
        "四" -> 3
        "五" -> 4
        "六" -> 5
        else -> 6
    }

    private fun parseTime(text: String): LocalTime? {
        colonTime.find(text)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return null
            return LocalTime.of(hour, minute)
        }

        chineseTime.find(text)?.let { match ->
            val hour = parseNumber(match.groupValues[2]) ?: return null
            val suffix = match.groupValues[3]
            val minute = when {
                suffix == "半" -> 30
                suffix.isBlank() -> 0
                else -> parseNumber(suffix) ?: 0
            }
            if (hour !in 0..23 || minute !in 0..59) return null

            val period = match.groupValues[1].ifBlank {
                periodNear.find(text.substring(0, match.range.first))?.groupValues?.get(1) ?: ""
            }
            var adjustedHour = hour
            when (period) {
                "下午", "傍晚", "晚上" -> if (adjustedHour < 12) adjustedHour += 12
                "中午" -> if (adjustedHour < 11) adjustedHour += 12
                "凌晨" -> if (adjustedHour == 12) adjustedHour = 0
            }
            if (adjustedHour !in 0..23) return null
            return LocalTime.of(adjustedHour, minute)
        }
        return null
    }

    private fun parseNumber(raw: String): Int? {
        raw.toIntOrNull()?.let { return it }
        if (raw.isBlank()) return null
        var result = 0
        var current = 0
        for (ch in raw) {
            when (ch) {
                '十' -> {
                    if (current == 0) current = 1
                    result += current * 10
                    current = 0
                }
                '零', '〇' -> current = 0
                '一' -> current = 1
                '二', '两' -> current = 2
                '三' -> current = 3
                '四' -> current = 4
                '五' -> current = 5
                '六' -> current = 6
                '七' -> current = 7
                '八' -> current = 8
                '九' -> current = 9
                else -> return null
            }
        }
        return result + current
    }

    private fun cleanTitle(clause: String): String {
        var text = clause
        text = text.replace(colonRange, "")
        text = text.replace(colonTime, "")
        text = text.replace(chineseTime, "")
        text = text.replace(isoDate, "")
        text = text.replace(cnDate, "")
        text = text.replace(shortDate, "")
        text = text.replace(relativeDate, "")
        text = text.replace(nextWeek, "")
        text = text.replace(thisWeek, "")
        text = text.replace(Regex("""[（(]\s*\d{1,4}\s*[）)]"""), "")
        text = text.replace(Regex("""将于"""), "")
        text = text.replace(Regex("""[（(]\s*[）)]"""), "")
        text = text.replace(Regex("""(上午|中午|下午|傍晚|晚上|凌晨)"""), "")
        text = text.replace(priorityWords, "")
        text = text.replace("@全体成员", "").replace("@所有人", "")
        text = text.replace(Regex("""@[\w\u4e00-\u9fa5]{1,12}\s"""), "")
        text = text.replace(Regex("""(?:各位同学|同学们|大家|请注意|通知)[，,：:\s]*"""), "")
        text = text.replace(
            Regex("""(?:到|在|于)[^，。；;]{0,25}?(?:进行|开|举办|召开|举行)"""),
            ""
        )
        text = text.replace(Regex("""(?:在|于)[^，。；;]{0,18}?的"""), "")
        text = text.replace(Regex("""^[，,。；;：:\s]*(?:需要|需|请|要|将|于|在|到)+"""), "")
        text = text.replace(Regex("""^[，,。；;：:\s]+"""), "")
        text = text.substringBefore("，")
            .substringBefore(",")
            .substringBefore("。")
            .substringBefore("；")
        text = text.replace(Regex("""(?:进行|举行|举办|召开|开)$"""), "")
        text = text.replace(Regex("""^[，,。；;：:\s]+|[\s：:，,。；;\-—]+$"""), "")
        text = text.replace(Regex("""\s+"""), " ").trim()
        return text.take(80)
    }

    private fun importanceOf(line: String): TodoImportance {
        val lower = line.lowercase()
        return when {
            (lower.contains("紧急") || lower.contains("urgent") || lower.contains("asap")) &&
                (lower.contains("重要") || lower.contains("important")) -> TodoImportance.RED
            lower.contains("紧急") || lower.contains("urgent") || lower.contains("尽快") ||
                lower.contains("马上") || lower.contains("asap") -> TodoImportance.RED
            lower.contains("重要") || lower.contains("优先") || lower.contains("important") ->
                TodoImportance.YELLOW
            lower.contains("可选") || lower.contains("低优先") || lower.contains("low") ->
                TodoImportance.PURPLE
            else -> TodoImportance.GREEN
        }
    }
}
