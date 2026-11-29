package com.schedule.hdu.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.data.secondclass.PendingSecondClassSource
import com.schedule.hdu.data.secondclass.SecondClassActivity
import com.schedule.hdu.data.secondclass.SecondClassQueryResult
import com.schedule.hdu.data.secondclass.SecondClassSlot
import com.schedule.hdu.data.secondclass.SecondClassSource
import com.schedule.hdu.model.Occurrence
import com.schedule.hdu.model.Period
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun SecondClassSelection(
    week: Int,
    weekStart: LocalDate,
    today: LocalDate,
    periods: List<Period>,
    occurrences: List<Occurrence>,
    source: SecondClassSource = PendingSecondClassSource,
    loggedIn: Boolean = false,
    loginVersion: Int = 0,
    scheduledIds: Set<String> = emptySet(),
    onAddActivity: (SecondClassActivity) -> Unit = {},
    onLogin: () -> Unit = {},
    onCancel: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedSlot by remember { mutableStateOf<SecondClassSlot?>(null) }
    var querying by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SecondClassQueryResult?>(null) }

    fun choose(slot: SecondClassSlot) {
        selectedSlot = slot
        result = null
        querying = true
        scope.launch {
            val date = weekStart.plusDays((slot.day - 1).toLong())
            result = source.query(date, slot.start, slot.end)
            querying = false
        }
    }

    LaunchedEffect(loginVersion) {
        if (loginVersion > 0) {
            selectedSlot?.let { choose(it) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "添加二课",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "第 $week 周 · 在原课表中点击空白时间段；色块按真实起止时间显示。",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onLogin) {
                Text(if (loggedIn) "重新登录" else "登录二课", fontSize = 11.sp)
            }
            TextButton(onClick = onCancel) {
                Text("取消")
            }
        }
        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(52.dp))
            for (day in 1..7) {
                val date = weekStart.plusDays((day - 1).toLong())
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = weekdayName(day),
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${date.dayOfMonth}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (date == today) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            TimetableGrid(
                weekStart = weekStart,
                today = today,
                periods = periods,
                occurrences = occurrences,
                onCourseClick = {},
                secondClassMode = true,
                selectedSlot = selectedSlot,
                onFreeSlotClick = { slot -> choose(slot) }
            )
        }

        Spacer(Modifier.height(6.dp))
        val slot = selectedSlot
        if (slot == null) {
            Text(
                text = if (loggedIn) {
                    "点击原课表中的空白时间段选择；已有课程色块按真实起止时间显示，不可点。"
                } else {
                    "先登录二课账号，再点击原课表中的空白时间段查询活动。"
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!loggedIn) {
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onLogin) {
                    Text("登录二课", fontSize = 12.sp)
                }
            }
        } else {
            val date = weekStart.plusDays((slot.day - 1).toLong())
            val dateLabel = date.format(DateTimeFormatter.ofPattern("M月d日"))
            Text(
                text = "已选：$dateLabel ${weekdayName(slot.day)} " +
                    "${slot.start.format(DateTimeFormatter.ofPattern("HH:mm"))}—" +
                    slot.end.format(DateTimeFormatter.ofPattern("HH:mm")),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(3.dp))
            when {
                querying -> Text(
                    text = "正在查询二课…",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                result is SecondClassQueryResult.Unavailable -> {
                    val message = (result as SecondClassQueryResult.Unavailable).message
                    Column {
                        Text(
                            text = message,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (!loggedIn || "登录" in message) {
                            TextButton(onClick = onLogin) {
                                Text("登录二课", fontSize = 12.sp)
                            }
                        }
                    }
                }
                result is SecondClassQueryResult.Success -> {
                    val activities = (result as SecondClassQueryResult.Success).activities
                    if (activities.isEmpty()) {
                        Text(
                            text = "该时间段暂无可报名的二课。",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        activities.forEach { activity ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(vertical = 2.dp)) {
                                    Text(
                                        text = "· ${activity.title}" +
                                            if (activity.location.isNotBlank()) " · ${activity.location}" else "",
                                        fontSize = 11.sp
                                    )
                                    if (activity.detail.isNotBlank()) {
                                        Text(
                                            text = "  ${activity.detail}" +
                                                if (activity.joined) " · 已参加" else "",
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                TextButton(
                                    enabled = activity.id !in scheduledIds,
                                    onClick = { onAddActivity(activity) }
                                ) {
                                    Text(
                                        text = if (activity.id in scheduledIds) "已加入" else "加入",
                                        fontSize = 11.sp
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

private fun weekdayName(day: Int): String = when (day) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    7 -> "周日"
    else -> ""
}
