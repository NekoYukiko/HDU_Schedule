package com.schedule.hdu

import com.schedule.hdu.data.screenshot.ocr.OcrDocument
import com.schedule.hdu.data.screenshot.ocr.OcrLine
import com.schedule.hdu.data.screenshot.rules.ScheduleTextParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ScheduleTextParserTest {
    private val reference = LocalDate.of(2026, 9, 17)
    private val parser = ScheduleTextParser()

    private fun parse(text: String, today: LocalDate = reference) =
        parser.parse(
            OcrDocument(
                rawText = text,
                lines = text.lines().filter { it.isNotBlank() }.map { OcrLine(it, 1f) }
            ),
            today,
            ZoneId.of("Asia/Shanghai")
        )

    @Test
    fun parsesAnnouncementWithNextWeekAndShortDate() {
        val parsed = parse(
            "@所有人 校赛下沙校区答辩将于下周三（12.16）下午13:30-16:00进行，具体答辩安排通知将于明后天发布，我们班推荐晋级团队如下，请先准备起来。",
            LocalDate.of(2026, 12, 13)
        )

        assertEquals("校赛下沙校区答辩", parsed.title.value)
        assertEquals(LocalDate.of(2026, 12, 16), parsed.date.value)
        assertEquals(LocalTime.of(13, 30), parsed.start.value)
        assertEquals(LocalTime.of(16, 0), parsed.end.value)
    }

    @Test
    fun extractsTitleFromChineseAnnouncements() {
        val fire = parse(
            "@全体成员 大家下午需要1点半到学生活动中心升旗广场进行消防技能实操培训，大约30分钟。"
        )
        assertEquals("消防技能实操培训", fire.title.value)
        assertEquals(LocalTime.of(13, 30), fire.start.value)

        val meeting = parse(
            "@全体成员 明天上午9:30在11教106的新生见面会，需穿院服提前15分钟到达。"
        )
        assertEquals("新生见面会", meeting.title.value)
        assertEquals(LocalDate.of(2026, 9, 18), meeting.date.value)

        val assembly = parse(
            "各位同学，明天（9月18日）上午9点在11教106开第一次年级大会，请大家提前15分钟到场签到。"
        )
        assertEquals("第一次年级大会", assembly.title.value)
        assertEquals(LocalTime.of(9, 0), assembly.start.value)
    }

    @Test
    fun fallsBackToReferenceDateWhenDateMissing() {
        val parsed = parse("15:15-15:55在11教106进行学科导论的先导课")

        assertEquals(reference, parsed.date.value)
        assertEquals(LocalTime.of(15, 15), parsed.start.value)
        assertEquals(LocalTime.of(15, 55), parsed.end.value)
    }
}
