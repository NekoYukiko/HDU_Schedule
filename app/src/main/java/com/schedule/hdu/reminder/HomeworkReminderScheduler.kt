package com.schedule.hdu.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.schedule.hdu.MainActivity
import com.schedule.hdu.model.TodoItem
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 作业截止提醒：在截止前 48 / 24 / 12 / 6 小时各提醒一次。
 *
 * 只对"未完成、未提交、截止时间还没到"的待办排期；
 * 每次排期先取消上一轮，避免同一作业重复弹四次以上。
 * 精确闹钟不可用时退化为非精确闹钟，和上课提醒一致。
 */
object HomeworkReminderScheduler {
    const val CHANNEL_ID = "homework_reminders"
    const val ACTION_HOMEWORK_REMINDER = "com.schedule.hdu.action.HOMEWORK_REMINDER"
    const val EXTRA_TODO_ID = "hw_todo_id"
    const val EXTRA_TITLE = "hw_title"
    const val EXTRA_DEADLINE = "hw_deadline"
    const val EXTRA_HOURS = "hw_hours"

    private const val PREFS = "homework_reminders"
    private const val KEY_CODES = "scheduled_codes"

    /** 截止前多少小时提醒。顺序即展示顺序。 */
    val SLOTS_HOURS = intArrayOf(48, 24, 12, 6)

    private val DEADLINE_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm")

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "作业截止提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "学习通作业在截止前 48/24/12/6 小时的本地提醒"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun rescheduleAll(context: Context, todos: List<TodoItem>) {
        ensureChannel(context)
        cancelAll(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val now = LocalDateTime.now()
        val codes = mutableSetOf<String>()

        todos.asSequence()
            .filter { it.isHomework && !it.completed && !it.submittedRemotely }
            .forEach { todo ->
                val deadline = LocalDateTime.of(todo.date, todo.time)
                if (!deadline.isAfter(now)) return@forEach
                SLOTS_HOURS.forEachIndexed { index, hours ->
                    val triggerAt = deadline.minusHours(hours.toLong())
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                    if (triggerAt <= System.currentTimeMillis() + 1_000) return@forEachIndexed
                    val requestCode = requestCodeOf(todo.id, index)
                    val intent = Intent(context, HomeworkAlarmReceiver::class.java).apply {
                        action = ACTION_HOMEWORK_REMINDER
                        putExtra(EXTRA_TODO_ID, todo.id.toInt())
                        putExtra(EXTRA_TITLE, todo.title)
                        putExtra(EXTRA_DEADLINE, deadline.format(DEADLINE_FORMAT))
                        putExtra(EXTRA_HOURS, hours)
                    }
                    val pending = PendingIntent.getBroadcast(
                        context,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    if (ReminderScheduler.canScheduleExact(context)) {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pending
                        )
                    } else {
                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pending
                        )
                    }
                    codes.add(requestCode.toString())
                }
            }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_CODES, codes)
            .apply()
    }

    fun cancelAll(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val codes = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_CODES, emptySet())
            .orEmpty()
        codes.forEach { raw ->
            val requestCode = raw.toIntOrNull() ?: return@forEach
            val intent = Intent(context, HomeworkAlarmReceiver::class.java).apply {
                action = ACTION_HOMEWORK_REMINDER
            }
            val pending = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            manager.cancel(pending)
            pending.cancel()
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CODES)
            .apply()
    }

    fun showNotification(context: Context, intent: Intent) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val todoId = intent.getIntExtra(EXTRA_TODO_ID, 0)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "作业提醒" }
        val deadline = intent.getStringExtra(EXTRA_DEADLINE).orEmpty()
        val hours = intent.getIntExtra(EXTRA_HOURS, 0)
        val contentIntent = PendingIntent.getActivity(
            context,
            todoId,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = buildString {
            append(deadline).append(" 截止")
            if (hours > 0) append(" · 还剩 ").append(hours).append(" 小时")
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (hours > 0) "$hours 小时后截止：$title" else "作业截止：$title")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(todoId, notification)
        }
    }

    /**
     * 请求码 = 待办 id（截断到 8 位）× 10 + 档位下标，
     * 保证同一作业的四个档位互不覆盖，也不会和上课提醒的 id 冲突（不同 receiver）。
     */
    private fun requestCodeOf(todoId: Long, slotIndex: Int): Int =
        ((todoId % 100_000_000L).toInt() * 10) + slotIndex
}
