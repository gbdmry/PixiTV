package com.pixitv.tv.network

import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ProxyEndpoint
import com.pixitv.tv.data.ProxyKind
import com.pixitv.tv.data.ProxyMode
import com.pixitv.tv.data.SettingsStore
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import okhttp3.ConnectionPool
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

enum class RouteType { DIRECT, SOCKS, HTTP, HTTPS_PROXY }

data class RouteSpec(
    val type: RouteType,
    val host: String = "",
    val port: Int = 0,
    val label: String = "直连",
)

data class FetchResult(
    val bytes: ByteArray,
    val route: String,
    val elapsedMs: Long,
    val contentType: String?,
) {
    fun text(): String = bytes.toString(Charsets.UTF_8)
}

private class HttpFailure(val code: Int) : IOException("HTTP $code")

/**
 * 所有 Pixiv 请求（页面 JSON 与图片）都从这里走。
 *
 * 默认「智能」模式会探测本机 10808 端口：v2rayNG / v2rayN 正在监听就优先走 SOCKS5，
 * 否则直连。系统级 VPN（例如 FanVPN、Clash、v2rayNG 的 VPN 模式）在「直连」模式下也会自然生效。
 */
class NetworkRouter(private val settingsProvider: () -> AppSettings) {
    constructor(settings: SettingsStore) : this({ settings.snapshot() })

    private val clients = ConcurrentHashMap<RouteSpec, OkHttpClient>()

    fun routesFor(): List<RouteSpec> = routesFor(settingsProvider())

    fun routesFor(settings: AppSettings): List<RouteSpec> {
        val local = RouteSpec(RouteType.SOCKS, LOCAL_HOST, LOCAL_PORT, "本机 SOCKS5 · $LOCAL_HOST:$LOCAL_PORT")
        val direct = RouteSpec(RouteType.DIRECT, label = "直连")
        return when (settings.proxyMode) {
            ProxyMode.DIRECT -> listOf(direct)
            ProxyMode.LOCAL -> listOf(local)
            ProxyMode.CUSTOM -> listOf(
                parseProxySpec(settings.customProxy) ?: throw PixivException.config("自定义代理格式无效"),
            )
            ProxyMode.IMPORTED -> {
                if (settings.importedProxies.isEmpty()) {
                    throw PixivException.config("尚未导入代理配置，请先在「设置 → 导入代理配置文件」中选择文件")
                }
                settings.importedProxies.map { it.toRouteSpec() }
            }
            ProxyMode.AUTO -> if (localPortOpen()) listOf(local, direct) else listOf(direct, local)
        }
    }

    fun describeRoutes(): List<String> {
        return try {
            routesFor().map { it.label }
        } catch (error: PixivException) {
            listOf(error.userMessage)
        }
    }

