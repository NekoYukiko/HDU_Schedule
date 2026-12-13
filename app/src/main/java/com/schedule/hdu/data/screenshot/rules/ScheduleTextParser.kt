package com.schedule.hdu.data.screenshot.rules

import com.schedule.hdu.data.screenshot.ocr.OcrDocument
import com.schedule.hdu.data.screenshot.ocr.OcrLine
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class FieldStatus { HIGH_CONFIDENCE, NEEDS_CONFIRMATION, AMBIGUOUS }

enum class RepeatKind { NONE, WEEKLY, ODD_WEEKS, EVEN_WEEKS }

/**
 * 每个字段都保留候选值、原文片段、状态和原因。
 * 没有识别到值时 value 为 null，状态一定是 NEEDS_CONFIRMATION。
 */
data class FieldResult<T>(
    val value: T?,
    val rawText: String,
    val status: FieldStatus,
    val reason: String,
    val alternatives: List<T> = emptyList()
)

data class ParsedEventOption(
    val date: LocalDate?,
    val start: LocalTime?,
    val end: LocalTime?,
    val location: String?,
    val label: String
)

data class ParsedSchedule(
    val title: FieldResult<String>,
    val date: FieldResult<LocalDate>,
    val start: FieldResult<LocalTime>,
    val end: FieldResult<LocalTime>,
    val location: FieldResult<String>,
    val repeat: FieldResult<RepeatKind>,
    val rawText: String,
    val referenceDate: LocalDate,
    val zoneId: String,
    val warnings: List<String> = emptyList(),
    val deadlineSnippets: List<String> = emptyList(),
    val options: List<ParsedEventOption> = emptyList()
)

/**
 * 纯 Kotlin 规则解析，不依赖 Android/ML Kit，便于单独维护和测试。
 * 解析只给候选；最终日期/时间必须由用户确认。
 */
class ScheduleTextParser {
    private val deadlineLabel = Regex(
        "报名时间|报名开始|报名截止|报名截至|提交截止|截止日期|截止时间|截止"
    )
    private val titleNoise = Regex(
        "主办单位|承办单位|协办单位|报名限制|报名时间|报名人数|报名活动|活动详情|热门活动|美育|积分|活动类型|1\\.5小时|erke\\.hdu|即技|校历|^X$|^TIME$|^影视|^三$|^口$|^上午$|^May$"
    )
    private val urlPattern = Regex(
        """(?i)\b(?:https?://|www\.)\S+|\b[a-z0-9-]+\.(?:com|cn|net|org|edu|top|xyz|io)(?:/\S*)?"""
    )
    private val datePattern = Regex(
        """(?<full>(?:\d{4}年)?\d{1,2}月\d{1,2}日)|(?<iso>\d{4}-\d{1,2}-\d{1,2})|(?<short>\d{1,2}[.．]\d{1,2})|(?<rel>今天|明天|后天)|(?<week>(?:本|这|下)?周)(?<wd>[一二三四五六日天])"""
    )
    private val timePattern = Regex(
        """(?<prefix>凌晨|早上|上午|中午|下午|傍晚|晚上|夜里)?\s*(?<hour>\d{1,2}|[零〇一二两三四五六七八九十]{1,3})\s*(?:(?<colon>[:：])(?<minute>\d{2})|点\s*(?:(?<minute2>\d{1,2})\s*分?|(?<half>半))?)"""
    )
    private val rangeSeparator = Regex("""^\s*[-—–~～至到‐‑‒−]\s*$""")
    private val activityTimeLabel = Regex("活动时间|讲座时间|开始时间|集合时间|活动日期|时间")
    private val activityDateLabel = Regex("活动时间|讲座时间|开始时间|集合时间|活动日期|日期")
    private val durationLine = Regex("^\\s*\\d+(?:\\.\\d+)?\\s*小时\\s*$")
    private val titleLabel = Regex("(?:活动名称|活动主题|讲座主题|主题|名称|题目)\\s*[:：]\\s*(.*)")
    private val locationLabel = Regex("(?:活动地点|讲座地点|地点|地址|集合地点|集合点)\\s*[:：]?\\s*([^；;。\\n]*)")

    fun parse(
        document: OcrDocument,
        referenceDate: LocalDate,
        zoneId: ZoneId
    ): ParsedSchedule {
        val normalizedLines = document.lines
            .map { it.copy(text = normalizeText(it.text.trim())) }
            .filter { it.text.isNotBlank() }
        val ignoredUrlLines = normalizedLines.filter { urlPattern.containsMatchIn(it.text) }
        val allLines = normalizedLines.filterNot { urlPattern.containsMatchIn(it.text) }
        val deadlineIndexes = findDeadlineLines(allLines)
        val deadlineSnippets = deadlineIndexes.map { allLines[it].text }
        val activityLines = allLines.filterIndexed { index, _ -> index !in deadlineIndexes }

        val date = extractDate(activityLines, referenceDate)
        val time = extractTimes(activityLines)
        val title = extractTitle(activityLines)
        val location = extractLocation(activityLines)
        val repeat = extractRepeat(activityLines)

        val warnings = mutableListOf<String>()
        if (ignoredUrlLines.isNotEmpty()) {
            warnings.add("文本中的网址已忽略，不会填入标题或地点")
        }
        if (deadlineSnippets.isNotEmpty()) {
            warnings.add(
                "检测到报名/截止信息，未作为活动开始时间：" +
                    deadlineSnippets.joinToString(" / ")
            )
        }
        if (date.status == FieldStatus.NEEDS_CONFIRMATION &&
            date.reason.contains("推算")
        ) {
            warnings.add("相对日期基准：$referenceDate（$zoneId）")
        }
        if (time.end.reason.contains("估算")) {
            warnings.add("结束时间缺失，已建议按开始时间后 90 分钟计算，请确认")
        }

        return ParsedSchedule(
            title = title,
            date = date,
            start = time.start,
            end = time.end,
            location = location,
            repeat = repeat,
            rawText = document.rawText,
            referenceDate = referenceDate,
            zoneId = zoneId.toString(),
            warnings = warnings,
            deadlineSnippets = deadlineSnippets,
            options = buildEventOptions(date, time.start, time.end, location)
        )
    }

