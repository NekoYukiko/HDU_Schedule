package com.schedule.hdu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.R
import com.schedule.hdu.data.HduHelpSunrunApi
import com.schedule.hdu.data.HduHelpTokenStore
import com.schedule.hdu.data.SunrunCache
import com.schedule.hdu.data.SunrunData
import com.schedule.hdu.data.SunrunStandard
import com.schedule.hdu.data.SunrunStandardStore
import com.schedule.hdu.model.Campus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

@Composable
fun SunrunScreen(
    campus: Campus,
    resetVersion: Int = 0,
    refreshVersion: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(SunrunCache.load(context) == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf(SunrunCache.load(context)) }
    var standard by remember { mutableStateOf(SunrunStandardStore.load(context)) }
    var showEditor by remember { mutableStateOf(false) }
    var lastRefreshAt by remember { mutableLongStateOf(0L) }
    var throttleMessage by remember { mutableStateOf<String?>(null) }

    fun load(manual: Boolean = false) {
        val now = System.currentTimeMillis()
        if (manual && now - lastRefreshAt < 60_000L) {
            throttleMessage = "一分钟只能刷新一次"
            return
        }
        val token = HduHelpTokenStore.load(context)
        if (token == null) {
            loading = false
            error = "请先在设置里配置杭电助手令牌"
            return
        }
        loading = true
        error = null
        throttleMessage = null
        scope.launch {
            runCatching { HduHelpSunrunApi.fetch(token) }
                .onSuccess {
                    data = it
                    SunrunCache.save(context, it)
                    lastRefreshAt = System.currentTimeMillis()
                }
                .onFailure { error = it.message ?: "读取失败" }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        if (SunrunCache.load(context) == null) {
            load()
        } else {
            loading = false
        }
        while (true) {
            val now = ZonedDateTime.now()
            var next = now.toLocalDate().atTime(12, 0).atZone(now.zone)
            if (!next.isAfter(now)) next = next.plusDays(1)
            delay(Duration.between(now, next).toMillis())
            load()
        }
    }

    LaunchedEffect(resetVersion) {
        if (resetVersion > 0) {
            data = null
            load()
        }
    }

    LaunchedEffect(refreshVersion) {
        if (refreshVersion > 0) {
            load()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF6F7F9))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("阳光长跑", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF20242A))
                Text(
                    "有效天数 / 自定义目标，每日 12:00 自动刷新",
                    fontSize = 10.sp,
                    color = Color(0xFF6B7480)
                )
            }
            IconButton(onClick = { showEditor = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_sunrun_settings),
                    contentDescription = "设置评分标准",
                    tint = Color(0xFF20242A)
                )
            }
            IconButton(onClick = { load(manual = true) }, enabled = !loading) {
                Icon(
                    painter = painterResource(R.drawable.ic_sunrun_refresh),
                    contentDescription = "刷新",
                    tint = Color(0xFF20242A)
                )
            }
        }
        throttleMessage?.let {
            Text(it, fontSize = 10.sp, color = Color(0xFFC0392B))
        }
        Spacer(Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                val completed = data?.overview?.days ?: 0
                SunrunRing(
                    completed = completed,
                    target = standard.targetDays,
                    targetLabel = standard.targetScore
                )
                Text(
                    "目标：${standard.targetScore} 分 · 需要 ${standard.targetDays} 次 · 当前 $completed 次",
                    fontSize = 11.sp,
                    color = Color(0xFF6B7480)
                )
                val deadline = standard.deadline
                if (deadline != null) {
                    val remaining = ChronoUnit.DAYS.between(LocalDate.now(), deadline)
                    Text(
                        when {
                            remaining > 0 -> "距离截止日期还有 $remaining 天"
                            remaining == 0L -> "今天截止"
                            else -> "已截止 ${-remaining} 天"
                        },
                        fontSize = 11.sp,
                        color = if (remaining >= 0) Color(0xFF1E63F5) else Color(0xFFC0392B)
                    )
                } else {
                    Text("未设置截止日期", fontSize = 10.sp, color = Color(0xFF6B7480))
                }
                when {
                    loading -> {
                        Spacer(Modifier.height(8.dp))
                        Text("正在读取阳光长跑数据…", fontSize = 12.sp)
                    }
                    error != null -> {
                        Spacer(Modifier.height(8.dp))
                        Text(error ?: "", fontSize = 11.sp, color = Color(0xFFC0392B))
                        Text(
                            "若提示服务未授权，请先在杭电助手完成阳光长跑服务授权。",
                            fontSize = 10.sp,
                            color = Color(0xFF6B7480)
                        )
                    }
                    data != null -> {
                        val d = data!!
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SunrunStat("有效天数", "${d.overview.days}", Modifier.weight(1f))
                            SunrunStat("有效里程", "${d.overview.validMileages} m", Modifier.weight(1f))
                            SunrunStat("均速", "%.2f m/s".format(d.overview.speed), Modifier.weight(1f))
                        }
                        if (d.group.times > 0 || d.group.mileage > 0) {
                            Spacer(Modifier.height(10.dp))
                            Text("达标要求", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "${d.group.group.ifBlank { "当前分组"}} · 次数 ${d.group.times} · " +
                                    "里程 ${d.group.mileage} m · 速度 ${d.group.speed} m/s",
                                fontSize = 11.sp
                            )
                        }
                        val venues = if (campus == Campus.XIASHA) {
                            listOf(
                                "西区·副馆南侧塑胶跑道" to "07:00–21:00",
                                "东区·东田径场" to "07:00–21:00",
                                "北区·西北田径场" to "18:30–21:00"
                            )
                        } else {
                            listOf("田径场" to "07:00–21:00")
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("场地开放时间", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        venues.forEach { (name, time) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(name, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                Text(time, fontSize = 11.sp, color = Color(0xFF1E63F5))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("最近记录", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        if (d.records.isEmpty()) {
                            Text("暂无记录", fontSize = 11.sp, color = Color(0xFF6B7480))
                        } else {
                            d.records.take(10).forEach { record ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${record.date} ${record.timeDomain}", fontSize = 11.sp)
                                        Text(
                                            "${record.mileage} m · ${record.speed} m/s · " +
                                                if (record.valid) "有效" else "无效",
                                            fontSize = 9.sp,
                                            color = Color(0xFF6B7480)
                                        )
                                    }
                                    if (record.comment.isNotBlank()) {
                                        Text(record.comment, fontSize = 9.sp, color = Color(0xFF6B7480))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(96.dp))
    }

    if (showEditor) {
        SunrunStandardDialog(
            initial = standard,
            onDismiss = { showEditor = false },
            onSave = {
                standard = it
                SunrunStandardStore.save(context, it)
                showEditor = false
            }
        )
    }
}

@Composable
private fun SunrunRing(completed: Int, target: Int, targetLabel: String) {
    val safeTarget = target.coerceAtLeast(1)
    val progress = (completed.toFloat() / safeTarget).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(154.dp)) {
            val stroke = 12.dp.toPx()
            val inset = stroke / 2f
            drawArc(
                color = Color(0xFFE7EAF0),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0xFF1E63F5),
                startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$completed / $target", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("${(progress * 100).toInt()}% · 目标 $targetLabel 分", fontSize = 10.sp, color = Color(0xFF6B7480))
        }
    }
}

@Composable
private fun SunrunStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color(0xFFF6F7F9), RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        Text(label, fontSize = 9.sp, color = Color(0xFF6B7480))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
