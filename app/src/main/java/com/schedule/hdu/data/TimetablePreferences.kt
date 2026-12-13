package com.schedule.hdu.data

import android.content.Context
import com.schedule.hdu.model.Campus
import com.schedule.hdu.model.Period
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 轻量本地设置：作息时间。周末固定显示，不再做开关。 */
class TimetablePreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("timetable_preferences", Context.MODE_PRIVATE)

    fun loadPeriods(): List<Period>? {
        val raw = prefs.getString(KEY_PERIODS, null) ?: return null
        return runCatching {
            raw.split("|").mapIndexed { index, item ->
                val parts = item.split("-")
                Period(
                    index = index + 1,
                    start = LocalTime.parse(parts[0], TIME_FORMAT),
                    end = LocalTime.parse(parts[1], TIME_FORMAT)
                )
            }.takeIf { it.isNotEmpty() }?.let { periods ->
                // 旧版本只保存了 12 节；升级后补上第 13 节，保留用户原有时间。
                if (periods.size == 12) {
                    periods + Period(
                        index = 13,
                        start = LocalTime.of(20, 10),
                        end = LocalTime.of(21, 10)
                    )
                } else {
                    periods
                }
            }
        }.getOrNull()
    }

    fun savePeriods(periods: List<Period>) {
        val raw = periods.joinToString("|") { "${it.startLabel()}-${it.endLabel()}" }
        prefs.edit().putString(KEY_PERIODS, raw).apply()
    }

    fun loadCampus(): Campus {
        val raw = prefs.getString(KEY_CAMPUS, null) ?: return Campus.XIASHA
        return runCatching { Campus.valueOf(raw) }.getOrDefault(Campus.XIASHA)
    }

    fun saveCampus(campus: Campus) {
        prefs.edit().putString(KEY_CAMPUS, campus.name).apply()
    }

    fun isHomeworkSyncEnabled(): Boolean = prefs.getBoolean(KEY_HOMEWORK_SYNC, true)

    fun saveHomeworkSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HOMEWORK_SYNC, enabled).apply()
    }

    fun homeworkSyncTime(): LocalTime {
        val raw = prefs.getString(KEY_HOMEWORK_SYNC_TIME, null) ?: return DEFAULT_SYNC_TIME
        return runCatching { LocalTime.parse(raw, TIME_FORMAT) }.getOrDefault(DEFAULT_SYNC_TIME)
    }

    fun saveHomeworkSyncTime(time: LocalTime) {
        prefs.edit().putString(KEY_HOMEWORK_SYNC_TIME, time.format(TIME_FORMAT)).apply()
    }

    /** 清除校区和作息设置，下次读取回到默认值：下沙 + 默认 13 节。 */
    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_PERIODS = "periods"
        const val KEY_CAMPUS = "campus"
        const val KEY_HOMEWORK_SYNC = "homework_sync_enabled"
        const val KEY_HOMEWORK_SYNC_TIME = "homework_sync_time"
        val DEFAULT_SYNC_TIME: LocalTime = LocalTime.of(20, 0)
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