    private fun buildEventOptions(
        date: FieldResult<LocalDate>,
        start: FieldResult<LocalTime>,
        end: FieldResult<LocalTime>,
        location: FieldResult<String>
    ): List<ParsedEventOption> {
        val dates = date.alternatives.ifEmpty { listOfNotNull(date.value) }
        val locations = location.alternatives.ifEmpty { listOfNotNull(location.value) }
        if (dates.size <= 1 || locations.size <= 1 || dates.size != locations.size) {
            return emptyList()
        }
        return dates.zip(locations).map { (day, place) ->
            ParsedEventOption(
                date = day,
                start = start.value,
                end = end.value,
                location = place,
                label = "${day.monthValue}月${day.dayOfMonth}日 · $place"
            )
        }
    }

    private fun findDeadlineLines(lines: List<OcrLine>): Set<Int> {
        val marked = mutableSetOf<Int>()
        lines.forEachIndexed { index, line ->
            if (deadlineLabel.containsMatchIn(line.text)) {
                marked.add(index)
                if (!containsDateOrTime(line.text) && index + 1 < lines.size) {
                    val next = lines[index + 1].text
                    if (containsDateOrTime(next) || next.length <= 20) {
                        marked.add(index + 1)
                    }
                }
            }
        }
        return marked
    }

    private fun containsDateOrTime(text: String): Boolean =
        datePattern.containsMatchIn(text) || timePattern.containsMatchIn(text)

    /**
     * 微信通知经常在数字和“年月日/时间单位”之间插入空格，例如“11 月 25 日”。
     * 这些空格会让日期/时间正则失配，解析前只清理数字与日期时间单位之间的空白。
     */
    private fun normalizeText(text: String): String = text
        .replace(Regex("(?<=\\d)\\s+(?=[年月日时分秒])"), "")
        .replace(Regex("(?<=[年月日])\\s+(?=\\d)"), "")
        .replace(Regex("(?<=\\d)\\s+(?=[:：])"), "")
        .replace(Regex("(?<=[:：])\\s+(?=\\d)"), "")

    // ---------------- dates ----------------

    private data class DateCandidate(
        val value: LocalDate?,
        val alternatives: List<LocalDate>,
        val raw: String,
        val status: FieldStatus,
        val reason: String,
        val sourceLine: String,
        val confidence: Float
    )

