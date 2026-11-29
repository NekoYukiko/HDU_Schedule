package com.schedule.hdu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.schedule.hdu.data.xuexitong.HomeworkTodoMerger
import com.schedule.hdu.model.HomeworkKind
import com.schedule.hdu.model.HomeworkTask
import java.time.format.DateTimeFormatter

private val DialogDeadline = DateTimeFormatter.ofPattern("MM-dd HH:mm")

/**
 * 同步预览：先把学习通里抓到的截止任务列出来，用户勾选确认后才写入待办。
 * 系统不替用户决定"哪些作业值得记"，只负责把字段填对。
 */
@Composable
fun HomeworkSyncDialog(
    tasks: List<HomeworkTask>,
    submittedCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<HomeworkTask>) -> Unit
) {
    val selected = remember(tasks) {
        mutableStateMapOf<String, Boolean>().apply {
            tasks.forEach { put(it.externalId, true) }
        }
    }
    val chosenCount = tasks.count { selected[it.externalId] == true }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .background(Color.White, RoundedCornerShape(14.dp))
                .padding(14.dp)
        ) {
            Text("学习通同步预览", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF20242A))
            Spacer(Modifier.height(4.dp))
            Text(
                buildString {
                    append("未提交 ${tasks.size} 项")
                    if (submittedCount > 0) append("，已提交 $submittedCount 项不加入待办")
                },
                fontSize = 10.sp,
                color = Color(0xFF6B7480)
            )
            Spacer(Modifier.height(8.dp))

            if (tasks.isEmpty()) {
                Text(
                    "这次没有需要加入待办的作业。",
                    fontSize = 12.sp,
                    color = Color(0xFF6B7480),
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(tasks, key = { it.externalId }) { task ->
                        val checked = selected[task.externalId] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selected[task.externalId] = !checked }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selected[task.externalId] = it }
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(Color(0xFFE53935), CircleShape)
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = HomeworkTodoMerger.titleFor(task),
                                    fontSize = 12.sp,
                                    color = Color(0xFF20242A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(task.deadline.format(DialogDeadline)).append(" 截止")
                                        if (task.kind != HomeworkKind.WORK) {
                                            append(" · ").append(task.kind.label)
                                        }
                                    },
                                    fontSize = 9.sp,
                                    color = Color(0xFF6B7480),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("取消", fontSize = 12.sp) }
                TextButton(
                    onClick = {
                        onConfirm(tasks.filter { selected[it.externalId] == true })
                    },
                    enabled = chosenCount > 0
                ) {
                    Text("加入待办（$chosenCount）", fontSize = 12.sp)
                }
            }
        }
    }
}
