package com.schedule.hdu.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun ImportOptionsDialog(
    onImportHduHelp: () -> Unit,
    onImportFile: () -> Unit,
    onImportScreenshot: () -> Unit,
    onImportText: () -> Unit,
    onSubscribe: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "导入",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "选择一种方式把日程加入课表。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                ImportOption(
                    title = "从杭电助手导入课表",
                    detail = "使用已配置的 PAT 读取本人课表，先预览再替换旧同步课程",
                    onClick = onImportHduHelp
                )
                Spacer(Modifier.height(8.dp))
                ImportOption(
                    title = "导入 .ics 文件",
                    detail = "从本机选择 .ics 文件，先预览，确认后写入",
                    onClick = onImportFile
                )
                Spacer(Modifier.height(8.dp))
                ImportOption(
                    title = "导入截图",
                    detail = "上传图片，在本地进行 OCR + 规则提取日程",
                    onClick = onImportScreenshot
                )
                Spacer(Modifier.height(8.dp))
                ImportOption(
                    title = "导入文本",
                    detail = "粘贴活动通知文字，按规则提取时间、地点和名称",
                    onClick = onImportText
                )
                Spacer(Modifier.height(8.dp))
                ImportOption(
                    title = "订阅 .ics 链接",
                    detail = "通过链接订阅课表，支持手动刷新和每月检查",
                    onClick = onSubscribe
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportOption(
    title: String,
    detail: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = Color.White
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = detail,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("›", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
