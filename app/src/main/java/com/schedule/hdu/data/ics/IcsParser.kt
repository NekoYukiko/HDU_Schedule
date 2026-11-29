package com.schedule.hdu.data.ics

import com.schedule.hdu.model.Course
import com.schedule.hdu.model.CourseWithSessions
import com.schedule.hdu.model.Period
import com.schedule.hdu.model.RepeatType
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.model.Session
import com.schedule.hdu.model.Term
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

data class IcsImportDraft(
    val course: Course,
    val sessions: List<Session>,
    val issues: List<String>,
    val sourceTime: String
)

data class IcsParseResult(
    val drafts: List<IcsImportDraft>,
    val globalIssues: List<String>,
    val totalEvents: Int,
    val skippedEvents: Int
)

/**
 * 只解析企划书要求的第一版子集：
 * VEVENT / DTSTART / DTEND / SUMMARY / LOCATION / DESCRIPTION / UID /
 * FREQ=WEEKLY / INTERVAL / COUNT / UNTIL / EXDATE。
 *
 * 遇到 BYSETPOS、多个 BYDAY、非 WEEKLY、RDATE、全天事件、跨天事件、
 * RECURRENCE-ID 等情况会明确提示；能降级的降级，不能降级的跳过。
 * 不声称兼容所有 .ics 文件。
 */
object IcsParser {

    private const val MAX_EVENTS = 2000
    private const val MAX_TEXT_LENGTH = 5 * 1024 * 1024
    private const val DEFAULT_DURATION_MINUTES = 60L

    private data class Prop(
        val name: String,
        val params: Map<String, String>,
        val value: String
    )

    private data class ParsedDate(
        val dateTime: ZonedDateTime?,
        val isDateOnly: Boolean,
        val usedDefaultZone: Boolean
    )

    private val dateTimePattern = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val datePattern = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun parse(
        text: String,
        term: Term,
        periods: List<Period>,
        defaultZone: ZoneId = ZoneId.systemDefault()
    ): IcsParseResult {
        val globalIssues = mutableListOf<String>()
        if (text.length > MAX_TEXT_LENGTH) {
            return IcsParseResult(
                drafts = emptyList(),
                globalIssues = listOf("文件过大（超过 5MB），已拒绝导入"),
                totalEvents = 0,
                skippedEvents = 0
            )
        }

        val blocks = readEventBlocks(text, globalIssues)
        val drafts = LinkedHashMap<String, IcsImportDraft>()
        var skipped = 0

        blocks.take(MAX_EVENTS).forEachIndexed { index, block ->
            val draft = runCatching {
                parseEvent(block, term, periods, defaultZone, globalIssues)
            }.getOrElse { error ->
                globalIssues.add("第 ${index + 1} 个事件解析失败：${error.message ?: "格式错误"}")
                null
            }
            if (draft == null) {
                skipped++
            } else {
                val uid = draft.course.icsUid.orEmpty()
                if (drafts.containsKey(uid)) {
                    globalIssues.add("文件内出现重复 UID：$uid，后一个事件覆盖前一个")
                }
                drafts[uid] = draft
            }
        }
        if (blocks.size > MAX_EVENTS) {
            globalIssues.add("事件数量超过 $MAX_EVENTS，超出部分未处理")
        }

        if (blocks.isEmpty()) {
            globalIssues.add("没有找到 VEVENT 事件")
        }

        return IcsParseResult(
            drafts = drafts.values.toList(),
            globalIssues = globalIssues,
            totalEvents = blocks.size,
            skippedEvents = skipped
        )
    }

    private fun readEventBlocks(text: String, issues: MutableList<String>): List<List<Prop>> {
        val lines = unfold(text)
        val blocks = mutableListOf<List<Prop>>()
        var index = 0
        while (index < lines.size) {
            if (!lines[index].trim().equals("BEGIN:VEVENT", ignoreCase = true)) {
                index++
                continue
            }
            index++
            val props = mutableListOf<Prop>()
            var closed = false
            while (index < lines.size) {
                val line = lines[index]
                if (line.trim().equals("END:VEVENT", ignoreCase = true)) {
                    closed = true
                    break
                }
                parseProperty(line)?.let { props.add(it) }
                index++
            }
            if (!closed) {
                issues.add("有一个 VEVENT 缺少 END:VEVENT，已忽略该事件")
            } else if (props.isNotEmpty()) {
                blocks.add(props)
            }
            index++
        }
        return blocks
    }