    private fun extractDate(lines: List<OcrLine>, referenceDate: LocalDate): FieldResult<LocalDate> {
        // 优先直接取“活动时间/活动日期”后的日期，避免说明文字里的“周三”或海报日期干扰。
        val joined = lines.joinToString("\n") { it.text }
        val labeledDate = Regex(
            """(?:活动时间|讲座时间|开始时间|集合时间|活动日期|时间)\s*[:：]?\s*(?<date>\d{4}[-年]\d{1,2}[-月]\d{1,2}日?|\d{1,2}月\d{1,2}日)"""
        ).find(joined)
        if (labeledDate != null) {
            val raw = labeledDate.groups["date"]?.value.orEmpty()
            val parsed = parseDateText(raw, referenceDate)
            if (parsed != null) {
                val sourceLine = lines.firstOrNull {
                    it.text.contains("活动时间") || it.text.contains("讲座时间") ||
                        it.text.contains("开始时间") || it.text.contains("集合时间") ||
                        it.text.contains("活动日期")
                } ?: lines.firstOrNull()
                val confidence = sourceLine?.confidence ?: 0f
                val hasYear = raw.contains("年") || raw.contains("-")
                val status = when {
                    !hasYear -> FieldStatus.NEEDS_CONFIRMATION to
                        "活动日期未写年份，按参考日期所在年份 ${referenceDate.year} 推算"
                    confidence > 0f && confidence < 0.55f -> FieldStatus.NEEDS_CONFIRMATION to
                        "明确写了年月日；OCR 置信度较低（${(confidence * 100).toInt()}%）"
                    else -> FieldStatus.HIGH_CONFIDENCE to "明确写了年月日"
                }
                return FieldResult(
                    value = parsed,
                    rawText = raw,
                    status = status.first,
                    reason = status.second
                )
            }
        }

        val candidates = mutableListOf<DateCandidate>()
        lines.forEach { line ->
            datePattern.findAll(line.text).forEach { match ->
                val raw = match.value
                val full = match.groups["full"]?.value
                val iso = match.groups["iso"]?.value
                val short = match.groups["short"]?.value
                val rel = match.groups["rel"]?.value
                val week = match.groups["week"]?.value
                val weekday = match.groups["wd"]?.value
                when {
                    full != null -> {
                        val hasYear = full.contains("年")
                        val parts = full.replace("日", "")
                            .replace("年", "-")
                            .replace("月", "-")
                            .split("-")
                            .filter { it.isNotBlank() }
                        val year = if (hasYear) parts.getOrNull(0)?.toIntOrNull() else referenceDate.year
                        val month = if (hasYear) parts.getOrNull(1)?.toIntOrNull() else parts.getOrNull(0)?.toIntOrNull()
                        val day = if (hasYear) parts.getOrNull(2)?.toIntOrNull() else parts.getOrNull(1)?.toIntOrNull()
                        val date = runCatching { LocalDate.of(year ?: 0, month ?: 0, day ?: 0) }.getOrNull()
                        if (date == null) {
                            candidates.add(
                                DateCandidate(
                                    null, emptyList(), raw, FieldStatus.AMBIGUOUS,
                                    "日期不合法", line.text, line.confidence
                                )
                            )
                        } else {
                            val status = if (hasYear) FieldStatus.HIGH_CONFIDENCE
                            else FieldStatus.NEEDS_CONFIRMATION
                            val reason = if (hasYear) "明确写了年月日"
                            else "未写年份，按参考日期所在年份 ${referenceDate.year} 推算"
                            candidates.add(
                                DateCandidate(
                                    date, emptyList(), raw, status, reason,
                                    line.text, line.confidence
                                )
                            )
                        }
                    }
                    iso != null -> {
                        val parts = iso.split("-").mapNotNull { it.toIntOrNull() }
                        val date = runCatching {
                            LocalDate.of(parts[0], parts[1], parts[2])
                        }.getOrNull()
                        candidates.add(
                            DateCandidate(
                                date, emptyList(), raw,
                                if (date == null) FieldStatus.AMBIGUOUS else FieldStatus.HIGH_CONFIDENCE,
                                if (date == null) "日期不合法" else "明确写了年月日",
                                line.text, line.confidence
                            )
                        )
                    }
                    short != null -> {
                        val parts = short.replace('．', '.').split(".").mapNotNull { it.toIntOrNull() }
                        val date = runCatching {
                            LocalDate.of(referenceDate.year, parts[0], parts[1])
                        }.getOrNull()
                        candidates.add(
                            DateCandidate(
                                date, emptyList(), raw,
                                if (date == null) FieldStatus.AMBIGUOUS else FieldStatus.NEEDS_CONFIRMATION,
                                if (date == null) "日期不合法" else "短日期，按参考日期所在年份 ${referenceDate.year} 推算",
                                line.text, line.confidence
                            )
                        )
                    }
                    rel != null -> {
                        val date = when (rel) {
                            "今天" -> referenceDate
                            "明天" -> referenceDate.plusDays(1)
                            "后天" -> referenceDate.plusDays(2)
                            else -> referenceDate
                        }
                        candidates.add(
                            DateCandidate(
                                date, emptyList(), raw, FieldStatus.NEEDS_CONFIRMATION,
                                "相对日期，按参考日 $referenceDate 换算",
                                line.text, line.confidence
                            )
                        )
                    }
                    week != null && weekday != null -> {
                        val target = weekdayToDayOfWeek(weekday)
                        if (target == null) {
                            candidates.add(
                                DateCandidate(
                                    null, emptyList(), raw, FieldStatus.AMBIGUOUS,
                                    "星期表达无法识别", line.text, line.confidence
                                )
                            )
                        } else {
                            val monday = referenceDate.with(
                                TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
                            )
                            when (week) {
                                "本周", "这周" -> {
                                    val date = monday.plusDays((target.value - 1).toLong())
                                    candidates.add(
                                        DateCandidate(
                                            date, emptyList(), raw,
                                            FieldStatus.NEEDS_CONFIRMATION,
                                            "按本周一 ${monday} 换算；请确认是否已过",
                                            line.text, line.confidence
                                        )
                                    )
                                }
                                "下周" -> {
                                    val date = monday.plusWeeks(1)
                                        .plusDays((target.value - 1).toLong())
                                    candidates.add(
                                        DateCandidate(
                                            date, emptyList(), raw,
                                            FieldStatus.NEEDS_CONFIRMATION,
                                            "按下周一 ${monday.plusWeeks(1)} 换算",
                                            line.text, line.confidence
                                        )
                                    )
                                }
                                else -> {
                                    val first = referenceDate.with(
                                        TemporalAdjusters.nextOrSame(target)
                                    )
                                    val second = first.plusWeeks(1)
                                    candidates.add(
                                        DateCandidate(
                                            null, listOf(first, second), raw,
                                            FieldStatus.AMBIGUOUS,
                                            "只写了“${weekday}”，没有“本周/下周”限定；可能是 $first 或 $second",
                                            line.text, line.confidence
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val deduped = candidates.distinctBy { "${it.value}-${it.alternatives}-${it.raw}" }
        if (deduped.isEmpty()) {
            return FieldResult(
                value = referenceDate,
                rawText = "",
                status = FieldStatus.NEEDS_CONFIRMATION,
                reason = "未识别到日期，暂按参考日期 $referenceDate，请确认"
            )
        }
        // 明确写了具体日期时，忽略同一段文字里仅用于说明星期的“周五/周三”候选。
        val explicit = deduped.filter {
            it.value != null && (it.raw.contains("月") || it.raw.contains("-") || it.raw.contains("."))
        }
        // 优先使用“活动时间/日期”标签附近的日期，忽略海报、说明文字里的其他日期。
        val labeled = deduped.filter { activityDateLabel.containsMatchIn(it.sourceLine) }
        val effective = when {
            labeled.isNotEmpty() -> {
                val explicitLabeled = labeled.filter {
                    it.raw.contains("月") || it.raw.contains("-") || it.raw.contains(".")
                }
                if (explicitLabeled.isNotEmpty()) explicitLabeled else labeled
            }
            explicit.isNotEmpty() -> explicit
            else -> deduped
        }
        if (effective.size == 1) {
            val only = effective.first()
            val finalStatus = downgradeForOcr(only.status, only.confidence, only.reason)
            return FieldResult(
                value = only.value,
                rawText = only.raw,
                status = finalStatus.first,
                reason = finalStatus.second,
                alternatives = only.alternatives
            )
        }

        val alternatives = effective.flatMap { candidate ->
            listOfNotNull(candidate.value) + candidate.alternatives
        }.distinct().sorted()
        return FieldResult(
            value = null,
            rawText = effective.joinToString(" / ") { it.raw },
            status = FieldStatus.AMBIGUOUS,
            reason = "识别到多个日期，无法确定活动日期，请选择",
            alternatives = alternatives
        )
    }

    private fun weekdayToDayOfWeek(text: String): DayOfWeek? = when (text) {
        "一" -> DayOfWeek.MONDAY
        "二" -> DayOfWeek.TUESDAY
        "三" -> DayOfWeek.WEDNESDAY
        "四" -> DayOfWeek.THURSDAY
        "五" -> DayOfWeek.FRIDAY
        "六" -> DayOfWeek.SATURDAY
        "日", "天" -> DayOfWeek.SUNDAY
        else -> null
    }

    // ---------------- times ----------------

    private data class ParsedTime(
        val value: LocalTime?,
        val alternatives: List<LocalTime>,
        val status: FieldStatus,
        val reason: String,
        val confidence: Float
    )

    private data class TimeRangeCandidate(
        val start: LocalTime,
        val end: LocalTime,
        val raw: String,
        val sourceLine: String,
        val labeled: Boolean,
        val confidence: Float
    )

    private data class TimeResult(
        val start: FieldResult<LocalTime>,
        val end: FieldResult<LocalTime>
    )

    private fun extractTimes(lines: List<OcrLine>): TimeResult {
        // 活动详情页最常见、最可靠的形式：活动时间 + 日期 + 明确的 HH:mm—HH:mm。
        // 先按整段 OCR 文本匹配，避免状态栏时间、说明文字时间或换行把范围拆散。
        val joined = lines.joinToString("\n") { it.text }
        val labeledRange = Regex(
            """(?:活动时间|讲座时间|开始时间|集合时间)\s*[:：]?\s*(?:\d{4}[-年]\d{1,2}[-月]\d{1,2}日?\s*)?(?<start>\d{1,2}[:：]\d{2})\s*[-—–~～至到‐‑‒−]?\s*(?<end>\d{1,2}[:：]\d{2})"""
        ).find(joined)
        if (labeledRange != null) {
            val start = parseClock(labeledRange.groups["start"]?.value)
            val end = parseClock(labeledRange.groups["end"]?.value)
            if (start != null && end != null && end.isAfter(start)) {
                val sourceLine = lines.firstOrNull {
                    it.text.contains("活动时间") || it.text.contains("讲座时间") ||
                        it.text.contains("开始时间") || it.text.contains("集合时间")
                } ?: lines.firstOrNull()
                val condition = runCatching { sourceLine?.confidence ?: 0f }.getOrDefault(0f)
                val status = if (condition > 0f && condition < 0.55f) {
                    FieldStatus.NEEDS_CONFIRMATION to
                        "找到明确的活动时间范围；OCR 置信度较低（${(condition * 100).toInt()}%）"
                } else {
                    FieldStatus.HIGH_CONFIDENCE to "找到明确的活动时间范围"
                }
                val raw = labeledRange.value
                return TimeResult(
                    start = FieldResult(start, raw, status.first, status.second),
                    end = FieldResult(end, raw, status.first, status.second)
                )
            }
        }

        val ranges = mutableListOf<TimeRangeCandidate>()
        val singles = mutableListOf<Pair<ParsedTime, OcrLine>>()

        lines.forEach { line ->
            val withoutDates = datePattern.replace(line.text, " ")
            val matches = timePattern.findAll(withoutDates).toList()
            var index = 0
            while (index < matches.size) {
                val current = matches[index]
                if (index + 1 < matches.size) {
                    val next = matches[index + 1]
                    val gap = withoutDates.substring(
                        current.range.last + 1,
                        next.range.first
                    )
                    if (rangeSeparator.matches(gap) ||
                        (gap.filterNot { it.isWhitespace() }.let { compact ->
                            compact.length <= 2 && compact.none { it.isLetterOrDigit() }
                        })
                    ) {
                        val start = parseTimeMatch(current, null, line.confidence)
                        val end = parseTimeMatch(next, start.value, line.confidence)
                        if (start.value != null && end.value != null) {
                            ranges.add(
                                TimeRangeCandidate(
                                    start = start.value,
                                    end = end.value,
                                    raw = withoutDates.substring(
                                        current.range.first,
                                        next.range.last + 1
                                    ),
                                    sourceLine = line.text,
                                    labeled = activityTimeLabel.containsMatchIn(line.text),
                                    confidence = averageConfidence(
                                        listOf(line.confidence)
                                    )
                                )
                            )
                        } else {
                            singles.add(start to line)
                            singles.add(end to line)
                        }
                        index += 2
                        continue
                    }
                }
                singles.add(parseTimeMatch(current, null, line.confidence) to line)
                index++
            }
        }

        val effectiveRanges = ranges.filter { it.labeled }.ifEmpty { ranges }
        if (effectiveRanges.isNotEmpty()) {
            if (effectiveRanges.size > 1) {
                val starts = effectiveRanges.map { it.start }.distinct().sorted()
                val ends = effectiveRanges.map { it.end }.distinct().sorted()
                val raw = effectiveRanges.joinToString(" / ") { it.raw }
                return TimeResult(
                    start = FieldResult(
                        null, raw, FieldStatus.AMBIGUOUS,
                        "识别到多个时间范围，请选择开始时间",
                        starts
                    ),
                    end = FieldResult(
                        null, raw, FieldStatus.AMBIGUOUS,
                        "识别到多个时间范围，请选择结束时间",
                        ends
                    )
                )
            }
            val only = effectiveRanges.first()
            val status = if (only.labeled) {
                downgradeForOcr(
                    FieldStatus.HIGH_CONFIDENCE,
                    only.confidence,
                    "找到明确的时间范围"
                )
            } else {
                downgradeForOcr(
                    FieldStatus.NEEDS_CONFIRMATION,
                    only.confidence,
                    "时间范围附近没有明确活动时间标签"
                )
            }
            return TimeResult(
                start = FieldResult(
                    only.start, only.raw, status.first, status.second
                ),
                end = FieldResult(
                    only.end, only.raw, status.first, status.second
                )
            )
        }

        val distinctSingles = singles.distinctBy { it.first.value ?: it.first.alternatives }
        val labeledSingles = singles.filter { activityTimeLabel.containsMatchIn(it.second.text) }
            .distinctBy { it.first.value ?: it.first.alternatives }
        val effectiveSingles = if (labeledSingles.isNotEmpty()) labeledSingles else distinctSingles
        if (effectiveSingles.isEmpty()) {
            return TimeResult(
                start = FieldResult(
                    null, "", FieldStatus.NEEDS_CONFIRMATION,
                    "未识别到活动开始时间，请手动填写"
                ),
                end = FieldResult(
                    null, "", FieldStatus.NEEDS_CONFIRMATION,
                    "未识别到活动结束时间，请手动填写"
                )
            )
        }

        if (effectiveSingles.size > 1) {
            val starts = effectiveSingles.flatMap { pair ->
                listOfNotNull(pair.first.value) + pair.first.alternatives
            }.distinct().sorted()
            val raw = effectiveSingles.joinToString(" / ") { it.second.text }
            return TimeResult(
                start = FieldResult(
                    null, raw, FieldStatus.AMBIGUOUS,
                    "识别到多个时间，无法确定活动开始时间，请选择",
                    starts
                ),
                end = FieldResult(
                    null, raw, FieldStatus.AMBIGUOUS,
                    "识别到多个时间，无法确定活动结束时间，请选择",
                    starts
                )
            )
        }

        val (single, line) = effectiveSingles.first()
        val finalStatus = downgradeForOcr(
            if (single.value != null && single.alternatives.isEmpty()) {
                if (activityTimeLabel.containsMatchIn(line.text)) {
                    FieldStatus.HIGH_CONFIDENCE
                } else {
                    single.status
                }
            } else {
                single.status
            },
            single.confidence,
            single.reason
        )
        val startValue = single.value
        val estimatedEnd = startValue?.plusMinutes(90)
        return TimeResult(
            start = FieldResult(
                startValue, line.text, finalStatus.first, finalStatus.second,
                single.alternatives
            ),
            end = if (estimatedEnd == null || single.alternatives.isNotEmpty()) {
                FieldResult(
                    null, line.text, FieldStatus.AMBIGUOUS,
                    "开始时间有歧义，结束时间无法确定，请先确定开始时间",
                    single.alternatives.map { it.plusMinutes(90) }
                )
            } else {
                FieldResult(
                    estimatedEnd, line.text, FieldStatus.NEEDS_CONFIRMATION,
                    "结束时间缺失，按开始时间后 90 分钟估算，请确认"
                )
            }
        )
    }

    private fun correctTitleText(value: String): Pair<String, List<String>> {
        var text = value
        val notes = mutableListOf<String>()
        if ("利技大学" in text) {
            text = text.replace("利技大学", "科技大学")
            notes.add("“利技大学”按常见 OCR 混淆校正为“科技大学”")
        }
        if ("賽" in text) {
            text = text.replace("賽", "赛")
            notes.add("标题中的繁体“賽”已按简体“赛”校正")
        }
        val deduped = Regex("赛[\\s\\u200B\\u200C\\u200D\\u2060\\uFEFF]*赛").replace(text, "赛")
        if (deduped != text) {
            text = deduped
            notes.add("标题中重复的“赛”已合并")
        }
        return text to notes
    }

    private fun correctLocationText(value: String): Pair<String, List<String>> {
        var text = value
        val notes = mutableListOf<String>()
        if ("款研楼" in text) {
            text = text.replace("款研楼", "教研楼")
            notes.add("“款研楼”按常见 OCR 混淆校正为“教研楼”")
        }
        if ("精减楼" in text) {
            text = text.replace("精减楼", "精诚楼")
            notes.add("“精减楼”按常见 OCR 混淆校正为“精诚楼”")
        }
        return text to notes
    }

    private fun withCorrections(
        status: Pair<FieldStatus, String>,
        notes: List<String>
    ): Pair<FieldStatus, String> {
        if (notes.isEmpty()) return status
        return FieldStatus.NEEDS_CONFIRMATION to
            "${status.second}；${notes.joinToString("；")}，请核对"
    }

    private fun parseDateText(text: String, referenceDate: LocalDate): LocalDate? {
        val normalized = text.replace("年", "-").replace("月", "-").replace("日", "")
        val parts = normalized.split("-").filter { it.isNotBlank() }
        return when (parts.size) {
            3 -> runCatching {
                LocalDate.of(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
            }.getOrNull()
            2 -> runCatching {
                LocalDate.of(referenceDate.year, parts[0].toInt(), parts[1].toInt())
            }.getOrNull()
            else -> null
        }
    }

    private fun parseClock(text: String?): LocalTime? {
        if (text == null) return null
        val normalized = text.replace('：', ':')
        return runCatching { LocalTime.parse(normalized) }.getOrNull()
    }

    private fun parseTimeMatch(
        match: MatchResult,
        rangeStart: LocalTime? = null,
        lineConfidence: Float = 0f
    ): ParsedTime {
        val prefix = match.groups["prefix"]?.value
        val hourText = match.groups["hour"]?.value ?: return ParsedTime(
            null, emptyList(), FieldStatus.AMBIGUOUS, "时间格式无法识别", lineConfidence
        )
        val minuteText = match.groups["minute"]?.value
            ?: match.groups["minute2"]?.value
        val half = match.groups["half"] != null
        val hour = parseNumber(hourText)
        val minute = if (half) 30 else minuteText?.toIntOrNull() ?: 0
        if (hour !in 0..23 || minute !in 0..59) {
            return ParsedTime(
                null, emptyList(), FieldStatus.AMBIGUOUS,
                "时间不合法", lineConfidence
            )
        }

        var value: LocalTime? = when (prefix) {
            "下午", "傍晚" -> LocalTime.of(if (hour < 12) hour + 12 else hour, minute)
            "晚上", "夜里" -> LocalTime.of(
                when {
                    hour == 12 -> 0
                    hour < 12 -> hour + 12
                    else -> hour
                },
                minute
            )
            "中午" -> LocalTime.of(if (hour < 11) hour + 12 else hour, minute)
            "凌晨" -> LocalTime.of(if (hour == 12) 0 else hour, minute)
            "早上", "上午" -> LocalTime.of(if (hour == 12) 0 else hour, minute)
            else -> LocalTime.of(hour, minute)
        }

        var status = FieldStatus.HIGH_CONFIDENCE
        var reason = "明确写明了时间"
        val alternatives = mutableListOf<LocalTime>()
        if (prefix == null) {
            when {
                hour >= 13 -> Unit
                hour == 0 -> Unit
                hour == 12 -> {
                    value = null
                    status = FieldStatus.AMBIGUOUS
                    reason = "只写“12点”，无法确定中午还是午夜"
                    alternatives.add(LocalTime.of(12, minute))
                    alternatives.add(LocalTime.of(0, minute))
                }
                else -> {
                    value = null
                    status = FieldStatus.AMBIGUOUS
                    reason = "没有写“上午/下午/晚上”，无法确定 $hour 点还是 ${hour + 12} 点"
                    alternatives.add(LocalTime.of(hour, minute))
                    alternatives.add(LocalTime.of(hour + 12, minute))
                }
            }
        }

        // 时间范围另一端省略了“下午/晚上”时，用开始时间推断。
        if (rangeStart != null && value == null && alternatives.isNotEmpty()) {
            val inferred = alternatives.firstOrNull { it.isAfter(rangeStart) }
            if (inferred != null) {
                value = inferred
                status = FieldStatus.NEEDS_CONFIRMATION
                reason = "结束时间按开始时间 $rangeStart 推断为 $inferred，请确认"
                alternatives.clear()
            }
        }

        return ParsedTime(value, alternatives, status, reason, lineConfidence)
    }

    private fun parseNumber(text: String): Int {
        text.toIntOrNull()?.let { return it }
        val normalized = text.replace("两", "二").replace("〇", "零")
        if (normalized.all { it.isDigit() }) return normalized.toIntOrNull() ?: -1
        val digits = mapOf(
            '零' to 0, '一' to 1, '二' to 2, '三' to 3, '四' to 4,
            '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
        )
        if ("十" in normalized) {
            val parts = normalized.split("十", limit = 2)
            val tens = if (parts[0].isEmpty()) 1 else digits[parts[0].first()] ?: return -1
            val ones = if (parts[1].isEmpty()) 0 else digits[parts[1].first()] ?: return -1
            return tens * 10 + ones
        }
        return normalized.firstOrNull()?.let { digits[it] } ?: -1
    }

    // ---------------- title / location / repeat ----------------

    private fun extractTitle(lines: List<OcrLine>): FieldResult<String> {
        val announcementTitle = extractAnnouncementTitle(lines)
        if (announcementTitle != null) {
            val corrected = correctTitleText(announcementTitle)
            return FieldResult(
                corrected.first,
                announcementTitle,
                FieldStatus.NEEDS_CONFIRMATION,
                "从通知正文提取活动名称，请确认"
            )
        }

        val labeled = mutableListOf<Pair<String, OcrLine>>()
        lines.forEachIndexed { index, line ->
            val match = titleLabel.find(line.text) ?: return@forEachIndexed
            var value = match.groupValues.getOrNull(1).orEmpty().trim()
            if (value.isBlank() && index + 1 < lines.size) {
                value = lines[index + 1].text.trim()
            }
            if (value.isNotBlank()) labeled.add(value to line)
        }
        if (labeled.isNotEmpty()) {
            val distinct = labeled.distinctBy { it.first }
            if (distinct.size == 1) {
                val (value, line) = distinct.first()
                val corrected = correctTitleText(value)
                val status = downgradeForOcr(
                    FieldStatus.HIGH_CONFIDENCE, line.confidence,
                    "找到标题标签"
                )
                val finalStatus = withCorrections(status, corrected.second)
                return FieldResult(
                    corrected.first, line.text,
                    finalStatus.first, finalStatus.second
                )
            }
            return FieldResult(
                value = null,
                rawText = distinct.joinToString(" / ") { it.second.text },
                status = FieldStatus.AMBIGUOUS,
                reason = "识别到多个标题候选，请选择或修改",
                alternatives = distinct.map { it.first }
            )
        }

        fun titleLike(text: String): Boolean {
            val compact = text.replace(Regex("[\\s\\u200B\\uFEFF]"), "")
            return compact.length in 2..40 &&
                !containsDateOrTime(compact) &&
                !locationLabel.containsMatchIn(compact) &&
                !titleLabel.containsMatchIn(compact) &&
                !deadlineLabel.containsMatchIn(compact) &&
                !titleNoise.containsMatchIn(compact) &&
                !compact.startsWith("欢迎") &&
                !compact.startsWith("请") &&
                !compact.matches(Regex("^[\\d\\-—:：./]+$"))
        }

        // 1) 活动名称常用【】/《》包起来，例如【“芯承校韵...”大演说家演讲比赛总决赛】。
        val bracketTitle = lines.firstNotNullOfOrNull { line ->
            Regex("""[【《]([^】》]{3,80})[】》]""").find(line.text)?.groupValues?.getOrNull(1)
        }
        if (bracketTitle != null && titleLike(bracketTitle)) {
            val corrected = correctTitleText(bracketTitle.trim())
            val status = withCorrections(
                FieldStatus.NEEDS_CONFIRMATION to "标题取自【】/《》标题区域，请确认",
                corrected.second
            )
            return FieldResult(
                corrected.first,
                bracketTitle,
                status.first,
                status.second
            )
        }

        // 2) 微信通知常写成“活动名 11月25日 13:30 ...”，取日期前的标题前缀。
        val beforeDate = lines.mapNotNull { line ->
            val dateMatch = datePattern.find(line.text) ?: return@mapNotNull null
            val prefix = line.text.substring(0, dateMatch.range.first)
                .trim()
                .trim('，', '。', '：', ':', '-', '·', '、')
            if (prefix.length in 6..50 &&
                titleLike(prefix) &&
                !prefix.startsWith("提醒") &&
                !prefix.startsWith("注意") &&
                !prefix.startsWith("各位") &&
                !prefix.contains("：") &&
                !prefix.endsWith("在")
            ) {
                prefix to line
            } else {
                null
            }
        }.distinctBy { it.first }
        if (beforeDate.isNotEmpty()) {
            val (text, line) = beforeDate.first()
            val corrected = correctTitleText(text)
            val status = withCorrections(
                FieldStatus.NEEDS_CONFIRMATION to "标题取自日期前的标题区域，请确认",
                corrected.second
            )
            return FieldResult(
                corrected.first,
                line.text,
                status.first,
                status.second
            )
        }

        // 3) “在 11教108 举行青芽计划讲座”这类正文里，取“举行/举办/开展”后的名称。
        val afterHold = Regex(
            """(?:举行|举办|开展|召开)\s*(?<title>[^，。；\n]{2,40})"""
        )
        val heldTitle = lines.mapNotNull { line ->
            val match = afterHold.find(line.text) ?: return@mapNotNull null
            val text = match.groups["title"]?.value.orEmpty()
                .trim()
                .trim('，', '。', '：', ':', '-', '·', '、')
                .substringBefore("，")
                .substringBefore("。")
            if (text.length in 2..40 && titleLike(text)) text to line else null
        }.distinctBy { it.first }
        if (heldTitle.isNotEmpty()) {
            val (text, line) = heldTitle.first()
            val corrected = correctTitleText(text)
            val status = withCorrections(
                FieldStatus.NEEDS_CONFIRMATION to "标题取自“举行/举办”后的名称，请确认",
                corrected.second
            )
            return FieldResult(
                corrected.first,
                line.text,
                status.first,
                status.second
            )
        }

        // 活动详情页通常把标题放在“2小时/1.5小时”上方；比任意含冒号的行更可靠。
        val duration = lines.firstOrNull {
            Regex("\\d+(?:\\.\\d+)?\\s*小[时吋]").containsMatchIn(it.text)
        }
        if (duration != null) {
            val block = if (duration.top > 0) {
                lines.filter { line ->
                    line !== duration &&
                        titleLike(line.text) &&
                        line.top > 0 &&
                        line.top < duration.top &&
                        duration.top - line.top <= 400 &&
                        kotlin.math.abs(line.left - duration.left) <= 150
                }.sortedByDescending { it.top }.take(3).sortedBy { it.top }
            } else {
                val durationIndex = lines.indexOf(duration)
                val fallbackBlock = mutableListOf<OcrLine>()
                var cursor = durationIndex - 1
                var skipped = 0
                while (cursor >= 0 && fallbackBlock.size < 3 && skipped < 4) {
                    val line = lines[cursor]
                    if (titleLike(line.text)) {
                        fallbackBlock.add(0, line)
                    } else if (line.text.trim().matches(Regex("^\\d+(?:\\.\\d+)?$"))) {
                        skipped++
                    } else {
                        break
                    }
                    cursor--
                }
                fallbackBlock
            }
            if (block.isNotEmpty()) {
                val titleText = block.joinToString("") { it.text.trim() }
                    .trim('，', '。', '：', ':', '-', '·')
                val source = block.joinToString(" / ") { it.text.trim() }
                val corrected = correctTitleText(titleText)
                val status = downgradeForOcr(
                    FieldStatus.NEEDS_CONFIRMATION,
                    averageConfidence(block.map { it.confidence }),
                    "标题取自活动时长上方的标题区域，请确认"
                )
                val finalStatus = withCorrections(status, corrected.second)
                return FieldResult(
                    corrected.first,
                    source,
                    finalStatus.first,
                    finalStatus.second
                )
            }
        }

        val fallback = lines.withIndex()
            .filter { (_, line) -> titleLike(line.text) }
            .let { candidates ->
                candidates.firstOrNull { (_, line) ->
                    line.text.contains(':') || line.text.contains('：')
                } ?: candidates.maxByOrNull { it.value.text.length }
            }
        if (fallback == null) {
            return FieldResult(
                null, "", FieldStatus.NEEDS_CONFIRMATION,
                "没有识别到标题，请手动填写"
            )
        }
        val fallbackLine = fallback.value
        val nextIndex = fallback.index + 1
        val continuation = lines.getOrNull(nextIndex)?.text?.trim()
            ?.takeIf { next ->
                next.length in 2..12 &&
                    !containsDateOrTime(next) &&
                    !locationLabel.containsMatchIn(next) &&
                    !titleNoise.containsMatchIn(next) &&
                    !next.startsWith("请") &&
                    !next.startsWith("欢迎")
            }
        val titleText = buildString {
            append(fallbackLine.text.trim())
            if (continuation != null) append(continuation)
        }.trim().trim('，', '。', '：', ':', '-', '·')
        val sourceLine = buildString {
            append(fallbackLine.text)
            if (continuation != null) append(" / ").append(continuation)
        }
        val status = downgradeForOcr(
            FieldStatus.NEEDS_CONFIRMATION,
            fallbackLine.confidence,
            "未找到“活动名称/讲座主题”等标签，仅作为候选标题"
        )
        val corrected = correctTitleText(titleText)
        val finalStatus = withCorrections(status, corrected.second)
        return FieldResult(
            corrected.first,
            sourceLine,
            finalStatus.first,
            finalStatus.second
        )
    }

    private fun extractAnnouncementTitle(lines: List<OcrLine>): String? {
        val text = lines.joinToString("\n") { it.text.trim() }
        val candidates = listOf(
            Regex("""([^，。；\n]{2,50}?)\s*将于"""),
            Regex("""(?:举行|举办|开展|召开|进行|开)\s*([^，。；\n]{2,50})"""),
            Regex("""(?:在|于)[^，。；\n]{0,30}?的\s*([^，。；\n]{2,50})""")
        )
        for (pattern in candidates) {
            val raw = pattern.find(text)?.groupValues?.getOrNull(1) ?: continue
            val cleaned = cleanAnnouncementTitle(raw)
            if (cleaned.length in 2..50) return cleaned
        }
        return null
    }

    private fun cleanAnnouncementTitle(raw: String): String {
        var text = raw
            .replace("@全体成员", "")
            .replace("@所有人", "")
            .replace(Regex("""^(?:各位同学|同学们|大家|请注意|通知)[，,：:\s]*"""), "")
            .replace(Regex("""(?:将于|将)$"""), "")
            .replace(Regex("""^(?:在|于)[^，。；]{0,20}?的"""), "")
            .replace(Regex("""^(?:开|进行|举行|举办|召开)"""), "")
            .replace(Regex("""[，,。；;：:\s]+$"""), "")
            .trim()
        return text
    }

    private fun extractLocation(lines: List<OcrLine>): FieldResult<String> {        val candidates = mutableListOf<Pair<String, OcrLine>>()
        lines.forEachIndexed { index, line ->
            locationLabel.findAll(line.text).forEach { match ->
                var value = match.groupValues.getOrNull(1).orEmpty().trim()
                if (value.isBlank() && index + 1 < lines.size) {
                    value = lines[index + 1].text.trim()
                }
                value = cleanLocationValue(value)
                if (value.isNotBlank()) candidates.add(value to line)
            }
        }
        val distinct = candidates.distinctBy { it.first }
        if (distinct.isEmpty()) {
            val buildingPattern = Regex(
                """(?:[0-9一二三四五六七八九十]{1,3}\s*(?:教|教学楼|实验楼|楼)\s*[0-9]{2,4}(?:教室)?|[\u4e00-\u9fa5]{2,6}楼(?:[一二三四五六七八九十0-9]{1,2}层?)?\s*[0-9]{2,4}(?:教室)?)"""
            )
            val fallback = lines.mapNotNull { line ->
                val match = buildingPattern.find(line.text) ?: return@mapNotNull null
                val value = match.value
                    .trim()
                    .trim('：', ':', '，', '。', '、')
                if (value.isBlank() || containsDateOrTime(value)) null else value to line
            }.distinctBy { it.first }
            if (fallback.isNotEmpty()) {
                if (fallback.size == 1) {
                    val (value, line) = fallback.first()
                    val corrected = correctLocationText(value)
                    return FieldResult(
                        corrected.first,
                        line.text,
                        FieldStatus.NEEDS_CONFIRMATION,
                        "未找到地点标签，按楼栋/教室格式提取；${corrected.second.joinToString("；")}，请核对"
                    )
                }
                return FieldResult(
                    null,
                    fallback.joinToString(" / ") { it.second.text },
                    FieldStatus.AMBIGUOUS,
                    "未找到地点标签，识别到多个楼栋/教室，请选择",
                    fallback.map { it.first }
                )
            }
            return FieldResult(
                null, "", FieldStatus.NEEDS_CONFIRMATION,
                "未识别到地点；地点可以留空"
            )
        }
        if (distinct.size == 1) {
            val (value, line) = distinct.first()
            val corrected = correctLocationText(value)
            val status = downgradeForOcr(
                FieldStatus.HIGH_CONFIDENCE, line.confidence,
                "找到地点标签"
            )
            val finalStatus = withCorrections(status, corrected.second)
            return FieldResult(
                corrected.first, line.text,
                finalStatus.first, finalStatus.second
            )
        }
        return FieldResult(
            null,
            distinct.joinToString(" / ") { it.second.text },
            FieldStatus.AMBIGUOUS,
            "识别到多个地点，请选择或修改",
            distinct.map { it.first }
        )
    }

    private fun cleanLocationValue(value: String): String {
        var text = value.trim().trim('：', ':', '，', '。', '、')
        val punctuationCuts = listOf("；", ";", "。", "，", ",", "\n")
            .map { text.indexOf(it) }
            .filter { it >= 0 }
        val firstPunctuation = punctuationCuts.minOrNull()
        if (firstPunctuation != null) {
            text = text.substring(0, firstPunctuation)
        }
        val dateStart = datePattern.find(text)?.range?.first
        if (dateStart != null && dateStart > 0) {
            text = text.substring(0, dateStart)
        }
        val timeStart = timePattern.find(text)?.range?.first
        if (timeStart != null && timeStart > 0) {
            text = text.substring(0, timeStart)
        }
        val nextLabel = listOf("地点：", "地点:", "地址：", "地址:")
            .map { text.indexOf(it, startIndex = 1) }
            .filter { it > 0 }
            .minOrNull()
        if (nextLabel != null) {
            text = text.substring(0, nextLabel)
        }
        listOf("举行", "开展", "举办", "召开").forEach { word ->
            val index = text.indexOf(word)
            if (index > 0) text = text.substring(0, index)
        }
        return text.trim().trim('：', ':', '，', '。', '、')
    }

    private fun extractRepeat(lines: List<OcrLine>): FieldResult<RepeatKind> {
        val matches = mutableListOf<Pair<RepeatKind, OcrLine>>()
        lines.forEach { line ->
            when {
                "单周" in line.text -> matches.add(RepeatKind.ODD_WEEKS to line)
                "双周" in line.text -> matches.add(RepeatKind.EVEN_WEEKS to line)
                "每周" in line.text -> matches.add(RepeatKind.WEEKLY to line)
            }
        }
        val distinct = matches.distinctBy { it.first }
        if (distinct.isEmpty()) {
            return FieldResult(
                RepeatKind.NONE, "", FieldStatus.HIGH_CONFIDENCE,
                "原文没有明确重复表达，按单次活动处理"
            )
        }
        if (distinct.size == 1) {
            val (kind, line) = distinct.first()
            val status = downgradeForOcr(
                FieldStatus.HIGH_CONFIDENCE, line.confidence,
                "原文明确出现重复表达"
            )
            return FieldResult(kind, line.text, status.first, status.second)
        }
        return FieldResult(
            null,
            distinct.joinToString(" / ") { it.second.text },
            FieldStatus.AMBIGUOUS,
            "识别到多个重复规则，请选择",
            distinct.map { it.first }
        )
    }

    private fun downgradeForOcr(
        status: FieldStatus,
        confidence: Float,
        reason: String
    ): Pair<FieldStatus, String> {
        if (status == FieldStatus.HIGH_CONFIDENCE &&
            confidence > 0f &&
            confidence < 0.55f
        ) {
            return FieldStatus.NEEDS_CONFIRMATION to
                "$reason；OCR 置信度较低（${(confidence * 100).toInt()}%）"
        }
        return status to reason
    }

    private fun averageConfidence(values: List<Float>): Float {
        val valid = values.filter { it > 0f }
        return if (valid.isEmpty()) 0f else valid.average().toFloat()
    }
}
