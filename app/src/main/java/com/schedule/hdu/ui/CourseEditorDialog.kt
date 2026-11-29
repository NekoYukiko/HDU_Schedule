package com.schedule.hdu.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.model.Course
import com.schedule.hdu.model.CourseWithSessions
import com.schedule.hdu.model.Period
import com.schedule.hdu.model.RepeatType
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.model.Session
import com.schedule.hdu.model.Term
import java.time.LocalDate

@Composable
fun CourseEditorDialog(
    term: Term,
    periods: List<Period>,
    existing: CourseWithSessions?,
    onDismiss: () -> Unit,
    onSave: (Course, Session) -> Unit
) {
    val context = LocalContext.current
    val existingSession = existing?.sessions?.firstOrNull()

    var name by remember { mutableStateOf(existing?.course?.name.orEmpty()) }
    var teacher by remember { mutableStateOf(existing?.course?.teacher.orEmpty()) }
    var location by remember { mutableStateOf(existing?.course?.location.orEmpty()) }
    var repeatType by remember { mutableStateOf(existingSession?.repeatType ?: RepeatType.WEEKLY) }
    var singleDate by remember {
        mutableStateOf(existingSession?.date ?: LocalDate.now())
    }
    var dayOfWeek by remember {
        mutableStateOf(existingSession?.dayOfWeek ?: LocalDate.now().dayOfWeek.value)
    }
    var startPeriod by remember { mutableStateOf(existingSession?.startPeriod ?: 1) }
    var endPeriod by remember { mutableStateOf(existingSession?.endPeriod ?: 2) }
    var reminderEnabled by remember {
        mutableStateOf(existing?.course?.reminderEnabled ?: true)
    }
    var reminderMinutes by remember {
        mutableStateOf(existing?.course?.reminderMinutes ?: 10)
    }
    var error by remember { mutableStateOf<String?>(null) }

    fun openDatePicker() {
        DatePickerDialog(
            context,
            { _, year, month, day ->
                singleDate = LocalDate.of(year, month + 1, day)
            },
            singleDate.year,
            singleDate.monthValue - 1,
            singleDate.dayOfMonth
        ).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 740.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = if (existing == null) "新增课程" else "编辑课程",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (existing != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "正在编辑：${existing.course.name}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    existingSession?.let { session ->
                        Text(
                            text = "${session.repeatLabel()} ${SampleTimetable.weekdayLabels[session.dayOfWeek - 1]} ${session.timeLabel(periods)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("课程名称（必填）") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = teacher,
                    onValueChange = { teacher = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("教师（可选）") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("地点（可选）") }
                )

                Spacer(Modifier.height(14.dp))
                Text("上课方式", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = repeatType == RepeatType.WEEKLY,
                        onClick = { repeatType = RepeatType.WEEKLY },
                        label = { Text("每周重复") }
                    )
                    FilterChip(
                        selected = repeatType == RepeatType.SINGLE,
                        onClick = { repeatType = RepeatType.SINGLE },
                        label = { Text("单次课程") }
                    )
                }

                if (repeatType == RepeatType.WEEKLY) {
                    Spacer(Modifier.height(10.dp))
                    Text("星期", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        SampleTimetable.weekdayLabels.forEachIndexed { index, label ->
                            FilterChip(
                                selected = dayOfWeek == index + 1,
                                onClick = { dayOfWeek = index + 1 },
                                label = { Text(label.takeLast(1), fontSize = 12.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "每周重复：第 1—${term.totalWeeks} 周",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Spacer(Modifier.height(10.dp))
                    Text("日期", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { openDatePicker() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${singleDate.year}年${singleDate.monthValue}月${singleDate.dayOfMonth}日 " +
                                SampleTimetable.weekdayLabels[singleDate.dayOfWeek.value - 1],
                            fontSize = 13.sp
                        )
                    }
                    Text(
                        text = "第 ${term.weekOf(singleDate)} 周只显示一次",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text("节次", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PeriodPicker(
                        modifier = Modifier.weight(1f),
                        label = "开始节次",
                        selected = startPeriod,
                        options = 1..periods.size,
                        onSelect = {
                            startPeriod = it
                            if (endPeriod < it) endPeriod = it
                        }
                    )
                    PeriodPicker(
                        modifier = Modifier.weight(1f),
                        label = "结束节次",
                        selected = endPeriod,
                        options = startPeriod..periods.size,
                        onSelect = { endPeriod = it }
                    )
                }
                val start = periods.firstOrNull { it.index == startPeriod }
                val end = periods.firstOrNull { it.index == endPeriod }
                if (start != null && end != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "时间：${start.startLabel()}—${end.endLabel()}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("上课提醒", fontSize = 13.sp)
                        Text(
                            "默认提前 10 分钟；是否准时取决于系统权限和电池策略",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { reminderEnabled = it }
                    )
                }
                if (reminderEnabled) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5, 10, 15, 30).forEach { minutes ->
                            FilterChip(
                                selected = reminderMinutes == minutes,
                                onClick = { reminderMinutes = minutes },
                                label = { Text("$minutes 分钟", fontSize = 11.sp) }
                            )
                        }
                    }
                }

                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = it,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = {
                            val cleanName = name.trim()
                            if (cleanName.isEmpty()) {
                                error = "请填写课程名称"
                                return@Button
                            }
                            if (startPeriod > endPeriod) {
                                error = "结束节次不能早于开始节次"
                                return@Button
                            }
                            if (repeatType == RepeatType.SINGLE && !term.isInTerm(singleDate)) {
                                error = "单次课程日期不在本学期范围内"
                                return@Button
                            }

                            val course = existing?.course?.copy(
                                name = cleanName,
                                teacher = teacher.trim(),
                                location = location.trim(),
                                isSample = false,
                                reminderEnabled = reminderEnabled,
                                reminderMinutes = reminderMinutes
                            ) ?: Course(
                                id = 0,
                                termId = term.id,
                                name = cleanName,
                                teacher = teacher.trim(),
                                location = location.trim(),
                                color = SampleTimetable.colorFor(cleanName),
                                isSample = false,
                                reminderEnabled = reminderEnabled,
                                reminderMinutes = reminderMinutes
                            )
                            val session = Session(
                                id = existingSession?.id ?: 0,
                                courseId = course.id,
                                repeatType = repeatType,
                                date = if (repeatType == RepeatType.SINGLE) singleDate else null,
                                dayOfWeek = if (repeatType == RepeatType.SINGLE) {
                                    singleDate.dayOfWeek.value
                                } else {
                                    dayOfWeek
                                },
                                startPeriod = startPeriod,
                                endPeriod = endPeriod,
                                weeks = if (repeatType == RepeatType.SINGLE) {
                                    setOf(term.weekOf(singleDate))
                                } else {
                                    existingSession?.weeks?.takeIf { it.isNotEmpty() }
                                        ?: (1..term.totalWeeks).toSet()
                                }
                            )
                            onSave(course, session)
                        }
                    ) {
                        Text(if (existing == null) "保存课程" else "保存修改")
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodPicker(
    modifier: Modifier,
    label: String,
    selected: Int,
    options: IntRange,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("第 $selected 节", fontSize = 12.sp)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("第 $option 节") },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
