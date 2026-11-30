package com.schedule.hdu.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.model.CourseWithSessions
import com.schedule.hdu.model.CampusUtils
import com.schedule.hdu.model.Period
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.model.Session

@Composable
fun CourseDetailDialog(
    item: CourseWithSessions,
    periods: List<Period>,
    campusConflict: Boolean = false,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = item.course.name,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (item.course.teacher.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "教师：${item.course.teacher}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.course.location.isNotBlank()) {
                    Text(
                        text = "地点：${CampusUtils.displayLocation(item.course.location)}",
                        fontSize = 13.sp,
                        color = if (campusConflict) {
                            androidx.compose.ui.graphics.Color(0xFFF57C00)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    if (campusConflict) {
                        Text(
                            text = "该课程地点与设置校区不一致，已高亮提醒。",
                            fontSize = 10.sp,
                            color = androidx.compose.ui.graphics.Color(0xFFF57C00)
                        )
                    }
                }
                if (item.course.note.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.course.note
                            .trim()
                            .removePrefix("备注：")
                            .removePrefix("备注:"),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4
                    )
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (item.course.reminderEnabled) {
                        "提醒：提前 ${item.course.reminderMinutes} 分钟"
                    } else {
                        "提醒：未开启"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                item.sessions.forEach { session ->
                    Text(
                        text = sessionSummary(session, periods),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDelete) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onEdit) {
                        Text("编辑")
                    }
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = onDismiss) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteCourseDialog(
    item: CourseWithSessions,
    periods: List<Period>,
    secondClass: Boolean = false,
    secondClassStarted: Boolean = false,
    deleting: Boolean = false,
    error: String? = null,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (secondClass) "删除二课日程？" else "删除课程？") },
        text = {
            Column {
                Text(
                    text = "确定删除《${item.course.name}》？",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(4.dp))
                item.sessions.forEach { session ->
                    Text(
                        text = sessionSummary(session, periods),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        secondClassStarted -> "该二课已经开始，删除日程不会取消学校报名。"
                        secondClass -> "删除后会同时取消该二课在学校的报名；取消失败时不会删除日程。"
                        else -> "删除后不可恢复。"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error
                )
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !deleting) {
                Text(
                    when {
                        deleting -> "正在取消报名…"
                        secondClassStarted -> "删除日程"
                        secondClass -> "取消报名并删除"
                        else -> "删除"
                    },
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private fun sessionSummary(session: Session, periods: List<Period>): String {
    val weekday = SampleTimetable.weekdayLabels.getOrElse(session.dayOfWeek - 1) { "" }
    val weekText = when (session.repeatType) {
        com.schedule.hdu.model.RepeatType.SINGLE -> {
            val date = session.date
            if (date != null) "单次 ${date.monthValue}月${date.dayOfMonth}日" else "单次"
        }
        com.schedule.hdu.model.RepeatType.WEEKLY -> {
            val min = session.weeks.minOrNull() ?: 1
            val max = session.weeks.maxOrNull() ?: min
            "每周（第 $min—$max 周）"
        }
    }
    return "$weekText $weekday ${session.timeLabel(periods)}"
}
