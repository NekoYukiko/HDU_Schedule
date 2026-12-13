package com.schedule.hdu

import com.schedule.hdu.data.TodoImportParser
import com.schedule.hdu.model.TodoImportance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class TodoImportParserTest {
    private val today: LocalDate = LocalDate.of(2026, 9, 17)

    @Test
    fun parsesMultipleEventsAndChineseTimesFromOneMessage() {
        val text = "@全体成员  大家下午需要1点半到学生活动中心升旗广场进行消防技能实操培训，大约30分钟。15:15-15:55在11教106进行学科导论的先导课。请大家不要忘记"
        val drafts = TodoImportParser.parse(text, today)

        assertEquals(2, drafts.size)
        assertTrue(drafts.any {
            it.title == "消防技能实操培训" &&
                it.date == today &&
                it.time == LocalTime.of(13, 30)
        })
        assertTrue(drafts.any {
            it.title == "学科导论的先导课" &&
                it.date == today &&
                it.time == LocalTime.of(15, 15)
        })
    }

    @Test
    fun parsesTomorrowAndColonTime() {
        val text = "@全体成员  明天上午9:30在11教106的新生见面会，需穿院服提前15分钟到达。保险单想交未交的同学也可以在明天早上给我"
        val drafts = TodoImportParser.parse(text, today)

        assertEquals(1, drafts.size)
        assertEquals("新生见面会", drafts[0].title)
        assertEquals(today.plusDays(1), drafts[0].date)
        assertEquals(LocalTime.of(9, 30), drafts[0].time)
    }

    @Test
    fun parsesExplicitDateAndTwoChineseEvents() {
        val text = "各位同学，明天（9月18日）上午9点在11教106开第一次年级大会，请大家提前15分钟到场签到，携带学生手册。会后需按班级提交材料，请携带学籍档案（招生办统一邮寄的除外，不得拆封）、团组织关系材料（所有团员）、户口迁移材料（需迁户口的新生），并配合班助做好登记。下午1点半在11教106进行团学组织宣讲，也请大家提前到场。@所有人"
        val drafts = TodoImportParser.parse(text, today)

        assertEquals(2, drafts.size)
        assertTrue(drafts.any {
            it.title == "第一次年级大会" &&
                it.date == LocalDate.of(2026, 9, 18) &&
                it.time == LocalTime.of(9, 0)
        })
        assertTrue(drafts.any {
            it.title == "团学组织宣讲" &&
                it.date == LocalDate.of(2026, 9, 18) &&
                it.time == LocalTime.of(13, 30)
        })
    }

    @Test
    fun parsesWeekdayAndShortDate() {
        val draft = TodoImportParser.parse(
            "@所有人 校赛下沙校区答辩将于下周三（12.16）下午13:30-16:00进行，具体答辩安排通知将于明后天发布，我们班推荐晋级团队如下，请先准备起来，具体修改完善作品意见今晚我会发给各个组长。杭州AG超能陆战队、米游社、云梦纹、我要给她完整的一生、光宗耀祖组、飞行雪绒。",
            LocalDate.of(2026, 12, 13)
        ).single()

        assertEquals("校赛下沙校区答辩", draft.title)
        assertEquals(LocalDate.of(2026, 12, 16), draft.date)
        assertEquals(LocalTime.of(13, 30), draft.time)
    }

    @Test
    fun removesOcrNumericDateSuffixFromTitle() {
        val draft = TodoImportParser.parse(
            "@所有人 校赛下沙校区答辩将于下周三（1216）下午13:30-16:00进行，具体答辩安排通知将于明后天发布。",
            LocalDate.of(2026, 12, 13)
        ).single()

        assertEquals("校赛下沙校区答辩", draft.title)
        assertEquals(LocalDate.of(2026, 12, 16), draft.date)
        assertEquals(LocalTime.of(13, 30), draft.time)
    }

    @Test
    fun keepsPlainLineWithoutTime() {
        val drafts = TodoImportParser.parse("提交实验报告 重要", today)

        assertEquals(1, drafts.size)
        assertEquals("提交实验报告", drafts[0].title)
        assertEquals(today, drafts[0].date)
        assertEquals(LocalTime.of(23, 59), drafts[0].time)
        assertEquals(TodoImportance.YELLOW, drafts[0].importance)
    }

    @Test
    fun supportsMinuteFormsAndUrgency() {
        val drafts = TodoImportParser.parse("明天晚上7点半开会 紧急", today)

        assertEquals(1, drafts.size)
        assertEquals(LocalTime.of(19, 30), drafts[0].time)
        assertEquals(TodoImportance.RED, drafts[0].importance)
    }

    @Test
    fun ignoresFillerOnlyLine() {
        assertTrue(TodoImportParser.parse("@全体成员", today).isEmpty())
    }

    @Test
    fun screenshotModeJoinsWrappedLines() {
        val raw = """
            @全体成员 大家下午需要1点半到学生活动中心升旗广场进行消防技能实操培训，大约30分钟。
            15:15-15:55在11教106进行学科导论的先导课。请大家不要忘记

            @全体成员 明天上午9:30在11教106的新生见面会，需穿院服提前15分钟到达。
            保险单想交未交的同学也可以在明天早上给我

            各位同学，明天（9月18日）上午9点在11教106开第一次年级大会，请大家提前15分钟到场签到。
            会后需按班级提交材料，请携带学籍档案、团组织关系材料、户口迁移材料。
            下午1点半在11教106进行团学组织宣讲，也请大家提前到场。@所有人
        """.trimIndent()
        val drafts = TodoImportParser.parseScreenshot(raw, today)

        assertEquals(5, drafts.size)
        assertTrue(drafts.any { it.title == "消防技能实操培训" && it.time == LocalTime.of(13, 30) })
        assertTrue(drafts.any { it.title == "学科导论的先导课" && it.time == LocalTime.of(15, 15) })
        assertTrue(drafts.any { it.title == "新生见面会" && it.time == LocalTime.of(9, 30) })
        assertTrue(drafts.any { it.title == "第一次年级大会" && it.time == LocalTime.of(9, 0) })
        assertTrue(drafts.any { it.title == "团学组织宣讲" && it.time == LocalTime.of(13, 30) })
    }
}
