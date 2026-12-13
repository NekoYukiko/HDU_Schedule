package com.schedule.hdu.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.data.TodoImportParser
import com.schedule.hdu.data.screenshot.ocr.MlKitOcrEngine
import com.schedule.hdu.model.TodoDraft
import com.schedule.hdu.model.TodoImportance
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val ImportMuted = Color(0xFF6B7480)

@Composable
fun TodoAddMethodDialog(
    importance: TodoImportance,
    onDismiss: () -> Unit,
    onManual: () -> Unit,
    onText: () -> Unit,
    onScreenshot: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(20.dp),
        title = {
            Column {
                Text("添加待办", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(importanceColor(importance), CircleShape)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "已选：${importanceLabel(importance)}",
                        fontSize = 11.sp,
                        color = ImportMuted
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AddMethodRow(
                    title = "手动添加",
                    subtitle = "自己填写内容、日期和时间",
                    onClick = onManual
                )
                AddMethodRow(
                    title = "文本导入",
                    subtitle = "粘贴多行文字，解析后再编辑",
                    onClick = onText
                )
                AddMethodRow(
                    title = "截图导入",
                    subtitle = "从截图识别，先预览再保存",
                    onClick = onScreenshot
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun AddMethodRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFE7EAF0))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(Color(0xFF1E63F5), CircleShape)
            )
            Spacer(Modifier.width(9.dp))
            Column {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1F2937))
                Text(subtitle, fontSize = 10.sp, color = ImportMuted)
            }
        }
    }
}

@Composable
fun TodoTextImportDialog(
    today: LocalDate,
    defaultImportance: TodoImportance = TodoImportance.GREEN,
    onDismiss: () -> Unit,
    onSave: (List<TodoDraft>) -> Unit
) {
    var raw by remember { mutableStateOf("") }
    var drafts by remember { mutableStateOf<List<TodoDraft>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("文本导入待办") },
        text = {
            Column {
                Text("每行一条；解析后可修改内容、时间和优先级。", fontSize = 10.sp, color = ImportMuted)
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it; error = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 150.dp),
                    label = { Text("粘贴待办文本") },
                    placeholder = { Text("12月1日 14:30 提交论文（重要）") }
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = {
                    drafts = TodoImportParser.parse(raw, today).map {
                        if (it.importance == TodoImportance.GREEN) {
                            it.copy(importance = defaultImportance)
                        } else {
                            it
                        }
                    }
                    if (drafts.isEmpty()) error = "没有解析出待办"
                }) {
                    Text("解析")
                }
                error?.let {
                    Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
                if (drafts.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    TodoDraftEditor(drafts) { drafts = it }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val valid = drafts.filter { it.title.isNotBlank() }
                    if (valid.isEmpty()) error = "请至少保留一条有效待办" else onSave(valid)
                },
                enabled = drafts.isNotEmpty()
            ) {
                Text("导入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun TodoScreenshotImportDialog(
    bitmap: Bitmap,
    today: LocalDate,
    defaultImportance: TodoImportance = TodoImportance.GREEN,
    onDismiss: () -> Unit,
    onSave: (List<TodoDraft>) -> Unit
) {
    var loading by remember { mutableStateOf(true) }
    var drafts by remember { mutableStateOf<List<TodoDraft>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(bitmap) {
        loading = true
        error = null
        runCatching {
            val ocr = MlKitOcrEngine.recognize(bitmap)
            TodoImportParser.parseScreenshot(ocr.rawText, today).map {
                if (it.importance == TodoImportance.GREEN) {
                    it.copy(importance = defaultImportance)
                } else {
                    it
                }
            }
        }.onSuccess {
            drafts = it
            if (it.isEmpty()) error = "没有从图片中解析出待办"
        }.onFailure {
            error = "识别失败：${it.message ?: "未知错误"}"
        }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("截图导入待办") },
        text = {
            Column {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp),
                    contentScale = ContentScale.Fit
                )
                Text(
                    "图片只在本机做中文 OCR，不上传。",
                    fontSize = 10.sp,
                    color = ImportMuted
                )
                when {
                    loading -> Text("正在识别…", fontSize = 11.sp)
                    error != null -> Text(error ?: "", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                    else -> TodoDraftEditor(drafts) { drafts = it }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val valid = drafts.filter { it.title.isNotBlank() }
                    if (valid.isEmpty()) error = "请至少保留一条有效待办" else onSave(valid)
                },
                enabled = !loading && drafts.isNotEmpty()
            ) {
                Text("导入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun TodoDraftEditor(
    drafts: List<TodoDraft>,
    onChange: (List<TodoDraft>) -> Unit
) {
    if (drafts.isEmpty()) return
    Column {
        Text("可修改后再导入", fontSize = 10.sp, color = ImportMuted)
        LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
            itemsIndexed(drafts) { index, draft ->
                TodoDraftEditorRow(
                    draft = draft,
                    onChange = { updated ->
                        onChange(drafts.toMutableList().also { it[index] = updated })
                    }
                )
            }
        }
    }
}

@Composable
private fun TodoDraftEditorRow(
    draft: TodoDraft,
    onChange: (TodoDraft) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(Color(0xFFF6F7F9), RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onChange(draft.copy(title = it)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall,
            label = { Text("内容", fontSize = 10.sp) }
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    DatePickerDialog(
                        context,
                        { _, y, m, d -> onChange(draft.copy(date = LocalDate.of(y, m + 1, d))) },
                        draft.date.year,
                        draft.date.monthValue - 1,
                        draft.date.dayOfMonth
                    ).show()
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            ) {
                Text(draft.date.format(DateTimeFormatter.ofPattern("MM-dd")), fontSize = 10.sp)
            }
            Spacer(Modifier.width(4.dp))
            OutlinedButton(
                onClick = {
                    TimePickerDialog(
                        context,
                        { _, h, min ->
                            onChange(draft.copy(time = LocalTime.of(h, min)))
                        },
                        draft.time.hour,
                        draft.time.minute,
                        true
                    ).show()
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            ) {
                Text(draft.time.format(DateTimeFormatter.ofPattern("HH:mm")), fontSize = 10.sp)
            }
        }
        Column {
            listOf(
                listOf(TodoImportance.RED, TodoImportance.YELLOW),
                listOf(TodoImportance.GREEN, TodoImportance.PURPLE)
            ).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    rowItems.forEach { importance ->
                        FilterChip(
                            selected = draft.importance == importance,
                            onClick = { onChange(draft.copy(importance = importance)) },
                            label = { Text(importanceLabel(importance), fontSize = 9.sp) },
                            leadingIcon = {
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(importanceColor(importance), CircleShape)
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun importanceLabel(importance: TodoImportance): String = when (importance) {
    TodoImportance.RED -> "重要且紧急"
    TodoImportance.YELLOW -> "紧急不重要"
    TodoImportance.GREEN -> "不重要不紧急"
    TodoImportance.PURPLE -> "重要不紧急"
}

private fun importanceColor(importance: TodoImportance) = when (importance) {
    TodoImportance.RED -> Color(0xFFE53935)
    TodoImportance.YELLOW -> Color(0xFFF9A825)
    TodoImportance.GREEN -> Color(0xFF2E7D32)
    TodoImportance.PURPLE -> Color(0xFF7E57C2)
}
