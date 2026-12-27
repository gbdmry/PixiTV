package com.pixitv.tv.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class ProxyMode(val label: String, val description: String) {
    AUTO("智能", "发现本机 10808 端口就优先使用，否则直连"),
    DIRECT("直连", "不使用应用内代理；系统 VPN 仍会生效"),
    LOCAL("本机 10808", "连接 v2rayNG / v2rayN 的本地 SOCKS 端口"),
    CUSTOM("自定义", "手动填写 HTTP / HTTPS 或 SOCKS5 代理地址"),
    IMPORTED("导入配置", "使用导入文件中的 HTTP / HTTPS / SOCKS5 线路，按顺序尝试"),
}

@Serializable
enum class ProxyKind { SOCKS5, HTTP, HTTPS }

@Serializable
data class ProxyEndpoint(
    val kind: ProxyKind,
    val host: String,
    val port: Int,
    val name: String = "",
)

enum class ApiSourceMode(val label: String, val description: String) {
    AUTO("智能", "官方网页接口优先，不可用时自动切到 HibiAPI 镜像"),
    OFFICIAL("官方网页", "只使用 pixiv.net 公开网页接口"),
    HIBIAPI("HibiAPI 镜像", "优先使用 HibiAPI 公共镜像，失败再回退官方接口"),
}

enum class ImageSourceMode(val label: String, val description: String) {
    AUTO("自动", "官方图片优先，失败时回退到 i.pixiv.re / i.pixiv.nl / i.pixiv.cat 镜像"),
    OFFICIAL("官方", "只使用 i.pximg.net"),
    PIXIV_RE("pixiv.re", "优先 i.pixiv.re 镜像，失败回退官方"),
    PIXIV_NL("pixiv.nl", "优先 i.pixiv.nl 镜像，失败回退官方"),
    PIXIV_CAT("pixiv.cat", "优先 i.pixiv.cat 镜像，失败回退官方"),
}

data class AppSettings(
    val proxyMode: ProxyMode = ProxyMode.AUTO,
    val customProxy: String = "",
    val importedProxies: List<ProxyEndpoint> = emptyList(),
    val subscriptionUrl: String = "",
    val subscriptionNodeCount: Int = 0,
    val subscriptionUsableCount: Int = 0,
    val subscriptionUpdatedAt: Long = 0L,
    val apiSourceMode: ApiSourceMode = ApiSourceMode.AUTO,
    val imageSourceMode: ImageSourceMode = ImageSourceMode.AUTO,
    val onlySafe: Boolean = true,
    val loadOriginal: Boolean = false,
)

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("pixitv_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    var proxyMode: ProxyMode
        get() = runCatching { ProxyMode.valueOf(prefs.getString(KEY_PROXY_MODE, ProxyMode.AUTO.name)!!) }
            .getOrDefault(ProxyMode.AUTO)
        set(value) { prefs.edit().putString(KEY_PROXY_MODE, value.name).apply() }

    var customProxy: String
        get() = prefs.getString(KEY_CUSTOM_PROXY, "") ?: ""
        set(value) { prefs.edit().putString(KEY_CUSTOM_PROXY, value.trim()).apply() }

    var importedProxies: List<ProxyEndpoint>
        get() = runCatching {
            val raw = prefs.getString(KEY_IMPORTED_PROXIES, null) ?: return@runCatching emptyList()
            json.decodeFromString<List<ProxyEndpoint>>(raw)
        }.getOrDefault(emptyList())
        set(value) { prefs.edit().putString(KEY_IMPORTED_PROXIES, json.encodeToString(value)).apply() }

    var subscriptionUrl: String
        get() = prefs.getString(KEY_SUBSCRIPTION_URL, "") ?: ""
        set(value) { prefs.edit().putString(KEY_SUBSCRIPTION_URL, value.trim()).apply() }

    var subscriptionNodeCount: Int
        get() = prefs.getInt(KEY_SUBSCRIPTION_NODE_COUNT, 0)
        set(value) { prefs.edit().putInt(KEY_SUBSCRIPTION_NODE_COUNT, value).apply() }

    var subscriptionUsableCount: Int
        get() = prefs.getInt(KEY_SUBSCRIPTION_USABLE_COUNT, 0)
        set(value) { prefs.edit().putInt(KEY_SUBSCRIPTION_USABLE_COUNT, value).apply() }

    var subscriptionUpdatedAt: Long
        get() = prefs.getLong(KEY_SUBSCRIPTION_UPDATED_AT, 0L)
        set(value) { prefs.edit().putLong(KEY_SUBSCRIPTION_UPDATED_AT, value).apply() }

    var apiSourceMode: ApiSourceMode
        get() = runCatching { ApiSourceMode.valueOf(prefs.getString(KEY_API_SOURCE, ApiSourceMode.AUTO.name)!!) }
            .getOrDefault(ApiSourceMode.AUTO)
        set(value) { prefs.edit().putString(KEY_API_SOURCE, value.name).apply() }

    var imageSourceMode: ImageSourceMode
        get() = runCatching { ImageSourceMode.valueOf(prefs.getString(KEY_IMAGE_SOURCE, ImageSourceMode.AUTO.name)!!) }
            .getOrDefault(ImageSourceMode.AUTO)
        set(value) { prefs.edit().putString(KEY_IMAGE_SOURCE, value.name).apply() }

    var onlySafe: Boolean
        get() = prefs.getBoolean(KEY_ONLY_SAFE, true)
        set(value) { prefs.edit().putBoolean(KEY_ONLY_SAFE, value).apply() }

    var loadOriginal: Boolean
        get() = prefs.getBoolean(KEY_ORIGINAL, false)
        set(value) { prefs.edit().putBoolean(KEY_ORIGINAL, value).apply() }

    fun snapshot(): AppSettings = AppSettings(
        proxyMode = proxyMode,
        customProxy = customProxy,
        importedProxies = importedProxies,
        subscriptionUrl = subscriptionUrl,
        subscriptionNodeCount = subscriptionNodeCount,
        subscriptionUsableCount = subscriptionUsableCount,
        subscriptionUpdatedAt = subscriptionUpdatedAt,
        apiSourceMode = apiSourceMode,
        imageSourceMode = imageSourceMode,
        onlySafe = onlySafe,
        loadOriginal = loadOriginal,
    )

    private companion object {
        const val KEY_PROXY_MODE = "proxy_mode"
        const val KEY_CUSTOM_PROXY = "custom_proxy"
        const val KEY_IMPORTED_PROXIES = "imported_proxies"
        const val KEY_SUBSCRIPTION_URL = "subscription_url"
        const val KEY_SUBSCRIPTION_NODE_COUNT = "subscription_node_count"
        const val KEY_SUBSCRIPTION_USABLE_COUNT = "subscription_usable_count"
        const val KEY_SUBSCRIPTION_UPDATED_AT = "subscription_updated_at"
        const val KEY_API_SOURCE = "api_source"
        const val KEY_IMAGE_SOURCE = "image_source"
        const val KEY_ONLY_SAFE = "only_safe"
        const val KEY_ORIGINAL = "load_original"
    }
}
