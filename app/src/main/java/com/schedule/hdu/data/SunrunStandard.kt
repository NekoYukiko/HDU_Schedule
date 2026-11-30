package com.schedule.hdu.data

import android.content.Context
import org.json.JSONObject
import java.time.LocalDate

data class SunrunStandard(
    val daysByScore: Map<String, Int> = DEFAULT_DAYS,
    val targetScore: String = "100",
    val deadline: LocalDate? = null
) {
    val targetDays: Int
        get() = daysByScore[targetScore] ?: daysByScore["100"] ?: 21

    companion object {
        val SCORE_LABELS = listOf("0", "60", "70", "80", "90", "100", "+1", "+2", "+3", "+4", "+5")
        val DEFAULT_DAYS = linkedMapOf(
            "0" to 10,
            "60" to 14,
            "70" to 16,
            "80" to 18,
            "90" to 20,
            "100" to 21,
            "+1" to 22,
            "+2" to 24,
            "+3" to 25,
            "+4" to 26,
            "+5" to 27
        )
    }
}

object SunrunStandardStore {
    private const val PREFS = "sunrun_standard"
    private const val KEY_DAYS = "days"
    private const val KEY_TARGET = "target"
    private const val KEY_DEADLINE = "deadline"

    fun load(context: Context): SunrunStandard {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val target = prefs.getString(KEY_TARGET, "100") ?: "100"
        val deadline = prefs.getString(KEY_DEADLINE, null)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val raw = prefs.getString(KEY_DAYS, null) ?: return SunrunStandard(targetScore = target, deadline = deadline)
        return runCatching {
            val json = JSONObject(raw)
            val days = SunrunStandard.DEFAULT_DAYS.toMutableMap()
            SunrunStandard.SCORE_LABELS.forEach { score ->
                if (json.has(score)) days[score] = json.optInt(score, days[score] ?: 0)
            }
            SunrunStandard(days, target.takeIf { it in days } ?: "100", deadline)
        }.getOrDefault(SunrunStandard(targetScore = target, deadline = deadline))
    }

    fun save(context: Context, standard: SunrunStandard) {
        val json = JSONObject()
        standard.daysByScore.forEach { (score, days) -> json.put(score, days) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DAYS, json.toString())
            .putString(KEY_TARGET, standard.targetScore)
            .putString(KEY_DEADLINE, standard.deadline?.toString())
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
