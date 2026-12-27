package com.pixitv.tv

import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ProxyMode
import com.pixitv.tv.network.NetworkRouter
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkRouterAppRequestTest {
    @Test
    fun `appRequest sends app headers bearer token and form body`() {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val seen = Collections.synchronizedList(mutableListOf<Triple<String, Map<String, String>, String>>())
        val serverThread = Thread({
            repeat(2) {
                try {
                    server.accept().use { socket -> socket.serveOneRequest(seen) }
                } catch (_: Exception) {
                    // The test is ending; nothing else to do.
                }
            }
        }, "PixiTV-test-http-server").apply {
            isDaemon = true
            start()
        }
        try {
            val router = NetworkRouter { AppSettings(proxyMode = ProxyMode.DIRECT) }
            val url = "http://127.0.0.1:${server.localPort}/echo"

            val post = router.appRequest(
                url,
                accessToken = "access-demo",
                form = mapOf("grant_type" to "authorization_code", "code" to "abc"),
            )
            assertEquals("""{"ok":true}""", post.text())
            val first = seen.single()
            assertEquals("POST", first.first)
            assertEquals("Bearer access-demo", first.second["authorization"])
            assertEquals("Android", first.second["app-os"])
            assertEquals("application/json", first.second["accept"])
            assertTrue(first.second["user-agent"].orEmpty().startsWith("PixivAndroidApp/"))
            assertTrue(first.second["x-client-time"].orEmpty().matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+00:00")))
            assertTrue(first.second["x-client-hash"].orEmpty().matches(Regex("[0-9a-f]{32}")))
            assertTrue(first.second["content-type"].orEmpty().contains("application/x-www-form-urlencoded"))
            assertEquals("grant_type=authorization_code&code=abc", first.third)
            assertEquals("application/json", post.contentType)

            seen.clear()
            router.appRequest(url)
            val second = seen.single()
            assertEquals("GET", second.first)
            assertEquals(null, second.second["authorization"])
            assertEquals("", second.third)
        } finally {
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    private fun Socket.serveOneRequest(seen: MutableList<Triple<String, Map<String, String>, String>>) {
        soTimeout = 5000
        val input = BufferedInputStream(getInputStream())
        val requestLine = readHttpLine(input) ?: return
        val method = requestLine.substringBefore(' ')
        val headers = linkedMapOf<String, String>()
        while (true) {
            val line = readHttpLine(input) ?: return
            if (line.isEmpty()) break
            val separator = line.indexOf(':')
            if (separator > 0) headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(body, read, length - read)
            if (count < 0) break
            read += count
        }
        seen += Triple(method, headers, String(body, 0, read, Charsets.UTF_8))
        val responseBody = """{"ok":true}"""
        val response = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${responseBody.length}\r\nConnection: close\r\n\r\n$responseBody"
        getOutputStream().apply {
            write(response.toByteArray(Charsets.US_ASCII))
            flush()
        }
    }

    private fun readHttpLine(input: BufferedInputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (buffer.size() < 8192) {
            val value = input.read()
            if (value < 0) return if (buffer.size() == 0) null else buffer.toString(Charsets.ISO_8859_1.name())
            if (value == '\n'.code) {
                val text = buffer.toString(Charsets.ISO_8859_1.name())
                return text.trimEnd('\r')
            }
            buffer.write(value)
        }
        return null
    }
}
