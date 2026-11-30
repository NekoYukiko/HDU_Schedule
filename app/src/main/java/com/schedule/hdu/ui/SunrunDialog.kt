package com.schedule.hdu.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.hdu.data.HduHelpSunrunApi
import com.schedule.hdu.data.HduHelpTokenStore
import com.schedule.hdu.data.SunrunData
import com.schedule.hdu.data.SunrunStandard
import com.schedule.hdu.data.SunrunStandardStore
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun SunrunDialog(
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<SunrunData?>(null) }
    var standard by remember { mutableStateOf(SunrunStandardStore.load(context)) }
    var showStandardEditor by remember { mutableStateOf(false) }

    fun load() {
        val token = HduHelpTokenStore.load(context)
        if (token == null) {
            loading = false
            error = "请先在设置里配置杭电助手令牌"
            return
        }
        loading = true
        error = null
        scope.launch {
            runCatching { HduHelpSunrunApi.fetch(token) }
                .onSuccess { data = it }
                .onFailure { error = it.message ?: "读取失败" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 18.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "阳光长跑",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                Text(
                    "只读读取杭电助手已授权的阳光长跑数据",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    val completed = data?.overview?.validTimes ?: 0
                    SunrunProgressRing(
                        completed = completed,
                        target = standard.targetDays,
                        targetLabel = standard.targetScore
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TextButton(onClick = { showStandardEditor = true }) {
                            Text("设置评分标准", fontSize = 11.sp)
                        }
                        TextButton(onClick = { load() }, enabled = !loading) {
                            Text("刷新次数", fontSize = 11.sp)
                        }
                    }
                    Text(
                        "目标：${standard.targetScore} 分 · 需要 ${standard.targetDays} 次" +
                            " · 当前 ${completed} 次",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))

                    when {
                        loading -> Text("正在读取阳光长跑数据…", fontSize = 12.sp)
                        error != null -> {
                            Text(error ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "若提示服务未授权，请先在杭电助手完成阳光长跑服务授权。",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        data != null -> {
                            val d = data!!
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatCard("有效次数", "${d.overview.validTimes}", Modifier.weight(1f))
                                StatCard("有效里程", "${d.overview.validMileages} km", Modifier.weight(1f))
                                StatCard("均速", "%.2f".format(d.overview.speed), Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "总次数 ${d.overview.finalTimes} · 总里程 ${d.overview.totalMileages} km · ${d.overview.days} 天",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (d.group.times > 0 || d.group.mileage > 0) {
                                Spacer(Modifier.height(10.dp))
                                Text("达标要求", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    "${d.group.group.ifBlank { "当前分组"}} · 次数 ${d.group.times} · " +
                                        "里程 ${d.group.mileage} km · 速度 ${d.group.speed}",
                                    fontSize = 11.sp
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("最近记录", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            if (d.records.isEmpty()) {
                                Text("暂无记录", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                d.records.take(10).forEach { record ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${record.date} ${record.timeDomain}",
                                                fontSize = 11.sp
                                            )
                                            Text(
                                                "${record.mileage} m · ${record.speed} · " +
                                                    if (record.valid) "有效" else "无效",
                                                fontSize = 9.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (record.comment.isNotBlank()) {
                                            Text(
                                                record.comment,
                                                fontSize = 9.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStandardEditor) {
        SunrunStandardDialog(
            initial = standard,
            onDismiss = { showStandardEditor = false },
            onSave = {
                standard = it
                SunrunStandardStore.save(context, it)
                showStandardEditor = false
            }
        )
    }
}

@Composable
private fun SunrunProgressRing(
    completed: Int,
    target: Int,
    targetLabel: String
) {
    val safeTarget = target.coerceAtLeast(1)
    val progress = (completed.toFloat() / safeTarget).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(154.dp)) {
            val stroke = 12.dp.toPx()
            val inset = stroke / 2f
            drawArc(
                color = Color(0xFFE7EAF0),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0xFF1E63F5),
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "$completed / $target",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF20242A)
            )
            Text(
                "${(progress * 100).toInt()}% · 目标 $targetLabel 分",
                fontSize = 10.sp,
                color = Color(0xFF6B7480)
            )
        }
    }
}

@Composable
fun SunrunStandardDialog(
    initial: SunrunStandard,
    onDismiss: () -> Unit,
    onSave: (SunrunStandard) -> Unit
) {
    val context = LocalContext.current
    var target by remember { mutableStateOf(initial.targetScore) }
    var days by remember { mutableStateOf(initial.daysByScore) }
    var deadline by remember { mutableStateOf(initial.deadline) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("评分标准与目标") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 450.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("每个分数对应的最少跑步次数", fontSize = 11.sp)
                SunrunStandard.SCORE_LABELS.forEach { score ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$score 分", fontSize = 11.sp, modifier = Modifier.width(56.dp))
                        OutlinedTextField(
                            value = (days[score] ?: 0).toString(),
                            onValueChange = { value ->
                                val parsed = value.filter { it.isDigit() }.toIntOrNull()
                                if (parsed != null) days = days + (score to parsed)
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("次数", fontSize = 10.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("目标分数", fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SunrunStandard.SCORE_LABELS.forEach { score ->
                        FilterChip(
                            selected = target == score,
                            onClick = { target = score },
                            label = { Text("$score", fontSize = 10.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("截止日期", fontSize = 11.sp)
                TextButton(
                    onClick = {
                        val base = deadline ?: LocalDate.now()
                        DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                deadline = LocalDate.of(year, month + 1, day)
                            },
                            base.year,
                            base.monthValue - 1,
                            base.dayOfMonth
                        ).show()
                    }
                ) {
                    Text(
                        deadline?.format(DateTimeFormatter.ofPattern("yyyy年M月d日"))
                            ?: "未设置（点击选择）",
                        fontSize = 12.sp
                    )
                }
                if (deadline != null) {
                    TextButton(onClick = { deadline = null }) {
                        Text("清除截止日期", fontSize = 10.sp)
                    }
                }
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val targetDays = days[target]
                if (targetDays == null || targetDays <= 0) {
                    error = "请填写有效的目标次数"
                } else {
                    onSave(SunrunStandard(days, target, deadline))
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color(0xFFF6F7F9), RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        Text(label, fontSize = 9.sp, color = Color(0xFF6B7480))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF20242A))
    }
}
