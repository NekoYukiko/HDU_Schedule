package com.schedule.hdu

import com.schedule.hdu.data.xuexitong.HomeworkTodoMerger
import com.schedule.hdu.model.HomeworkKind
import com.schedule.hdu.model.HomeworkTask
import com.schedule.hdu.model.TodoImportance
import com.schedule.hdu.model.TodoItem
import com.schedule.hdu.model.TodoSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class HomeworkTodoMergerTest {

    private val now: LocalDateTime = LocalDateTime.of(2026, 11, 29, 12, 0)

    private fun task(
        id: String = "cx:1:1001",
        course: String = "高等数学",
        title: String = "第三章作业",
        deadline: LocalDateTime = now.plusHours(10),
        submitted: Boolean = false,
        kind: HomeworkKind = HomeworkKind.WORK
    ) = HomeworkTask(
        externalId = id,
        courseName = course,
        title = title,
        deadline = deadline,
        submitted = submitted,
        kind = kind
    )

    @Test
    fun `过期任务直接跳过`() {
        val outcome = HomeworkTodoMerger.merge(
            emptyList(),
            listOf(task(deadline = now.minusDays(3))),
            now
        )

        assertEquals(0, outcome.added)
        assertEquals(1, outcome.skippedExpired)
    }

    @Test
    fun `未提交且未过期时新建待办`() {
        val outcome = HomeworkTodoMerger.merge(emptyList(), listOf(task()), now)

        assertEquals(1, outcome.added)
        val todo = outcome.todos.single()
        assertEquals("高等数学作业", todo.title)
        assertEquals(TodoSource.XUEXITONG, todo.source)
        assertEquals("cx:1:1001", todo.externalId)
        assertEquals(TodoImportance.RED, todo.importance)
        assertEquals(now.plusHours(10).toLocalDate(), todo.date)
        assertEquals(now.plusHours(10).toLocalTime(), todo.time)
        assertFalse(todo.completed)
    }

    @Test
    fun `同步作业一律标红`() {
        assertEquals(TodoImportance.RED, HomeworkTodoMerger.importanceFor(now.plusHours(20), now))
        assertEquals(TodoImportance.RED, HomeworkTodoMerger.importanceFor(now.plusHours(50), now))
        assertEquals(TodoImportance.RED, HomeworkTodoMerger.importanceFor(now.plusHours(120), now))
        assertEquals(TodoImportance.RED, HomeworkTodoMerger.importanceFor(now.plusDays(30), now))
        assertEquals(TodoImportance.RED, HomeworkTodoMerger.importanceFor(now.minusDays(3), now))
    }

    @Test
    fun `已提交的新任务不新建待办`() {
        val outcome = HomeworkTodoMerger.merge(
            emptyList(),
            listOf(task(submitted = true)),
            now
        )

        assertEquals(0, outcome.added)
        assertEquals(1, outcome.skippedSubmitted)
        assertTrue(outcome.todos.isEmpty())
    }

    @Test
    fun `已过截止且从没建过的不回溯`() {
        val outcome = HomeworkTodoMerger.merge(
            emptyList(),
            listOf(task(deadline = now.minusDays(2))),
            now
        )

        assertEquals(0, outcome.added)
        assertEquals(1, outcome.skippedExpired)
    }

    @Test
    fun `学习通侧提交后已有待办自动勾选`() {
        val existing = TodoItem(
            id = 7,
            title = "[高等数学] 第三章作业",
            date = now.toLocalDate(),
            time = now.toLocalTime(),
            importance = TodoImportance.RED,
            source = TodoSource.XUEXITONG,
            externalId = "cx:1:1001"
        )

        val outcome = HomeworkTodoMerger.merge(
            listOf(existing),
            listOf(task(submitted = true)),
            now
        )

        val todo = outcome.todos.single()
        assertTrue(todo.completed)
        assertTrue(todo.submittedRemotely)
        assertEquals(1, outcome.autoCompleted)
        assertEquals(0, outcome.added)
    }

    @Test
    fun `用户自己勾掉的完成状态不会被同步取消`() {
        val existing = TodoItem(
            id = 7,
            title = "[高等数学] 第三章作业",
            date = now.toLocalDate(),
            time = now.toLocalTime(),
            importance = TodoImportance.RED,
            completed = true,
            completedAt = 123L,
            source = TodoSource.XUEXITONG,
            externalId = "cx:1:1001"
        )

        val outcome = HomeworkTodoMerger.merge(listOf(existing), listOf(task()), now)

        val todo = outcome.todos.single()
        assertTrue(todo.completed)
        assertEquals(123L, todo.completedAt)
        assertEquals(0, outcome.updated)
        assertEquals(0, outcome.autoCompleted)
    }

    @Test
    fun `截止时间变化时更新同一条待办`() {
        val existing = TodoItem(
            id = 7,
            title = "[高等数学] 第三章作业",
            date = now.toLocalDate(),
            time = now.toLocalTime(),
            importance = TodoImportance.RED,
            source = TodoSource.XUEXITONG,
            externalId = "cx:1:1001"
        )
        val moved = task(deadline = now.plusDays(10))

        val outcome = HomeworkTodoMerger.merge(listOf(existing), listOf(moved), now)

        val todo = outcome.todos.single()
        assertEquals(7L, todo.id)
        assertEquals(now.plusDays(10).toLocalDate(), todo.date)
        assertEquals(TodoImportance.RED, todo.importance)
        assertEquals(1, outcome.updated)
        assertEquals(0, outcome.added)
    }

    @Test
    fun `重复同步同一批任务不会产生重复待办`() {
        val tasks = listOf(
            task(),
            task(id = "cx:2:2002", course = "大学物理", title = "实验报告", deadline = now.plusDays(2)),
            task(id = "cx:3:3003", course = "英语", title = "作文", deadline = now.plusDays(9))
        )
        val first = HomeworkTodoMerger.merge(emptyList(), tasks, now)
        assertEquals(3, first.added)

        val second = HomeworkTodoMerger.merge(first.todos, tasks, now)
        assertEquals(0, second.added)
        assertEquals(0, second.updated)
        assertEquals(3, second.todos.size)
    }

    @Test
    fun `考试和网课在标题里带类型后缀`() {
        val outcome = HomeworkTodoMerger.merge(
            emptyList(),
            listOf(
                task(id = "cx:9:1", title = "期中考试", kind = HomeworkKind.EXAM),
                task(id = "cx:9:2", title = "视频观看", kind = HomeworkKind.COURSEWARE)
            ),
            now
        )

        val titles = outcome.todos.map { it.title }
        assertTrue(titles.contains("高等数学考试"))
        assertTrue(titles.contains("高等数学网课"))
    }

    @Test
    fun `手动待办原样保留`() {
        val manual = TodoItem(
            id = 1,
            title = "买电池",
            date = now.toLocalDate(),
            time = now.toLocalTime(),
            importance = TodoImportance.GREEN
        )

        val outcome = HomeworkTodoMerger.merge(listOf(manual), listOf(task()), now)

        assertEquals(2, outcome.todos.size)
        assertEquals(manual, outcome.todos.first { it.id == 1L })
    }
}
