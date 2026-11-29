package com.schedule.hdu.data.secondclass

import android.content.Context
import com.schedule.hdu.data.HduHelpSecondClassApi
import com.schedule.hdu.data.HduHelpTokenStore
import java.time.LocalDate
import java.time.LocalTime

/** 二课数据源：杭电助手 PAT，不再使用学校 CAS Token。 */
class HduHelpSecondClassSource(
    private val context: Context
) : SecondClassSource {
    override suspend fun query(
        date: LocalDate,
        start: LocalTime,
        end: LocalTime
    ): SecondClassQueryResult {
        val token = HduHelpTokenStore.load(context)
            ?: return SecondClassQueryResult.Unavailable("请先在设置里配置杭电助手令牌")
        return runCatching {
            val slotStart = date.atTime(start)
            val slotEnd = date.atTime(end)
            SecondClassQueryResult.Success(
                HduHelpSecondClassApi.listOpen(token)
                    .filter { activity ->
                        val aStart = activity.start ?: return@filter false
                        val aEnd = activity.end ?: return@filter false
                        aStart.toLocalDate() == date &&
                            aStart < slotEnd && aEnd > slotStart
                    }
                    .sortedBy { it.start }
            )
        }.getOrElse { error ->
            SecondClassQueryResult.Unavailable(
                "二课接口请求失败：${error.message ?: "网络异常"}"
            )
        }
    }

    suspend fun fetchAvailableActivities(): SecondClassQueryResult {
        val token = HduHelpTokenStore.load(context)
            ?: return SecondClassQueryResult.Unavailable("请先在设置里配置杭电助手令牌")
        return runCatching {
            SecondClassQueryResult.Success(
                HduHelpSecondClassApi.listOpen(token).sortedBy { it.start }
            )
        }.getOrElse { error ->
            SecondClassQueryResult.Unavailable(
                "二课接口请求失败：${error.message ?: "网络异常"}"
            )
        }
    }

    suspend fun fetchJoinedActivities(): SecondClassQueryResult {
        val token = HduHelpTokenStore.load(context)
            ?: return SecondClassQueryResult.Unavailable("请先在设置里配置杭电助手令牌")
        return runCatching {
            SecondClassQueryResult.Success(HduHelpSecondClassApi.listMine(token))
        }.getOrElse { error ->
            SecondClassQueryResult.Unavailable(
                "二课接口请求失败：${error.message ?: "网络异常"}"
            )
        }
    }
}
