package com.schedule.hdu.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.schedule.hdu.data.TimetablePreferences
import com.schedule.hdu.data.TimetableStore
import com.schedule.hdu.model.SampleTimetable
import com.schedule.hdu.ui.widget.TodayTimetableWidgetProvider

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.showNotification(context, intent)
        val pending = goAsync()
        Thread {
            runCatching {
                val preferences = TimetablePreferences(context)
                val store = TimetableStore(context, preferences)
                val snapshot = store.loadOrSeed()
                ReminderScheduler.rescheduleAll(
                    context,
                    snapshot,
                    preferences.loadPeriods() ?: SampleTimetable.periods
                )
            }
            pending.finish()
        }.start()
    }
}

/** 作业截止提醒：只负责弹通知，四个档位在排期时就已全部定好，不需要二次排期。 */
class HomeworkAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HomeworkReminderScheduler.showNotification(context, intent)
    }
}

class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            runCatching {
                val preferences = TimetablePreferences(context)
                val store = TimetableStore(context, preferences)
                val snapshot = store.loadOrSeed()
                ReminderScheduler.rescheduleAll(
                    context,
                    snapshot,
                    preferences.loadPeriods() ?: SampleTimetable.periods
                )
                // 开机/改时间后作业提醒也要重新排，否则关机期间错过的档位不会恢复。
                HomeworkReminderScheduler.rescheduleAll(context, snapshot.todos)
                TodayTimetableWidgetProvider.refresh(context)
            }
            pending.finish()
        }.start()
    }
}
