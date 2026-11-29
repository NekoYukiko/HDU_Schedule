package com.schedule.hdu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.model.Period
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val EditorTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val EditorTimeInputFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

/**
 * 作息时间编辑：只改每节的起止时间，节次数保持与当前数据一致。
 * 首次使用给出一组默认节次时间，可编辑。
 */
@Composable
fun PeriodEditorDialog(
    periods: List<Period>,
    onDismiss: () -> Unit,
    onSave: (List<Period>) -> Unit
) {
    val startTexts = remember(periods) {
        mutableStateListOf<String>().apply {
            addAll(periods.map { it.start.format(EditorTimeFormat) })
        }
    }
    val endTexts = remember(periods) {
        mutableStateListOf<String>().apply {
            addAll(periods.map { it.end.format(EditorTimeFormat) })
        }
    }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "作息时间",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "可改成你所在学校的节次时间；节次数暂不变。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outline)
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .padding(vertical = 8.dp)
                ) {
                    itemsIndexed(periods) { index, period ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "第 ${period.index} 节",
                                modifier = Modifier.width(56.dp),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = startTexts[index],
                                onValueChange = { startTexts[index] = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("开始", fontSize = 10.sp) },
                                textStyle = TextStyle(fontSize = 12.sp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
                            )
                            Text(
                                text = "—",
                                modifier = Modifier.padding(horizontal = 4.dp),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = endTexts[index],
                                onValueChange = { endTexts[index] = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("结束", fontSize = 10.sp) },
                                textStyle = TextStyle(fontSize = 12.sp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
                            )
                        }
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(4.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = {
                            var valid = true
                            val parsed = mutableListOf<Period>()
                            for (index in periods.indices) {
                                val start = parseTime(startTexts[index])
                                val end = parseTime(endTexts[index])
                                if (start == null || end == null) {
                                    error = "第 ${index + 1} 节时间格式应为 HH:mm"
                                    valid = false
                                    break
                                }
                                if (!start.isBefore(end)) {
                                    error = "第 ${index + 1} 节结束时间要晚于开始时间"
                                    valid = false
                                    break
                                }
                                parsed.add(Period(index + 1, start, end))
                            }
                            if (valid) {
                                onSave(parsed)
                            }
                        }
                    ) {
                        Text("保存")
                    }
                }
            }
        }
    }
}

private fun parseTime(text: String): LocalTime? {
    val value = text.trim()
    if (!value.matches(Regex("^\\d{1,2}:\\d{2}$"))) return null
    return runCatching { LocalTime.parse(value, EditorTimeInputFormat) }.getOrNull()
}
