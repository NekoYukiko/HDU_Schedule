package com.schedule.hdu.model

import java.time.LocalDate
import java.time.LocalTime

enum class TodoImportance { RED, YELLOW, GREEN, PURPLE }

enum class TodoRepeat { NONE, DAILY, WEEKLY, EBBINGHAUS, WEEKDAYS }

/** 待办来源。只有 MANUAL 的条目是用户自己建的；XUEXITONG 的条目跟着同步走。 */
enum class TodoSource { MANUAL, XUEXITONG }

data class TodoDraft(
    val title: String,
    val date: LocalDate,
    val time: LocalTime,
    val importance: TodoImportance
)

data class TodoItem(
    val id: Long,
    val title: String,
    val date: LocalDate,
    val time: LocalTime,
    val importance: TodoImportance,
    val completed: Boolean = false,
    val completedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    /** 来源；旧数据没有这个字段时按 MANUAL 处理。 */
    val source: TodoSource = TodoSource.MANUAL,
    /** 学习通任务去重键，手动创建的待办为 null。 */
    val externalId: String? = null,
    /** 学习通侧已提交：显示"已提交"灰标，不计入未完成。 */
    val submittedRemotely: Boolean = false
) {
    val isHomework: Boolean
        get() = source == TodoSource.XUEXITONG
}
