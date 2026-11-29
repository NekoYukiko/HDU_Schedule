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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.schedule.hdu.MainActivity
import com.schedule.hdu.R
import com.schedule.hdu.data.TimetableStore
import com.schedule.hdu.model.CourseWithSessions
import com.schedule.hdu.model.Period
import com.schedule.hdu.model.RepeatType
import com.schedule.hdu.model.Session
import com.schedule.hdu.model.Term
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object ReminderScheduler {
    const val CHANNEL_ID = "class_reminders"
    const val ACTION_REMINDER = "com.schedule.hdu.action.CLASS_REMINDER"
    const val EXTRA_COURSE_ID = "course_id"
    const val EXTRA_COURSE_NAME = "course_name"
    const val EXTRA_TIME = "course_time"
    const val EXTRA_LOCATION = "course_location"
    const val EXTRA_LEAD_MINUTES = "lead_minutes"

    private const val PREFS = "reminder_scheduler"
    private const val KEY_IDS = "scheduled_ids"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "上课提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "课程开始前的本地提醒"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun notificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        return manager.canScheduleExactAlarms()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * 只安排“当前学期、开启提醒”的下一节课。失败/无权限时不崩溃；
     * 精确闹钟不可用时退化为非精确闹钟，是否准时由系统决定。
     */
    fun rescheduleAll(
        context: Context,
        snapshot: TimetableStore.Snapshot,
        periods: List<Period>
    ) {
        ensureChannel(context)
        cancelAll(context)
        val term = snapshot.term
        val now = LocalDateTime.now()
        val scheduled = mutableListOf<Int>()

        snapshot.courses
            .filter { it.course.termId == term.id && it.course.reminderEnabled }
            .forEach { item ->
                val session = item.sessions.firstOrNull() ?: return@forEach
                val start = nextClassStart(term, session, periods, now) ?: return@forEach
                val lead = item.course.reminderMinutes.coerceIn(1, 120)
                val trigger = start.minusMinutes(lead.toLong())
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                schedule(context, item, start, lead, trigger)
                scheduled.add(item.course.id.toInt())
            }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_IDS, scheduled.map { it.toString() }.toSet())
            .apply()
    }

    private fun nextClassStart(
        term: Term,
        session: Session,
        periods: List<Period>,
        now: LocalDateTime
    ): LocalDateTime? {
        val startTime = periods.firstOrNull { it.index == session.startPeriod }?.start
            ?: return null
        if (session.repeatType == RepeatType.SINGLE) {
            val date = session.date ?: return null
            val start = LocalDateTime.of(date, startTime)
            return start.takeIf { it.isAfter(now) }
        }
        session.weeks.sorted().forEach { week ->
            val date = term.mondayOfWeek(week).plusDays((session.dayOfWeek - 1).toLong())
            val start = LocalDateTime.of(date, startTime)
            if (start.isAfter(now)) return start
        }
        return null
    }

    private fun schedule(
        context: Context,
        item: CourseWithSessions,
        start: LocalDateTime,
        leadMinutes: Int,
        triggerAtMillis: Long
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_REMINDER
            putExtra(EXTRA_COURSE_ID, item.course.id.toInt())
            putExtra(EXTRA_COURSE_NAME, item.course.name)
            putExtra(EXTRA_TIME, formatStart(start))
            putExtra(EXTRA_LOCATION, item.course.location)
            putExtra(EXTRA_LEAD_MINUTES, leadMinutes)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            item.course.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val safeTrigger = triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 500)
        if (canScheduleExact(context)) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                safeTrigger,
                pending
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                safeTrigger,
                pending
            )
        }
    }

    private fun formatStart(start: LocalDateTime): String =
        "${start.monthValue}月${start.dayOfMonth}日 " +
            String.format("%02d:%02d", start.hour, start.minute)

    fun cancelAll(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val ids = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_IDS, emptySet())
            .orEmpty()
        ids.forEach { id ->
            val requestCode = id.toIntOrNull() ?: return@forEach
            val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                action = ACTION_REMINDER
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
            .remove(KEY_IDS)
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
        val courseId = intent.getIntExtra(EXTRA_COURSE_ID, 0)
        val name = intent.getStringExtra(EXTRA_COURSE_NAME) ?: "上课提醒"
        val time = intent.getStringExtra(EXTRA_TIME).orEmpty()
        val location = intent.getStringExtra(EXTRA_LOCATION).orEmpty()
        val lead = intent.getIntExtra(EXTRA_LEAD_MINUTES, 10)
        val contentIntent = PendingIntent.getActivity(
            context,
            courseId,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = buildString {
            append(time)
            if (location.isNotBlank()) append(" · ").append(location)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (lead > 0) "$lead 分钟后上课：$name" else "上课提醒：$name")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(courseId, notification)
        }
    }

    fun showTestNotification(context: Context) {
        val intent = Intent().apply {
            putExtra(EXTRA_COURSE_ID, 999_999)
            putExtra(EXTRA_COURSE_NAME, "提醒测试")
            putExtra(EXTRA_TIME, "现在")
            putExtra(EXTRA_LOCATION, "看到这条通知说明通知权限正常")
            putExtra(EXTRA_LEAD_MINUTES, 10)
        }
        showNotification(context, intent)
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
        runCatching { context.startActivity(intent) }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(android.net.Uri.parse("package:${context.packageName}"))
            runCatching { context.startActivity(intent) }
                .onFailure { openAppDetails(context) }
        } else {
            openAppDetails(context)
        }
    }

    fun openBatterySettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        runCatching { context.startActivity(intent) }
            .onFailure { openAppDetails(context) }
    }

    private fun openAppDetails(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(intent) }
    }
}
