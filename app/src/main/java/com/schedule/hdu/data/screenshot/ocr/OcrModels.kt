package com.schedule.hdu.data.screenshot.ocr

data class OcrLine(
    val text: String,
    /** 0 表示当前模型没有返回置信度；bundled 中文模型通常会返回 0..1。 */
    val confidence: Float,
    val top: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0
)

data class OcrDocument(
    val rawText: String,
    val lines: List<OcrLine>
)
