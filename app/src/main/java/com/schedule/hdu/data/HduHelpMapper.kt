package com.schedule.hdu.data

import androidx.compose.ui.graphics.Color
import com.schedule.hdu.model.RepeatType
import com.schedule.hdu.model.Session
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class HduHelpCourseDraft(
    val key: String,
    val name: String,
    val teacher: String,
    val location: String,
    val color: Color,
    val sessions: List<Session>
)

/**
 * 把 /academic/schedule 的“周-星期-节次”条目合并成课程和 Session。
 * 同一门课的多条周记录会合并为一个 weeks 集合。
 */
object HduHelpMapper {
    private val timeFormatter = DateTimeFormatter.ofPattern("H:mm")
    private val palette = listOf(
        Color(0xFFF6D8D8),
        Color(0xFFF8E6C8),
        Color(0xFFE7E0F3),
        Color(0xFFD8E7F4),
        Color(0xFFDCECD9),
        Color(0xFFF4DFD0),
        Color(0xFFDDE7F0),
        Color(0xFFEFE2D0)
    )

    fun map(payload: HduHelpSchedulePayload): List<HduHelpCourseDraft> {
        data class CourseInfo(
            val name: String,
            val teacher: String,
            val location: String
        )

        data class SessionKey(
            val courseKey: String,
            val day: Int,
            val start: Int,
            val end: Int
        )

        val courseInfo = linkedMapOf<String, CourseInfo>()
        val weeksBySession = linkedMapOf<SessionKey, MutableSet<Int>>()

        payload.items.forEach { item ->
            if (item.courseName.isBlank() || item.day !in 1..7) return@forEach
            val weeks = (item.weeks.ifEmpty { listOf(item.week) })
                .filter { it in 1..30 }
                .toSet()
            if (weeks.isEmpty()) return@forEach
            val sections = item.sections.ifEmpty { listOf(item.period) }
                .filter { it > 0 }
            if (sections.isEmpty()) return@forEach
            val start = sections.min()
            val end = sections.max()
            if (end < start) return@forEach

            val courseKey = item.selectCode.ifBlank {
                item.courseId.ifBlank {
                    item.classId.ifBlank {
                        "${item.courseName}|${item.teacher}"
                    }
                }
            }
            courseInfo.putIfAbsent(
                courseKey,
                CourseInfo(
                    name = item.courseName,
                    teacher = item.teacher,
                    location = item.location
                )
            )
            val sessionKey = SessionKey(courseKey, item.day, start, end)
            weeksBySession.getOrPut(sessionKey) { mutableSetOf() }.addAll(weeks)
        }

        val sessionTime = payload.sectionTimes
        return courseInfo.map { (key, info) ->
            val sessions = weeksBySession
                .filterKeys { it.courseKey == key }
                .map { (sessionKey, weeks) ->
                    val startText = sessionTime[sessionKey.start]?.first
                    val endText = sessionTime[sessionKey.end]?.second
                    Session(
                        id = 0,
                        courseId = 0,
                        repeatType = RepeatType.WEEKLY,
                        date = null,
                        dayOfWeek = sessionKey.day,
                        startPeriod = sessionKey.start,
                        endPeriod = sessionKey.end,
                        weeks = weeks.toSet(),
                        startTime = parseTime(startText),
                        endTime = parseTime(endText)
                    )
                }
                .sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }))
            HduHelpCourseDraft(
                key = key,
                name = info.name,
                teacher = info.teacher,
                location = info.location,
                color = palette[(key.hashCode() and Int.MAX_VALUE) % palette.size],
                sessions = sessions
            )
        }.filter { it.sessions.isNotEmpty() }
    }

    private fun parseTime(value: String?): LocalTime? =
        value?.trim()?.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalTime.parse(it, timeFormatter) }.getOrNull()
        }
}
