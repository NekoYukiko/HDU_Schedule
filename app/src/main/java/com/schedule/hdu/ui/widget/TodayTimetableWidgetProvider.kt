package com.schedule.hdu.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.schedule.hdu.MainActivity
import com.schedule.hdu.R
import com.schedule.hdu.data.TimetablePreferences
import com.schedule.hdu.data.TimetableStore
import com.schedule.hdu.model.CampusUtils
import com.schedule.hdu.model.CourseWithSessions
import com.schedule.hdu.model.Period
import com.schedule.hdu.model.RepeatType
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.model.Term
import com.schedule.hdu.model.Session
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 4×2「今日课表」桌面小部件。
 *
 * 只读本机 timetable.json，不联网、不上传。数据保存后由 TimetableStore 主动刷新，
 * 系统还会按 updatePeriodMillis（30 分钟）和午夜闹钟刷新，避免跨天后仍显示昨天。
 */
class TodayTimetableWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val rows = loadTodayRows(context)
        appWidgetIds.forEach { id ->
            updateWidget(context, appWidgetManager, id, rows)
        }
        scheduleMidnight(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleMidnight(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        cancelMidnight(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            ACTION_MIDNIGHT,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                refresh(context)
                scheduleMidnight(context)
            }
        }
    }

    companion object {
        private const val ACTION_REFRESH = "com.schedule.hdu.action.REFRESH_TODAY_WIDGET"
        private const val ACTION_MIDNIGHT = "com.schedule.hdu.action.TODAY_WIDGET_MIDNIGHT"
        private const val MIDNIGHT_REQUEST = 4101

        private val dateFormatter = DateTimeFormatter.ofPattern("M月d日")
        private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private val weekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

        private data class WidgetCourse(
            val start: LocalTime?,
            val timeText: String,
            val name: String,
            val location: String,
            val color: Int
        )

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, TodayTimetableWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            val rows = loadTodayRows(context)
            ids.forEach { id -> updateWidget(context, manager, id, rows) }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int,
            rows: List<WidgetCourse>
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_today_timetable)
            val today = LocalDate.now(ZoneId.of("Asia/Shanghai"))
            val snapshot = TimetableStore(
                context,
                TimetablePreferences(context)
            ).loadOrSeed()
            val term = snapshot.terms.firstOrNull { it.id == snapshot.currentTermId }
            val weekPart = term
                ?.takeIf { it.isInTerm(today) }
                ?.let { " · 第${it.weekOf(today)}周" }
                .orEmpty()
            views.setTextViewText(
                R.id.widget_date,
                "${today.format(dateFormatter)} ${weekdayLabels[today.dayOfWeek.value - 1]}$weekPart"
            )

            val noon = LocalTime.NOON
            val morning = rows.filter { (it.start ?: LocalTime.MIN) < noon }
            val afternoon = rows.filter { (it.start ?: LocalTime.MIN) >= noon }

            fun bindColumn(
                titleId: Int,
                label: String,
                items: List<WidgetCourse>,
                itemIds: List<Int>,
                timeIds: List<Int>,
                nameIds: List<Int>,
                locationIds: List<Int>,
                emptyId: Int
            ) {
                views.setTextViewText(
                    titleId,
                    if (items.size > itemIds.size) "$label ${items.size}" else label
                )
                itemIds.forEachIndexed { index, itemId ->
                    val item = items.getOrNull(index)
                    if (item == null) {
                        views.setViewVisibility(itemId, View.GONE)
                    } else {
                        views.setViewVisibility(itemId, View.VISIBLE)
                        views.setTextViewText(timeIds[index], item.timeText)
                        views.setTextViewText(nameIds[index], item.name)
                        views.setTextViewText(locationIds[index], item.location)
                    }
                }
                views.setViewVisibility(
                    emptyId,
                    if (items.isEmpty()) View.VISIBLE else View.GONE
                )
            }

            bindColumn(
                R.id.widget_morning_title,
                "上午",
                morning,
                listOf(
                    R.id.widget_morning_item_1,
                    R.id.widget_morning_item_2,
                    R.id.widget_morning_item_3,
                    R.id.widget_morning_item_4
                ),
                listOf(
                    R.id.widget_morning_time_1,
                    R.id.widget_morning_time_2,
                    R.id.widget_morning_time_3,
                    R.id.widget_morning_time_4
                ),
                listOf(
                    R.id.widget_morning_name_1,
                    R.id.widget_morning_name_2,
                    R.id.widget_morning_name_3,
                    R.id.widget_morning_name_4
                ),
                listOf(
                    R.id.widget_morning_location_1,
                    R.id.widget_morning_location_2,
                    R.id.widget_morning_location_3,
                    R.id.widget_morning_location_4
                ),
                R.id.widget_morning_empty
            )
            bindColumn(
                R.id.widget_afternoon_title,
                "下午",
                afternoon,
                listOf(
                    R.id.widget_afternoon_item_1,
                    R.id.widget_afternoon_item_2,
                    R.id.widget_afternoon_item_3,
                    R.id.widget_afternoon_item_4
                ),
                listOf(
                    R.id.widget_afternoon_time_1,
                    R.id.widget_afternoon_time_2,
                    R.id.widget_afternoon_time_3,
                    R.id.widget_afternoon_time_4
                ),
                listOf(
                    R.id.widget_afternoon_name_1,
                    R.id.widget_afternoon_name_2,
                    R.id.widget_afternoon_name_3,
                    R.id.widget_afternoon_name_4
                ),
                listOf(
                    R.id.widget_afternoon_location_1,
                    R.id.widget_afternoon_location_2,
                    R.id.widget_afternoon_location_3,
                    R.id.widget_afternoon_location_4
                ),
                R.id.widget_afternoon_empty
            )

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPending)

            val refreshPending = PendingIntent.getBroadcast(
                context,
                1,
                Intent(context, TodayTimetableWidgetProvider::class.java)
                    .setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)

            manager.updateAppWidget(appWidgetId, views)
        }

        private fun loadTodayRows(context: Context): List<WidgetCourse> {
            val snapshot = TimetableStore(
                context,
                TimetablePreferences(context)
            ).loadOrSeed()
            val term = snapshot.terms.firstOrNull { it.id == snapshot.currentTermId }
                ?: return emptyList()
            val today = LocalDate.now(ZoneId.of("Asia/Shanghai"))
            if (!term.isInTerm(today)) return emptyList()
            val week = term.weekOf(today)
            val periods = TimetablePreferences(context).loadPeriods()
                ?: SampleTimetable.periods
            val courses = snapshot.courses.filter { it.course.termId == term.id }
            return courses
                .flatMap { item -> occurrencesForToday(item, today, week) }
                .mapNotNull { (item, session) -> toWidgetCourse(item, session, periods) }
                .sortedWith(compareBy({ it.start ?: LocalTime.MAX }, { it.name }))
        }

        private fun occurrencesForToday(
            item: CourseWithSessions,
            date: LocalDate,
            week: Int
        ): List<Pair<CourseWithSessions, com.schedule.hdu.model.Session>> {
            return item.sessions
                .filter { week in it.weeks }
                .filter {
                    when (it.repeatType) {
                        RepeatType.SINGLE -> it.date == date
                        RepeatType.WEEKLY -> it.dayOfWeek == date.dayOfWeek.value
                    }
                }
                .map { item to it }
        }

        private fun toWidgetCourse(
            item: CourseWithSessions,
            session: com.schedule.hdu.model.Session,
            periods: List<Period>
        ): WidgetCourse? {
            val periodStart = periods.firstOrNull { it.index == session.startPeriod }?.start
            val periodEnd = periods.firstOrNull { it.index == session.endPeriod }?.end
            val start = session.startTime ?: periodStart
            val end = session.endTime ?: periodEnd
            val timeText = if (start != null) {
                if (end != null) {
                    "${start.format(timeFormatter)}–${end.format(timeFormatter)}"
                } else {
                    start.format(timeFormatter)
                }
            } else {
                "第${session.startPeriod}–${session.endPeriod}节"
            }
            return WidgetCourse(
                start = start,
                timeText = timeText,
                name = item.course.name.ifBlank { "未命名课程" },
                location = CampusUtils.displayLocation(item.course.location),
                color = item.course.color.toArgb()
            )
        }

        private fun scheduleMidnight(context: Context) {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            val triggerAt = LocalDate.now(ZoneId.of("Asia/Shanghai"))
                .plusDays(1)
                .atTime(0, 1)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .toInstant()
                .toEpochMilli()
            val pending = PendingIntent.getBroadcast(
                context,
                MIDNIGHT_REQUEST,
                Intent(context, TodayTimetableWidgetProvider::class.java)
                    .setAction(ACTION_MIDNIGHT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }

        private fun cancelMidnight(context: Context) {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            val pending = PendingIntent.getBroadcast(
                context,
                MIDNIGHT_REQUEST,
                Intent(context, TodayTimetableWidgetProvider::class.java)
                    .setAction(ACTION_MIDNIGHT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            manager.cancel(pending)
        }
    }
}
