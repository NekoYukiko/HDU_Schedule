package com.schedule.hdu.data.ics

/** 清理教务/订阅源附带的页脚，不改变事件本身。 */
object IcsTextSanitizer {
    private val creatorFooter = Regex("(?is)\\s*Created by\\b.*$")

    /** 去掉“Created by ...”及其后面的全部内容，保留前面的教师等信息。 */
    fun stripCreatorFooter(text: String): String =
        creatorFooter.replace(text, "").trim()
}
