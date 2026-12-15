package com.schedule.hdu.data

import android.content.Context
import android.webkit.CookieManager
import com.schedule.hdu.data.secondclass.ErkeAuth
import com.schedule.hdu.data.secondclass.SecondClassCache
import com.schedule.hdu.data.xuexitong.HomeworkSyncRecord
import com.schedule.hdu.data.xuexitong.XuexitongAuth
import com.schedule.hdu.reminder.HomeworkReminderScheduler
import com.schedule.hdu.reminder.ReminderScheduler
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.StorageController

/**
 * 现场清除用户数据：
 * - timetable.json（课程、学期、订阅、待办）
 * - 学习通 Cookie / uid
 * - 二课 Admin-Token
 * - WebView 中残留的登录 Cookie
 * - 校区、作息、提醒设置（校区恢复下沙，作息恢复默认 13 节）
 *
 * 不删除刷新限频等非用户内容。
 */
object UserDataCleaner {
    fun clear(context: Context, store: TimetableStore): TimetableStore.Snapshot {
        ReminderScheduler.cancelAll(context)
        HomeworkReminderScheduler.cancelAll(context)
        context.getSharedPreferences("reminder_scheduler", Context.MODE_PRIVATE)
            .edit().clear().apply()
        context.getSharedPreferences("homework_reminders", Context.MODE_PRIVATE)
            .edit().clear().apply()
        TimetablePreferences(context).clear()

        XuexitongAuth.clear(context)
        ErkeAuth.clear(context)
        HduHelpTokenStore.clear(context)
        SunrunStandardStore.clear(context)
        SunrunCache.clear(context)
        SecondClassCache.clear(context)
        HomeworkSyncRecord.clear(context)

        runCatching {
            val cookies = CookieManager.getInstance()
            cookies.removeAllCookies(null)
            cookies.flush()
        }
        runCatching {
            GeckoRuntime.getDefault(context).storageController.clearData(
                StorageController.ClearFlags.COOKIES or
                    StorageController.ClearFlags.DOM_STORAGES or
                    StorageController.ClearFlags.AUTH_SESSIONS or
                    StorageController.ClearFlags.NETWORK_CACHE or
                    StorageController.ClearFlags.IMAGE_CACHE
            )
        }

        return store.clearAll()
    }
}
