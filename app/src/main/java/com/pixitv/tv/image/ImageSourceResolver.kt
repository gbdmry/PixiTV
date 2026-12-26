package com.pixitv.tv.image

import com.pixitv.tv.data.ImageSourceMode
import com.pixitv.tv.data.ArtworkPage

/**
 * Pixiv 图片镜像解析。
 *
 * i.pixiv.re / i.pixiv.nl / i.pixiv.cat 是路径直通镜像：把 i.pximg.net 的主机替换即可，
 * 保留原 URL 的裁剪参数（列表缩略图）与 img-master / img-original 路径（全屏鉴赏）。
 * 2026-12-26 实测 i.pixiv.re 与 i.pixiv.nl 可在中国大陆直连；i.pixiv.cat 需代理，作为最后备选。
 */
object ImageSourceResolver {
    private const val OFFICIAL_PREFIX = "https://i.pximg.net/"
    private const val RE = "i.pixiv.re"
    private const val NL = "i.pixiv.nl"
    private const val CAT = "i.pixiv.cat"

    fun urlsFor(officialUrl: String, mode: ImageSourceMode): List<String> {
        if (officialUrl.isBlank()) return emptyList()
        if (!officialUrl.startsWith(OFFICIAL_PREFIX)) return listOf(officialUrl)
        val path = officialUrl.removePrefix(OFFICIAL_PREFIX)
        fun mirror(host: String) = "https://$host/$path"
        val official = officialUrl
        val re = mirror(RE)
        val nl = mirror(NL)
        val cat = mirror(CAT)
        return when (mode) {
            ImageSourceMode.AUTO -> listOf(official, re, nl, cat)
            ImageSourceMode.OFFICIAL -> listOf(official)
            ImageSourceMode.PIXIV_RE -> listOf(re, official, nl, cat)
            ImageSourceMode.PIXIV_NL -> listOf(nl, official, re, cat)
            ImageSourceMode.PIXIV_CAT -> listOf(cat, official, re, nl)
        }.distinct()
    }

    fun coverUrls(artwork: com.pixitv.tv.data.ArtworkSummary, mode: ImageSourceMode): List<String> =
        urlsFor(artwork.coverUrl, mode)

    fun pageUrls(page: ArtworkPage, original: Boolean, mode: ImageSourceMode): List<String> {
        val official = page.bestUrl(original)
        return urlsFor(official, mode)
    }
}