    fun localPortOpen(): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(LOCAL_HOST, LOCAL_PORT), 260)
                true
            }
        } catch (_: IOException) {
            false
        }
    }

    fun getText(
        url: String,
        referer: String = PIXIV_REFERER,
        maxBytes: Long = 4L * 1024 * 1024,
    ): FetchResult = fetch(url, referer, "application/json, text/plain, */*", maxBytes)

    fun getImage(url: String, maxBytes: Long = 48L * 1024 * 1024): FetchResult =
        fetch(url, PIXIV_REFERER, "image/avif,image/webp,image/apng,image/*,*/*;q=0.8", maxBytes)

    /**
     * 调用 Pixiv App API（app-api.pixiv.net）或 OAuth 端点（oauth.secure.pixiv.net）。
     * 使用 Android App 的请求头与可选的 Bearer access token；form != null 时以 POST 发送表单。
     */
    fun appRequest(
        url: String,
        accessToken: String? = null,
        form: Map<String, String>? = null,
        maxBytes: Long = 8L * 1024 * 1024,
    ): FetchResult = execute(maxBytes) {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "application/json")
            .header("Accept-Language", "zh-CN,zh;q=0.9,ja;q=0.8,en;q=0.6")
            .header("App-OS", "Android")
            .header("App-OS-Version", "Android 11")
            .header("App-Version", "5.0.166")
        val clientTime = appClientTime()
        builder.header("X-Client-Time", clientTime)
        builder.header("X-Client-Hash", md5Hex(clientTime + APP_HASH_SALT))
        if (accessToken != null) builder.header("Authorization", "Bearer $accessToken")
        if (form != null) {
            val body = FormBody.Builder()
            form.forEach { (key, value) -> body.add(key, value) }
            builder.post(body.build())
        }
        builder
    }

    fun fetch(url: String, referer: String, accept: String, maxBytes: Long): FetchResult = execute(maxBytes) {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", accept)
            .header("Accept-Language", "zh-CN,zh;q=0.9,ja;q=0.8,en;q=0.6")
        if (referer.isNotBlank()) builder.header("Referer", referer)
        builder
    }

    private fun execute(maxBytes: Long, requestFactory: () -> Request.Builder): FetchResult {
        val candidates = routesFor()
        var lastFailure: PixivException? = null
        for (route in candidates) {
            // 某些代理节点会间歇性中断 TLS 握手；握手失败通常几百毫秒就返回，多试几次很划算。
            val attempts = if (route.type == RouteType.DIRECT) 1 else 10
            for (attempt in 1..attempts) {
                val startedAt = System.nanoTime()
                try {
                    val result = requestOnce(route, requestFactory(), maxBytes)
                    return FetchResult(
                        bytes = result.first,
                        route = route.label,
                        elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt),
                        contentType = result.second,
                    )
                } catch (failure: HttpFailure) {
                    val bridgeFailure = route.type == RouteType.HTTPS_PROXY && failure.code in 502..504
                    lastFailure = if (bridgeFailure) {
                        PixivException(
                            if (failure.code == 504) PixivErrorKind.TIMEOUT else PixivErrorKind.NETWORK,
                            "HTTPS proxy tunnel failed",
                            httpCode = failure.code,
                        )
                    } else {
                        httpFailure(failure.code)
                    }
                    if (bridgeFailure) {
                        // 502/503: TLS handshake / CONNECT was dropped quickly — retry the same proxy.
                        // 504: upstream connect/handshake timed out — move on to the next candidate.
                        if (failure.code == 504 || attempt == attempts) break
                        sleepQuietly(120L * attempt)
                        continue
                    }
                    // 404/400 等确定性错误换线路也没用；403/429 则可以尝试备用线路。
                    if (failure.code !in setOf(403, 408, 429)) throw lastFailure
                    break
                } catch (failure: IOException) {
                    lastFailure = mapIoFailure(failure)
                    if (!retryable(failure) || attempt == attempts) break
                    sleepQuietly(120L * attempt)
                }
            }
            if (lastFailure?.kind == PixivErrorKind.CONFIG) break
        }
        throw lastFailure ?: PixivException(PixivErrorKind.NETWORK, "没有可用的网络线路")
    }

    private fun requestOnce(
        route: RouteSpec,
        builder: Request.Builder,
        maxBytes: Long,
    ): Pair<ByteArray, String?> {
        clients.getOrPut(route) { buildClient(route) }.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw HttpFailure(response.code)
            val body = response.body ?: throw IOException("响应正文为空")
            val declared = body.contentLength()
            if (declared > maxBytes) throw IOException("响应过大：$declared")
            val stream = body.byteStream()
            val buffer = java.io.ByteArrayOutputStream(if (declared in 1..maxBytes) declared.toInt() else 4096)
            val chunk = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(chunk)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw IOException("响应超过大小限制")
                buffer.write(chunk, 0, read)
            }
            return buffer.toByteArray() to response.header("Content-Type")
        }
    }

    private fun buildClient(route: RouteSpec): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .writeTimeout(16, TimeUnit.SECONDS)
            .callTimeout(26, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .connectionPool(ConnectionPool(4, 90, TimeUnit.SECONDS))
            .followRedirects(true)
            .followSslRedirects(true)
        when (route.type) {
            RouteType.DIRECT -> builder.proxy(Proxy.NO_PROXY)
            RouteType.SOCKS -> builder.proxy(
                Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved(route.host, route.port)),
            )
            RouteType.HTTP -> builder.proxy(
                Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(route.host, route.port)),
            )
            RouteType.HTTPS_PROXY -> {
                val localPort = HttpsProxyBridge.localPort(route.host, route.port)
                builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(LOCAL_HOST, localPort)))
                builder.readTimeout(20, TimeUnit.SECONDS)
            }
        }
        return builder.build()
    }

    private fun mapIoFailure(error: IOException): PixivException {
        if (error is PixivException) return error
        val message = error.message.orEmpty()
        return when {
            error is SocketTimeoutException || message.contains("timeout", ignoreCase = true) ->
                PixivException(PixivErrorKind.TIMEOUT, "Request timed out", cause = error)
            error is SSLException || message.contains("SSL", ignoreCase = true) ||
                message.contains("handshake", ignoreCase = true) ->
                PixivException(PixivErrorKind.TLS, "TLS handshake failed", cause = error)
            error is UnknownHostException || error is ConnectException ->
                PixivException(PixivErrorKind.NETWORK, "Cannot reach Pixiv", cause = error)
            else -> PixivException(PixivErrorKind.NETWORK, error.message ?: "Network error", cause = error)
        }
    }

    private fun httpFailure(code: Int): PixivException =
        if (code == 403 || code == 429) {
            PixivException(PixivErrorKind.BLOCKED, "HTTP $code", httpCode = code)
        } else {
            PixivException(PixivErrorKind.HTTP, "HTTP $code", httpCode = code)
        }

    private fun retryable(error: IOException): Boolean {
        if (error is SocketTimeoutException) return false
        return error is SSLException ||
            error.message.orEmpty().let {
                it.contains("handshake", true) || it.contains("closed", true) ||
                    it.contains("reset", true) || it.contains("EOF", true)
            }
    }

    private fun sleepQuietly(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun appClientTime(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'+00:00'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

    private fun md5Hex(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        const val LOCAL_HOST = "127.0.0.1"
        const val LOCAL_PORT = 10808
        const val PIXIV_REFERER = "https://www.pixiv.net/"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val APP_USER_AGENT = "PixivAndroidApp/5.0.166 (Android 11; Toshiba TV)"
        private const val APP_HASH_SALT = "28c1fdd170a5204386cb1313c7077b34f83e4aaf4aa829ce78c231e05b0bae2c"

        /**
         * 支持 socks5://host:port、socks5h://host:port、http://host:port 与 host:port。
         * 不保存带用户名密码的代理，避免凭据明文落入应用偏好。
         */
        fun parseProxySpec(input: String): RouteSpec? {
            val text = input.trim()
            if (text.isEmpty() || text.any { it.isWhitespace() } || text.contains('@')) return null
            val normalized = if (text.contains("://")) text else "socks5://$text"
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            val type = when (scheme) {
                "socks", "socks5", "socks5h" -> RouteType.SOCKS
                "http" -> RouteType.HTTP
                "https" -> RouteType.HTTPS_PROXY
                else -> return null
            }
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val defaultPort = when (type) {
                RouteType.SOCKS -> LOCAL_PORT
                RouteType.HTTPS_PROXY -> 443
                else -> 7890
            }
            val port = if (uri.port == -1) defaultPort else uri.port
            if (port !in 1..65535) return null
            if (!uri.rawPath.isNullOrBlank() && uri.rawPath != "/") return null
            if (!uri.rawQuery.isNullOrBlank() || !uri.rawFragment.isNullOrBlank()) return null
            val schemeLabel = when (type) {
                RouteType.SOCKS -> "SOCKS5"
                RouteType.HTTPS_PROXY -> "HTTPS"
                else -> "HTTP"
            }
            return RouteSpec(type, host, port, "自定义 $schemeLabel · $host:$port")
        }
    }
}

private fun ProxyEndpoint.toRouteSpec(): RouteSpec {
    val type = when (kind) {
        ProxyKind.SOCKS5 -> RouteType.SOCKS
        ProxyKind.HTTP -> RouteType.HTTP
        ProxyKind.HTTPS -> RouteType.HTTPS_PROXY
    }
    val scheme = when (kind) {
        ProxyKind.SOCKS5 -> "SOCKS5"
        ProxyKind.HTTP -> "HTTP"
        ProxyKind.HTTPS -> "HTTPS"
    }
    val displayName = name.takeIf { it.isNotBlank() }?.let { "「$it」" }.orEmpty()
    return RouteSpec(type, host, port, "导入 $displayName$scheme · $host:$port")
}
