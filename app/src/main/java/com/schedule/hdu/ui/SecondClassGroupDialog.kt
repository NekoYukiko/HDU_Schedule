package com.schedule.hdu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.data.secondclass.SecondClassActivity
import com.schedule.hdu.model.CampusUtils
import java.time.format.DateTimeFormatter

@Composable
fun SecondClassGroupDialog(
    activities: List<SecondClassActivity>,
    onSelect: (SecondClassActivity) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${activities.size} 个二课活动") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
            ) {
                activities.forEach { activity ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(activity) }
                            .padding(vertical = 7.dp)
                    ) {
                        Text(activity.title, fontSize = 13.sp)
                        Text(
                            listOf(
                                activity.start?.format(
                                    DateTimeFormatter.ofPattern("M月d日 HH:mm")
                                ).orEmpty(),
                                CampusUtils.displayLocation(activity.location)
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
