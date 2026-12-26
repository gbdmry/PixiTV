package com.pixitv.tv.network

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * OkHttp's Proxy.Type.HTTP speaks plain HTTP to the proxy.  FanVPN-style nodes are HTTPS proxies
 * (TLS to the proxy itself, then HTTP CONNECT to the target).  This in-process loopback bridge
 * accepts plain CONNECT from OkHttp, connects to the upstream proxy over TLS, forwards the
 * CONNECT tunnel, and then copies bytes in both directions.
 *
 * The bridge binds only to 127.0.0.1, uses the platform TLS stack with hostname verification, and
 * never reads or stores proxy account credentials.
 */
object HttpsProxyBridge {
    private val bridgePorts = ConcurrentHashMap<String, Int>()
    private val threadIds = AtomicInteger()
    private val workers: ExecutorService = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "PixiHttpsTunnel-${threadIds.incrementAndGet()}").apply { isDaemon = true }
    }

    @Synchronized
    fun localPort(upstreamHost: String, upstreamPort: Int): Int {
        val key = "$upstreamHost:$upstreamPort"
        bridgePorts[key]?.let { return it }
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        workers.execute { acceptLoop(server, upstreamHost, upstreamPort) }
        bridgePorts[key] = port
        return port
    }

    private fun acceptLoop(server: ServerSocket, upstreamHost: String, upstreamPort: Int) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: IOException) {
                break
            }
            workers.execute { handleClient(client, upstreamHost, upstreamPort) }
        }
    }

    private fun handleClient(client: Socket, upstreamHost: String, upstreamPort: Int) {
        var upstream: SSLSocket? = null
        var responseStarted = false
        try {
            client.soTimeout = 18000
            val clientIn = BufferedInputStream(client.getInputStream())
            val clientOut = client.getOutputStream()
            val requestLine = readLine(clientIn) ?: return
            if (!requestLine.startsWith("CONNECT ", ignoreCase = true)) {
                writeSimpleResponse(clientOut, 501, "Method Not Implemented")
                return
            }
            val headers = mutableListOf<String>()
            while (headers.size < 80) {
                val line = readLine(clientIn) ?: return
                if (line.isEmpty()) break
                headers += line
            }
            val ssl = openUpstream(upstreamHost, upstreamPort)
            upstream = ssl
            val upstreamOut = ssl.outputStream
            val upstreamIn = BufferedInputStream(ssl.inputStream)
            val request = buildString {
                append(requestLine).append("\r\n")
                headers.forEach { append(it).append("\r\n") }
                append("\r\n")
            }
            upstreamOut.write(request.toByteArray(Charsets.ISO_8859_1))
            upstreamOut.flush()
            val responseLines = readResponseHead(upstreamIn) ?: throw IOException("Upstream closed before CONNECT response")
            val statusLine = responseLines.firstOrNull().orEmpty()
            val responseHead = buildString {
                responseLines.forEach { append(it).append("\r\n") }
            }
            clientOut.write(responseHead.toByteArray(Charsets.ISO_8859_1))
            clientOut.flush()
            responseStarted = true
            if (!Regex("^HTTP/1\\.[01] 200\\b").containsMatchIn(statusLine)) return

            client.soTimeout = 0
            ssl.soTimeout = 0
            val uploadThread = Thread({
                try {
                    copy(clientIn, upstreamOut)
                    runCatching { upstreamOut.flush() }
                    runCatching { ssl.shutdownOutput() }
                } catch (_: Throwable) {
                    // Closing either socket below interrupts the other direction.
                } finally {
                    runCatching { client.close() }
                    runCatching { ssl.close() }
                }
            }, "PixiHttpsUpload-${threadIds.incrementAndGet()}").apply {
                isDaemon = true
                start()
            }
            try {
                copy(upstreamIn, clientOut)
                runCatching { clientOut.flush() }
                runCatching { client.shutdownOutput() }
            } catch (_: Throwable) {
                // The client closed the tunnel.
            }
            runCatching { uploadThread.interrupt() }
        } catch (error: Throwable) {
            if (!responseStarted) {
                val code = if (error is SocketTimeoutException) 504 else 502
                runCatching { writeSimpleResponse(client.getOutputStream(), code, if (code == 504) "Gateway Timeout" else "Bad Gateway") }
            }
        } finally {
            runCatching { client.close() }
            runCatching { upstream?.close() }
        }
    }

    private fun openUpstream(host: String, port: Int): SSLSocket {
        val socket = SSLSocketFactory.getDefault().createSocket() as SSLSocket
        socket.soTimeout = 5000
        socket.connect(InetSocketAddress(host, port), 4000)
        val params = socket.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        runCatching { params.serverNames = listOf(SNIHostName(host)) }
        socket.sslParameters = params
        socket.startHandshake()
        return socket
    }

    private fun readResponseHead(input: InputStream): List<String>? {
        val lines = mutableListOf<String>()
        val first = readLine(input) ?: return null
        lines += first
        while (lines.size < 81) {
            val line = readLine(input) ?: break
            lines += line
            if (line.isEmpty()) break
        }
        return lines
    }

    private fun readLine(input: InputStream): String? {
        val builder = StringBuilder()
        while (builder.length < 8192) {
            val byte = input.read()
            if (byte < 0) return if (builder.isEmpty()) null else builder.toString()
            if (byte == '\n'.code) {
                if (builder.isNotEmpty() && builder.last() == '\r') builder.setLength(builder.length - 1)
                return builder.toString()
            }
            builder.append(byte.toChar())
        }
        throw IOException("Proxy header line too long")
    }

    private fun writeSimpleResponse(output: OutputStream, code: Int, message: String) {
        val head = "HTTP/1.1 $code $message\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            output.flush()
        }
    }
}
