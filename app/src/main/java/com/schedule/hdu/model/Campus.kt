package com.schedule.hdu.model

enum class Campus(val label: String) {
    XIASHA("下沙校区"),
    SHAOXING("绍兴校区")
}

object CampusUtils {
    private val shaoxingBuildings = listOf(
        "创智楼",
        "竞越体育中心",
        "正心楼",
        "青越文化体育中心",
        "精诚楼",
        "芯越科创中心"
    )

    fun campusOf(location: String): Campus? {
        val text = location.trim()
        if (text.isBlank()) return null

        val xiasha = text.indexOf("下沙")
        val shaoxing = text.indexOf("绍兴")
        if (xiasha >= 0 || shaoxing >= 0) {
            return when {
                xiasha >= 0 && shaoxing >= 0 ->
                    if (xiasha < shaoxing) Campus.XIASHA else Campus.SHAOXING
                xiasha >= 0 -> Campus.XIASHA
                else -> Campus.SHAOXING
            }
        }

        if (shaoxingBuildings.any { text.contains(it) }) {
            return Campus.SHAOXING
        }

        // 没有明确写校区时：除上面列出的绍兴校区楼宇/场馆外，
        // 其他教学楼、综合楼、体育场/馆、中心等默认按杭州下沙校区处理。
        val looksLikeCampusPlace = text.contains("楼") ||
            text.contains("教") ||
            text.contains("馆") ||
            text.contains("中心") ||
            text.contains("场") ||
            text.contains("教室") ||
            text.contains("报告厅") ||
            text.contains("礼堂")
        val notCampusPlace = listOf("线上", "校外", "不在教室", "待定", "未定")
            .any { text.contains(it) }
        return if (looksLikeCampusPlace && !notCampusPlace) Campus.XIASHA else null
    }

    fun conflictsWith(location: String, selected: Campus): Boolean =
        campusOf(location)?.let { it != selected } ?: false

    /**
     * 色块/详情只展示楼栋、教室、场馆，不显示校区。
     * 原始 location 仍完整保存在数据里，用于校区冲突判断。
     */
    fun displayLocation(location: String): String {
        var text = location.trim()
        text = text.replace(
            Regex("""[（(]\s*(?:下沙|绍兴)\s*校区?\s*[）)]"""),
            ""
        )
        text = text.replace(Regex("""(?:下沙|绍兴)\s*校区"""), "")
        text = text.replace(Regex("""^(?:下沙|绍兴)[\s,，、\-—]*"""), "")
        text = text.replace(Regex("""[\s,，、\-—]*(?:下沙|绍兴)$"""), "")
        text = text.replace(Regex("""[（(]\s*[）)]"""), "")
        return text.trim().trim('，', ',', '。', '、', '；', ';', '-', '—')
    }
}
