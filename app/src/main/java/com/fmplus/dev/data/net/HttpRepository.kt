package com.fmplus.dev.data.net

import android.util.Log
import com.fmplus.dev.data.model.HttpResult
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** HTTP/HTTPS-клиент на OkHttp (используется экраном HTTP-клиента, терминалом и удалёнными подключениями). */
object HttpRepository {
    private const val TAG = "HttpRepository"
    const val MAX_DISPLAY_BYTES = 512 * 1024

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun normalizeUrl(url: String): String {
        val u = url.trim()
        return if (u.startsWith("http://", true) || u.startsWith("https://", true)) u else "http://$u"
    }

    fun execute(
        method: String,
        url: String,
        headers: List<Pair<String, String>> = emptyList(),
        body: String? = null,
        log: Boolean = false
    ): Result<HttpResult> = runCatching {
        val m = method.trim().uppercase()
        val builder = try {
            Request.Builder().url(normalizeUrl(url))
        } catch (e: IllegalArgumentException) {
            throw IOException("Некорректный URL: $url")
        }
        var hasUa = false
        var hasAccept = false
        for ((rawKey, rawValue) in headers) {
            val key = rawKey.trim()
            if (key.isEmpty()) continue
            if (key.equals("User-Agent", true)) hasUa = true
            if (key.equals("Accept", true)) hasAccept = true
            try {
                builder.header(key, rawValue.trim())
            } catch (_: IllegalArgumentException) {
            }
        }
        if (!hasUa) builder.header("User-Agent", "FileManagerPlus-Dev/1.0 (Android)")
        if (!hasAccept) builder.header("Accept", "*/*")

        val requestBody = if (m == "GET" || m == "HEAD") {
            null
        } else {
            val contentType = headers.firstOrNull { it.first.equals("Content-Type", true) }?.second?.trim()
                ?.toMediaTypeOrNull() ?: "text/plain; charset=utf-8".toMediaTypeOrNull()
            (body ?: "").toRequestBody(contentType)
        }
        val request = try {
            builder.method(m, requestBody).build()
        } catch (e: IllegalArgumentException) {
            throw IOException("Некорректный метод или запрос: ${e.message}")
        }

        val start = System.nanoTime()
        client.newCall(request).execute().use { response ->
            val timeMs = (System.nanoTime() - start) / 1_000_000
            val result = readResponse(response, timeMs)
            if (log) {
                Log.d(TAG, "→ $m $url | ${result.code} ${result.message} | ${result.timeMs} мс | ${result.bodySize} Б")
            }
            result
        }
    }

    private fun readResponse(response: Response, timeMs: Long): HttpResult {
        val bytes = try {
            response.body?.bytes() ?: ByteArray(0)
        } catch (_: Throwable) {
            ByteArray(0)
        }
        val shown = if (bytes.size > MAX_DISPLAY_BYTES) bytes.copyOf(MAX_DISPLAY_BYTES) else bytes
        val text = String(shown, Charsets.UTF_8)
        val headers = response.headers.map { it.first to it.second }
        return HttpResult(
            code = response.code,
            message = response.message.ifBlank { if (response.isSuccessful) "OK" else "" },
            timeMs = timeMs,
            headers = headers,
            body = text,
            bodySize = bytes.size.toLong()
        )
    }

    fun formatBytes(bytes: Long): String = com.fmplus.dev.data.file.FileRepository.formatSize(bytes)

    /** Сохраняет текст в /sdcard/Download с уникальным именем. */
    fun saveToDownloads(fileName: String, content: ByteArray): Result<String> = runCatching {
        val dir = java.io.File(com.fmplus.dev.data.model.Storages.primaryRoot, "Download")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Нет доступа к папке Download")
        val target = com.fmplus.dev.data.file.FileRepository.uniqueTarget(dir, fileName)
        target.writeBytes(content)
        target.absolutePath
    }
}
