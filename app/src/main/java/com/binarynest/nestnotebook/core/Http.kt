package com.binarynest.nestnotebook.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The server answered with an error status. [message] is safe to show to the user. */
class ApiException(val status: Int, message: String) : Exception(message)

/**
 * The whole request was sent, but no answer arrived. The provider may have done (and charged for)
 * the work, so callers must not retry this automatically.
 */
class ResponseLostException(cause: IOException, sent: String = "The file was uploaded") :
    Exception("$sent, but the answer never arrived. You may have been charged.", cause)

/** Small HTTP client on top of the platform's HttpURLConnection. All calls block. */
object Http {
    private const val CONNECT_TIMEOUT_MS = 30_000
    private const val READ_TIMEOUT_MS = 5 * 60_000
    private const val UPLOAD_READ_TIMEOUT_MS = 30 * 60_000

    fun get(url: String, headers: Map<String, String>): String {
        val conn = open(url, headers, READ_TIMEOUT_MS)
        try {
            return readResponse(conn)
        } finally {
            conn.disconnect()
        }
    }

    fun postJson(url: String, headers: Map<String, String>, body: String): String {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val conn = open(url, headers, READ_TIMEOUT_MS)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            return try {
                readResponse(conn)
            } catch (e: IOException) {
                throw ResponseLostException(e, "The request was sent")
            }
        } finally {
            conn.disconnect()
        }
    }

    fun postFile(
        url: String,
        headers: Map<String, String>,
        fields: List<Pair<String, String>>,
        file: File,
        fileName: String,
        onProgress: (Float) -> Unit = {},
    ): String {
        val boundary = "nest-" + UUID.randomUUID()
        val head = ByteArrayOutputStream()
        fun text(s: String) = head.write(s.toByteArray(Charsets.UTF_8))
        for ((name, value) in fields) {
            text("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
        }
        text(
            "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n",
        )
        val headBytes = head.toByteArray()
        val tailBytes = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
        val fileLength = file.length()

        val conn = open(url, headers, UPLOAD_READ_TIMEOUT_MS)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.setFixedLengthStreamingMode(headBytes.size + fileLength + tailBytes.size)
            conn.outputStream.use { out ->
                out.write(headBytes)
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var sent = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        sent += n
                        onProgress(if (fileLength == 0L) 1f else sent.toFloat() / fileLength)
                    }
                }
                out.write(tailBytes)
            }
            return try {
                readResponse(conn)
            } catch (e: IOException) {
                throw ResponseLostException(e)
            }
        } finally {
            conn.disconnect()
        }
    }

    internal fun open(url: String, headers: Map<String, String>, readTimeout: Int): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = readTimeout
        // Never forward an API key to wherever a redirect points.
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("Accept", "application/json")
        // Some providers, such as Ollama, refuse Android's default name with a 403.
        conn.setRequestProperty("User-Agent", "NestNotebook (Android)")
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        return conn
    }

    private fun readResponse(conn: HttpURLConnection): String {
        val status = conn.responseCode
        if (status in 200..299) {
            return conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val body = try {
            conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        } catch (_: IOException) {
            ""
        }
        throw ApiException(status, describeError(status, body))
    }

    internal fun describeError(status: Int, body: String): String {
        if (isScribeQuota(body)) return "Your ElevenLabs credit is used up. Add credit on their site, then try again."
        val reason = when (status) {
            401 -> "The API key was refused"
            403 -> "The provider refused access. Check what the key is allowed to do"
            402 -> "The provider says there is no credit left"
            404 -> "Not found. Check the model name and address"
            413 -> "The request is too large for this provider"
            429 -> "Rate limit or quota reached"
            in 300..399 -> "The address redirects elsewhere. Check the base address"
            in 500..599 -> "The provider has a problem right now"
            else -> "The provider refused the request"
        }
        val detail = runCatching { findMessage(parseJson(body).takeIf { it !is JsonPrimitive }) }.getOrNull()?.trim()?.take(300)
        return if (detail.isNullOrEmpty()) "$reason ($status)." else "$reason ($status): $detail"
    }

    /** ElevenLabs reports an empty balance as a 400 or 401, which would otherwise read as a bad key. */
    private fun isScribeQuota(body: String): Boolean = runCatching {
        val detail = parseJson(body).obj()?.get("detail").obj()
        detail?.get("status").str() == "quota_exceeded" || detail?.get("code").str() == "quota_exceeded"
    }.getOrDefault(false)

    private fun findMessage(e: JsonElement?): String? = when (e) {
        is JsonPrimitive -> e.contentOrNull
        is JsonArray -> e.firstOrNull()?.let(::findMessage)
        is JsonObject -> listOf("error", "detail", "message", "msg").firstNotNullOfOrNull { findMessage(e[it]) }
        else -> null
    }
}
