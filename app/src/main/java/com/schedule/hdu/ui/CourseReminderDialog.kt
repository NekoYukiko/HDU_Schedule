package com.schedule.hdu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.model.CourseWithSessions
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.LocalTime

@Composable
fun CourseReminderDialog(
    courses: List<CourseWithSessions>,
    onDismiss: () -> Unit,
    onSave: (Set<Long>) -> Unit
) {
    var enabledIds by remember {
        mutableStateOf(courses.filter { it.course.reminderEnabled }.map { it.course.id }.toSet())
    }
    val courseGroups = remember(courses) {
        courses.filter { it.course.secondClassId == null }
            .groupBy { it.course.name.trim().ifBlank { "未命名课程" } }
            .entries.toList()
    }
    val secondClassGroups = remember(courses) {
        val now = LocalDateTime.now()
        courses.filter { it.course.secondClassId != null && !it.isCompletedSecondClass(now) }
            .groupBy { it.course.name.trim().ifBlank { "未命名二课" } }
            .entries.toList()
    }
    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("课程提醒") },
        text = {
            Column {
                Text("导入的课程默认不提醒；可切换“课程/二课”分别设置。", fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { enabledIds = courses.map { it.course.id }.toSet() }) {
                        Text("全部开启", fontSize = 11.sp)
                    }
                    TextButton(onClick = { enabledIds = emptySet() }) {
                        Text("全部关闭", fontSize = 11.sp)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("课程", "二课").forEachIndexed { index, label ->
                        TextButton(
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                label,
                                fontSize = 12.sp,
                                fontWeight = if (pagerState.currentPage == index) FontWeight.SemiBold
                                else FontWeight.Normal
                            )
                        }
                    }
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.height(400.dp)
                ) { page ->
                    ReminderGroupList(
                        groups = if (page == 0) courseGroups else secondClassGroups,
                        enabledIds = enabledIds,
                        onToggle = { ids, enabled ->
                            enabledIds = if (enabled) enabledIds + ids else enabledIds - ids
                        },
                        emptyText = if (page == 0) "暂无课程" else "暂无二课"
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(enabledIds) }) {
                Text("保存", fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun ReminderGroupList(
    groups: List<Map.Entry<String, List<CourseWithSessions>>>,
    enabledIds: Set<Long>,
    onToggle: (Set<Long>, Boolean) -> Unit,
    emptyText: String
) {
    if (groups.isEmpty()) {
        Text(emptyText, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
        return
    }
    LazyColumn {
        items(groups, key = { it.key }) { group ->
            ReminderGroupRow(
                group = group,
                enabledIds = enabledIds,
                onToggle = onToggle
            )
        }
    }
}

private fun CourseWithSessions.isCompletedSecondClass(now: LocalDateTime): Boolean {
    if (course.secondClassId == null) return false
    val end = sessions.mapNotNull { session ->
        val date = session.date ?: return@mapNotNull null
        LocalDateTime.of(date, session.endTime ?: LocalTime.MAX)
    }.maxOrNull() ?: return false
    return end.isBefore(now)
}

@Composable
private fun ReminderGroupRow(
    group: Map.Entry<String, List<CourseWithSessions>>,
    enabledIds: Set<Long>,
    onToggle: (Set<Long>, Boolean) -> Unit
) {
    val ids = group.value.map { it.course.id }.toSet()
    val checked = ids.isNotEmpty() && ids.all { it in enabledIds }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(group.key, fontSize = 12.sp)
            Text(
                group.value.first().course.location,
                fontSize = 10.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = { enabled -> onToggle(ids, enabled) }
        )
    }
}
