package com.schedule.hdu.model

import java.time.Duration
import java.time.LocalTime
import kotlin.math.abs

data class MappedTimeSlot(
    val startPeriod: Int,
    val endPeriod: Int,
    val warnings: List<String>
)

/** 把截图里的具体时间映射到当前作息表的节次；不精确时明确给警告。 */
object ScheduleTimeMapper {
    fun map(start: LocalTime, end: LocalTime, periods: List<Period>): MappedTimeSlot {
        if (periods.isEmpty()) {
            return MappedTimeSlot(1, 1, listOf("当前没有作息配置，无法映射节次"))
        }
        val warnings = mutableListOf<String>()
        val startMapped = mapStart(start, periods)
        val endMapped = mapEnd(end, periods)
        if (!startMapped.exact) {
            warnings.add(
                "开始时间 ${format(start)} 未对齐节次，映射为第 ${startMapped.index} 节"
            )
        }
        if (!endMapped.exact) {
            warnings.add(
                "结束时间 ${format(end)} 未对齐节次，映射为第 ${endMapped.index} 节"
            )
        }
        val finalEnd = endMapped.index.coerceAtLeast(startMapped.index)
        return MappedTimeSlot(startMapped.index, finalEnd, warnings)
    }

    private data class Mapped(val index: Int, val exact: Boolean)

    private fun mapStart(time: LocalTime, periods: List<Period>): Mapped {
        val exact = periods.firstOrNull {
            abs(Duration.between(it.start, time).toMinutes()) <= 1
        }
        if (exact != null) return Mapped(exact.index, true)
        val containing = periods.firstOrNull {
            !time.isBefore(it.start) && time.isBefore(it.end)
        }
        if (containing != null) return Mapped(containing.index, false)
        val nearest = periods.minByOrNull { abs(Duration.between(it.start, time).toMinutes()) }
            ?: periods.first()
        return Mapped(nearest.index, false)
    }

    private fun mapEnd(time: LocalTime, periods: List<Period>): Mapped {
        val exact = periods.firstOrNull {
            abs(Duration.between(it.end, time).toMinutes()) <= 1
        }
        if (exact != null) return Mapped(exact.index, true)
        val adjusted = if (time == LocalTime.MIDNIGHT) time else time.minusNanos(1)
        val containing = periods.firstOrNull {
            !adjusted.isBefore(it.start) && !adjusted.isAfter(it.end)
        }
        if (containing != null) return Mapped(containing.index, false)
        val nearest = periods.minByOrNull { abs(Duration.between(it.end, time).toMinutes()) }
            ?: periods.last()
        return Mapped(nearest.index, false)
    }

    private fun format(time: LocalTime): String =
        String.format("%02d:%02d", time.hour, time.minute)
}
