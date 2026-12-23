package com.binarynest.nestnotebook.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class Reply(val status: Int, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap())

/**
 * Answers requests on localhost and records what was sent. A null [answer] hangs up without replying.
 * With [respond] each request gets its own reply.
 */
class FakeServer(
    private val status: Int = 200,
    private val answer: String? = null,
    private val extraHeader: String = "",
    private val respond: ((FakeServer) -> Reply)? = null,
) : AutoCloseable {
    private val socket = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    val url = "http://127.0.0.1:${socket.localPort}"
    @Volatile var requestLine = ""
    @Volatile var headers = emptyMap<String, String>()
    @Volatile var body = ByteArray(0)
    @Volatile var requests = 0
    val bodyText get() = body.toString(Charsets.UTF_8)

    private val worker = thread(isDaemon = true) {
        try {
            while (true) {
                socket.accept().use { client ->
                    requests++
                    val input = client.getInputStream().buffered()
                    requestLine = line(input)
                    val found = mutableMapOf<String, String>()
                    while (true) {
                        val l = line(input)
                        if (l.isEmpty()) break
                        found[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim()
                    }
                    headers = found
                    body = input.readNBytes(found["content-length"]?.toInt() ?: 0)
                    if (respond != null) {
                        val reply = respond.invoke(this)
                        val out = client.getOutputStream()
                        val more = reply.headers.map { (k, v) -> "$k: $v\r\n" }.joinToString("")
                        out.write("HTTP/1.1 ${reply.status} X\r\nContent-Length: ${reply.body.size}\r\nConnection: close\r\n$more\r\n".toByteArray())
                        out.write(reply.body)
                        out.flush()
                    } else if (answer != null) {
                        val bytes = answer.toByteArray()
                        val out = client.getOutputStream()
                        out.write("HTTP/1.1 $status X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n$extraHeader\r\n".toByteArray())
                        out.write(bytes)
                        out.flush()
                    }
                }
            }
        } catch (_: java.io.IOException) {
            // Closed at the end of the test.
        }
    }

    private fun line(input: InputStream): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) out.write(c)
        }
        return out.toString("UTF-8")
    }

    override fun close() {
        socket.close()
        worker.join(1000)
    }
}
