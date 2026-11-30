package com.schedule.hdu.ui

import android.app.DatePickerDialog
import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.data.screenshot.rules.FieldResult
import com.schedule.hdu.data.screenshot.rules.FieldStatus
import com.schedule.hdu.data.screenshot.rules.ParsedSchedule
import com.schedule.hdu.data.screenshot.rules.RepeatKind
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

private const val OCR_ZONE = "Asia/Shanghai"

@Composable
fun ImageConsentDialog(
    bitmap: Bitmap,
    compressedBytes: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("上传图片，本地提取日程？") },
        text = {
            Column {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                    contentScale = ContentScale.Fit
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "上传图片，在本地进行 OCR + 规则提取日程。",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "图片只在本机处理，不会上传服务器，也不会读取通讯录、位置或整份课表。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "压缩后约 ${compressedBytes / 1024} KB；图片只在内存中用于本次识别，取消或保存后释放。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("开始识别")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
fun ScreenshotPreviewDialog(
    bitmap: Bitmap,
    compressedBytes: Int,
    parsed: ParsedSchedule?,
    failureMessage: String?,
    term: Term,
    periods: List<Period>,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSave: (Course, Session) -> Unit
) {
    val context = LocalContext.current
    val referenceDate = parsed?.referenceDate
        ?: LocalDate.now(ZoneId.of(OCR_ZONE))

    var title by remember { mutableStateOf(parsed?.title?.value.orEmpty()) }
    var date by remember { mutableStateOf(parsed?.date?.value) }
    var startText by remember {
        mutableStateOf(parsed?.start?.value?.format(DateTimeFormatter.ofPattern("HH:mm")).orEmpty())
    }
    var endText by remember {
        mutableStateOf(parsed?.end?.value?.format(DateTimeFormatter.ofPattern("HH:mm")).orEmpty())
    }
    var location by remember { mutableStateOf(parsed?.location?.value.orEmpty()) }
    var repeat by remember { mutableStateOf(parsed?.repeat?.value ?: RepeatKind.NONE) }
    var note by remember { mutableStateOf("") }
    var reminderEnabled by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val titleAlternatives = parsed?.title?.alternatives.orEmpty()
    val dateAlternatives = parsed?.date?.alternatives.orEmpty()
    val startAlternatives = parsed?.start?.alternatives.orEmpty()
    val endAlternatives = parsed?.end?.alternatives.orEmpty()
    val locationAlternatives = parsed?.location?.alternatives.orEmpty()
    val repeatAlternatives = parsed?.repeat?.alternatives.orEmpty()

    fun pickDate() {
        val base = date ?: referenceDate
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
                    text = "确认活动信息",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "本机 OCR + 规则解析 · 不上传 · 压缩后约 ${compressedBytes / 1024} KB",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "相对日期基准：$referenceDate · 时区：$OCR_ZONE",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentScale = ContentScale.Fit
                )

                if (failureMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "识别失败：$failureMessage",
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = onRetry) {
                                Text("重试识别", fontSize = 12.sp)
                            }
                        }
                    }
                    Text(
                        text = "也可以保留这张图片，直接在下方手动填写。",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                parsed?.warnings?.takeIf { it.isNotEmpty() }?.let { warnings ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            warnings.forEach {
                                Text(
                                    text = "· $it",
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                parsed?.options?.takeIf { it.isNotEmpty() }?.let { options ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "选择场次（日期与地点绑定）",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        options.forEach { option ->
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

                Spacer(Modifier.height(10.dp))
                FieldLabel("标题", parsed?.title)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("活动标题") },
                    minLines = 1,
                    maxLines = 2
                )
                if (titleAlternatives.isNotEmpty()) {
                    CandidateChips(
                        values = titleAlternatives,
                        label = { it },
                        onSelect = { title = it }
                    )
                }
                FieldHint(parsed?.title)

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FieldLabel("日期", parsed?.date)
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { pickDate() }) {
                        Text(
                            text = date?.let { "${it.year}年${it.monthValue}月${it.dayOfMonth}日" }
                                ?: "选择日期",
                            fontSize = 12.sp
                        )
                    }
                }
                if (dateAlternatives.isNotEmpty()) {
                    CandidateChips(
                        values = dateAlternatives,
                        label = { "${it.monthValue}月${it.dayOfMonth}日" },
                        onSelect = { date = it; error = null }
                    )
                }
                FieldHint(parsed?.date)

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        FieldLabel("开始时间", parsed?.start)
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { startText = it; error = null },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("HH:mm") },
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                        )
                        if (startAlternatives.isNotEmpty()) {
                            CandidateChips(
                                values = startAlternatives,
                                label = { it.format(DateTimeFormatter.ofPattern("HH:mm")) },
                                onSelect = { startText = it.format(DateTimeFormatter.ofPattern("HH:mm")) }
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        FieldLabel("结束时间", parsed?.end)
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { endText = it; error = null },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("HH:mm") },
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                        )
                        if (endAlternatives.isNotEmpty()) {
                            CandidateChips(
                                values = endAlternatives,
                                label = { it.format(DateTimeFormatter.ofPattern("HH:mm")) },
                                onSelect = { endText = it.format(DateTimeFormatter.ofPattern("HH:mm")) }
                            )
                        }
                    }
                }
                FieldHint(parsed?.start)
                FieldHint(parsed?.end)

                Spacer(Modifier.height(8.dp))
                FieldLabel("地点", parsed?.location)
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("地点（可留空）") }
                )
                if (locationAlternatives.isNotEmpty()) {
                    CandidateChips(
                        values = locationAlternatives,
                        label = { it },
                        onSelect = { location = it }
                    )
                }
                FieldHint(parsed?.location)

                Spacer(Modifier.height(8.dp))
                FieldLabel("重复", parsed?.repeat)
                if (repeatAlternatives.isNotEmpty()) {
                    CandidateChips(
                        values = repeatAlternatives,
                        label = { repeatText(it) },
                        onSelect = { repeat = it }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RepeatKind.values().forEach { kind ->
                        FilterChip(
                            selected = repeat == kind,
                            onClick = { repeat = kind },
                            label = { Text(repeatText(kind), fontSize = 11.sp) }
                        )
                    }
                }
                FieldHint(parsed?.repeat)

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("备注（可选）") },
                    minLines = 2,
                    maxLines = 4
                )

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "加入后开启上课提醒（提前 10 分钟）",
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { reminderEnabled = it }
                    )
                }

                val previewStart = parseTime(startText)
                val previewEnd = parseTime(endText)
                if (previewStart != null && previewEnd != null &&
                    previewEnd.isAfter(previewStart) &&
                    date != null && term.isInTerm(date!!)
                ) {
                    val warnings = ScheduleTimeMapper.map(previewStart, previewEnd, periods).warnings
                    if (warnings.isNotEmpty()) {
                        Text(
                            text = warnings.joinToString("；"),
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            val cleanTitle = title.trim()
                            val chosenDate = date
                            val start = parseTime(startText)
                            val end = parseTime(endText)
                            when {
                                cleanTitle.isEmpty() -> error = "请填写活动标题"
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
                                        return@Button
                                    }
                                    val savedNote = note.trim()
                                    val course = Course(
                                        id = 0,
                                        termId = term.id,
                                        name = cleanTitle,
                                        teacher = "",
                                        location = location.trim(),
                                        color = SampleTimetable.colorFor(cleanTitle),
                                        isSample = false,
                                        note = savedNote,
                                        reminderEnabled = reminderEnabled,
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
                    ) {
                        Text("加入课表")
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldLabel(label: String, field: FieldResult<*>?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(4.dp))
        val status = field?.status
        val missing = field == null || (field.value == null && field.alternatives.isEmpty())
        val (text, color) = when {
            missing -> "缺失" to MaterialTheme.colorScheme.errorContainer
            status == FieldStatus.HIGH_CONFIDENCE ->
                "高置信度" to MaterialTheme.colorScheme.primaryContainer
            status == FieldStatus.AMBIGUOUS ->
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
private fun FieldHint(field: FieldResult<*>?) {
    if (field == null || field.status == FieldStatus.HIGH_CONFIDENCE) return
    val raw = field.rawText.trim()
    Text(
        text = buildString {
            append("原因：").append(field.reason)
            if (raw.isNotBlank()) append("　原文：").append(raw)
        },
        fontSize = 9.sp,
        lineHeight = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun <T> CandidateChips(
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

private fun parseTime(value: String): LocalTime? {
    val text = value.trim()
    if (!text.matches(Regex("^\\d{1,2}:\\d{2}$"))) return null
    return runCatching {
        LocalTime.parse(text, DateTimeFormatter.ofPattern("H:mm"))
    }.getOrNull()
}
