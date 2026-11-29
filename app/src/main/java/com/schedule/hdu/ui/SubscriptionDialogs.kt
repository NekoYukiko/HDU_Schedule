package com.schedule.hdu.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import com.schedule.hdu.model.IcsSubscription
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val SUBSCRIPTION_HELP_URL = "https://neo.hduhelp.com/schedule"

@Composable
fun SubscriptionsDialog(
    subscriptions: List<IcsSubscription>,
    onAdd: () -> Unit,
    onRefresh: (IcsSubscription) -> Unit,
    onDelete: (IcsSubscription) -> Unit,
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
                    text = "订阅",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "通过链接订阅 .ics，支持手动刷新；打开 App 时若距上次刷新满一个月会自动检查。",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    items(subscriptions) { subscription ->
                        SubscriptionRow(
                            subscription = subscription,
                            onRefresh = { onRefresh(subscription) },
                            onDelete = { onDelete(subscription) }
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    if (subscriptions.isEmpty()) {
                        item {
                            Text(
                                text = "还没有订阅。点下方“添加订阅”填一个 .ics 链接。",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 20.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onAdd) {
                        Text("添加订阅")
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
private fun SubscriptionRow(
    subscription: IcsSubscription,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = subscription.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subscription.url,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "上次刷新：${lastCheckedLabel(subscription.lastCheckedAt)} · 每月自动检查",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!subscription.lastError.isNullOrBlank()) {
                Text(
                    text = "问题：${subscription.lastError}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onRefresh) {
                    Text("立即刷新", fontSize = 12.sp)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDelete) {
                    Text("删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
fun AddSubscriptionDialog(
    initialUrl: String = "",
    initialName: String = "",
    onDismiss: () -> Unit,
    onFetch: (name: String, url: String) -> Unit
) {
    val context = LocalContext.current
    var url by remember { mutableStateOf(initialUrl) }
    var name by remember { mutableStateOf(initialName) }
    var error by remember { mutableStateOf<String?>(null) }

    fun openHelpPage() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(SUBSCRIPTION_HELP_URL))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { error = "无法打开浏览器，请手动访问 $SUBSCRIPTION_HELP_URL" }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加 .ics 订阅") },
        text = {
            Column {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "获取订阅链接教程",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "1. 点击下方“获取链接”打开杭电助手课表网页",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "2. 在网页右上角找到“获取订阅链接”",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "3. 复制链接，回到这里粘贴到下方输入框",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        TextButton(
                            onClick = { openHelpPage() },
                            contentPadding = PaddingValues(horizontal = 0.dp)
                        ) {
                            Text("获取链接", fontSize = 12.sp)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                if (initialUrl.isNotBlank()) {
                    Text(
                        text = "已填入上次订阅链接，可直接刷新或修改。",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("粘贴订阅链接（https:// 或 webcal://）") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("名称（可选）") }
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
                    text = "App 只会 GET 这个链接，不上传文件或课表。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val trimmed = url.trim()
                if (!trimmed.startsWith("http://", true) &&
                    !trimmed.startsWith("https://", true) &&
                    !trimmed.startsWith("webcal://", true)
                ) {
                    error = "链接必须以 http://、https:// 或 webcal:// 开头"
                } else {
                    onFetch(name.trim(), trimmed)
                }
            }) {
                Text("获取并预览")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private fun lastCheckedLabel(epochMillis: Long): String {
    if (epochMillis <= 0L) return "尚未刷新"
    return runCatching {
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }.getOrDefault("尚未刷新")
}
