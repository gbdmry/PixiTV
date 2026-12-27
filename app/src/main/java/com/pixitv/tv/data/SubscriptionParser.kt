package com.pixitv.tv.data

import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class SubscriptionParseException(message: String) : Exception(message)

data class SubscriptionNode(
    val name: String,
    val protocol: String,
    val server: String,
    val port: Int,
) {
    val protocolLabel: String
        get() = when (protocol) {
            "vmess" -> "VMess"
            "vless" -> "VLESS"
            "trojan" -> "Trojan"
            "ss" -> "Shadowsocks"
            "ssr" -> "ShadowsocksR"
            "hysteria" -> "Hysteria"
            "hysteria2" -> "Hysteria2"
            "tuic" -> "TUIC"
            "wireguard" -> "WireGuard"
            "http" -> "HTTP"
            "https" -> "HTTPS"
            "socks5" -> "SOCKS5"
            else -> protocol.ifBlank { "未知" }
        }
}

data class SubscriptionParseResult(
    val nodes: List<SubscriptionNode>,
    val proxies: List<ProxyEndpoint>,
    val format: String,
    val warnings: List<String> = emptyList(),
) {
    val proxyCount: Int get() = proxies.size
    val hasTunnelProtocols: Boolean
        get() = nodes.any { it.protocol in setOf("vmess", "vless", "trojan", "ss", "ssr", "hysteria", "hysteria2", "tuic", "wireguard") }

    fun protocolSummary(): String = nodes.groupingBy { it.protocolLabel }.eachCount()
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .joinToString(" · ") { "${it.key} ${it.value}" }
}

/**
 * 解析“节点订阅链接”返回的内容（纯解析，不执行 VMess/VLESS 等隧道协议）。
 *
 * 支持 Base64 换行链接列表、明文分享链接、Clash/Mihomo YAML 的 proxies、节点 JSON。
 * HTTP / HTTPS / SOCKS5 节点会同时生成 [ProxyEndpoint]（可直接导入 PixiTV 联网）；
 * 其余协议作为 [SubscriptionNode] 解析和展示，但目前不能由 PixiTV 直接拨号。
 */
object SubscriptionParser {
    const val MAX_INPUT_CHARS = 512 * 1024
    const val MAX_NODES = 300
    private const val MAX_SUPPORTED_PROXIES = 8

    private val tunnelProtocols = setOf("vmess", "vless", "trojan", "ss", "ssr", "hysteria", "hysteria2", "tuic", "wireguard")
    private val ignoredJsonTypes = setOf("direct", "freedom", "block", "blackhole", "dns", "selector", "urltest", "reject")

    fun parse(rawText: String): SubscriptionParseResult {
        val text = rawText.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw SubscriptionParseException("订阅内容为空。")
        if (text.length > MAX_INPUT_CHARS) throw SubscriptionParseException("订阅内容过大（上限 512 KB）。")
        val nodes = linkedMapOf<String, SubscriptionNode>()
        val proxies = linkedMapOf<String, ProxyEndpoint>()
        val warnings = mutableListOf<String>()
        val format = parseDetected(text, nodes, proxies, warnings, depth = 0)
        if (nodes.isEmpty()) {
            val detail = warnings.firstOrNull() ?: "内容不是 Base64 链接列表、Clash YAML 或节点 JSON。"
            throw SubscriptionParseException("没有解析到节点：$detail")
        }
        val allNodes = nodes.values.toList()
        if (allNodes.size > MAX_NODES) warnings += "共识别到 ${allNodes.size} 个节点，仅显示前 $MAX_NODES 个"
        var selectedProxies = proxies.values.toList()
        if (selectedProxies.size > MAX_SUPPORTED_PROXIES) {
            warnings += "可直接使用的 HTTP / HTTPS / SOCKS5 线路超过 $MAX_SUPPORTED_PROXIES 条，仅保留前 $MAX_SUPPORTED_PROXIES 条"
            selectedProxies = selectedProxies.take(MAX_SUPPORTED_PROXIES)
        }
        if (allNodes.any { it.protocol in tunnelProtocols } && selectedProxies.isEmpty()) {
            warnings += "订阅中的 VMess / VLESS / Trojan / Shadowsocks 等节点已解析，但 PixiTV 目前不能直接拨号这些隧道协议"
        }
        return SubscriptionParseResult(
            nodes = allNodes.take(MAX_NODES),
            proxies = selectedProxies,
            format = format,
            warnings = warnings.distinct(),
        )
    }

