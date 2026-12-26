package com.pixitv.tv.network

import java.io.IOException

enum class PixivErrorKind {
    NETWORK,
    TIMEOUT,
    TLS,
    BLOCKED,
    HTTP,
    CONFIG,
    PARSE,
}

class PixivException(
    val kind: PixivErrorKind,
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause) {
    val userMessage: String
        get() = when (kind) {
            PixivErrorKind.TIMEOUT ->
                "连接 Pixiv / 镜像数据源超时。请检查网络，或在「设置」里切换数据源、启动 v2rayNG / 本机 10808 代理后重试。"
            PixivErrorKind.NETWORK ->
                "无法连接 Pixiv / 镜像数据源。请检查网络，或在「设置」里启动 v2rayNG / 本机 10808 代理，或改用 HibiAPI 镜像后重试。"
            PixivErrorKind.TLS ->
                "与 Pixiv 的安全连接被中断。请切换代理节点或网络后重试。"
            PixivErrorKind.BLOCKED ->
                "Pixiv 暂时限制了这次访问（HTTP ${httpCode ?: "403"}）。请稍后重试，或切换代理节点。"
            PixivErrorKind.HTTP ->
                if (httpCode == 404) "这个内容不存在，可能已被作者删除或设为私密。"
                else "Pixiv 返回了 HTTP ${httpCode ?: "错误"}，请稍后重试。"
            PixivErrorKind.CONFIG ->
                message?.takeIf { it.isNotBlank() }
                    ?: "自定义代理格式无效。请填写例如 socks5://192.168.1.10:10808 或 http://192.168.1.10:7890。"
            PixivErrorKind.PARSE ->
                "Pixiv 返回了无法识别的数据，公共接口可能已调整。请稍后重试。"
        }

    companion object {
        fun config(message: String): PixivException =
            PixivException(PixivErrorKind.CONFIG, message)
    }
}
