package com.schedule.hdu.model

import java.time.LocalDateTime

/**
 * 学习通任务的类型。同一个任务列表里混着作业、考试和网课截止，
 * 显示时用这里的 label 区分，避免"期中考试"被当成普通作业。
 */
enum class HomeworkKind(val label: String) {
    WORK("作业"),
    EXAM("考试"),
    COURSEWARE("网课")
}

/**
 * 一条从学习通同步下来的截止任务。
 *
 * [externalId] 是去重键，形如 `cx:<courseId>:<taskId>`。
 * 同步只读：[submitted] 只用来决定"标灰已提交"还是"进待办"，
 * 本 App 不会交作业、不会提交任何东西。
 */
data class HomeworkTask(
    val externalId: String,
    val courseName: String,
    val title: String,
    val deadline: LocalDateTime,
    val submitted: Boolean,
    val kind: HomeworkKind = HomeworkKind.WORK,
    val detailUrl: String = ""
)

/**
 * 一次同步的结果摘要，用于在界面上如实告诉用户做了什么、跳过了什么。
 * 不给"同步成功"这种模糊话术。
 */
data class HomeworkSyncSummary(
    val added: Int = 0,
    val updated: Int = 0,
    val autoCompleted: Int = 0,
    val skippedSubmitted: Int = 0,
    val skippedExpired: Int = 0
) {
    fun describe(): String {
        val parts = mutableListOf<String>()
        if (added > 0) parts.add("新增 $added 项")
        if (updated > 0) parts.add("更新 $updated 项")
        if (autoCompleted > 0) parts.add("标为已提交 $autoCompleted 项")
        if (skippedSubmitted > 0) parts.add("跳过已提交 $skippedSubmitted 项")
        if (skippedExpired > 0) parts.add("跳过已过期 $skippedExpired 项")
        return if (parts.isEmpty()) "没有变化" else parts.joinToString("，")
    }
}
