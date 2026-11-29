package com.schedule.hdu.data.xuexitong

import com.schedule.hdu.model.HomeworkKind
import com.schedule.hdu.model.HomeworkTask
import com.schedule.hdu.model.TodoImportance
import com.schedule.hdu.model.TodoItem
import com.schedule.hdu.model.TodoSource
import java.time.LocalDateTime

/**
 * 把学习通任务合并进待办列表。纯函数，不碰 Android API，便于单测。
 *
 * 规则（与 cyz 审过的方案一致）：
 * 1. 已提交的任务不新建待办，只在界面上算"已提交"计数；
 * 2. 已经建过待办、但学习通显示已提交的，自动勾选完成并打上 submittedRemotely；
 * 3. 用户自己勾掉的完成状态永远不反向取消（不复活已完成的事）；
 * 4. 已过截止时间且从没建过待办的任务直接跳过，不回溯塞历史；
 * 5. 已存在且仍未提交的任务，用新的截止时间、标题和自动重要程度覆盖。
 */
object HomeworkTodoMerger {

    data class Outcome(
        val todos: List<TodoItem>,
        val added: Int,
        val updated: Int,
        val autoCompleted: Int,
        val skippedSubmitted: Int,
        val skippedExpired: Int
    )

    /** 学习通同步的作业/考试/网课统一按最高优先级处理，全部标红。 */
    fun importanceFor(deadline: LocalDateTime, now: LocalDateTime): TodoImportance {
        return TodoImportance.RED
    }

    fun titleFor(task: HomeworkTask): String {
        val base = task.courseName.ifBlank { task.title.ifBlank { "学习通" } }
        val suffix = when (task.kind) {
            HomeworkKind.WORK -> "作业"
            HomeworkKind.EXAM -> "考试"
            HomeworkKind.COURSEWARE -> "网课"
        }
        return if (base.endsWith(suffix)) base else base + suffix
    }

    fun merge(
        existing: List<TodoItem>,
        tasks: List<HomeworkTask>,
        now: LocalDateTime
    ): Outcome {
        val byExternalId = existing
            .filter { it.externalId != null }
            .associateBy { it.externalId!! }
        val merged = LinkedHashMap<Long, TodoItem>()
        existing.forEach { merged[it.id] = it }

        var nextId = (existing.maxOfOrNull { it.id } ?: 0L) + 1L
        var added = 0
        var updated = 0
        var autoCompleted = 0
        var skippedSubmitted = 0
        var skippedExpired = 0

        tasks.distinctBy { it.externalId }.forEach { task ->
            val current = byExternalId[task.externalId]
            if (current == null) {
                if (task.submitted) {
                    skippedSubmitted++
                } else if (!task.deadline.isAfter(now)) {
                    // 截止时间已经过去：不往待办里塞过期条目（cyz 明确要求直接不添加）。
                    skippedExpired++
                } else {
                    merged[nextId] = TodoItem(
                        id = nextId,
                        title = titleFor(task),
                        date = task.deadline.toLocalDate(),
                        time = task.deadline.toLocalTime(),
                        importance = importanceFor(task.deadline, now),
                        source = TodoSource.XUEXITONG,
                        externalId = task.externalId
                    )
                    nextId++
                    added++
                }
                return@forEach
            }

            if (task.submitted) {
                if (current.completed) return@forEach
                merged[current.id] = current.copy(
                    title = titleFor(task),
                    importance = TodoImportance.RED,
                    completed = true,
                    completedAt = System.currentTimeMillis(),
                    submittedRemotely = true
                )
                autoCompleted++
                return@forEach
            }

            if (current.completed) return@forEach

            val next = current.copy(
                title = titleFor(task),
                date = task.deadline.toLocalDate(),
                time = task.deadline.toLocalTime(),
                importance = importanceFor(task.deadline, now)
            )
            if (next != current) {
                merged[current.id] = next
                updated++
            }
        }

        return Outcome(
            todos = merged.values.sortedBy { it.id },
            added = added,
            updated = updated,
            autoCompleted = autoCompleted,
            skippedSubmitted = skippedSubmitted,
            skippedExpired = skippedExpired
        )
    }
}
