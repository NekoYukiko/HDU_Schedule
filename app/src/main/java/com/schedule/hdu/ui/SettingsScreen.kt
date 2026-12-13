package com.schedule.hdu.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.model.Campus
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val SettingsText = Color(0xFF20242A)
private val SettingsMuted = Color(0xFF6B7480)
private val SettingsDivider = Color(0xFFE7EAF0)
private val SyncTimeFormat = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun SettingsScreen(
    selectedCampus: Campus,
    onCampusChange: (Campus) -> Unit,
    onEditPeriods: () -> Unit,
    onReminderSettings: () -> Unit,
    onCourseReminders: () -> Unit,
    homeworkSyncEnabled: Boolean,
    homeworkSyncTime: LocalTime,
    onHomeworkSyncChange: (Boolean) -> Unit,
    onHomeworkSyncTimeChange: (LocalTime) -> Unit,
    hduHelpConfigured: Boolean,
    hduHelpTesting: Boolean,
    hduHelpTestMessage: String?,
    onConfigureHduHelp: () -> Unit,
    onTestHduHelp: () -> Unit,
    onClearHduHelpToken: () -> Unit,
    onClearData: () -> Unit
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    var showCampusMenu by remember { mutableStateOf(false) }
    var showHomeworkMenu by remember { mutableStateOf(false) }
    var showTokenMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF6F7F9))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text("设置", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = SettingsText)
        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            SettingsMenuRow(
                title = "我的校区",
                value = selectedCampus.label,
                onClick = { showCampusMenu = true }
            )
            SettingsDividerLine()
            SettingsMenuRow(
                title = "编辑作息时间",
                value = "",
                onClick = onEditPeriods
            )
            SettingsMenuRow(
                title = "提醒与权限",
                value = "",
                onClick = onReminderSettings
            )
            SettingsMenuRow(
                title = "课程提醒设置",
                value = "",
                onClick = onCourseReminders
            )
            SettingsMenuRow(
                title = "同步时间",
                value = if (homeworkSyncEnabled) "每天 ${homeworkSyncTime.format(SyncTimeFormat)}" else "已关闭",
                onClick = { showHomeworkMenu = true }
            )
            SettingsMenuRow(
                title = "杭电助手 API 令牌",
                value = if (hduHelpConfigured) "已配置" else "未配置",
                onClick = { showTokenMenu = true }
            )
            SettingsDividerLine()
            Button(
                onClick = { showClearConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD32F2F),
                    contentColor = Color.White
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                    focusedElevation = 0.dp,
                    hoveredElevation = 0.dp,
                    disabledElevation = 0.dp
                )
            ) {
                Text("清除数据", fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(96.dp))
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("确认清除数据？") },
            text = {
                Text(
                    "将清除所有用户数据：本机保存的课表、待办、阳光长跑数据和登录状态，以及校区、作息、提醒设置。\n" +
                        "校区恢复为下沙校区，作息恢复默认 13 节。此操作不可撤销。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearData()
                }) {
                    Text("确认清除", color = Color(0xFFD32F2F))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showCampusMenu) {
        AlertDialog(
            onDismissRequest = { showCampusMenu = false },
            title = { Text("我的校区") },
            text = {
                Column {
                    Campus.values().forEach { campus ->
                        FilterChip(
                            selected = selectedCampus == campus,
                            onClick = { onCampusChange(campus) },
                            label = { Text(campus.label, fontSize = 12.sp) },
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                    Text(
                        "地点与所选校区不一致时，课程色块会高亮提醒。",
                        fontSize = 10.sp,
                        color = SettingsMuted
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showCampusMenu = false }) { Text("完成") }
            }
        )
    }

    if (showHomeworkMenu) {
        AlertDialog(
            onDismissRequest = { showHomeworkMenu = false },
            title = { Text("同步时间") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("每天 ${homeworkSyncTime.format(SyncTimeFormat)} 同步", fontSize = 13.sp)
                        Text("学习通作业和阳光长跑", fontSize = 11.sp, color = SettingsMuted)
                        TextButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute ->
                                        onHomeworkSyncTimeChange(LocalTime.of(hour, minute))
                                    },
                                    homeworkSyncTime.hour,
                                    homeworkSyncTime.minute,
                                    true
                                ).show()
                            },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                        ) {
                            Text("修改时间", fontSize = 11.sp)
                        }
                    }
                    androidx.compose.material3.Switch(
                        checked = homeworkSyncEnabled,
                        onCheckedChange = onHomeworkSyncChange
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showHomeworkMenu = false }) { Text("完成") }
            }
        )
    }

    if (showTokenMenu) {
        AlertDialog(
            onDismissRequest = { showTokenMenu = false },
            title = { Text("杭电助手 API 令牌") },
            text = {
                Column {
                    Text(
                        if (hduHelpConfigured) "已配置" else "未配置，用于只读课表/学习通",
                        fontSize = 12.sp
                    )
                    hduHelpTestMessage?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            it,
                            fontSize = 10.sp,
                            color = if (it.startsWith("✓")) Color(0xFF2E7D32) else Color(0xFFC0392B)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onConfigureHduHelp) {
                    Text(if (hduHelpConfigured) "更换令牌" else "设置令牌", fontSize = 12.sp)
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = onTestHduHelp,
                        enabled = hduHelpConfigured && !hduHelpTesting
                    ) {
                        Text(if (hduHelpTesting) "测试中…" else "测试连接", fontSize = 12.sp)
                    }
                    if (hduHelpConfigured) {
                        TextButton(onClick = onClearHduHelpToken) {
                            Text("清除令牌", fontSize = 12.sp, color = Color(0xFFD32F2F))
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun SettingsMenuRow(
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (value.isNotBlank()) {
            Text(value, fontSize = 11.sp, color = SettingsMuted)
        }
        Spacer(Modifier.width(6.dp))
        Text("›", fontSize = 16.sp, color = SettingsMuted)
    }
}

@Composable
private fun SettingsDividerLine() {
    Spacer(Modifier.height(10.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(SettingsDivider)
    )
    Spacer(Modifier.height(6.dp))
}
