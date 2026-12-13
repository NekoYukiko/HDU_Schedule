package com.schedule.hdu.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.schedule.hdu.data.HduHelpSyncApi
import com.schedule.hdu.data.HduHelpSunrunApi
import com.schedule.hdu.data.HduHelpTokenStore
import com.schedule.hdu.data.SunrunCache
import com.schedule.hdu.data.xuexitong.HomeworkSyncRecord
import com.schedule.hdu.data.TimetablePreferences
import com.schedule.hdu.data.TimetableStore
import com.schedule.hdu.model.HomeworkTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 每天 20:00 自动同步学习通作业；开关关闭时不排期。 */
object HomeworkAutoSyncScheduler {
    const val ACTION = "com.schedule.hdu.action.HOMEWORK_AUTO_SYNC"
    private const val REQUEST = 4921

    fun schedule(context: Context) {
        val prefs = TimetablePreferences(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST,
            Intent(context, HomeworkAutoSyncReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!prefs.isHomeworkSyncEnabled()) {
            alarmManager.cancel(pending)
            return
        }
        val now = LocalDateTime.now()
        var next = LocalDate.now().atTime(prefs.homeworkSyncTime())
        if (!next.isAfter(now)) next = next.plusDays(1)
        val trigger = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
        }
    }
}

class HomeworkAutoSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != HomeworkAutoSyncScheduler.ACTION) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = TimetablePreferences(appContext)
                if (!prefs.isHomeworkSyncEnabled()) return@launch
                val token = HduHelpTokenStore.load(appContext) ?: return@launch
                var learningCount = 0
                runCatching {
                    HduHelpSyncApi.fetchHomework(token)
                }.onSuccess { payload ->
                    val tasks = payload.items.mapNotNull { item ->
                        val deadline = item.deadline ?: return@mapNotNull null
                        HomeworkTask(
                            externalId = if (item.id.isNotBlank()) {
                                "hduhelp:${item.id}"
                            } else {
                                "hduhelp:${item.courseName}:${item.title}:$deadline"
                            },
                            courseName = item.courseName,
                            title = item.title,
                            deadline = deadline,
                            submitted = item.submitted
                        )
                    }
                    val store = TimetableStore(appContext, prefs)
                    val snapshot = store.loadOrSeed()
                    val merged = store.mergeHomework(snapshot, tasks).first
                    HomeworkReminderScheduler.rescheduleAll(appContext, merged.todos)
                    learningCount = tasks.size
                }
                runCatching {
                    HduHelpSunrunApi.fetch(token)
                }.onSuccess { data ->
                    SunrunCache.save(appContext, data)
                }
                HomeworkSyncRecord.save(
                    appContext,
                    "自动同步 $learningCount 条学习通作业并刷新阳光长跑"
                )
            } catch (_: Exception) {
                // 后台同步失败不打扰用户；下次打开 App 或次日再试。
            } finally {
                HomeworkAutoSyncScheduler.schedule(appContext)
                pending.finish()
            }
        }
    }
}
