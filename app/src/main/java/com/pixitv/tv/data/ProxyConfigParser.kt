package com.pixitv.tv.data

import com.pixitv.tv.network.NetworkRouter
import com.pixitv.tv.network.RouteSpec
import com.pixitv.tv.network.RouteType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

class ProxyImportException(message: String) : Exception(message)

data class ProxyImportResult(
    val proxies: List<ProxyEndpoint>,
    val format: String,
    val warnings: List<String> = emptyList(),
)

/**
 * 导入本机代理配置文件，支持：
 * 1. PixiTV / 通用 JSON：{ "proxies": [{ "type": "socks5", "host": "...", "port": 10808 }] }
 * 2. Clash / Mihomo YAML 的 proxies 列表（HTTP / HTTPS / SOCKS5 节点）
 * 3. 纯文本：每行一个 socks5://host:port、http://host:port、host:port；可带 "| 名称" 或 "# 名称"
 * 4. FanVPN 解密后的 { version, updated, nodes:[{name,flag,server,port}] } 自动识别为 HTTPS 代理
 *
 * PixiTV 支持 HTTP / HTTPS 正向代理与 SOCKS5 客户端（HTTPS 代理经进程内本地 TLS 隧道桥接），
 * 不能运行 VMess、VLESS、Trojan、Shadowsocks 等隧道协议；
 * 这些节点会被跳过并给出提示，用户可在 v2rayNG / Clash 等应用中运行它们，再把本地 HTTP/SOCKS 端口导入 PixiTV。
 */
object ProxyConfigParser {
    const val MAX_INPUT_CHARS = 256 * 1024
    const val MAX_PROXIES = 8

    private val unsupportedPrefixes = listOf(
        "vmess", "vless", "trojan", "ss", "ssr", "hysteria", "hy2", "tuic", "wireguard", "wg",
    )

    fun parse(rawText: String, fileName: String = ""): ProxyImportResult {
        val text = rawText.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw ProxyImportException("文件为空，未读取到代理配置。")
        if (text.length > MAX_INPUT_CHARS) throw ProxyImportException("配置文件过大（上限 256 KB）。")

        val proxies = mutableListOf<ProxyEndpoint>()
        val warnings = mutableListOf<String>()
        val unsupported = linkedSetOf<String>()
        val format: String
        when {
            text.startsWith("{") || text.startsWith("[") -> {
                format = "JSON"
                parseJson(text, proxies, warnings, unsupported)
            }
            Regex("(?m)^\\s*proxies\\s*:").containsMatchIn(text) -> {
                format = "Clash YAML"
                parseClashYaml(text, proxies, warnings, unsupported)
            }
            else -> {
                format = "文本代理列表"
                parsePlainText(text, proxies, warnings, unsupported)
            }
        }

        val unique = linkedMapOf<String, ProxyEndpoint>()
        proxies.forEach { proxy ->
            val key = "${proxy.kind}|${proxy.host.lowercase()}|${proxy.port}"
            unique.putIfAbsent(key, proxy)
        }
        if (unique.isEmpty()) {
            val hint = if (unsupported.isNotEmpty()) {
                "文件包含 ${unsupported.joinToString("、")} 节点，但 PixiTV 不内置这些隧道协议。" +
                    "请先在 v2rayNG、v2vpn 或 Clash 中导入并启动 VPN，再把代理应用的本地 HTTP / SOCKS 端口导入 PixiTV。"
            } else {
                "未找到可用的 HTTP / HTTPS / SOCKS5 线路。请检查文件内容是否包含 host、port、type 等字段。"
            }
            throw ProxyImportException(hint)
        }
        if (unsupported.isNotEmpty()) warnings += "已跳过不支持的协议：${unsupported.joinToString("、")}"
        val selected = unique.values.take(MAX_PROXIES)
        if (unique.size > MAX_PROXIES) warnings += "识别到 ${unique.size} 条可用线路，仅保留文件中的前 $MAX_PROXIES 条"
        return ProxyImportResult(selected, format, warnings)
    }

