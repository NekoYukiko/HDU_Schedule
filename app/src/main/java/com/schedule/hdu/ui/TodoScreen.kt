package com.schedule.hdu.ui

import android.app.DatePickerDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.data.xuexitong.XuexitongSyncProgress
import com.schedule.hdu.model.Term
import com.schedule.hdu.model.TodoDraft
import com.schedule.hdu.model.TodoImportance
import com.schedule.hdu.model.TodoItem
import com.schedule.hdu.model.TodoRepeat
import com.schedule.hdu.model.TodoSource
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

private val TodoRed = Color(0xFFE53935)
private val TodoYellow = Color(0xFFF9A825)
private val TodoGreen = Color(0xFF2E7D32)
private val TodoPurple = Color(0xFF7E57C2)
private val TodoPage = Color(0xFFF6F7F9)
private val TodoText = Color(0xFF20242A)
private val TodoMuted = Color(0xFF6B7480)
private val TodoDateFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd")

private enum class TodoView(val label: String) {
    DAY("日"),
    WEEK("周"),
    MONTH("月")
}

@Composable
fun TodoScreen(
    todos: List<TodoItem>,
    currentWeek: Int,
    term: Term,
    today: LocalDate,
    onAddTodos: (List<TodoDraft>) -> Unit,
    onToggle: (TodoItem) -> Unit,
    onUpdateTodo: (TodoItem) -> Unit = {},
    homeworkLoggedIn: Boolean = false,
    homeworkSyncEnabled: Boolean = true,
    homeworkSyncing: Boolean = false,
    homeworkLastSync: String? = null,
    onSyncHomework: () -> Unit = {}
) {
    var view by remember { mutableStateOf(TodoView.WEEK) }
    var anchorDate by remember { mutableStateOf(today) }
    var showQuadrantPicker by remember { mutableStateOf(false) }
    var selectedImportance by remember { mutableStateOf<TodoImportance?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showTextImport by remember { mutableStateOf(false) }
    var todoScreenshot by remember { mutableStateOf<Bitmap?>(null) }
    val context = LocalContext.current
    val screenshotPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()?.let { todoScreenshot = it }
        }
    }
    var detailTodo by remember { mutableStateOf<TodoItem?>(null) }
    var editTodo by remember { mutableStateOf<TodoItem?>(null) }
    val syncActive by XuexitongSyncProgress.active.collectAsState()
    val syncCurrent by XuexitongSyncProgress.current.collectAsState()
    val syncTotal by XuexitongSyncProgress.total.collectAsState()

    val weekStart = anchorDate.with(
        TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
    )
    val weekEnd = weekStart.plusDays(6)
    val weekNumber = term.weekOf(anchorDate)

    val scopeTodos = when (view) {
        TodoView.DAY -> todos.filter { it.date == anchorDate }
        TodoView.WEEK -> todos.filter { !it.date.isBefore(weekStart) && !it.date.isAfter(weekEnd) }
        TodoView.MONTH -> todos.filter {
            it.date.year == anchorDate.year && it.date.monthValue == anchorDate.monthValue
        }
    }
    val pendingCount = scopeTodos.count { !it.completed }

    if (showQuadrantPicker) {
        QuadrantPickerDialog(
            onDismiss = { showQuadrantPicker = false },
            onSelect = { importance ->
                selectedImportance = importance
                showQuadrantPicker = false
                showAddMenu = true
            }
        )
    }

    if (showAddMenu) {
        TodoAddMethodDialog(
            importance = selectedImportance ?: TodoImportance.GREEN,
            onDismiss = {
                showAddMenu = false
                selectedImportance = null
            },
            onManual = { showAddMenu = false; showAddDialog = true },
            onText = { showAddMenu = false; showTextImport = true },
            onScreenshot = { showAddMenu = false; screenshotPicker.launch("image/*") }
        )
    }

    if (showTextImport) {
        TodoTextImportDialog(
            today = today,
            defaultImportance = selectedImportance ?: TodoImportance.GREEN,
            onDismiss = {
                showTextImport = false
                selectedImportance = null
            },
            onSave = { drafts ->
                onAddTodos(drafts)
                showTextImport = false
                selectedImportance = null
            }
        )
    }

    todoScreenshot?.let { bitmap ->
        TodoScreenshotImportDialog(
            bitmap = bitmap,
            today = today,
            defaultImportance = selectedImportance ?: TodoImportance.GREEN,
            onDismiss = {
                todoScreenshot = null
                selectedImportance = null
            },
            onSave = { drafts ->
                onAddTodos(drafts)
                todoScreenshot = null
                selectedImportance = null
            }
        )
    }

    if (showAddDialog) {
        AddTodoDialog(
            weekStart = weekStart,
            today = anchorDate,
            initialDate = if (view == TodoView.DAY) anchorDate else today,
            initialImportance = selectedImportance ?: TodoImportance.GREEN,
            onDismiss = {
                showAddDialog = false
                selectedImportance = null
            },
            onSave = { drafts ->
                onAddTodos(drafts)
                showAddDialog = false
                selectedImportance = null
            }
        )
    }

    detailTodo?.let { todo ->
        TodoDetailDialog(
            todo = todo,
            onDismiss = { detailTodo = null },
            onToggle = {
                onToggle(todo)
                detailTodo = null
            },
            onEdit = {
                detailTodo = null
                editTodo = todo
            }
        )
    }

    editTodo?.let { todo ->
        TodoEditDialog(
            todo = todo,
            onDismiss = { editTodo = null },
            onSave = { edited ->
                onUpdateTodo(edited)
                editTodo = null
            }
        )
    }

    fun shift(delta: Int) {
        when (view) {
            TodoView.DAY -> anchorDate = anchorDate.plusDays(delta.toLong())
            TodoView.WEEK -> {
                val nextWeek = (term.weekOf(anchorDate) + delta)
                    .coerceIn(1, term.totalWeeks)
                anchorDate = term.mondayOfWeek(nextWeek)
            }
            TodoView.MONTH -> anchorDate = anchorDate.plusMonths(delta.toLong())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TodoPage)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (view) {
                                TodoView.DAY ->
                                    "${anchorDate.format(TodoDateFormatter)} ${weekdayName(anchorDate)}"
                                TodoView.WEEK ->
                                    "${weekStart.format(TodoDateFormatter)} -- ${weekEnd.format(TodoDateFormatter)}"
                                TodoView.MONTH ->
                                    "${anchorDate.year}年${anchorDate.monthValue}月"
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TodoText
                        )
                        Text(
                            text = when (view) {
                                TodoView.DAY -> "未完成 $pendingCount 项"
                                TodoView.WEEK -> "第 $weekNumber 周 · 未完成 $pendingCount 项"
                                TodoView.MONTH -> "未完成 $pendingCount 项"
                            },
                            fontSize = 10.sp,
                            color = TodoMuted
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { shift(-1) },
                            modifier = Modifier.width(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("‹", fontSize = 20.sp)
                        }
                        Box(
                            modifier = Modifier.width(52.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val isCurrent = when (view) {
                                TodoView.DAY -> anchorDate == today
                                TodoView.WEEK -> term.weekOf(anchorDate) == currentWeek
                                TodoView.MONTH ->
                                    anchorDate.year == today.year &&
                                        anchorDate.monthValue == today.monthValue
                            }
                            if (!isCurrent) {
                                TextButton(
                                    onClick = { anchorDate = today },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(
                                        when (view) {
                                            TodoView.DAY -> "今天"
                                            TodoView.WEEK -> "本周"
                                            TodoView.MONTH -> "本月"
                                        },
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                        TextButton(
                            onClick = { shift(1) },
                            modifier = Modifier.width(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("›", fontSize = 20.sp)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
                        .width(150.dp)
                        .height(32.dp)
                        .background(Color(0xFFF2F3F5), RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFFE7EAF0), RoundedCornerShape(16.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TodoView.values().forEach { item ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    if (view == item) Color.White else Color.Transparent,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { view = item },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                item.label,
                                fontSize = 11.sp,
                                color = if (view == item) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    TodoMuted
                                },
                                fontWeight = if (view == item) {
                                    FontWeight.Medium
                                } else {
                                    FontWeight.Normal
                                }
                            )
                        }
                    }
                }

                if (view == TodoView.WEEK) {
                    WeekdayHeader(
                        weekStart = weekStart,
                        today = today,
                        showTimeGutter = false
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val showSyncProgress = homeworkSyncing || syncActive
                    TextButton(
                        onClick = onSyncHomework,
                        enabled = !showSyncProgress && homeworkSyncEnabled,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            text = when {
                                !homeworkSyncEnabled -> "已关闭同步"
                                showSyncProgress -> "同步中…"
                                homeworkLoggedIn -> "同步"
                                else -> "配置令牌"
                            },
                            fontSize = 11.sp
                        )
                    }
                    if (showSyncProgress) {
                        Spacer(Modifier.width(4.dp))
                        SyncProgressLine(
                            progress = if (syncTotal > 0) {
                                syncCurrent.toFloat() / syncTotal
                            } else {
                                null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (syncTotal > 0) {
                                "$syncCurrent/$syncTotal"
                            } else {
                                "读取中"
                            },
                            fontSize = 9.sp,
                            color = TodoMuted,
                            maxLines = 1
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = homeworkLastSync?.let { "同步时间 $it" } ?: "同步时间",
                            fontSize = 9.sp,
                            color = TodoMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (view) {
                    TodoView.DAY -> DayTodoList(
                        date = anchorDate,
                        todos = todos.filter { it.date == anchorDate },
                        onToggle = onToggle,
                        onOpenDetail = { detailTodo = it }
                    )
                    TodoView.WEEK -> WeekTodoBoard(
                        weekStart = weekStart,
                        today = today,
                        todos = todos,
                        onToggle = onToggle
                    )
                    TodoView.MONTH -> MonthTodoGrid(
                        monthDate = anchorDate,
                        today = today,
                        todos = todos,
                        onSelectDay = { date ->
                            anchorDate = date
                            view = TodoView.DAY
                        }
                    )
                }
            }
        }

        AddActionButton(
            text = "添加待办",
            onClick = { showQuadrantPicker = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(start = 20.dp, end = 20.dp, bottom = 100.dp)
        )
    }
}

@Composable
private fun DayTodoList(
    date: LocalDate,
    todos: List<TodoItem>,
    onToggle: (TodoItem) -> Unit,
    onOpenDetail: (TodoItem) -> Unit
) {
    val pending = todos.filter { !it.completed }.sortedWith(todoComparator)
    val completed = todos.filter { it.completed }.sortedByDescending { it.completedAt }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text("待办", fontSize = 11.sp, color = TodoMuted)
        Spacer(Modifier.height(4.dp))
        if (pending.isEmpty()) {
            Text(
                "这一天还没有待办。",
                fontSize = 12.sp,
                color = TodoMuted,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        pending.forEach { todo ->
            TodoListRow(
                todo = todo,
                onToggle = { onToggle(todo) },
                onOpenDetail = { onOpenDetail(todo) }
            )
            Spacer(Modifier.height(6.dp))
        }
        if (completed.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("完成区", fontSize = 11.sp, color = TodoMuted)
            Spacer(Modifier.height(4.dp))
            completed.forEach { todo ->
                TodoListRow(
                    todo = todo,
                    onToggle = { onToggle(todo) },
                    onOpenDetail = { onOpenDetail(todo) }
                )
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun TodoListRow(
    todo: TodoItem,
    onToggle: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val color = importanceColor(todo.importance)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (todo.completed) Color(0xFFEDEEF1) else Color.White,
                RoundedCornerShape(10.dp)
            )
            .border(
                1.dp,
                if (todo.completed) Color(0xFFE2E4E8) else color.copy(alpha = 0.45f),
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onOpenDetail)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .border(
                    1.5.dp,
                    if (todo.completed) Color(0xFF9AA0A8) else color,
                    CircleShape
                )
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            if (todo.completed) {
                TodoCheckMark(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(30.dp)
                .background(
                    if (todo.completed) Color(0xFFB0B4BA) else color,
                    RoundedCornerShape(2.dp)
                )
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                todo.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (todo.completed) Color(0xFF8A9098) else TodoText,
                textDecoration = if (todo.completed) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    append(todo.time.format(DateTimeFormatter.ofPattern("HH:mm")))
                    append(" · ")
                    append(importanceLabel(todo.importance))
                    if (todo.submittedRemotely) append(" · 已提交")
                },
                fontSize = 10.sp,
                color = if (todo.completed) Color(0xFF9AA0A8) else TodoMuted
            )
        }
    }
}

@Composable
private fun WeekTodoBoard(
    weekStart: LocalDate,
    today: LocalDate,
    todos: List<TodoItem>,
    onToggle: (TodoItem) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(horizontal = 4.dp)
    ) {
        for (day in 1..7) {
            val date = weekStart.plusDays((day - 1).toLong())
            val dayTodos = todos.filter { it.date == date }.sortedWith(todoComparator)
            val pending = dayTodos.filter { !it.completed }
            val completed = dayTodos.filter { it.completed }.sortedByDescending { it.completedAt }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 1.dp)
                    .background(
                        if (date == today) MaterialTheme.colorScheme.primary.copy(alpha = 0.04f)
                        else Color.Transparent,
                        RoundedCornerShape(5.dp)
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (dayTodos.isEmpty()) {
                    Text(
                        "—",
                        fontSize = 10.sp,
                        color = TodoMuted.copy(alpha = 0.4f),
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                pending.forEach { todo ->
                    WeeklyTodoCard(todo, onToggle = { onToggle(todo) })
                    Spacer(Modifier.height(3.dp))
                }
                if (completed.isNotEmpty()) {
                    Text(
                        "完成",
                        fontSize = 8.sp,
                        color = TodoMuted,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                    completed.forEach { todo ->
                        WeeklyTodoCard(todo, onToggle = { onToggle(todo) })
                        Spacer(Modifier.height(3.dp))
                    }
                }
                Spacer(Modifier.height(96.dp))
            }
        }
    }
}

@Composable
private fun MonthTodoGrid(
    monthDate: LocalDate,
    today: LocalDate,
    todos: List<TodoItem>,
    onSelectDay: (LocalDate) -> Unit
) {
    val monthStart = monthDate.withDayOfMonth(1)
    val firstMonday = monthStart.with(
        TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    fontSize = 9.sp,
                    color = TodoMuted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        for (week in 0..5) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (day in 0..6) {
                    val date = firstMonday.plusDays((week * 7 + day).toLong())
                    MonthDayCell(
                        date = date,
                        inCurrentMonth = date.monthValue == monthDate.monthValue,
                        isToday = date == today,
                        todos = todos.filter { it.date == date },
                        onSelect = { onSelectDay(date) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
        }
        Spacer(Modifier.height(106.dp))
    }
}

@Composable
private fun MonthDayCell(
    date: LocalDate,
    inCurrentMonth: Boolean,
    isToday: Boolean,
    todos: List<TodoItem>,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pending = todos.filter { !it.completed }.sortedWith(todoComparator)
    val hasCompleted = todos.any { it.completed }
    Surface(
        modifier = modifier
            .height(84.dp)
            .padding(horizontal = 1.dp)
            .clickable(enabled = inCurrentMonth, onClick = onSelect),
        shape = RoundedCornerShape(7.dp),
        color = when {
            isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            else -> Color.White
        },
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (inCurrentMonth) Color(0xFFE7EAF0) else Color.Transparent
        )
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                date.dayOfMonth.toString(),
                fontSize = 10.sp,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    !inCurrentMonth -> TodoMuted.copy(alpha = 0.35f)
                    isToday -> MaterialTheme.colorScheme.primary
                    else -> TodoText
                }
            )
            Spacer(Modifier.height(2.dp))
            pending.take(3).forEach { todo ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 1.dp)
                        .background(
                            importanceColor(todo.importance).copy(alpha = 0.16f),
                            RoundedCornerShape(2.dp)
                        )
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        todo.title,
                        fontSize = 7.sp,
                        lineHeight = 8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = TodoText
                    )
                }
            }
            if (pending.size > 3) {
                Text(
                    "+${pending.size - 3} 项",
                    fontSize = 7.sp,
                    color = TodoMuted
                )
            } else if (pending.isEmpty() && hasCompleted) {
                Text("已完成", fontSize = 7.sp, color = Color(0xFF9AA0A8))
            }
        }
    }
}

@Composable
private fun WeeklyTodoCard(todo: TodoItem, onToggle: () -> Unit) {
    val color = importanceColor(todo.importance)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (todo.completed) Color(0xFFEDEEF1) else Color.White,
                RoundedCornerShape(6.dp)
            )
            .border(
                1.dp,
                if (todo.completed) Color(0xFFE2E4E8) else color.copy(alpha = 0.45f),
                RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 3.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .border(
                        1.2.dp,
                        if (todo.completed) Color(0xFF9AA0A8) else color,
                        CircleShape
                    )
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                if (todo.completed) {
                    TodoCheckMark(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.5.dp)
                    )
                }
            }
            Spacer(Modifier.width(3.dp))
            Text(
                todo.time.format(DateTimeFormatter.ofPattern("HH:mm")),
                fontSize = 8.sp,
                color = if (todo.completed) Color(0xFF9AA0A8) else TodoMuted
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            todo.title,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (todo.completed) Color(0xFF8A9098) else TodoText,
            textDecoration = if (todo.completed) TextDecoration.LineThrough else null,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            importanceLabel(todo.importance),
            fontSize = 7.sp,
            lineHeight = 8.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (todo.completed) Color(0xFF9AA0A8) else color
        )
    }
}

@Composable
fun QuadrantPickerDialog(
    onDismiss: () -> Unit,
    onSelect: (TodoImportance) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择重要程度") },
        text = {
            Column {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuadrantCard(
                        importance = TodoImportance.YELLOW,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(TodoImportance.YELLOW) }
                    )
                    QuadrantCard(
                        importance = TodoImportance.RED,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(TodoImportance.RED) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuadrantCard(
                        importance = TodoImportance.GREEN,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(TodoImportance.GREEN) }
                    )
                    QuadrantCard(
                        importance = TodoImportance.PURPLE,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(TodoImportance.PURPLE) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun QuadrantCard(
    importance: TodoImportance,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val color = importanceColor(importance)
    Surface(
        modifier = modifier
            .height(74.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            color.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(color, CircleShape)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    quadrantLabel(importance),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TodoText
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
fun AddTodoDialog(
    weekStart: LocalDate,
    today: LocalDate,
    initialDate: LocalDate = today,
    initialImportance: TodoImportance = TodoImportance.GREEN,
    onDismiss: () -> Unit,
    onSave: (List<TodoDraft>) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(initialDate) }
    var endDate by remember { mutableStateOf(initialDate.plusDays(7)) }
    var timeText by remember {
        mutableStateOf(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
    }
    var repeat by remember { mutableStateOf(TodoRepeat.NONE) }
    var error by remember { mutableStateOf<String?>(null) }

    fun pickDate(isStart: Boolean) {
        val base = if (isStart) startDate else endDate
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val picked = LocalDate.of(year, month + 1, day)
                if (isStart) {
                    startDate = picked
                    if (endDate.isBefore(picked)) endDate = picked.plusDays(7)
                } else {
                    endDate = picked
                }
                error = null
            },
            base.year,
            base.monthValue - 1,
            base.dayOfMonth
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加待办") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(importanceColor(initialImportance), CircleShape)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        quadrantLabel(initialImportance),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("待办内容") }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField(
                        label = "开始日期",
                        date = startDate,
                        modifier = Modifier.weight(1f),
                        onClick = { pickDate(true) }
                    )
                    DateField(
                        label = "结束日期",
                        date = endDate,
                        modifier = Modifier.weight(1f),
                        onClick = { pickDate(false) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { timeText = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("时间（HH:mm）") }
                )
                Spacer(Modifier.height(8.dp))
                Text("重复", fontSize = 11.sp, color = TodoMuted)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            TodoRepeat.NONE,
                            TodoRepeat.DAILY,
                            TodoRepeat.WEEKLY
                        ).forEach { item ->
                            RepeatChip(item, repeat) {
                                repeat = it
                                if (endDate.isBefore(startDate)) {
                                    endDate = startDate.plusDays(7)
                                }
                                error = null
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            TodoRepeat.EBBINGHAUS,
                            TodoRepeat.WEEKDAYS
                        ).forEach { item ->
                            RepeatChip(item, repeat) {
                                repeat = it
                                if (endDate.isBefore(startDate)) {
                                    endDate = startDate.plusDays(7)
                                }
                                error = null
                            }
                        }
                    }
                }
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val clean = title.trim()
                val parsed = runCatching {
                    LocalTime.parse(timeText.trim(), DateTimeFormatter.ofPattern("H:mm"))
                }.getOrNull()
                when {
                    clean.isEmpty() -> error = "请填写待办内容"
                    parsed == null -> error = "时间格式应为 HH:mm"
                    endDate.isBefore(startDate) -> error = "结束日期不能早于开始日期"
                    else -> {
                        val dates = repeatDates(startDate, endDate, repeat)
                        if (dates.isEmpty()) {
                            error = "所选范围内没有符合重复规则的日期"
                        } else if (dates.size > 366) {
                            error = "生成的待办超过 366 条，请缩短日期范围"
                        } else {
                            onSave(
                                dates.map { date ->
                                    TodoDraft(
                                        title = clean,
                                        date = date,
                                        time = parsed,
                                        importance = initialImportance
                                    )
                                }
                            )
                        }
                    }
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun RepeatChip(
    item: TodoRepeat,
    selected: TodoRepeat,
    onSelect: (TodoRepeat) -> Unit
) {
    FilterChip(
        selected = selected == item,
        onClick = { onSelect(item) },
        label = { Text(repeatLabel(item), fontSize = 10.sp) }
    )
}

@Composable
private fun DateField(
    label: String,
    date: LocalDate,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(modifier = modifier) {
        Text(label, fontSize = 10.sp, color = TodoMuted)
        Spacer(Modifier.height(3.dp))
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 6.dp)
        ) {
            Text(
                "${date.year}.${date.monthValue}.${date.dayOfMonth}",
                fontSize = 10.sp
            )
        }
    }
}

private fun repeatLabel(repeat: TodoRepeat): String = when (repeat) {
    TodoRepeat.NONE -> "不重复"
    TodoRepeat.DAILY -> "每天"
    TodoRepeat.WEEKLY -> "每周"
    TodoRepeat.EBBINGHAUS -> "艾宾浩斯"
    TodoRepeat.WEEKDAYS -> "工作日"
}

private fun repeatDates(
    start: LocalDate,
    end: LocalDate,
    repeat: TodoRepeat
): List<LocalDate> {
    if (end.isBefore(start)) return emptyList()
    val dates = when (repeat) {
        TodoRepeat.NONE -> listOf(start)
        TodoRepeat.DAILY -> generateSequence(start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(end) }.toList()
        TodoRepeat.WEEKLY -> generateSequence(start) { it.plusWeeks(1) }
            .takeWhile { !it.isAfter(end) }.toList()
        TodoRepeat.WEEKDAYS -> generateSequence(start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(end) }
            .filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }
            .toList()
        TodoRepeat.EBBINGHAUS -> listOf(0, 1, 2, 4, 7, 15, 30, 60, 120, 240)
            .map { start.plusDays(it.toLong()) }
            .filter { !it.isAfter(end) }
            .distinct()
    }
    return dates.distinct().sorted()
}

@Composable
private fun SyncProgressLine(
    progress: Float?,
    modifier: Modifier = Modifier
) {
    val color = MaterialTheme.colorScheme.primary
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        if (progress != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        } else {
            val segmentWidth = maxWidth * 0.35f
            val transition = rememberInfiniteTransition(label = "syncProgress")
            val fraction by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1400, easing = LinearEasing)
                ),
                label = "syncFraction"
            )
            Box(
                modifier = Modifier
                    // 从左侧探出，尾部走到右边后下一轮从左边重新出来。
                    .offset(x = -segmentWidth + (maxWidth + segmentWidth) * fraction)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun TodoEditDialog(
    todo: TodoItem,
    onDismiss: () -> Unit,
    onSave: (TodoItem) -> Unit
) {
    val context = LocalContext.current
    var title by remember(todo.id) { mutableStateOf(todo.title) }
    var date by remember(todo.id) { mutableStateOf(todo.date) }
    var timeText by remember(todo.id) {
        mutableStateOf(todo.time.format(DateTimeFormatter.ofPattern("HH:mm")))
    }
    var importance by remember(todo.id) { mutableStateOf(todo.importance) }
    var error by remember { mutableStateOf<String?>(null) }

    fun pickDate() {
        DatePickerDialog(
            context,
            { _, year, month, day ->
                date = LocalDate.of(year, month + 1, day)
                error = null
            },
            date.year,
            date.monthValue - 1,
            date.dayOfMonth
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑待办") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("待办内容") }
                )
                Spacer(Modifier.height(8.dp))
                DateField(
                    label = "日期",
                    date = date,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { pickDate() }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { timeText = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("时间（HH:mm）") }
                )
                Spacer(Modifier.height(8.dp))
                Text("重要程度", fontSize = 11.sp, color = TodoMuted)
                Spacer(Modifier.height(4.dp))
                listOf(
                    listOf(TodoImportance.RED, TodoImportance.YELLOW),
                    listOf(TodoImportance.PURPLE, TodoImportance.GREEN)
                ).forEachIndexed { index, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowItems.forEach { item ->
                            FilterChip(
                                selected = importance == item,
                                onClick = { importance = item },
                                modifier = Modifier.weight(1f),
                                label = {
                                    Text(
                                        quadrantLabel(item),
                                        fontSize = 9.sp,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                    if (index == 0) Spacer(Modifier.height(4.dp))
                }
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val clean = title.trim()
                val parsed = runCatching {
                    LocalTime.parse(timeText.trim(), DateTimeFormatter.ofPattern("H:mm"))
                }.getOrNull()
                when {
                    clean.isEmpty() -> error = "请填写待办内容"
                    parsed == null -> error = "时间格式应为 HH:mm"
                    else -> onSave(
                        todo.copy(
                            title = clean,
                            date = date,
                            time = parsed,
                            importance = importance
                        )
                    )
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun TodoDetailDialog(
    todo: TodoItem,
    onDismiss: () -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("待办详情") },
        text = {
            Column {
                Text(
                    todo.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (todo.completed) Color(0xFF8A9098) else TodoText,
                    textDecoration = if (todo.completed) TextDecoration.LineThrough else null
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(importanceColor(todo.importance), CircleShape)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(importanceLabel(todo.importance), fontSize = 11.sp, color = TodoMuted)
                    if (todo.submittedRemotely) {
                        Spacer(Modifier.width(10.dp))
                        Text("学习通已提交", fontSize = 10.sp, color = Color(0xFF8A9098))
                    }
                }
                Spacer(Modifier.height(8.dp))
                DetailLine("日期", todo.date.format(DateTimeFormatter.ofPattern("yyyy年M月d日")))
                DetailLine("时间", todo.time.format(DateTimeFormatter.ofPattern("HH:mm")))
                DetailLine(
                    "来源",
                    if (todo.source == TodoSource.XUEXITONG) "学习通同步" else "手动添加"
                )
                DetailLine("状态", if (todo.completed) "已完成" else "未完成")
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onEdit) {
                    Text("编辑")
                }
                TextButton(onClick = onToggle) {
                    Text(if (todo.completed) "恢复待办" else "标记完成")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(label, fontSize = 11.sp, color = TodoMuted, modifier = Modifier.width(48.dp))
        Text(value, fontSize = 12.sp, color = TodoText)
    }
}

@Composable
private fun TodoCheckMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = size.minDimension * 0.11f
        drawLine(
            color = TodoMuted,
            start = Offset(w * 0.26f, h * 0.53f),
            end = Offset(w * 0.43f, h * 0.70f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = TodoMuted,
            start = Offset(w * 0.43f, h * 0.70f),
            end = Offset(w * 0.75f, h * 0.31f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

private val todoComparator = compareBy<TodoItem>(
    { importanceRank(it.importance) },
    { it.time }
)

private fun weekdayName(date: LocalDate): String = when (date.dayOfWeek.value) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    else -> "周日"
}

private fun importanceRank(importance: TodoImportance): Int = when (importance) {
    TodoImportance.RED -> 0
    TodoImportance.YELLOW -> 1
    TodoImportance.PURPLE -> 2
    TodoImportance.GREEN -> 3
}

private fun importanceColor(importance: TodoImportance): Color = when (importance) {
    TodoImportance.RED -> TodoRed
    TodoImportance.YELLOW -> TodoYellow
    TodoImportance.PURPLE -> TodoPurple
    TodoImportance.GREEN -> TodoGreen
}

private fun importanceLabel(importance: TodoImportance): String = when (importance) {
    TodoImportance.RED -> "重要且紧急"
    TodoImportance.YELLOW -> "紧急不重要"
    TodoImportance.PURPLE -> "重要不紧急"
    TodoImportance.GREEN -> "不重要不紧急"
}

private fun quadrantLabel(importance: TodoImportance): String = when (importance) {
    TodoImportance.RED -> "重要且紧急"
    TodoImportance.YELLOW -> "紧急不重要"
    TodoImportance.PURPLE -> "重要不紧急"
    TodoImportance.GREEN -> "不重要不紧急"
}
