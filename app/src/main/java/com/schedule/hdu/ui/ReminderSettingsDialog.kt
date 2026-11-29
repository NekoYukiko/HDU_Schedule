package com.schedule.hdu.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ReminderSettingsDialog(
    notificationsEnabled: Boolean,
    exactAlarmsEnabled: Boolean,
    batteryIgnoring: Boolean,
    hasReminders: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onReschedule: () -> Unit,
    onTestNotification: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提醒与权限") },
        text = {
            Column {
                Text(
                    text = if (hasReminders) {
                        "本机提醒默认提前 10 分钟；只对当前学期中开启了提醒的课程生效。"
                    } else {
                        "当前学期还没有开启提醒的课程。可以在课程编辑里打开“上课提醒”。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                PermissionRow(
                    title = "通知权限",
                    enabled = notificationsEnabled,
                    detail = if (notificationsEnabled) "已允许通知" else "未允许，到点不会弹出通知",
                    action = "设置",
                    onAction = onRequestNotifications
                )
                PermissionRow(
                    title = "精确闹钟",
                    enabled = exactAlarmsEnabled,
                    detail = if (exactAlarmsEnabled) {
                        "可申请精确到分钟的提醒"
                    } else {
                        "未开启，提醒会退化为非精确，可能延迟"
                    },
                    action = "设置",
                    onAction = onOpenExactAlarmSettings
                )
                PermissionRow(
                    title = "电池优化豁免",
                    enabled = batteryIgnoring,
                    detail = if (batteryIgnoring) {
                        "已忽略电池优化"
                    } else {
                        "系统省电策略可能延迟或拦截提醒"
                    },
                    action = "设置",
                    onAction = onOpenBatterySettings
                )

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "国产 ROM 还可能拦截自启动/后台运行；即使权限都开启，也不能保证所有手机都准时通知。" +
                        "建议把 App 加入自启动白名单，并保留系统日历作为备用。",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row {
                    TextButton(onClick = onReschedule) {
                        Text("重新安排提醒", fontSize = 12.sp)
                    }
                    TextButton(onClick = onTestNotification) {
                        Text("发送测试通知", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

@Composable
private fun PermissionRow(
    title: String,
    enabled: Boolean,
    detail: String,
    action: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (enabled) "已开启" else "未开启",
                    fontSize = 10.sp,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
            Text(
                text = detail,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = onAction) {
            Text(action, fontSize = 11.sp)
        }
    }
}
