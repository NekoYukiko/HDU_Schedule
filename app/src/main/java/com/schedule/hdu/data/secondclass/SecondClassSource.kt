package com.schedule.hdu.data.secondclass

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class SecondClassActivity(
    val id: String,
    val title: String,
    val location: String = "",
    val detail: String = "",
    val start: LocalDateTime? = null,
    val end: LocalDateTime? = null,
    val hostName: String = "",
    val status: String = "",
    val joined: Boolean = false
)

data class SecondClassSlot(
    val day: Int,
    val start: LocalTime,
    val end: LocalTime
)

sealed class SecondClassQueryResult {
    data class Success(val activities: List<SecondClassActivity>) : SecondClassQueryResult()
    data class Unavailable(val message: String) : SecondClassQueryResult()
}

/**
 * 二课数据源接口。当前没有确定来源，因此只提供占位实现，不联网、不伪造活动。
 * 后续接入时替换实现即可，界面不需要改。
 */
interface SecondClassSource {
    suspend fun query(date: LocalDate, start: LocalTime, end: LocalTime): SecondClassQueryResult
}

object PendingSecondClassSource : SecondClassSource {
    override suspend fun query(
        date: LocalDate,
        start: LocalTime,
        end: LocalTime
    ): SecondClassQueryResult = SecondClassQueryResult.Unavailable(
        "二课来源待接入。当前只记录你选择的空闲时间，不会显示或伪造活动。"
    )
}
