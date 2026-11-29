package com.schedule.hdu.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.data.secondclass.SecondClassActivity
import com.schedule.hdu.model.CampusUtils
import java.time.format.DateTimeFormatter

@Composable
fun SecondClassDetailDialog(
    activity: SecondClassActivity,
    alreadyAdded: Boolean,
    applying: Boolean = false,
    loading: Boolean = false,
    error: String? = null,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(activity.title, fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (loading) {
                    Text("正在读取活动详情…", fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                }
                val start = activity.start
                val end = activity.end
                if (start != null && end != null) {
                    Text(
                        "时间：${start.format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))}—" +
                            end.format(DateTimeFormatter.ofPattern("HH:mm")),
                        fontSize = 12.sp
                    )
                }
                if (activity.location.isNotBlank()) {
                    Text(
                        "地点：${CampusUtils.displayLocation(activity.location)}",
                        fontSize = 12.sp
                    )
                }
                if (activity.hostName.isNotBlank()) {
                    Text("主办：${activity.hostName}", fontSize = 12.sp)
                }
                Text(
                    "状态：" + when (activity.status) {
                        "8" -> "报名中"
                        "9" -> "即将开始"
                        "10" -> "签到中"
                        "11" -> "待签退"
                        "12" -> "签退中"
                        else -> activity.status.ifBlank { "未知" }
                    } + if (activity.joined) " · 已参加" else "",
                    fontSize = 12.sp
                )
                if (activity.detail.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(activity.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (alreadyAdded) {
                    Spacer(Modifier.height(8.dp))
                    Text("已加入日程", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !alreadyAdded && !activity.joined && !applying && !loading &&
                    activity.status == "8",
                onClick = onApply
            ) {
                Text(
                    when {
                        activity.joined || alreadyAdded -> "已报名"
                        applying -> "报名中…"
                        loading -> "读取详情…"
                        activity.status == "8" -> "报名"
                        else -> "不可报名"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
