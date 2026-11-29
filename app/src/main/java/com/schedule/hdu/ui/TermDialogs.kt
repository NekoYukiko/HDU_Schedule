package com.schedule.hdu.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.model.Term
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun TermManagerDialog(
    terms: List<Term>,
    currentTermId: Long,
    today: LocalDate,
    onSelect: (Term) -> Unit,
    onEdit: (Term) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "学期",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "切换学期后，周次按该学期首周周一重新计算。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    items(terms) { term ->
                        TermRow(
                            term = term,
                            isCurrent = term.id == currentTermId,
                            isTodayInTerm = term.isInTerm(today),
                            currentWeek = term.weekOf(today),
                            onClick = { onSelect(term) },
                            onEdit = { onEdit(term) }
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onAdd) {
                        Text("新建学期")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text("关闭")
                    }
                }
            }
        }
    }
}

@Composable
private fun TermRow(
    term: Term,
    isCurrent: Boolean,
    isTodayInTerm: Boolean,
    currentWeek: Int,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = term.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isCurrent) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "当前",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = "${term.firstMonday} 起 · 共 ${term.totalWeeks} 周",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isTodayInTerm) {
                        "今天在第 $currentWeek 周"
                    } else {
                        "今天不在该学期范围内"
                    },
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onEdit) {
                Text("编辑", fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun TermEditorDialog(
    term: Term?,
    onDismiss: () -> Unit,
    onSave: (name: String, firstMonday: LocalDate, totalWeeks: Int) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(term?.name.orEmpty()) }
    var firstMonday by remember {
        mutableStateOf(term?.firstMonday ?: LocalDate.now().with(java.time.DayOfWeek.MONDAY))
    }
    var weeksText by remember { mutableStateOf((term?.totalWeeks ?: 20).toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun pickDate() {
        DatePickerDialog(
            context,
            { _, year, month, day ->
                firstMonday = LocalDate.of(year, month + 1, day)
                error = null
            },
            firstMonday.year,
            firstMonday.monthValue - 1,
            firstMonday.dayOfMonth
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (term == null) "新建学期" else "编辑学期") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("学期名称") }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "首周周一",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { pickDate() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${firstMonday.year}年${firstMonday.monthValue}月${firstMonday.dayOfMonth}日 " +
                            if (firstMonday.dayOfWeek.value == 1) "周一" else "（不是周一）",
                        fontSize = 13.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = weeksText,
                    onValueChange = { weeksText = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("总周数（1—30）") }
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = it,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "修改首周日期或总周数不会自动迁移已有课程的周次，请自行检查。",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val cleanName = name.trim()
                val weeks = weeksText.trim().toIntOrNull()
                when {
                    cleanName.isEmpty() -> error = "请填写学期名称"
                    firstMonday.dayOfWeek.value != 1 -> error = "首周日期必须是周一"
                    weeks == null || weeks !in 1..30 -> error = "总周数必须是 1—30"
                    else -> onSave(cleanName, firstMonday, weeks)
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
