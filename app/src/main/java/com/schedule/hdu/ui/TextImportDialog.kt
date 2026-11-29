package com.schedule.hdu.ui

import android.app.DatePickerDialog
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.data.screenshot.ocr.OcrDocument
import com.schedule.hdu.data.screenshot.ocr.OcrLine
import com.schedule.hdu.data.screenshot.rules.FieldResult
import com.schedule.hdu.data.screenshot.rules.FieldStatus
import com.schedule.hdu.data.screenshot.rules.ParsedSchedule
import com.schedule.hdu.data.screenshot.rules.RepeatKind
import com.schedule.hdu.data.screenshot.rules.ScheduleTextParser
import com.schedule.hdu.model.Course
import com.schedule.hdu.model.Period
import com.schedule.hdu.model.RepeatType
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.model.ScheduleTimeMapper
import com.schedule.hdu.model.Session
import com.schedule.hdu.model.Term
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun TextImportDialog(
    term: Term,
    periods: List<Period>,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (Course, Session) -> Unit
) {
    val context = LocalContext.current
    val parser = remember { ScheduleTextParser() }
    var rawText by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<ParsedSchedule?>(null) }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var startText by remember { mutableStateOf("") }
    var endText by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf(RepeatKind.NONE) }
    var error by remember { mutableStateOf<String?>(null) }

    fun applyParse(p: ParsedSchedule) {
        parsed = p
        title = p.title.value.orEmpty()
        date = p.date.value
        startText = p.start.value?.format(DateTimeFormatter.ofPattern("HH:mm")).orEmpty()
        endText = p.end.value?.format(DateTimeFormatter.ofPattern("HH:mm")).orEmpty()
        location = p.location.value.orEmpty()
        repeat = p.repeat.value ?: RepeatKind.NONE
        error = null
    }

    fun parseInput() {
        if (rawText.isBlank()) {
            error = "请先粘贴或输入文本"
            return
        }
        runCatching {
            val lines = rawText.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .map { OcrLine(text = it, confidence = 0f) }
            parser.parse(
                OcrDocument(rawText = rawText, lines = lines),
                today,
                ZoneId.of("Asia/Shanghai")
            )
        }.onSuccess(::applyParse).onFailure {
            error = "解析失败：${it.message ?: "文本格式无法处理"}"
        }
    }

    fun pickDate() {
        val base = date ?: today
        DatePickerDialog(
            context,
            { _, year, month, day ->
                date = LocalDate.of(year, month + 1, day)
                error = null
            },
            base.year,
            base.monthValue - 1,
            base.dayOfMonth
        ).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .heightIn(max = 820.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "导入文本",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "复制活动通知文字后粘贴；只在本机用规则提取，不上传。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))

                if (parsed == null) {
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it; error = null },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp),
                        label = { Text("粘贴活动通知文本") },
                        minLines = 6,
                        maxLines = 12
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            val text = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                .orEmpty()
                            if (text.isNotBlank()) {
                                rawText = text
                                error = null
                            } else {
                                error = "剪贴板里没有文字"
                            }
                        }) {
                            Text("从剪贴板粘贴")
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("取消") }
                        Spacer(Modifier.width(4.dp))
                        Button(onClick = { parseInput() }) { Text("解析文本") }
                    }
                } else {
                    val current = parsed!!
                    Text("解析结果", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = "参考日期：$today · Asia/Shanghai",
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (current.options.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "选择场次（日期与地点绑定）",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            current.options.forEach { option ->
                                AssistChip(
                                    onClick = {
                                        date = option.date
                                        startText = option.start
                                            ?.format(DateTimeFormatter.ofPattern("HH:mm"))
                                            .orEmpty()
                                        endText = option.end
                                            ?.format(DateTimeFormatter.ofPattern("HH:mm"))
                                            .orEmpty()
                                        location = option.location.orEmpty()
                                        error = null
                                    },
                                    label = { Text(option.label, fontSize = 10.sp) }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    TextFieldLabel("标题", current.title)
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; error = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("活动名称") },
                        maxLines = 2
                    )
                    if (current.title.alternatives.isNotEmpty()) {
                        CandidateRow(
                            values = current.title.alternatives,
                            label = { it },
                            onSelect = { title = it }
                        )
                    }
                    FieldReason(current.title)

                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextFieldLabel("日期", current.date)
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(onClick = { pickDate() }) {
                            Text(
                                date?.let { "${it.year}年${it.monthValue}月${it.dayOfMonth}日" }
                                    ?: "选择日期",
                                fontSize = 12.sp
                            )
                        }
                    }
                    if (current.date.alternatives.isNotEmpty()) {
                        CandidateRow(
                            values = current.date.alternatives,
                            label = { "${it.monthValue}月${it.dayOfMonth}日" },
                            onSelect = { date = it; error = null }
                        )
                    }
                    FieldReason(current.date)

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            TextFieldLabel("开始时间", current.start)
                            OutlinedTextField(
                                value = startText,
                                onValueChange = { startText = it; error = null },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("HH:mm") },
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                            )
                            if (current.start.alternatives.isNotEmpty()) {
                                CandidateRow(
                                    values = current.start.alternatives,
                                    label = { it.format(DateTimeFormatter.ofPattern("HH:mm")) },
                                    onSelect = {
                                        startText = it.format(DateTimeFormatter.ofPattern("HH:mm"))
                                    }
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            TextFieldLabel("结束时间", current.end)
                            OutlinedTextField(
                                value = endText,
                                onValueChange = { endText = it; error = null },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("HH:mm") },
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                            )
                            if (current.end.alternatives.isNotEmpty()) {
                                CandidateRow(
                                    values = current.end.alternatives,
                                    label = { it.format(DateTimeFormatter.ofPattern("HH:mm")) },
                                    onSelect = {
                                        endText = it.format(DateTimeFormatter.ofPattern("HH:mm"))
                                    }
                                )
                            }
                        }
                    }
                    FieldReason(current.start)
                    FieldReason(current.end)

                    Spacer(Modifier.height(8.dp))
                    TextFieldLabel("地点", current.location)
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("地点（可留空）") }
                    )
                    if (current.location.alternatives.isNotEmpty()) {
                        CandidateRow(
                            values = current.location.alternatives,
                            label = { it },
                            onSelect = { location = it }
                        )
                    }
                    FieldReason(current.location)

                    Spacer(Modifier.height(8.dp))
                    TextFieldLabel("重复", current.repeat)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RepeatKind.values().forEach { kind ->
                            FilterChip(
                                selected = repeat == kind,
                                onClick = { repeat = kind },
                                label = { Text(repeatText(kind), fontSize = 11.sp) }
                            )
                        }
                    }
                    FieldReason(current.repeat)

                    error?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            parsed = null
                            error = null
                        }) {
                            Text("重新输入")
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("取消") }
                        Spacer(Modifier.width(4.dp))
                        Button(onClick = {
                            val cleanTitle = title.trim()
                            val chosenDate = date
                            val start = parseClock(startText)
                            val end = parseClock(endText)
                            when {
                                cleanTitle.isEmpty() -> error = "请填写活动名称"
                                chosenDate == null -> error = "请选择日期"
                                !term.isInTerm(chosenDate) -> error = "日期不在当前学期范围内"
                                start == null || end == null -> error = "时间格式应为 HH:mm"
                                !end.isAfter(start) -> error = "结束时间要晚于开始时间"
                                else -> {
                                    val mapped = ScheduleTimeMapper.map(start, end, periods)
                                    val firstWeek = term.weekOf(chosenDate)
                                    val weeks = when (repeat) {
                                        RepeatKind.NONE -> setOf(firstWeek)
                                        RepeatKind.WEEKLY -> (firstWeek..term.totalWeeks).toSet()
                                        RepeatKind.ODD_WEEKS ->
                                            (firstWeek..term.totalWeeks).filter { it % 2 == 1 }.toSet()
                                        RepeatKind.EVEN_WEEKS ->
                                            (firstWeek..term.totalWeeks).filter { it % 2 == 0 }.toSet()
                                    }
                                    if (weeks.isEmpty()) {
                                        error = "当前学期没有符合该重复规则的周次"
                                    } else {
                                        val course = Course(
                                            id = 0,
                                            termId = term.id,
                                            name = cleanTitle,
                                            teacher = "",
                                            location = location.trim(),
                                            color = SampleTimetable.colorFor(cleanTitle),
                                            isSample = false,
                                            reminderEnabled = false,
                                            reminderMinutes = 10
                                        )
                                        val session = Session(
                                            id = 0,
                                            courseId = 0,
                                            repeatType = if (repeat == RepeatKind.NONE) {
                                                RepeatType.SINGLE
                                            } else {
                                                RepeatType.WEEKLY
                                            },
                                            date = if (repeat == RepeatKind.NONE) chosenDate else null,
                                            dayOfWeek = chosenDate.dayOfWeek.value,
                                            startPeriod = mapped.startPeriod,
                                            endPeriod = mapped.endPeriod,
                                            weeks = weeks,
                                            startTime = start,
                                            endTime = end
                                        )
                                        onSave(course, session)
                                    }
                                }
                            }
                        }) {
                            Text("加入课表")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextFieldLabel(label: String, field: FieldResult<*>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        val (text, color) = when {
            field.value == null && field.alternatives.isEmpty() ->
                "缺失" to MaterialTheme.colorScheme.errorContainer
            field.status == FieldStatus.HIGH_CONFIDENCE ->
                "高置信度" to MaterialTheme.colorScheme.primaryContainer
            field.status == FieldStatus.AMBIGUOUS ->
                "有歧义" to MaterialTheme.colorScheme.errorContainer
            else -> "需确认" to MaterialTheme.colorScheme.secondaryContainer
        }
        Text(
            text = text,
            fontSize = 9.sp,
            modifier = Modifier
                .background(color, RoundedCornerShape(3.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun FieldReason(field: FieldResult<*>) {
    if (field.status == FieldStatus.HIGH_CONFIDENCE) return
    Text(
        text = field.reason,
        fontSize = 9.sp,
        lineHeight = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun <T> CandidateRow(
    values: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.take(4).forEach { value ->
            AssistChip(
                onClick = { onSelect(value) },
                label = { Text(label(value), fontSize = 10.sp) }
            )
        }
    }
}

private fun repeatText(kind: RepeatKind): String = when (kind) {
    RepeatKind.NONE -> "不重复"
    RepeatKind.WEEKLY -> "每周"
    RepeatKind.ODD_WEEKS -> "单周"
    RepeatKind.EVEN_WEEKS -> "双周"
}

private fun parseClock(value: String): LocalTime? {
    val text = value.trim()
    if (!text.matches(Regex("^\\d{1,2}:\\d{2}$"))) return null
    return runCatching {
        LocalTime.parse(text, DateTimeFormatter.ofPattern("H:mm"))
    }.getOrNull()
}