    private fun parseDetected(
        text: String,
        nodes: MutableMap<String, SubscriptionNode>,
        proxies: MutableMap<String, ProxyEndpoint>,
        warnings: MutableList<String>,
        depth: Int,
    ): String {
        val trimmed = text.trim()
        return when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> {
                collectSupported(trimmed, proxies)
                parseJsonSubscription(trimmed, nodes, warnings)
                "JSON 节点订阅"
            }
            Regex("(?m)^\\s*proxies\\s*:").containsMatchIn(trimmed) -> {
                collectSupported(trimmed, proxies)
                parseClashSubscription(trimmed, nodes, warnings)
                "Clash YAML 订阅"
            }
            "://" in trimmed -> {
                collectSupported(trimmed, proxies)
                parseUriLines(trimmed, nodes, warnings)
                "节点链接列表"
            }
            depth < 2 -> {
                val decoded = decodeBase64Text(trimmed)
                if (decoded != null && (decoded.contains("://") || decoded.trimStart().startsWith("{") ||
                        decoded.trimStart().startsWith("[") || Regex("(?m)^\\s*proxies\\s*:").containsMatchIn(decoded))
                ) {
                    val inner = parseDetected(decoded, nodes, proxies, warnings, depth + 1)
                    "Base64 → $inner"
                } else {
                    throw SubscriptionParseException("无法识别订阅内容：不是 Base64 节点链接列表、Clash YAML 或 JSON。")
                }
            }
            else -> throw SubscriptionParseException("无法识别订阅内容：不是受支持的订阅格式。")
        }
    }

    private fun collectSupported(text: String, proxies: MutableMap<String, ProxyEndpoint>) {
        val parsed = runCatching { ProxyConfigParser.parse(text) }.getOrNull() ?: return
        parsed.proxies.forEach { proxy ->
            proxies.putIfAbsent("${proxy.kind}|${proxy.host.lowercase()}|${proxy.port}", proxy)
        }
    }

    // ---------- Plain text / share links ----------

    private fun parseUriLines(text: String, nodes: MutableMap<String, SubscriptionNode>, warnings: MutableList<String>) {
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//") || line.startsWith(";")) {
                return@forEachIndexed
            }
            if (!line.contains("://")) {
                warnings += "第 ${index + 1} 行不是节点链接，已忽略"
                return@forEachIndexed
            }
            val scheme = line.substringBefore("://").trim().lowercase()
            val node = when (scheme) {
                "vmess" -> parseVmess(line, warnings)
                "ss" -> parseShadowsocks(line, warnings)
                "ssr" -> parseShadowsocksR(line, warnings)
                else -> parseGenericUri(line, scheme, warnings)
            }
            if (node != null) addNode(nodes, node)
        }
    }

    private fun parseVmess(line: String, warnings: MutableList<String>): SubscriptionNode? {
        val payload = line.removePrefix("vmess://").substringBefore("#").trim()
        val decoded = decodeBase64Text(payload)
        if (decoded == null) {
            warnings += "无法解码一个 vmess 节点"
            return null
        }
        return try {
            val obj = Json.parseToJsonElement(decoded).jsonObjectOrNull()
                ?: throw IllegalArgumentException("not an object")
            val server = obj.firstString("add", "address", "server")
            val port = obj.firstString("port").toIntOrNull()
            if (server.isBlank() || port == null || port !in 1..65535) {
                warnings += "一个 vmess 节点缺少地址或端口"
                null
            } else {
                val name = obj.firstString("ps", "remarks", "name").ifBlank { "VMess $server:$port" }
                SubscriptionNode(name.take(80), "vmess", server.trim(), port)
            }
        } catch (_: Exception) {
            warnings += "一个 vmess 节点内容不是有效的 JSON"
            null
        }
    }

    private fun parseShadowsocks(line: String, warnings: MutableList<String>): SubscriptionNode? {
        val afterScheme = line.removePrefix("ss://")
        val fragment = afterScheme.substringAfter("#", "")
        val beforeName = afterScheme.substringBefore("#").trim()
        val body = beforeName.substringBefore("?").trimEnd('/')
        val hostPart = if ("@" in body) {
            body.substringAfterLast("@").substringBefore("/")
        } else {
            val decoded = decodeBase64Text(body)
            if (decoded == null) {
                warnings += "无法解码一个 ss 节点"
                return null
            }
            decoded.substringAfterLast("@").substringBefore("/")
        }
        val (host, port) = splitHostPort(hostPart) ?: run {
            warnings += "一个 ss 节点缺少地址或端口"
            return null
        }
        val name = decodeFragment(fragment).ifBlank { "Shadowsocks $host:$port" }
        return SubscriptionNode(name.take(80), "ss", host, port)
    }

    private fun parseShadowsocksR(line: String, warnings: MutableList<String>): SubscriptionNode? {
        val decoded = decodeBase64Text(line.removePrefix("ssr://").trim())
        if (decoded == null) {
            warnings += "无法解码一个 ssr 节点"
            return null
        }
        val main = decoded.substringBefore("/?").substringBefore("?")
        val parts = main.split(":")
        if (parts.size < 6) {
            warnings += "一个 ssr 节点格式不完整"
            return null
        }
        val host = parts[0].trim()
        val port = parts[1].toIntOrNull()
        var name = ""
        val query = decoded.substringAfter("?", "")
        if (query.isNotBlank()) {
            val remarks = query.split("&").firstOrNull { it.startsWith("remarks=") }?.substringAfter("=").orEmpty()
            val decodedRemarks = decodeBase64Text(remarks)
            if (decodedRemarks != null) name = decodedRemarks
        }
        if (host.isBlank() || port == null || port !in 1..65535) {
            warnings += "一个 ssr 节点缺少地址或端口"
            return null
        }
        return SubscriptionNode(name.ifBlank { "ShadowsocksR $host:$port" }.take(80), "ssr", host, port)
    }

    private fun parseGenericUri(line: String, rawScheme: String, warnings: MutableList<String>): SubscriptionNode? {
        val protocol = normalizeProtocol(rawScheme)
        return try {
            val uri = URI(line)
            val host = uri.host?.trim('[', ']')?.takeIf { it.isNotBlank() } ?: run {
                warnings += "一个 ${rawScheme}:// 节点缺少服务器地址"
                return null
            }
            val port = if (uri.port in 1..65535) uri.port else defaultPort(rawScheme)
            if (port !in 1..65535) {
                warnings += "一个 ${rawScheme}:// 节点缺少端口"
                return null
            }
            val name = decodeFragment(uri.rawFragment).ifBlank { "${protocolLabel(protocol)} $host:$port" }
            SubscriptionNode(name.take(80), protocol, host, port)
        } catch (_: Exception) {
            warnings += "一个 ${rawScheme}:// 节点链接无法解析"
            null
        }
    }

    private fun normalizeProtocol(raw: String): String = when (val p = raw.trim().lowercase()) {
        "socks", "socks5h" -> "socks5"
        "shadowsocks" -> "ss"
        "shadowsocksr" -> "ssr"
        "hy2" -> "hysteria2"
        "wg" -> "wireguard"
        else -> p
    }

    private fun protocolLabel(protocol: String): String = when (protocol) {
        "http" -> "HTTP"
        "https" -> "HTTPS"
        "socks5" -> "SOCKS5"
        "vless" -> "VLESS"
        "trojan" -> "Trojan"
        "hysteria" -> "Hysteria"
        "hysteria2" -> "Hysteria2"
        "tuic" -> "TUIC"
        "wireguard" -> "WireGuard"
        "vmess" -> "VMess"
        else -> protocol
    }

    private fun defaultPort(scheme: String): Int = when (scheme.lowercase()) {
        "http" -> 80
        "https", "trojan", "vless", "vmess", "hysteria", "hysteria2", "hy2", "tuic" -> 443
        "socks", "socks5", "socks5h" -> 1080
        else -> -1
    }

    // ---------- Clash / Mihomo YAML ----------

    private fun parseClashSubscription(text: String, nodes: MutableMap<String, SubscriptionNode>, warnings: MutableList<String>) {
        var inProxies = false
        var current: MutableMap<String, String>? = null
        fun flush() {
            val entry = current ?: return
            current = null
            addClashEntry(entry, nodes, warnings)
        }
        text.lineSequence().forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val indent = raw.indexOfFirst { it != ' ' }.let { if (it < 0) 0 else it }
            if (indent == 0 && !trimmed.startsWith("-")) {
                flush()
                inProxies = Regex("^proxies\\s*:").containsMatchIn(trimmed)
                return@forEach
            }
            if (!inProxies) return@forEach
            if (trimmed.startsWith("-")) {
                flush()
                val rest = trimmed.removePrefix("-").trim()
                if (rest.startsWith("{")) {
                    val inlineMap = parseInlineMap(rest)
                    val entry = mutableMapOf<String, String>()
                    inlineMap.forEach { (key, value) -> entry[key] = value }
                    addClashEntry(entry, nodes, warnings)
                } else {
                    current = mutableMapOf()
                    parseYamlPair(rest)?.let { (key, value) -> current!![key] = value }
                }
            } else {
                val entry = current ?: return@forEach
                parseYamlPair(trimmed)?.let { (key, value) -> entry[key] = value }
            }
        }
        flush()
        if (nodes.isEmpty()) warnings += "Clash YAML 的 proxies 中没有解析到节点"
    }

    private fun addClashEntry(entry: Map<String, String>, nodes: MutableMap<String, SubscriptionNode>, warnings: MutableList<String>) {
        val rawType = normalizeProtocol(entry["type"].orEmpty())
        if (rawType.isBlank() || rawType in ignoredJsonTypes) return
        val type = if (rawType == "http" && entry["tls"].equals("true", ignoreCase = true)) "https" else rawType
        val server = entry["server"]?.trim().orEmpty()
        val port = entry["port"]?.toIntOrNull()
        if (server.isBlank() || port == null || port !in 1..65535) {
            warnings += "一个 Clash 节点缺少地址或端口"
            return
        }
        val name = entry["name"]?.trim().orEmpty().ifBlank { "${protocolLabel(type)} $server:$port" }
        addNode(nodes, SubscriptionNode(name.take(80), type, server, port))
    }

    private fun parseInlineMap(text: String): Map<String, String> {
        val body = text.trim().removePrefix("{").removeSuffix("}")
        val result = linkedMapOf<String, String>()
        var depth = 0
        var start = 0
        val parts = mutableListOf<String>()
        for (i in body.indices) {
            when (body[i]) {
                '{', '[' -> depth++
                '}', ']' -> depth--
                ',' -> if (depth == 0) {
                    parts += body.substring(start, i)
                    start = i + 1
                }
            }
        }
        if (start <= body.length) parts += body.substring(start)
        parts.forEach { part ->
            val index = part.indexOf(':')
            if (index > 0) {
                val key = part.substring(0, index).trim().trim('"', '\'')
                val value = part.substring(index + 1).trim().trim('"', '\'')
                result[key] = value
            }
        }
        return result
    }

    private fun parseYamlPair(line: String): Pair<String, String>? {
        val index = line.indexOf(':')
        if (index <= 0) return null
        val key = line.substring(0, index).trim().trim('"', '\'')
        var value = line.substring(index + 1).trim()
        if (value.startsWith("\"") && value.endsWith("\"") && value.length >= 2) {
            value = value.substring(1, value.length - 1)
        } else if (value.startsWith("'") && value.endsWith("'") && value.length >= 2) {
            value = value.substring(1, value.length - 1)
        }
        return key to value
    }

    // ---------- JSON ----------

    private fun parseJsonSubscription(text: String, nodes: MutableMap<String, SubscriptionNode>, warnings: MutableList<String>) {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull()
        if (root == null) {
            warnings += "JSON 格式无效"
            return
        }
        val elements: List<JsonElement> = when (root) {
            is JsonArray -> root
            is JsonObject -> {
                val array = arrayOfKeys(root, "proxies", "servers", "nodes", "outbounds", "endpoints")
                when {
                    array != null -> array
                    root.hasAny("server", "address", "host", "add") -> listOf(root)
                    else -> emptyList()
                }
            }
            else -> emptyList()
        }
        if (elements.isEmpty()) {
            warnings += "JSON 中未找到节点数组"
            return
        }
        elements.forEach { element ->
            when (element) {
                is JsonObject -> parseJsonNode(element, nodes, warnings)
                is JsonPrimitive -> element.contentOrNull
                    ?.takeIf { it.contains("://") }
                    ?.let { parseUriLines(it, nodes, warnings) }
                else -> Unit
            }
        }
    }

    private fun parseJsonNode(item: JsonObject, nodes: MutableMap<String, SubscriptionNode>, warnings: MutableList<String>) {
        var rawType = item.firstString("type", "protocol", "scheme").trim().lowercase()
        if (rawType.isBlank() && item.hasAny("flag") && item.hasAny("server")) rawType = "https"
        val ignored = rawType in ignoredJsonTypes
        if (ignored) return
        val settings = item["settings"] as? JsonObject
        val servers = (settings?.get("servers") as? JsonArray)?.firstOrNull() as? JsonObject
        val vnext = (settings?.get("vnext") as? JsonArray)?.firstOrNull() as? JsonObject
        val host = item.firstString("server", "address", "host", "add")
            .ifBlank { servers?.firstString("address", "host", "server").orEmpty() }
            .ifBlank { vnext?.firstString("address", "host", "server").orEmpty() }
            .ifBlank { settings?.firstString("address", "host", "server").orEmpty() }
            .trim()
        val port = item.firstString("port", "server_port").toIntOrNull()
            ?: servers?.firstString("port").orEmpty().toIntOrNull()
            ?: vnext?.firstString("port").orEmpty().toIntOrNull()
            ?: settings?.firstString("port").orEmpty().toIntOrNull()
        val type = normalizeProtocol(rawType)
        if (type.isBlank() || type in ignoredJsonTypes) {
            if (item.hasAny("id", "alterId", "uuid")) warnings += "一个 JSON 节点缺少 type，已跳过"
            return
        }
        if (host.isBlank() || port == null || port !in 1..65535) {
            if (type !in setOf("vless", "vmess", "trojan", "ss")) warnings += "一个 JSON 节点缺少地址或端口，已跳过"
            return
        }
        val name = item.firstString("name", "ps", "remarks", "tag", "label").ifBlank { "${protocolLabel(type)} $host:$port" }
        addNode(nodes, SubscriptionNode(name.take(80), type, host, port))
    }

    // ---------- shared helpers ----------

    private fun addNode(nodes: MutableMap<String, SubscriptionNode>, node: SubscriptionNode) {
        val key = "${node.protocol}|${node.server.lowercase()}|${node.port}|${node.name.lowercase()}"
        nodes.putIfAbsent(key, node)
    }

    private fun splitHostPort(raw: String): Pair<String, Int>? {
        val value = raw.trim().trimEnd('/')
        val host: String
        val portText: String
        if (value.startsWith("[")) {
            val close = value.indexOf(']')
            if (close < 0 || close + 1 >= value.length || value[close + 1] != ':') return null
            host = value.substring(1, close)
            portText = value.substring(close + 2)
        } else {
            val colon = value.lastIndexOf(':')
            if (colon <= 0) return null
            host = value.substring(0, colon)
            portText = value.substring(colon + 1)
        }
        val port = portText.toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        return host to port
    }

    private fun decodeFragment(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw).trim()
    }

    private fun decodeBase64Text(text: String): String? {
        val compact = text.filterNot { it.isWhitespace() }
        if (compact.length < 8) return null
        if (!compact.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' || it == '-' || it == '_' }) return null
        val unpadded = compact.replace('-', '+').replace('_', '/').trimEnd('=')
        val padded = unpadded + "=".repeat((4 - unpadded.length % 4) % 4)
        return runCatching {
            Base64.getDecoder().decode(padded).toString(Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.firstString(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
        val value = this[key]
        if (value is JsonPrimitive && value !is JsonNull) value.contentOrNull else null
    }.orEmpty()

    private fun JsonObject.hasAny(vararg keys: String): Boolean = keys.any { key ->
        val value = this[key]
        value != null && value !is JsonNull
    }

    private fun arrayOfKeys(obj: JsonObject, vararg keys: String): JsonArray? {
        keys.forEach { key -> (obj[key] as? JsonArray)?.let { return it } }
        return null
    }

    private fun JsonElement.jsonObjectOrNull(): JsonObject? = this as? JsonObject
}
