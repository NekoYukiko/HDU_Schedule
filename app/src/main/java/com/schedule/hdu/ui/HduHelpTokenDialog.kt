package com.schedule.hdu.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 只负责录入令牌；保存和连接测试由设置页负责。
 * 不在界面回显已保存的令牌，也不把令牌写入日志。
 */
@Composable
fun HduHelpTokenDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val context = LocalContext.current
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun open(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { error = "无法打开浏览器，请手动访问 $url" }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("杭电助手令牌") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "获取方式：我的 → 应用与服务授权 → 创建令牌 → 选择到期时间与动态权限（或手动勾选权限）→ 创建令牌 → 复制到软件。",
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "本软件会使用以下权限：\n" +
                        "· 读取课程与开班课信息\n" +
                        "· 读取本人学习通作业\n" +
                        "· 读取二课活动与公共目录\n" +
                        "· 报名或取消二课活动\n" +
                        "· 读取阳光长跑数据",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "学习通还需要在「服务授权」里授权学习通，否则接口会返回 40932。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { open("https://neo.hduhelp.com/navigation") },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 4.dp
                        )
                    ) {
                        Text("获取令牌", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = { open("https://neo.hduhelp.com/account/security") },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 4.dp
                        )
                    ) {
                        Text("服务授权", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("PAT（hduhelp_pat_...）") },
                    visualTransformation = PasswordVisualTransformation()
                )
                Spacer(Modifier.height(6.dp))
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val clean = token.trim()
                when {
                    clean.isBlank() -> error = "请粘贴令牌"
                    !clean.startsWith("hduhelp_pat_") -> error = "令牌应以 hduhelp_pat_ 开头"
                    else -> onSave(clean)
                }
            }) {
                Text("保存并测试", fontSize = 12.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", fontSize = 12.sp) }
        }
    )
}
