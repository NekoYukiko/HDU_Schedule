package com.schedule.hdu.model

import androidx.compose.ui.graphics.Color
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** 一节课的作息配置。节次编号从 1 开始，时间由用户/默认数据提供，不写死某校校历。 */
data class Period(
    val index: Int,
    val start: LocalTime,
    val end: LocalTime
) {
    fun startLabel(): String = start.format(TIME_FORMAT)
    fun endLabel(): String = end.format(TIME_FORMAT)

    companion object {
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

/** 学期：首周周一 + 总周数，周次一律相对学期首周计算。 */
data class Term(
    val id: Long,
    val name: String,
    val firstMonday: LocalDate,
    val totalWeeks: Int,
    val isSample: Boolean = true
) {
    fun mondayOfWeek(week: Int): LocalDate = firstMonday.plusWeeks((week - 1).toLong())

    fun rawWeekOf(date: LocalDate): Int {
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return ChronoUnit.WEEKS.between(firstMonday, monday).toInt() + 1
    }

    fun weekOf(date: LocalDate): Int = rawWeekOf(date).coerceIn(1, totalWeeks)

    fun isInTerm(date: LocalDate): Boolean = rawWeekOf(date) in 1..totalWeeks

    fun weekLabel(week: Int): String = "第 $week 周"
}

/** 一门课本身；同一门课可以有一条或多条上课安排。 */
data class Course(
    val id: Long,
    val termId: Long,
    val name: String,
    val teacher: String,
    val location: String,
    val color: Color,
    val isSample: Boolean = false,
    val icsUid: String? = null,
    val note: String = "",
    val subscriptionId: Long? = null,
    val reminderEnabled: Boolean = false,
    val reminderMinutes: Int = 10,
    /** 来自二课接口的活动 ID；为空表示手动课程/其它来源。 */
    val secondClassId: String? = null,
    /** true 表示由“已参加二课”刷新自动加入；刷新时若活动消失会移除。 */
    val secondClassJoined: Boolean = false
)

/** 通过 URL 订阅的 .ics 源。 */
data class IcsSubscription(
    val id: Long,
    val name: String,
    val url: String,
    val lastCheckedAt: Long = 0L,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastError: String? = null
)

/** 单次 / 每周重复。单次用 date，每周用 dayOfWeek + weeks。 */
enum class RepeatType { SINGLE, WEEKLY }

/** 一次上课安排。周次集合表达单双周/跳周，不逐周生成副本。 */
data class Session(
    val id: Long,
    val courseId: Long,
    val repeatType: RepeatType,
    val date: LocalDate?,
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: Set<Int>,
    /** 源事件真实开始/结束时间；只有 ICS/截图导入才有，用于未满一节课的比例色块。 */
    val startTime: LocalTime? = null,
    val endTime: LocalTime? = null
) {
    fun timeLabel(periods: List<Period>): String {
        val start = periods.firstOrNull { it.index == startPeriod }
        val end = periods.firstOrNull { it.index == endPeriod }
        return if (start != null && end != null) {
            "第${startPeriod}—${endPeriod}节 ${start.startLabel()}—${end.endLabel()}"
        } else {
            "第${startPeriod}—${endPeriod}节"
        }
    }

    fun repeatLabel(): String = when (repeatType) {
        RepeatType.SINGLE -> date?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: "单次"
        RepeatType.WEEKLY -> "每周"
    }
}

data class CourseWithSessions(
    val course: Course,
    val sessions: List<Session>
)

/** 界面上真正要画的一个色块：某门课在某一天的一次安排。 */
data class Occurrence(
    val course: Course,
    val session: Session,
    val isConflict: Boolean = false
)

object SampleTimetable {
    val weekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    /**
     * 默认作息：不是任何学校的固定校历。
     * 学生可在“设置 -> 编辑作息时间”里改成自己学校的节次时间。
     */
    val periods: List<Period> = listOf(
        Period(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        Period(2, LocalTime.of(8, 55), LocalTime.of(9, 40)),
        Period(3, LocalTime.of(10, 0), LocalTime.of(10, 45)),
        Period(4, LocalTime.of(10, 50), LocalTime.of(11, 35)),
        Period(5, LocalTime.of(11, 40), LocalTime.of(12, 25)),
        Period(6, LocalTime.of(13, 30), LocalTime.of(14, 15)),
        Period(7, LocalTime.of(14, 20), LocalTime.of(15, 5)),
        Period(8, LocalTime.of(15, 15), LocalTime.of(16, 0)),
        Period(9, LocalTime.of(16, 10), LocalTime.of(16, 55)),
        Period(10, LocalTime.of(17, 0), LocalTime.of(17, 45)),
        Period(11, LocalTime.of(18, 30), LocalTime.of(19, 15)),
        Period(12, LocalTime.of(19, 20), LocalTime.of(20, 5)),
        Period(13, LocalTime.of(20, 10), LocalTime.of(21, 10))
    )

    private val palette = listOf(
        Color(0xFFF6D8D8), // 浅粉
        Color(0xFFF8E6C8), // 浅杏
        Color(0xFFE7E0F3), // 浅紫
        Color(0xFFD8E7F4), // 浅蓝
        Color(0xFFDCECD9), // 浅绿
        Color(0xFFF2E7C9), // 浅米黄
        Color(0xFFD8E9E6), // 浅青
        Color(0xFFF0DDE7), // 浅玫
        Color(0xFFE4E8D4), // 浅橄榄
        Color(0xFFDDE3F1)  // 浅雾蓝
    )

    fun colorFor(name: String): Color =
        palette[Math.floorMod(name.hashCode(), palette.size)]

    /** 默认学期：首次使用时给出一个可编辑的起始学期。 */
    fun term(today: LocalDate = LocalDate.now()): Term {
        val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val schoolYear = if (today.monthValue >= 8) today.year else today.year - 1
        return Term(
            id = 1L,
            name = "$schoolYear—${schoolYear + 1} 第一学期",
            firstMonday = thisMonday.minusWeeks(10),
            totalWeeks = 20,
            isSample = true
        )
    }
}
