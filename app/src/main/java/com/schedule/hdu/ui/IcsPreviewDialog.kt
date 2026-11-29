package com.schedule.hdu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.data.ics.IcsImportDraft
import com.schedule.hdu.data.ics.IcsParseResult
import com.schedule.hdu.model.CourseWithSessions
import com.schedule.hdu.model.Period
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.model.Session
import com.schedule.hdu.model.findConflicts

@Composable
fun IcsPreviewDialog(
    fileName: String?,
    result: IcsParseResult,
    existingCourses: List<CourseWithSessions>,
    periods: List<Period>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .heightIn(max = 760.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "导入预览",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!fileName.isNullOrBlank()) {
                    Text(
                        text = fileName,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "共 ${result.totalEvents} 个事件，可导入 ${result.drafts.size} 门，跳过 ${result.skippedEvents} 个",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val globalIssues = remember(result) { result.globalIssues.take(6) }
                if (globalIssues.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            globalIssues.forEach { issue ->
                                Text(
                                    text = "· $issue",
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            if (result.globalIssues.size > globalIssues.size) {
                                Text(
                                    text = "… 还有 ${result.globalIssues.size - globalIssues.size} 条提示",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    items(result.drafts) { draft ->
                        DraftCard(
                            draft = draft,
                            existing = existingCourses.firstOrNull {
                                it.course.icsUid != null && it.course.icsUid == draft.course.icsUid
                            },
                            existingCourses = existingCourses,
                            periods = periods
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    if (result.drafts.isEmpty()) {
                        item {
                            Text(
                                text = "没有可以导入的课程。请检查上面的问题提示。",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "确认后才会写入本机课表；不会上传文件或课表到服务器。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onConfirm,
                        enabled = result.drafts.isNotEmpty()
                    ) {
                        Text("确认导入（${result.drafts.size} 门）")
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftCard(
    draft: IcsImportDraft,
    existing: CourseWithSessions?,
    existingCourses: List<CourseWithSessions>,
    periods: List<Period>
) {
    val conflicts = draft.sessions.flatMap { session ->
        findConflicts(draft.course, session, existingCourses)
            .filterNot { conflict ->
                conflict.otherCourse.icsUid != null &&
                    conflict.otherCourse.icsUid == draft.course.icsUid
            }
    }.distinctBy { it.otherCourse.id to it.otherSession.id }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (existing == null) "新增" else "更新",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = draft.course.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
            }
            Text(
                text = draft.sourceTime + " · " +
                    if (draft.sessions.firstOrNull()?.repeatType ==
                        com.schedule.hdu.model.RepeatType.WEEKLY
                    ) "每周" else "单次",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            draft.sessions.forEach { session ->
                Text(
                    text = "→ " + sessionSummary(session, periods),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (existing != null) {
                Text(
                    text = "更新会保留原颜色和课程 id",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (conflicts.isNotEmpty()) {
                val names = conflicts.map { it.otherCourse.name }.distinct().take(3)
                Text(
                    text = "与 ${names.joinToString("、")} 时间冲突；确认后两条都会保留",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
            draft.issues.forEach { issue ->
                Text(
                    text = "! $issue",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun sessionSummary(session: Session, periods: List<Period>): String {
    val weekday = SampleTimetable.weekdayLabels.getOrElse(session.dayOfWeek - 1) { "" }
    val repeat = when (session.repeatType) {
        com.schedule.hdu.model.RepeatType.SINGLE -> "单次"
        com.schedule.hdu.model.RepeatType.WEEKLY -> {
            val min = session.weeks.minOrNull() ?: 1
            val max = session.weeks.maxOrNull() ?: min
            "第 $min—$max 周"
        }
    }
    return "$weekday $repeat ${session.timeLabel(periods)}"
}
