package com.schedule.hdu.data.screenshot

import android.graphics.Bitmap
import com.schedule.hdu.data.screenshot.ocr.MlKitOcrEngine
import com.schedule.hdu.data.screenshot.rules.ParsedSchedule
import com.schedule.hdu.data.screenshot.rules.ScheduleTextParser
import java.time.LocalDate
import java.time.ZoneId

sealed class ActivityParseOutcome {
    data class Success(val schedule: ParsedSchedule) : ActivityParseOutcome()
    data class Failure(val rawText: String, val message: String) : ActivityParseOutcome()
}

/**
 * 可替换的截图解析接口。当前实现只用本机 ML Kit 中文 OCR + Kotlin 规则；
 * 不接云端 API，不上传图片或识别文字。
 */
interface ActivityImageParser {
    suspend fun parse(
        bitmap: Bitmap,
        referenceDate: LocalDate,
        zoneId: ZoneId
    ): ActivityParseOutcome
}

class OcrActivityImageParser(
    private val ocrEngine: MlKitOcrEngine = MlKitOcrEngine,
    private val rules: ScheduleTextParser = ScheduleTextParser()
) : ActivityImageParser {
    override suspend fun parse(
        bitmap: Bitmap,
        referenceDate: LocalDate,
        zoneId: ZoneId
    ): ActivityParseOutcome {
        val document = try {
            ocrEngine.recognize(bitmap)
        } catch (e: Exception) {
            return ActivityParseOutcome.Failure(
                rawText = "",
                message = "本机 OCR 失败：${e.message ?: "无法识别这张图片"}"
            )
        }
        if (document.rawText.isBlank() || document.lines.isEmpty()) {
            return ActivityParseOutcome.Failure(
                rawText = "",
                message = "没有识别到文字。请换一张更清晰、文字方向正常的图片，或手动填写。"
            )
        }
        return try {
            ActivityParseOutcome.Success(
                rules.parse(document, referenceDate, zoneId)
            )
        } catch (e: Exception) {
            ActivityParseOutcome.Failure(
                rawText = document.rawText,
                message = "规则解析失败：${e.message ?: "无法解析识别文字"}"
            )
        }
    }
}
