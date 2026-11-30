package com.schedule.hdu.data

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.schedule.hdu.data.ics.IcsTextSanitizer
import com.schedule.hdu.data.xuexitong.HomeworkTodoMerger
import com.schedule.hdu.model.Course
import com.schedule.hdu.model.CourseWithSessions
import com.schedule.hdu.model.IcsSubscription
import com.schedule.hdu.model.RepeatType
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.model.Session
import com.schedule.hdu.model.Term
import com.schedule.hdu.model.TodoImportance
import com.schedule.hdu.model.TodoDraft
import com.schedule.hdu.model.TodoItem
import com.schedule.hdu.model.TodoSource
import com.schedule.hdu.model.HomeworkTask
import com.schedule.hdu.model.HomeworkSyncSummary
import com.schedule.hdu.ui.widget.TodayTimetableWidgetProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 本机 JSON 存储：数据量很小（一学期几十门课），先把 CRUD 和持久化做稳。
 * 写入采用临时文件替换，避免写到一半留下半个 JSON。
 * 后续如果要 .ics/截图导入，可以把这里替换成 Room，UI 不用变。
 */
class TimetableStore(context: Context, private val preferences: TimetablePreferences) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "timetable.json")

    data class Snapshot(
        val terms: List<Term>,
        val currentTermId: Long,
        val courses: List<CourseWithSessions>,
        val subscriptions: List<IcsSubscription> = emptyList(),
        val todos: List<TodoItem> = emptyList()
    ) {
        val term: Term
            get() = terms.firstOrNull { it.id == currentTermId } ?: terms.first()
    }

    fun loadOrSeed(): Snapshot {
        read()?.let { snapshot ->            val cleanedCourses = snapshot.courses
                .filterNot { it.course.isSample }
                .map { item ->
                    val cleanNote = IcsTextSanitizer.stripCreatorFooter(item.course.note)
                    if (cleanNote == item.course.note) {
                        item
                    } else {
                        item.copy(course = item.course.copy(note = cleanNote))
                    }
                }
            if (cleanedCourses != snapshot.courses) {
                val cleaned = snapshot.copy(courses = cleanedCourses)
                save(cleaned)
                return cleaned
            }
            return snapshot
        }
        return seed()
    }

    /** 删除本地课表/待办 JSON，并重新生成一个空学期。 */
    fun clearAll(): Snapshot {
        file.delete()
        File(file.parentFile, "${file.name}.tmp").delete()
        return seed()
    }

    fun addCourse(current: Snapshot, course: Course, session: Session): Snapshot {
        val courseId = nextCourseId(current.courses)
        val sessionId = nextSessionId(current.courses)
        val newCourse = course.copy(id = courseId)
        val newSession = session.copy(id = sessionId, courseId = courseId)
        val updated = current.copy(
            courses = current.courses + CourseWithSessions(newCourse, listOf(newSession))
        )
        save(updated)
        return updated
    }

    fun updateCourse(current: Snapshot, course: Course, session: Session): Snapshot {
        val existing = current.courses.firstOrNull { it.course.id == course.id }
            ?: return current
        val updatedCourse = course.copy(termId = current.term.id)
        val updatedSession = session.copy(
            id = existing.sessions.firstOrNull()?.id ?: nextSessionId(current.courses),
            courseId = course.id
        )
        val updated = current.copy(
            courses = current.courses.map {
                if (it.course.id == course.id) CourseWithSessions(updatedCourse, listOf(updatedSession))
                else it
            }
        )
        save(updated)
        return updated
    }

    fun updateCourseReminders(current: Snapshot, enabledCourseIds: Set<Long>): Snapshot {
        val updated = current.copy(
            courses = current.courses.map { item ->
                item.copy(
                    course = item.course.copy(
                        reminderEnabled = item.course.id in enabledCourseIds
                    )
                )
            }
        )
        save(updated)
        return updated
    }

    fun deleteCourse(current: Snapshot, courseId: Long): Snapshot {        val updated = current.copy(
            courses = current.courses.filterNot { it.course.id == courseId }
        )
        save(updated)
        return updated
    }

    fun deleteCourses(current: Snapshot, courseIds: Set<Long>): Snapshot {
        if (courseIds.isEmpty()) return current
        val updated = current.copy(
            courses = current.courses.filterNot { it.course.id in courseIds }
        )
        save(updated)
        return updated
    }

    /**
     * 用杭电助手课表替换当前学期的旧杭电助手课程，保留手动/ICS/二课课程。
     */
    fun replaceHduHelpCourses(
        current: Snapshot,
        termId: Long,
        drafts: List<HduHelpCourseDraft>
    ): Snapshot {
        var nextCourseId = nextCourseId(current.courses)
        var nextSessionId = nextSessionId(current.courses)
        val kept = current.courses.filterNot {
            it.course.termId == termId &&
                it.course.icsUid?.startsWith("hduhelp:") == true
        }
        val imported = drafts.map { draft ->
            val courseId = nextCourseId++
            val course = com.schedule.hdu.model.Course(
                id = courseId,
                termId = termId,
                name = draft.name,
                teacher = draft.teacher,
                location = draft.location,
                color = draft.color,
                isSample = false,
                icsUid = "hduhelp:${draft.key}",
                note = "杭电助手课表同步",
                reminderEnabled = false
            )
            val sessions = draft.sessions.map { session ->
                session.copy(
                    id = nextSessionId++,
                    courseId = courseId
                )
            }
            CourseWithSessions(course, sessions)
        }
        val updated = current.copy(courses = kept + imported)
        save(updated)
        return updated
    }

    fun addTodo(current: Snapshot, title: String, date: LocalDate, time: LocalTime, importance: TodoImportance): Snapshot {
        val nextId = (current.todos.maxOfOrNull { it.id } ?: 0L) + 1L
        val todo = TodoItem(
            id = nextId,
            title = title,
            date = date,
            time = time,
            importance = importance
        )
        val updated = current.copy(todos = current.todos + todo)
        save(updated)
        return updated
    }

    fun addTodos(current: Snapshot, drafts: List<TodoDraft>): Snapshot {
        if (drafts.isEmpty()) return current
        var nextId = (current.todos.maxOfOrNull { it.id } ?: 0L) + 1L
        val newTodos = drafts.map { draft ->
            TodoItem(
                id = nextId++,
                title = draft.title,
                date = draft.date,
                time = draft.time,
                importance = draft.importance
            )
        }
        val updated = current.copy(todos = current.todos + newTodos)
        save(updated)
        return updated
    }

    /**
     * 学习通同步写入。按 externalId 去重：已有的更新截止时间与标题，
     * 学习通侧已提交的自动勾选，从没建过又已过期的任务不回溯。
     * 不删除任何已有待办，用户手动勾掉的完成状态不会被同步取消。
     */
    fun mergeHomework(
        current: Snapshot,
        tasks: List<HomeworkTask>
    ): Pair<Snapshot, HomeworkSyncSummary> {
        if (tasks.isEmpty()) return current to HomeworkSyncSummary()
        val outcome = HomeworkTodoMerger.merge(
            existing = current.todos,
            tasks = tasks,
            now = LocalDateTime.now()
        )
        val updated = current.copy(todos = outcome.todos)
        save(updated)
        return updated to HomeworkSyncSummary(
            added = outcome.added,
            updated = outcome.updated,
            autoCompleted = outcome.autoCompleted,
            skippedSubmitted = outcome.skippedSubmitted,
            skippedExpired = outcome.skippedExpired
        )
    }

    fun toggleTodo(current: Snapshot, todoId: Long): Snapshot {
        val updated = current.copy(
            todos = current.todos.map { todo ->
                if (todo.id == todoId) {
                    todo.copy(
                        completed = !todo.completed,
                        completedAt = if (todo.completed) 0L else System.currentTimeMillis()
                    )
                } else {
                    todo
                }
            }
        )
        save(updated)
        return updated
    }

    fun updateTodo(current: Snapshot, edited: TodoItem): Snapshot {
        val updated = current.copy(
            todos = current.todos.map { todo ->
                if (todo.id == edited.id) {
                    edited.copy(
                        source = todo.source,
                        externalId = todo.externalId,
                        submittedRemotely = todo.submittedRemotely,
                        completedAt = todo.completedAt,
                        createdAt = todo.createdAt
                    )
                } else {
                    todo
                }
            }
        )
        save(updated)
        return updated
    }

    data class ImportWriteResult(
        val snapshot: Snapshot,
        val added: Int,
        val updated: Int
    )

    /**
     * 导入写入：同一 icsUid 视为更新，保留原课程颜色（用户手动改过的颜色不会被导入覆盖）。
     * 不同 UID 一律新增；与手动课程冲突也保留双方。
     */
    fun importCourses(current: Snapshot, drafts: List<CourseWithSessions>): ImportWriteResult {
        var courseIdCursor = nextCourseId(current.courses)
        var sessionIdCursor = nextSessionId(current.courses)
        val working = current.courses.toMutableList()
        var added = 0
        var updated = 0

        drafts.forEach { draft ->
            val uid = draft.course.icsUid
            val existingIndex = if (uid.isNullOrBlank()) {
                -1
            } else {
                working.indexOfFirst { it.course.icsUid == uid }
            }
            if (existingIndex >= 0) {
                val existing = working[existingIndex]
                val course = draft.course.copy(
                    id = existing.course.id,
                    termId = current.term.id,
                    color = existing.course.color,
                    isSample = false,
                    subscriptionId = existing.course.subscriptionId,
                    reminderEnabled = existing.course.reminderEnabled,
                    reminderMinutes = existing.course.reminderMinutes
                )
                val sessions = draft.sessions.map {
                    it.copy(id = sessionIdCursor++, courseId = course.id)
                }
                working[existingIndex] = CourseWithSessions(course, sessions)
                updated++
            } else {
                val course = draft.course.copy(
                    id = courseIdCursor++,
                    termId = current.term.id,
                    isSample = false
                )
                val sessions = draft.sessions.map {
                    it.copy(id = sessionIdCursor++, courseId = course.id)
                }
                working.add(CourseWithSessions(course, sessions))
                added++
            }
        }

        val updatedSnapshot = current.copy(courses = working)
        save(updatedSnapshot)
        return ImportWriteResult(updatedSnapshot, added, updated)
    }

    fun addSubscription(
        current: Snapshot,
        name: String,
        url: String
    ): Pair<Snapshot, IcsSubscription> {
        val id = (current.subscriptions.maxOfOrNull { it.id } ?: 0L) + 1L
        val subscription = IcsSubscription(
            id = id,
            name = name.ifBlank { "订阅 $id" },
            url = url
        )
        val updated = current.copy(subscriptions = current.subscriptions + subscription)
        save(updated)
        return updated to subscription
    }

    fun deleteSubscription(current: Snapshot, subscriptionId: Long): Snapshot {
        val updated = current.copy(
            subscriptions = current.subscriptions.filterNot { it.id == subscriptionId },
            courses = current.courses.map { item ->
                if (item.course.subscriptionId == subscriptionId) {
                    CourseWithSessions(
                        item.course.copy(subscriptionId = null),
                        item.sessions
                    )
                } else {
                    item
                }
            }
        )
        save(updated)
        return updated
    }

    fun markSubscriptionChecked(
        current: Snapshot,
        subscription: IcsSubscription,
        etag: String?,
        lastModified: String?,
        error: String?,
        advanceSchedule: Boolean = true
    ): Snapshot {
        val updatedSub = subscription.copy(
            lastCheckedAt = if (advanceSchedule) System.currentTimeMillis() else subscription.lastCheckedAt,
            etag = etag ?: subscription.etag,
            lastModified = lastModified ?: subscription.lastModified,
            lastError = error
        )
        val updated = current.copy(
            subscriptions = current.subscriptions.map {
                if (it.id == subscription.id) updatedSub else it
            }
        )
        save(updated)
        return updated
    }

    /**
     * 订阅刷新写入：同 UID 更新，保留原颜色和课程 id，并把课程标记为来自该订阅。
     * 不自动删除源里消失的课程，避免误删用户改过的手动数据。
     */
    fun applySubscription(
        current: Snapshot,
        subscription: IcsSubscription,
        drafts: List<CourseWithSessions>,
        etag: String?,
        lastModified: String?
    ): ImportWriteResult {
        var courseIdCursor = nextCourseId(current.courses)
        var sessionIdCursor = nextSessionId(current.courses)
        val working = current.courses.toMutableList()
        var added = 0
        var updatedCount = 0

        drafts.forEach { draft ->
            val uid = draft.course.icsUid
            val existingIndex = if (uid.isNullOrBlank()) {
                -1
            } else {
                working.indexOfFirst { it.course.icsUid == uid }
            }
            if (existingIndex >= 0) {
                val existing = working[existingIndex]
                val course = draft.course.copy(
                    id = existing.course.id,
                    termId = current.term.id,
                    color = existing.course.color,
                    isSample = false,
                    subscriptionId = subscription.id,
                    reminderEnabled = existing.course.reminderEnabled,
                    reminderMinutes = existing.course.reminderMinutes
                )
                val sessions = draft.sessions.map {
                    it.copy(id = sessionIdCursor++, courseId = course.id)
                }
                working[existingIndex] = CourseWithSessions(course, sessions)
                updatedCount++
            } else {
                val course = draft.course.copy(
                    id = courseIdCursor++,
                    termId = current.term.id,
                    isSample = false,
                    subscriptionId = subscription.id
                )
                val sessions = draft.sessions.map {
                    it.copy(id = sessionIdCursor++, courseId = course.id)
                }
                working.add(CourseWithSessions(course, sessions))
                added++
            }
        }

        val updatedSub = subscription.copy(
            lastCheckedAt = System.currentTimeMillis(),
            etag = etag ?: subscription.etag,
            lastModified = lastModified ?: subscription.lastModified,
            lastError = null
        )
        val updatedSnapshot = current.copy(
            courses = working,
            subscriptions = current.subscriptions.map {
                if (it.id == subscription.id) updatedSub else it
            }
        )
        save(updatedSnapshot)
        return ImportWriteResult(updatedSnapshot, added, updatedCount)
    }

    fun addTerm(
        current: Snapshot,
        name: String,
        firstMonday: LocalDate,
        totalWeeks: Int
    ): Pair<Snapshot, Term> {
        val id = (current.terms.maxOfOrNull { it.id } ?: 0L) + 1L
        val term = Term(
            id = id,
            name = name.ifBlank { "学期 $id" },
            firstMonday = firstMonday,
            totalWeeks = totalWeeks,
            isSample = false
        )
        val updated = current.copy(
            terms = current.terms + term,
            currentTermId = id
        )
        save(updated)
        return updated to term
    }

    fun updateTerm(current: Snapshot, term: Term): Snapshot {
        val updated = current.copy(
            terms = current.terms.map { if (it.id == term.id) term else it }
        )
        save(updated)
        return updated
    }

    fun switchTerm(current: Snapshot, termId: Long): Snapshot {
        if (current.terms.none { it.id == termId }) return current
        val updated = current.copy(currentTermId = termId)
        save(updated)
        return updated
    }

    private fun seed(): Snapshot {
        val term = SampleTimetable.term()
        val snapshot = Snapshot(
            terms = listOf(term),
            currentTermId = term.id,
            courses = emptyList()
        )
        save(snapshot)
        return snapshot
    }

    private fun nextCourseId(courses: List<CourseWithSessions>): Long =
        (courses.maxOfOrNull { it.course.id } ?: 0L) + 1L

    private fun nextSessionId(courses: List<CourseWithSessions>): Long =
        (courses.flatMap { it.sessions }.maxOfOrNull { it.id } ?: 0L) + 1L

    private fun read(): Snapshot? {
        if (!file.exists()) return null
        return runCatching {
            val root = JSONObject(file.readText())
            val terms = mutableListOf<Term>()
            val termArray = root.optJSONArray("terms")
            if (termArray != null) {
                for (i in 0 until termArray.length()) {
                    terms.add(parseTerm(termArray.getJSONObject(i)))
                }
            } else {
                root.optJSONObject("term")?.let { terms.add(parseTerm(it)) }
            }
            require(terms.isNotEmpty()) { "没有学期数据" }
            val currentTermId = root.optLong("currentTermId", terms.first().id)
            val sessionsByCourse = mutableMapOf<Long, MutableList<Session>>()
            val sessionArray = root.optJSONArray("sessions") ?: JSONArray()
            for (i in 0 until sessionArray.length()) {
                val obj = sessionArray.getJSONObject(i)
                val session = Session(
                    id = obj.getLong("id"),
                    courseId = obj.getLong("courseId"),
                    repeatType = RepeatType.valueOf(obj.getString("repeatType")),
                    date = if (obj.isNull("date")) null else LocalDate.parse(obj.getString("date")),
                    dayOfWeek = obj.getInt("dayOfWeek"),
                    startPeriod = obj.getInt("startPeriod"),
                    endPeriod = obj.getInt("endPeriod"),
                    weeks = obj.getJSONArray("weeks").toIntSet(),
                    startTime = obj.optString("startTime", "")
                        .takeIf { it.isNotBlank() }
                        ?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
                    endTime = obj.optString("endTime", "")
                        .takeIf { it.isNotBlank() }
                        ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
                )
                sessionsByCourse.getOrPut(session.courseId) { mutableListOf() }.add(session)
            }
            val courses = mutableListOf<CourseWithSessions>()
            val courseArray = root.optJSONArray("courses") ?: JSONArray()
            for (i in 0 until courseArray.length()) {
                val obj = courseArray.getJSONObject(i)
                val course = Course(
                    id = obj.getLong("id"),
                    termId = obj.getLong("termId"),
                    name = obj.getString("name"),
                    teacher = obj.optString("teacher", ""),
                    location = obj.optString("location", ""),
                    color = Color(obj.getInt("color")),
                    isSample = obj.optBoolean("isSample", false),
                    icsUid = if (obj.isNull("icsUid")) null else obj.optString("icsUid").takeIf { it.isNotBlank() },
                    note = obj.optString("note", ""),
                    subscriptionId = if (obj.isNull("subscriptionId")) null else obj.optLong("subscriptionId"),
                    reminderEnabled = obj.optBoolean("reminderEnabled", false),
                    reminderMinutes = obj.optInt("reminderMinutes", 10).coerceIn(1, 120),
                    secondClassId = if (obj.isNull("secondClassId")) null
                    else obj.optString("secondClassId").takeIf { it.isNotBlank() },
                    secondClassJoined = obj.optBoolean("secondClassJoined", false)
                )
                courses.add(
                    CourseWithSessions(
                        course = course,
                        sessions = sessionsByCourse[course.id].orEmpty()
                    )
                )
            }
            val subscriptions = mutableListOf<IcsSubscription>()
            val subscriptionArray = root.optJSONArray("subscriptions") ?: JSONArray()
            for (i in 0 until subscriptionArray.length()) {
                val obj = subscriptionArray.getJSONObject(i)
                subscriptions.add(
                    IcsSubscription(
                        id = obj.getLong("id"),
                        name = obj.optString("name", "订阅"),
                        url = obj.getString("url"),
                        lastCheckedAt = obj.optLong("lastCheckedAt", 0L),
                        etag = if (obj.isNull("etag")) null else obj.optString("etag").takeIf { it.isNotBlank() },
                        lastModified = if (obj.isNull("lastModified")) null else obj.optString("lastModified").takeIf { it.isNotBlank() },
                        lastError = if (obj.isNull("lastError")) null else obj.optString("lastError").takeIf { it.isNotBlank() }
                    )
                )
            }
            val todos = mutableListOf<TodoItem>()
            val todoArray = root.optJSONArray("todos") ?: JSONArray()
            for (i in 0 until todoArray.length()) {
                val obj = todoArray.getJSONObject(i)
                val date = runCatching { LocalDate.parse(obj.getString("date")) }.getOrNull() ?: continue
                val time = runCatching { LocalTime.parse(obj.getString("time")) }.getOrNull() ?: continue
                todos.add(
                    TodoItem(
                        id = obj.getLong("id"),
                        title = obj.optString("title", ""),
                        date = date,
                        time = time,
                        importance = runCatching {
                            TodoImportance.valueOf(obj.optString("importance", "GREEN"))
                        }.getOrDefault(TodoImportance.GREEN),
                        completed = obj.optBoolean("completed", false),
                        completedAt = obj.optLong("completedAt", 0L),
                        createdAt = obj.optLong("createdAt", 0L),
                        source = runCatching {
                            TodoSource.valueOf(obj.optString("source", "MANUAL"))
                        }.getOrDefault(TodoSource.MANUAL),
                        externalId = if (obj.isNull("externalId")) null
                        else obj.optString("externalId").takeIf { it.isNotBlank() },
                        submittedRemotely = obj.optBoolean("submittedRemotely", false)
                    )
                )
            }
            Snapshot(terms, currentTermId, courses, subscriptions, todos)
        }.onFailure {
            // 文件损坏时不崩溃：留一份现场，再按首次启动重新生成。
            runCatching {
                file.renameTo(File(appContext.filesDir, "timetable.corrupt.json"))
            }
        }.getOrNull()
    }

    private fun parseTerm(obj: JSONObject): Term = Term(
        id = obj.getLong("id"),
        name = obj.getString("name"),
        firstMonday = LocalDate.parse(obj.getString("firstMonday")),
        totalWeeks = obj.getInt("totalWeeks"),
        isSample = obj.optBoolean("isSample", true)
    )

    private fun save(snapshot: Snapshot) {
        val root = JSONObject()
        root.put("version", 1)
        val termArray = JSONArray()
        snapshot.terms.forEach { term ->
            termArray.put(
                JSONObject()
                    .put("id", term.id)
                    .put("name", term.name)
                    .put("firstMonday", term.firstMonday.toString())
                    .put("totalWeeks", term.totalWeeks)
                    .put("isSample", term.isSample)
            )
        }
        root.put("terms", termArray)
        root.put("currentTermId", snapshot.currentTermId)

        val courseArray = JSONArray()
        val sessionArray = JSONArray()
        snapshot.courses.forEach { item ->
            courseArray.put(
                JSONObject()
                    .put("id", item.course.id)
                    .put("termId", item.course.termId)
                    .put("name", item.course.name)
                    .put("teacher", item.course.teacher)
                    .put("location", item.course.location)
                    .put("color", item.course.color.toArgb())
                    .put("isSample", item.course.isSample)
                    .put("icsUid", item.course.icsUid ?: JSONObject.NULL)
                    .put("note", item.course.note)
                    .put("subscriptionId", item.course.subscriptionId ?: JSONObject.NULL)
                    .put("reminderEnabled", item.course.reminderEnabled)
                    .put("reminderMinutes", item.course.reminderMinutes)
                    .put("secondClassId", item.course.secondClassId ?: JSONObject.NULL)
                    .put("secondClassJoined", item.course.secondClassJoined)
            )
            item.sessions.forEach { session ->
                sessionArray.put(
                    JSONObject()
                        .put("id", session.id)
                        .put("courseId", session.courseId)
                        .put("repeatType", session.repeatType.name)
                        .put("date", session.date?.toString() ?: JSONObject.NULL)
                        .put("dayOfWeek", session.dayOfWeek)
                        .put("startPeriod", session.startPeriod)
                        .put("endPeriod", session.endPeriod)
                        .put("weeks", JSONArray(session.weeks.sorted()))
                        .apply {
                            session.startTime?.let { put("startTime", it.toString()) }
                            session.endTime?.let { put("endTime", it.toString()) }
                        }
                )
            }
        }
        root.put("courses", courseArray)
        root.put("sessions", sessionArray)

        val subscriptionArray = JSONArray()
        snapshot.subscriptions.forEach { sub ->
            subscriptionArray.put(
                JSONObject()
                    .put("id", sub.id)
                    .put("name", sub.name)
                    .put("url", sub.url)
                    .put("lastCheckedAt", sub.lastCheckedAt)
                    .put("etag", sub.etag ?: JSONObject.NULL)
                    .put("lastModified", sub.lastModified ?: JSONObject.NULL)
                    .put("lastError", sub.lastError ?: JSONObject.NULL)
            )
        }
        root.put("subscriptions", subscriptionArray)

        val todoArray = JSONArray()
        snapshot.todos.forEach { todo ->
            todoArray.put(
                JSONObject()
                    .put("id", todo.id)
                    .put("title", todo.title)
                    .put("date", todo.date.toString())
                    .put("time", todo.time.toString())
                    .put("importance", todo.importance.name)
                    .put("completed", todo.completed)
                    .put("completedAt", todo.completedAt)
                    .put("createdAt", todo.createdAt)
                    .put("source", todo.source.name)
                    .put("externalId", todo.externalId ?: JSONObject.NULL)
                    .put("submittedRemotely", todo.submittedRemotely)
            )
        }
        root.put("todos", todoArray)

        val text = root.toString()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            file.writeText(text)
            temp.delete()
        }
        runCatching { TodayTimetableWidgetProvider.refresh(appContext) }
    }

    private fun JSONArray.toIntSet(): Set<Int> =
        (0 until length()).map { getInt(it) }.toSet()
}
