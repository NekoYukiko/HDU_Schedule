package com.schedule.hdu.data.ics

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class IcsFetchResult {
    data class Success(
        val text: String,
        val etag: String?,
        val lastModified: String?
    ) : IcsFetchResult()

    data class NotModified(
        val etag: String?,
        val lastModified: String?
    ) : IcsFetchResult()

    data class Failure(val message: String) : IcsFetchResult()
}

/**
 * 只用 GET 拉取 .ics，不上传任何内容。
 * 支持 http/https；webcal:// 按 https:// 处理。
 */
object IcsFetcher {
    private const val MAX_BYTES = 5 * 1024 * 1024

    fun fetch(url: String, etag: String?, lastModified: String?): IcsFetchResult {
        val normalized = url.trim().let {
            when {
                it.startsWith("webcal://", ignoreCase = true) ->
                    "https://" + it.substring("webcal://".length)
                else -> it
            }
        }
        val parsed = runCatching { URL(normalized) }.getOrElse {
            return IcsFetchResult.Failure("链接格式不正确")
        }
        if (parsed.protocol != "http" && parsed.protocol != "https") {
            return IcsFetchResult.Failure("只支持 http/https/webcal 链接")
        }

        var connection: HttpURLConnection? = null
        return try {
            connection = (parsed.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("Accept", "text/calendar,text/plain,*/*")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("User-Agent", "Schedule/1.0 (Android)")
                if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
                if (!lastModified.isNullOrBlank()) {
                    setRequestProperty("If-Modified-Since", lastModified)
                }
            }

            val code = connection.responseCode
            val newEtag = connection.getHeaderField("ETag")
            val newLastModified = connection.getHeaderField("Last-Modified")

            when {
                code == HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    IcsFetchResult.NotModified(newEtag ?: etag, newLastModified ?: lastModified)
                }
                code in 200..299 -> {
                    val bytes = connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_BYTES) {
                                return IcsFetchResult.Failure("文件超过 5MB，已停止下载")
                            }
                            output.write(buffer, 0, read)
                        }
                        output.toByteArray()
                    }
                    val text = bytes.toString(Charsets.UTF_8)
                    if (text.isBlank()) {
                        IcsFetchResult.Failure("服务器返回了空文件")
                    } else {
                        IcsFetchResult.Success(text, newEtag, newLastModified)
                    }
                }
                else -> {
                    val message = connection.errorStream?.bufferedReader()?.use { it.readText() }
                        ?.take(200)
                    IcsFetchResult.Failure("HTTP $code" + if (message.isNullOrBlank()) "" else "：$message")
                }
            }
        } catch (e: Exception) {
            IcsFetchResult.Failure(
                "网络请求失败：${e.message?.take(120) ?: e.javaClass.simpleName}"
            )
        } finally {
            connection?.disconnect()
        }
    }
}