    private fun parsePlainText(
        text: String,
        output: MutableList<ProxyEndpoint>,
        warnings: MutableList<String>,
        unsupported: MutableSet<String>,
    ) {
        text.lineSequence().forEachIndexed { index, raw ->
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//") || line.startsWith(";")) {
                return@forEachIndexed
            }
            detectUnsupportedUri(line, unsupported, warnings)
            var name = ""
            if (line.contains('|')) {
                val parts = line.split('|', limit = 2)
                name = parts[0].trim().take(40)
                line = parts[1].trim()
            }
            val inlineComment = Regex("\\s+#").find(line)
            if (inlineComment != null) {
                val comment = line.substring(inlineComment.range.first + 1).trim().removePrefix("#").trim()
                if (name.isEmpty()) name = comment.take(40)
                line = line.substring(0, inlineComment.range.first).trim()
            }
            val fragmentIndex = if (line.contains("://")) line.indexOf('#') else -1
            if (fragmentIndex > 0) {
                if (name.isEmpty()) name = line.substring(fragmentIndex + 1).trim().take(40)
                line = line.substring(0, fragmentIndex).trim()
            }
            val spec = NetworkRouter.parseProxySpec(line)
            if (spec != null) {
                output += spec.toEndpoint(name)
            } else if (!isUnsupportedUri(line)) {
                warnings += "第 ${index + 1} 行格式无法识别，已忽略"
            }
        }
    }

    private fun detectUnsupportedUri(line: String, unsupported: MutableSet<String>, warnings: MutableList<String>) {
        val scheme = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://").find(line)?.groupValues?.getOrNull(1)?.lowercase()
            ?: return
        if (scheme in unsupportedPrefixes) {
            unsupported += scheme
            if (unsupported.size == 1) warnings += "检测到 $scheme:// 节点；PixiTV 只能使用 HTTP / SOCKS5 正向代理"
        }
    }

    private fun isUnsupportedUri(line: String): Boolean {
        val scheme = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://").find(line)?.groupValues?.getOrNull(1)?.lowercase()
        return scheme in unsupportedPrefixes
    }

    private fun parseJson(
        text: String,
        output: MutableList<ProxyEndpoint>,
        warnings: MutableList<String>,
        unsupported: MutableSet<String>,
    ) {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (error: Exception) {
            throw ProxyImportException("JSON 格式无效，无法导入代理配置。")
        }
        val entries: List<JsonElement> = when (root) {
            is JsonArray -> root
            is JsonObject -> {
                val array = listOf("proxies", "servers", "endpoints", "nodes", "outbounds")
                    .firstNotNullOfOrNull { root[it] as? JsonArray }
                if (array != null) {
                    array
                } else if (root.hasAny("host", "server", "address", "type", "protocol")) {
                    listOf(root)
                } else {
                    warnings += "JSON 中未找到 proxies、servers、endpoints 或 outbounds 列表"
                    emptyList()
                }
            }
            else -> emptyList()
        }
        entries.forEach { element ->
            val item = element as? JsonObject
            if (item != null) parseJsonObjectEndpoint(item, output, warnings, unsupported)
            else (element as? JsonPrimitive)?.contentOrNull?.let { raw ->
                val spec = NetworkRouter.parseProxySpec(raw)
                if (spec != null) output += spec.toEndpoint("")
                else detectUnsupportedText(raw, unsupported, warnings)
            }
        }
    }

    private fun parseJsonObjectEndpoint(
        item: JsonObject,
        output: MutableList<ProxyEndpoint>,
        warnings: MutableList<String>,
        unsupported: MutableSet<String>,
    ) {
        val name = item.firstString("name", "remarks", "remark", "tag", "ps").take(40)
        val settings = item["settings"] as? JsonObject
        val firstServer = (settings?.get("servers") as? JsonArray)?.firstOrNull() as? JsonObject
        val typeRaw = item.firstString("type", "protocol", "scheme", "proxyType")
            .ifBlank { firstServer?.firstString("type", "protocol").orEmpty() }
        val host = item.firstString("host", "server", "address", "addr")
            .ifBlank { firstServer?.firstString("host", "server", "address", "addr").orEmpty() }
            .ifBlank { settings?.firstString("host", "server", "address").orEmpty() }
        val port = item.firstInt("port", "server_port", "serverPort", "local_port")
            ?: firstServer?.firstInt("port", "server_port")
        val hasCredentials = item.firstString("username", "user", "password", "pass", "passwd").isNotBlank()
        if (hasCredentials) {
            warnings += "已跳过需要用户名 / 密码的线路${if (name.isBlank()) "" else "「$name」"}"
            return
        }
        if (typeRaw.isNullOrBlank()) {
            // FanVPN 扩展导出的 encrypted config 解密后为 { version, updated, nodes:[{name,flag,server,port}] }，
            // 没有 type 字段；其代理是 HTTPS 正向代理（TLS 到代理服务器），可据此安全地识别。
            if (item.hasAny("flag") && !host.isNullOrBlank() && port != null && port in 1..65535) {
                output += ProxyEndpoint(ProxyKind.HTTPS, host.trim(), port, name)
                return
            }
            if (item.hasAny("id", "alterId", "network", "servername", "flow")) {
                unsupported += "vmess/vless"
            } else if (!item.hasAny("protocol") && item.hasAny("address", "server")) {
                warnings += "已跳过缺少 type / protocol 的条目${if (name.isBlank()) "" else "「$name」"}"
            }
            return
        }
        var kind = kindFor(typeRaw)
        if (kind == ProxyKind.HTTP && item.firstBool("tls")) kind = ProxyKind.HTTPS
        if (kind == null) {
            val protocol = typeRaw.trim().lowercase()
            if (protocol !in setOf("direct", "freedom", "block", "blackhole", "dns", "selector", "urltest")) {
                unsupported += protocol
            }
            return
        }
        if (host.isNullOrBlank() || port == null || port !in 1..65535) {
            warnings += "已跳过字段不完整的线路${if (name.isBlank()) "" else "「$name」"}"
            return
        }
        output += ProxyEndpoint(kind, host.trim(), port, name)
    }

    private fun detectUnsupportedText(raw: String, unsupported: MutableSet<String>, warnings: MutableList<String>) {
        if (isUnsupportedUri(raw)) {
            val scheme = raw.substringBefore("://").lowercase()
            unsupported += scheme
        } else {
            warnings += "JSON 中存在无法识别的代理字符串，已忽略"
        }
    }

    private fun parseClashYaml(
        text: String,
        output: MutableList<ProxyEndpoint>,
        warnings: MutableList<String>,
        unsupported: MutableSet<String>,
    ) {
        var inProxies = false
        var current: MutableMap<String, String>? = null
        fun flush() {
            current?.let { addClashEntry(it, output, warnings, unsupported) }
            current = null
        }
        text.lineSequence().forEach { rawLine ->
            val line = stripYamlComment(rawLine)
            if (line.isBlank()) return@forEach
            val indent = line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val trimmed = line.trim()
            if (!inProxies) {
                if (Regex("^proxies\\s*:").matches(trimmed)) inProxies = true
                return@forEach
            }
            if (indent == 0 && !trimmed.startsWith("-")) {
                flush()
                inProxies = false
                return@forEach
            }
            if (trimmed.startsWith("-")) {
                flush()
                val rest = trimmed.removePrefix("-").trim()
                if (rest.startsWith("{")) {
                    parseInlineYamlMap(rest)?.let { addClashEntry(it, output, warnings, unsupported) }
                } else if (rest.isNotBlank()) {
                    val entry = mutableMapOf<String, String>()
                    parseYamlPair(rest)?.let { entry[it.first] = it.second }
                    current = entry
                }
            } else {
                val entry = current
                if (entry != null) parseYamlPair(trimmed)?.let { entry[it.first] = it.second }
            }
        }
        flush()
    }

    private fun addClashEntry(
        entry: Map<String, String>,
        output: MutableList<ProxyEndpoint>,
        warnings: MutableList<String>,
        unsupported: MutableSet<String>,
    ) {
        val type = entry["type"]?.trim()?.lowercase()
        val name = (entry["name"] ?: "").trim().take(40)
        if (type.isNullOrBlank()) return
        val kind = kindFor(type)
        if (kind == null) {
            if (type !in setOf("direct", "reject", "proxy", "dns")) unsupported += type
            return
        }
        val effectiveKind = if (kind == ProxyKind.HTTP && entry["tls"].equals("true", ignoreCase = true)) {
            ProxyKind.HTTPS
        } else {
            kind
        }
        val credentials = listOf("username", "password", "user", "pass", "passwd", "auth")
            .any { !entry[it].isNullOrBlank() }
        if (credentials) {
            warnings += "已跳过需要用户名 / 密码的线路${if (name.isBlank()) "" else "「$name」"}"
            return
        }
        val host = (entry["server"] ?: entry["host"] ?: entry["address"])?.trim()
        val port = (entry["port"] ?: entry["server_port"])?.trim()?.toIntOrNull()
        if (host.isNullOrBlank() || port == null || port !in 1..65535) {
            warnings += "已跳过字段不完整的线路${if (name.isBlank()) "" else "「$name」"}"
            return
        }
        output += ProxyEndpoint(effectiveKind, host, port, name)
    }

    private fun parseInlineYamlMap(text: String): MutableMap<String, String>? {
        val body = text.trim().removePrefix("{").removeSuffix("}")
        val result = mutableMapOf<String, String>()
        splitYaml(body, ',').forEach { part ->
            parseYamlPair(part)?.let { result[it.first] = it.second }
        }
        return result.takeIf { it.isNotEmpty() }
    }

    private fun parseYamlPair(text: String): Pair<String, String>? {
        val separator = text.indexOf(':')
        if (separator <= 0) return null
        val key = text.substring(0, separator).trim().lowercase()
        val value = unquote(text.substring(separator + 1).trim())
        if (key.isEmpty()) return null
        return key to value
    }

    private fun stripYamlComment(line: String): String {
        var quote: Char? = null
        for (index in line.indices) {
            val char = line[index]
            if (quote != null) {
                if (char == quote && (index == 0 || line[index - 1] != '\\')) quote = null
            } else {
                if (char == '"' || char == '\'') quote = char
                else if (char == '#' && (index == 0 || line[index - 1].isWhitespace())) return line.substring(0, index)
            }
        }
        return line
    }

    private fun splitYaml(text: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        for (char in text) {
            if (quote != null) {
                current.append(char)
                if (char == quote) quote = null
            } else if (char == '"' || char == '\'') {
                quote = char
                current.append(char)
            } else if (char == delimiter) {
                result += current.toString()
                current.clear()
            } else {
                current.append(char)
            }
        }
        if (current.isNotEmpty()) result += current.toString()
        return result
    }

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        if (trimmed.length >= 2) {
            val first = trimmed.first()
            val last = trimmed.last()
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return trimmed.substring(1, trimmed.length - 1).replace("\\\"", "\"")
            }
        }
        return trimmed
    }

    private fun kindFor(type: String): ProxyKind? = when (type.trim().lowercase()) {
        "socks", "socks5", "socks5h" -> ProxyKind.SOCKS5
        "http" -> ProxyKind.HTTP
        "https" -> ProxyKind.HTTPS
        else -> null
    }

    private fun RouteSpec.toEndpoint(name: String): ProxyEndpoint = ProxyEndpoint(
        kind = when (type) {
            RouteType.SOCKS -> ProxyKind.SOCKS5
            RouteType.HTTP -> ProxyKind.HTTP
            else -> ProxyKind.HTTPS
        },
        host = host,
        port = port,
        name = name.take(40),
    )

    private fun JsonObject.firstString(vararg keys: String): String {
        keys.forEach { key ->
            val value = this[key]
            if (value is JsonPrimitive && value !is JsonNull) {
                val text = value.contentOrNull?.trim()
                if (!text.isNullOrEmpty()) return text
            }
        }
        return ""
    }

    private fun JsonObject.firstInt(vararg keys: String): Int? {
        keys.forEach { key ->
            val value = this[key]
            if (value is JsonPrimitive && value !is JsonNull) {
                value.contentOrNull?.trim()?.toIntOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun JsonObject.hasAny(vararg keys: String): Boolean = keys.any { key ->
        val value = this[key]
        value != null && value !is JsonNull
    }

    private fun JsonObject.firstBool(vararg keys: String): Boolean {
        keys.forEach { key ->
            val value = this[key]
            if (value is JsonPrimitive && value !is JsonNull) {
                val text = value.contentOrNull?.trim()?.lowercase()
                if (text == "true") return true
                if (text == "false") return false
            }
        }
        return false
    }
}