    private fun unfold(text: String): List<String> {
        val raw = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val result = mutableListOf<String>()
        raw.forEach { line ->
            if ((line.startsWith(" ") || line.startsWith("\t")) && result.isNotEmpty()) {
                result[result.lastIndex] = result.last() + line.substring(1)
            } else {
                result.add(line)
            }
        }
        return result
    }

    private fun parseProperty(line: String): Prop? {
        val colon = line.indexOf(':')
        if (colon <= 0) return null
        val head = line.substring(0, colon)
        val value = line.substring(colon + 1)
        val parts = head.split(';')
        val name = parts.firstOrNull()?.trim()?.uppercase() ?: return null
        if (name.isEmpty()) return null
        val params = buildMap {
            parts.drop(1).forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val key = part.substring(0, eq).trim().uppercase()
                    val rawValue = part.substring(eq + 1).trim().trim('"')
                    put(key, rawValue)
                }
            }
        }
        return Prop(name, params, value)
    }

    private fun parseEvent(
        props: List<Prop>,
        term: Term,
        periods: List<Period>,
        defaultZone: ZoneId,
        globalIssues: MutableList<String>
    ): IcsImportDraft? {
        val first = { name: String -> props.firstOrNull { it.name == name } }
        val all = { name: String -> props.filter { it.name == name } }

        val uidRaw = first("UID")?.value?.trim().orEmpty()
        val summary = unescape(first("SUMMARY")?.value?.trim().orEmpty()).ifBlank { "未命名课程" }
        val location = unescape(first("LOCATION")?.value?.trim().orEmpty())
        val description = unescape(first("DESCRIPTION")?.value?.trim().orEmpty())
        val issues = mutableListOf<String>()

        if (first("STATUS")?.value?.trim()?.equals("CANCELLED", ignoreCase = true) == true) {
            globalIssues.add("《$summary》状态为 CANCELLED，已跳过")
            return null
        }
        if (first("RECURRENCE-ID") != null) {
            globalIssues.add("《$summary》使用 RECURRENCE-ID 重复例外，第一版暂不支持，已跳过该事件")
            return null
        }
        if (first("RDATE") != null) {
            issues.add("RDATE 暂不支持，已忽略；若日期缺失请检查预览")
        }

        val startProp = first("DTSTART")
        if (startProp == null) {
            globalIssues.add("《$summary》缺少 DTSTART，已跳过")
            return null
        }
        val startParsed = parseDate(startProp, defaultZone, issues)
        if (startParsed == null) {
            globalIssues.add("《$summary》DTSTART 无法解析，已跳过")
            return null
        }
        if (startParsed.isDateOnly) {
            globalIssues.add("《$summary》是全天事件，第一版暂不支持，已跳过")
            return null
        }
        if (startParsed.dateTime == null) {
            globalIssues.add("《$summary》DTSTART 无法解析，已跳过")
            return null
        }
        val start = startParsed.dateTime
        val startZone = when {
            startProp.value.trim().endsWith("Z") -> ZoneOffset.UTC
            !startProp.params["TZID"].isNullOrBlank() -> {
                runCatching {
                    ZoneId.of(startProp.params["TZID"]!!.trim('"'))
                }.getOrDefault(defaultZone)
            }
            else -> defaultZone
        }
        if (startParsed.usedDefaultZone && startProp.params["TZID"].isNullOrBlank() && !startProp.value.endsWith("Z")) {
            issues.add("未指定时区，已按设备时区 ${defaultZone.id} 解释")
        }

        val endProp = first("DTEND")
        val end = when {
            endProp != null -> {
                val parsed = parseDate(endProp, defaultZone, issues, fallbackZone = startZone)
                if (parsed?.dateTime == null || parsed.isDateOnly) {
                    issues.add("DTEND 无法解析，按开始时间 + 1 小时处理")
                    start.plusHours(1)
                } else {
                    parsed.dateTime
                }
            }
            first("DURATION") != null -> {
                val minutes = parseDurationMinutes(first("DURATION")!!.value)
                if (minutes == null) {
                    issues.add("DURATION 无法解析，按开始时间 + 1 小时处理")
                    start.plusHours(1)
                } else {
                    start.plusMinutes(minutes)
                }
            }
            else -> {
                issues.add("缺少 DTEND/DURATION，按开始时间 + 1 小时处理")
                start.plusHours(1)
            }
        }.withZoneSameInstant(defaultZone)

        if (!end.isAfter(start)) {
            issues.add("结束时间不晚于开始时间，按开始时间 + 1 小时处理")
        }
        val safeEnd = if (end.isAfter(start)) end else start.plusHours(1)

        if (start.toLocalDate() != safeEnd.toLocalDate()) {
            globalIssues.add("《$summary》跨天事件第一版暂不支持，已跳过（${start.toLocalDate()} → ${safeEnd.toLocalDate()}）")
            return null
        }

        val startPeriod = mapStartPeriod(start.toLocalTime(), periods)
        val endPeriod = mapEndPeriod(safeEnd.toLocalTime(), periods)
        if (!startPeriod.exact) {
            issues.add(
                "开始时间 ${formatTime(start.toLocalTime())} 未对齐节次，映射为第 ${startPeriod.index} 节"
            )
        }
        if (!endPeriod.exact) {
            issues.add(
                "结束时间 ${formatTime(safeEnd.toLocalTime())} 未对齐节次，映射为第 ${endPeriod.index} 节"
            )
        }
        val finalEndPeriod = endPeriod.index.coerceAtLeast(startPeriod.index)

        val startDate = start.toLocalDate()
        val rruleProp = first("RRULE")
        var weekly = rruleProp != null
        var weeks = mutableSetOf<Int>()

        if (rruleProp == null) {
            if (!term.isInTerm(startDate)) {
                globalIssues.add("《$summary》日期 $startDate 不在本学期范围内，已跳过")
                return null
            }
            weeks.add(term.weekOf(startDate))
        } else {
            val rule = parseRrule(rruleProp.value)
            val unsupported = unsupportedRuleReason(rule)
            val byDay = rule["BYDAY"]?.trim()?.uppercase()
            val byDayMismatch = !byDay.isNullOrBlank() &&
                byDayCode(byDay) != start.dayOfWeek.value
            if (unsupported != null || byDayMismatch) {
                val reason = unsupported ?: "BYDAY 与开始日期不是同一天"
                issues.add("重复规则暂不支持（$reason），已降级为只导入首次课程")
                weekly = false
                if (!term.isInTerm(startDate)) {
                    globalIssues.add("《$summary》首次日期 $startDate 不在本学期范围内，已跳过")
                    return null
                }
                weeks.add(term.weekOf(startDate))
            } else {
                val interval = rule["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val count = rule["COUNT"]?.toIntOrNull()?.coerceAtLeast(1)
                val until = rule["UNTIL"]?.let { parseUntil(it, defaultZone, issues) }
                val termEndDate = term.mondayOfWeek(term.totalWeeks).plusDays(6)
                val limitDate = until?.toLocalDate()?.let { minOf(it, termEndDate) } ?: termEndDate

                var currentDate = startDate
                var generated = 0
                var outside = 0
                while (generated < 500 && currentDate <= limitDate) {
                    if (count != null && generated >= count) break
                    if (term.isInTerm(currentDate)) {
                        weeks.add(term.weekOf(currentDate))
                    } else {
                        outside++
                    }
                    generated++
                    currentDate = currentDate.plusWeeks(interval.toLong())
                }
                if (outside > 0) {
                    issues.add("有 $outside 次重复落在学期范围外，已跳过")
                }
                if (weeks.isEmpty()) {
                    globalIssues.add("《$summary》的所有重复日期都不在本学期范围内，已跳过")
                    return null
                }
            }
        }

        // EXDATE：按本地日期扣除
        all("EXDATE").forEach { exdate ->
            val dates = parseDateList(
                value = exdate.value,
                params = exdate.params,
                zone = defaultZone,
                issues = issues,
                fallbackZone = startZone
            )
            dates.forEach { date ->
                if (term.isInTerm(date)) {
                    weeks.remove(term.weekOf(date))
                }
            }
        }
        if (weeks.isEmpty()) {
            globalIssues.add("《$summary》在扣除 EXDATE 后没有可导入日期，已跳过")
            return null
        }

        val uid = if (uidRaw.isNotBlank()) {
            uidRaw
        } else {
            issues.add("缺少 UID，已按内容生成稳定标识；后续同内容文件可更新")
            "generated:" + sha256("$summary|${start.toLocalDate()}|$location").take(24)
        }

        val teacher = Regex("(?:教师|老师)\\s*[:：]\\s*([^\\n;；]+)")
            .find(description)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            .orEmpty()

        val course = Course(
            id = 0,
            termId = term.id,
            name = summary,
            teacher = teacher,
            location = location,
            color = SampleTimetable.colorFor(summary),
            isSample = false,
            icsUid = uid,
            note = IcsTextSanitizer.stripCreatorFooter(description)
        )

        val session = Session(
            id = 0,
            courseId = 0,
            repeatType = if (weekly) RepeatType.WEEKLY else RepeatType.SINGLE,
            date = if (weekly) null else startDate,
            dayOfWeek = startDate.dayOfWeek.value,
            startPeriod = startPeriod.index,
            endPeriod = finalEndPeriod,
            weeks = weeks.toSet(),
            startTime = start.toLocalTime(),
            endTime = safeEnd.toLocalTime()
        )

        val sourceTime = "${start.monthValue}月${start.dayOfMonth}日 " +
            "${formatTime(start.toLocalTime())}—${formatTime(safeEnd.toLocalTime())}"

        return IcsImportDraft(
            course = course,
            sessions = listOf(session),
            issues = issues,
            sourceTime = sourceTime
        )
    }

    private fun parseRrule(value: String): Map<String, String> =
        value.split(';').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq).trim().uppercase() to part.substring(eq + 1).trim()
        }.toMap()

    private fun unsupportedRuleReason(rule: Map<String, String>): String? {
        if (rule["FREQ"]?.uppercase() != "WEEKLY") {
            return "FREQ=${rule["FREQ"] ?: "未知"}，第一版只支持 FREQ=WEEKLY"
        }
        val unsupportedKeys = listOf(
            "BYSETPOS", "BYMONTH", "BYMONTHDAY", "BYYEARDAY",
            "BYWEEKNO", "BYHOUR", "BYMINUTE", "BYSECOND", "EXRULE"
        )
        unsupportedKeys.firstOrNull { rule.containsKey(it) }?.let {
            return "包含 $it"
        }
        val byDay = rule["BYDAY"]
        if (!byDay.isNullOrBlank() && byDay.contains(',')) {
            return "包含多个 BYDAY"
        }
        return null
    }

    private fun parseUntil(value: String, zone: ZoneId, issues: MutableList<String>): ZonedDateTime? {
        val text = value.trim()
        return runCatching {
            when {
                Regex("^\\d{8}T\\d{6}Z$").matches(text) -> {
                    val local = LocalDateTime.parse(text.dropLast(1), dateTimePattern)
                    local.atZone(ZoneOffset.UTC).withZoneSameInstant(zone)
                }
                Regex("^\\d{8}T\\d{6}$").matches(text) -> {
                    LocalDateTime.parse(text, dateTimePattern).atZone(zone)
                }
                Regex("^\\d{8}$").matches(text) -> {
                    LocalDate.parse(text, datePattern).atStartOfDay(zone)
                }
                else -> null
            }
        }.getOrNull().also {
            if (it == null) issues.add("UNTIL 无法解析：$value")
        }
    }

    private fun parseDateList(
        value: String,
        params: Map<String, String>,
        zone: ZoneId,
        issues: MutableList<String>,
        fallbackZone: ZoneId? = null
    ): List<LocalDate> =
        value.split(',').mapNotNull { item ->
            val text = item.trim()
            val parsed = parseDate(
                Prop("EXDATE", params, text),
                zone,
                issues,
                fallbackZone = fallbackZone
            )
            if (parsed == null) {
                null
            } else if (parsed.isDateOnly) {
                runCatching { LocalDate.parse(text.take(8), datePattern) }.getOrNull()
            } else {
                parsed.dateTime?.toLocalDate()
            }
        }

    private fun byDayCode(value: String): Int? = when (value.takeLast(2)) {
        "MO" -> 1
        "TU" -> 2
        "WE" -> 3
        "TH" -> 4
        "FR" -> 5
        "SA" -> 6
        "SU" -> 7
        else -> null
    }

    private fun parseDate(
        prop: Prop,
        defaultZone: ZoneId,
        issues: MutableList<String>,
        fallbackZone: ZoneId? = null
    ): ParsedDate? {
        val value = prop.value.trim()
        val tzid = prop.params["TZID"]?.trim('"')
        val explicitZone = if (tzid.isNullOrBlank()) {
            fallbackZone ?: defaultZone
        } else {
            runCatching { ZoneId.of(tzid) }.getOrElse {
                issues.add("时区 $tzid 无法识别，按设备时区 ${defaultZone.id} 解释")
                defaultZone
            }
        }
        val usedDefault = tzid.isNullOrBlank() && fallbackZone == null

        if (prop.params["VALUE"]?.equals("DATE", ignoreCase = true) == true ||
            Regex("^\\d{8}$").matches(value)
        ) {
            return ParsedDate(null, isDateOnly = true, usedDefaultZone = usedDefault)
        }

        val zone = if (value.endsWith("Z")) ZoneOffset.UTC else explicitZone
        val core = if (value.endsWith("Z")) value.dropLast(1) else value
        if (!Regex("^\\d{8}T\\d{6}$").matches(core)) {
            return null
        }
        val local = runCatching { LocalDateTime.parse(core, dateTimePattern) }.getOrNull() ?: return null
        val zoned = local.atZone(zone).withZoneSameInstant(defaultZone)
        return ParsedDate(zoned, isDateOnly = false, usedDefaultZone = usedDefault)
    }

    private fun parseDurationMinutes(value: String): Long? {
        val match = Regex("^P(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?)?$")
            .find(value.trim().uppercase())
            ?: return null
        val days = match.groupValues[1].toLongOrNull() ?: 0
        val hours = match.groupValues[2].toLongOrNull() ?: 0
        val minutes = match.groupValues[3].toLongOrNull() ?: 0
        val total = days * 24 * 60 + hours * 60 + minutes
        return total.takeIf { it > 0 }
    }

    private data class MappedPeriod(
        val index: Int,
        val exact: Boolean
    )

    private fun mapStartPeriod(time: LocalTime, periods: List<Period>): MappedPeriod {
        if (periods.isEmpty()) return MappedPeriod(1, false)
        val exact = periods.firstOrNull {
            abs(Duration.between(it.start, time).toMinutes()) <= 1
        }
        if (exact != null) return MappedPeriod(exact.index, true)
        val containing = periods.firstOrNull {
            !time.isBefore(it.start) && time.isBefore(it.end)
        }
        if (containing != null) return MappedPeriod(containing.index, false)
        val nearest = periods.minByOrNull {
            abs(Duration.between(it.start, time).toMinutes())
        } ?: periods.first()
        return MappedPeriod(nearest.index, false)
    }

    private fun mapEndPeriod(time: LocalTime, periods: List<Period>): MappedPeriod {
        if (periods.isEmpty()) return MappedPeriod(1, false)
        val adjusted = if (time == LocalTime.MIDNIGHT) time else time.minusNanos(1)
        val exact = periods.firstOrNull {
            abs(Duration.between(it.end, time).toMinutes()) <= 1
        }
        if (exact != null) return MappedPeriod(exact.index, true)
        val containing = periods.firstOrNull {
            !adjusted.isBefore(it.start) && !adjusted.isAfter(it.end)
        }
        if (containing != null) return MappedPeriod(containing.index, false)
        val nearest = periods.minByOrNull {
            abs(Duration.between(it.end, time).toMinutes())
        } ?: periods.last()
        return MappedPeriod(nearest.index, false)
    }

    private fun formatTime(time: LocalTime): String =
        time.format(DateTimeFormatter.ofPattern("HH:mm"))

    private fun unescape(value: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    'n', 'N' -> { sb.append('\n'); i += 2 }
                    ',', ';', '\\' -> { sb.append(next); i += 2 }
                    else -> { sb.append(c); i++ }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
