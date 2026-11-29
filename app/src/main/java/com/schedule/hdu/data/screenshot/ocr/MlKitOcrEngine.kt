package com.schedule.hdu.data.screenshot.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 本机 ML Kit 中文 OCR。使用 bundled 模型，不依赖首次动态下载。
 * 只接收 Bitmap；不读写文件，不联网。
 */
object MlKitOcrEngine {
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun recognize(bitmap: Bitmap): OcrDocument {
        val image = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    val lines = result.textBlocks.flatMap { block ->
                        block.lines.map { line ->
                            OcrLine(
                                text = line.text,
                                confidence = runCatching { line.confidence }.getOrDefault(0f),
                                top = line.boundingBox?.top ?: 0,
                                bottom = line.boundingBox?.bottom ?: 0,
                                left = line.boundingBox?.left ?: 0
                            )
                        }
                    }
                    if (continuation.isActive) {
                        continuation.resume(
                            OcrDocument(
                                rawText = result.text,
                                lines = lines
                            )
                        )
                    }
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
        }
    }
}
