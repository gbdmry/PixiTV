package com.pixitv.tv.data

import com.pixitv.tv.network.NetworkRouter
import com.pixitv.tv.network.PixivErrorKind
import com.pixitv.tv.network.PixivException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Pixiv 网页公开接口仓库 + 本地 JSON 缓存。
 *
 * 接口失败时会回退到任意旧缓存，并通过 Loaded.fromCache 告诉界面“这是缓存”，不假装在线成功。
 */
class PixivApi(
    private val router: NetworkRouter,
    private val cache: ResponseCache,
    private val settingsProvider: () -> AppSettings = { AppSettings() },
) {
    private val gate = Semaphore(3)
    @Volatile
    private var officialBlockedUntil = 0L

    suspend fun ranking(mode: RankingMode, page: Int = 1, forceRefresh: Boolean = false): Loaded<RankingPage> {
        val safePage = page.coerceAtLeast(1)
        val key = "ranking:${mode.apiValue}:$safePage"
        return loadFromSources(
            key = key,
            ttlMillis = TTL_RANKING,
            forceRefresh = forceRefresh,
            fetch = { source ->
                when (source) {
                    Source.WEB -> router.getText(webRankingUrl(mode, safePage)).text()
                    Source.HIBI -> router.getText(hibiRankingUrl(mode, safePage), referer = HIBI_REFERER).text()
                }
            },
            parse = { source, raw ->
                when (source) {
                    Source.WEB -> PixivParser.parseRanking(raw, mode, safePage)
                    Source.HIBI -> HibiParser.parseRanking(raw, mode, safePage)
                }
            },
        )
    }

    suspend fun search(
        keyword: String,
        order: SearchOrder = SearchOrder.LATEST,
        page: Int = 1,
        forceRefresh: Boolean = false,
    ): Loaded<SearchPage> {
        val query = keyword.trim()
        if (query.isEmpty()) throw PixivException(PixivErrorKind.CONFIG, "搜索关键词为空")
        val safePage = page.coerceAtLeast(1)
        val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val key = "search:${order.apiValue}:$safePage:$query"
        return loadFromSources(
            key = key,
            ttlMillis = TTL_SEARCH,
            forceRefresh = forceRefresh,
            fetch = { source ->
                when (source) {
                    Source.WEB -> router.getText(webSearchUrl(encoded, order, safePage)).text()
                    Source.HIBI -> router.getText(
                        "https://hibiapi.getloli.com/api/pixiv/search?word=$encoded&page=$safePage&size=${HibiParser.PAGE_SIZE}" +
                            "&mode=partial_match_for_tags&order=${if (order == SearchOrder.LATEST) "date_desc" else "popular_desc"}",
                        referer = HIBI_REFERER,
                    ).text()
                }
            },
            parse = { source, raw ->
                when (source) {
                    Source.WEB -> PixivParser.parseSearch(raw, safePage)
                    Source.HIBI -> HibiParser.parseSearch(raw, safePage)
                }
            },
        )
    }

    suspend fun illust(id: Long, forceRefresh: Boolean = false): Loaded<IllustPayload> {
        return loadFromSources(
            key = "illust:$id",
            ttlMillis = TTL_DETAIL,
            forceRefresh = forceRefresh,
            fetch = { source ->
                when (source) {
                    Source.WEB -> router.getText("https://www.pixiv.net/ajax/illust/$id?lang=zh").text()
                    Source.HIBI -> router.getText("https://hibiapi.getloli.com/api/pixiv/illust?id=$id", referer = HIBI_REFERER).text()
                }
            },
            parse = { source, raw ->
                when (source) {
                    Source.WEB -> PixivParser.parseIllustDetail(raw)
                    Source.HIBI -> HibiParser.parseIllust(raw)
                }
            },
        )
    }

    suspend fun pages(id: Long, forceRefresh: Boolean = false): Loaded<List<ArtworkPage>> {
        return loadFromSources(
            key = "pages:$id",
            ttlMillis = TTL_PAGES,
            forceRefresh = forceRefresh,
            fetch = { source ->
                when (source) {
                    Source.WEB -> router.getText("https://www.pixiv.net/ajax/illust/$id/pages?lang=zh").text()
                    Source.HIBI -> router.getText("https://hibiapi.getloli.com/api/pixiv/illust?id=$id", referer = HIBI_REFERER).text()
                }
            },
            parse = { source, raw ->
                when (source) {
                    Source.WEB -> PixivParser.parsePages(raw)
                    Source.HIBI -> HibiParser.parsePages(raw)
                }
            },
        )
    }

    suspend fun diagnose(): ConnectionReport = withContext(Dispatchers.IO) {
        val startedAt = System.nanoTime()
        var lastError: PixivException? = null
        for (source in sourceOrder()) {
            try {
                val result = when (source) {
                    Source.WEB -> router.getText(
                        "https://www.pixiv.net/ranking.php?mode=daily&content=illust&format=json&p=1&lang=zh",
                        maxBytes = 2L * 1024 * 1024,
                    )
                    Source.HIBI -> router.getText(
                        "https://hibiapi.getloli.com/api/pixiv/rank?mode=day&page=1&size=${HibiParser.PAGE_SIZE}",
                        referer = HIBI_REFERER,
                        maxBytes = 2L * 1024 * 1024,
                    )
                }
                val ok = when (source) {
                    Source.WEB -> PixivParser.parseProbe(result.text())
                    Source.HIBI -> runCatching {
                        HibiParser.parseRanking(result.text(), RankingMode.DAILY, 1).works.isNotEmpty()
                    }.getOrDefault(false)
                }
                if (!ok) throw PixivException(PixivErrorKind.PARSE, "Unexpected ranking payload")
                if (source == Source.WEB) officialBlockedUntil = 0L
                return@withContext ConnectionReport(
                    reachable = true,
                    route = "${source.label} · ${result.route}",
                    elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt),
                    message = "已连接 ${source.label}，线路：${result.route}",
                )
            } catch (error: PixivException) {
                lastError = error
                if (source == Source.WEB && error.kind in OFFICIAL_FAILURES) {
                    officialBlockedUntil = System.currentTimeMillis() + OFFICIAL_BACKOFF_MS
                }
            } catch (error: Exception) {
                lastError = PixivException(PixivErrorKind.PARSE, error.message ?: "解析失败", cause = error)
            }
        }
        ConnectionReport(
            reachable = false,
            route = router.describeRoutes().joinToString(" → "),
            elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt),
            message = lastError?.userMessage ?: "诊断失败：未知错误",
        )
    }

    private enum class Source(val id: String, val label: String) {
        WEB("web", "官方网页"),
        HIBI("hibi", "HibiAPI 镜像"),
    }

    private fun sourceOrder(): List<Source> {
        return when (settingsProvider().apiSourceMode) {
            ApiSourceMode.OFFICIAL -> listOf(Source.WEB)
            ApiSourceMode.HIBIAPI -> listOf(Source.HIBI, Source.WEB)
            ApiSourceMode.AUTO -> if (System.currentTimeMillis() < officialBlockedUntil) {
                listOf(Source.HIBI, Source.WEB)
            } else {
                listOf(Source.WEB, Source.HIBI)
            }
        }
    }

    private suspend fun <T> loadFromSources(
        key: String,
        ttlMillis: Long,
        forceRefresh: Boolean,
        fetch: suspend (Source) -> String,
        parse: (Source, String) -> T,
    ): Loaded<T> {
        val order = sourceOrder()
        if (!forceRefresh) {
            for (source in order) {
                cache.get(cacheKey(source, key), ttlMillis)?.let { cached ->
                    runCatching { parse(source, cached) }.getOrNull()?.let { return Loaded(it, fromCache = false) }
                }
            }
        }
        var lastError: PixivException? = null
        for (source in order) {
            try {
                val raw = gate.withPermit { withContext(Dispatchers.IO) { fetch(source) } }
                val parsed = try {
                    parse(source, raw)
                } catch (error: PixivDataException) {
                    throw PixivException(PixivErrorKind.PARSE, error.message ?: "解析失败", cause = error)
                }
                cache.put(cacheKey(source, key), raw)
                if (source == Source.WEB) officialBlockedUntil = 0L
                return Loaded(parsed, fromCache = false)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: PixivException) {
                lastError = error
                if (source == Source.WEB && error.kind in OFFICIAL_FAILURES) {
                    officialBlockedUntil = System.currentTimeMillis() + OFFICIAL_BACKOFF_MS
                }
            } catch (error: Exception) {
                lastError = PixivException(PixivErrorKind.PARSE, error.message ?: "加载失败", cause = error)
            }
        }
        for (source in order) {
            val stale = cache.getAny(cacheKey(source, key))
            if (stale != null) {
                runCatching { parse(source, stale) }.getOrNull()?.let { return Loaded(it, fromCache = true) }
            }
        }
        throw lastError ?: PixivException(PixivErrorKind.PARSE, "加载失败")
    }

    private fun cacheKey(source: Source, key: String): String = "${source.id}:$key"

    private fun webRankingUrl(mode: RankingMode, page: Int): String =
        "https://www.pixiv.net/ranking.php?mode=${mode.apiValue}&content=illust&format=json&p=$page&lang=zh"

    private fun webSearchUrl(encoded: String, order: SearchOrder, page: Int): String =
        "https://www.pixiv.net/ajax/search/artworks/$encoded?word=$encoded&order=${order.apiValue}&mode=all&p=$page" +
            "&s_mode=s_tag_full&type=all&lang=zh"

    private fun hibiRankingUrl(mode: RankingMode, page: Int): String =
        "https://hibiapi.getloli.com/api/pixiv/rank?mode=${HibiParser.rankingModeApiValue(mode)}&page=$page&size=${HibiParser.PAGE_SIZE}"

    companion object {
        const val TTL_RANKING = 10L * 60 * 1000
        const val TTL_SEARCH = 8L * 60 * 1000
        const val TTL_DETAIL = 60L * 60 * 1000
        const val TTL_PAGES = 24L * 60 * 60 * 1000
        private const val HIBI_REFERER = "https://hibiapi.getloli.com/"
        private const val OFFICIAL_BACKOFF_MS = 3L * 60 * 1000
        private val OFFICIAL_FAILURES = setOf(PixivErrorKind.NETWORK, PixivErrorKind.TIMEOUT, PixivErrorKind.TLS, PixivErrorKind.BLOCKED)
    }
}
