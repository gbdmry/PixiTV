package com.pixitv.tv

import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ApiSourceMode
import com.pixitv.tv.data.HibiParser
import com.pixitv.tv.data.ImageSourceMode
import com.pixitv.tv.data.PixivApi
import com.pixitv.tv.data.ProxyEndpoint
import com.pixitv.tv.data.ProxyKind
import com.pixitv.tv.data.ProxyMode
import com.pixitv.tv.data.RankingMode
import com.pixitv.tv.data.ResponseCache
import com.pixitv.tv.data.SearchOrder
import com.pixitv.tv.network.NetworkRouter
import com.pixitv.tv.image.ImageSourceResolver
import java.nio.file.Files
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import com.pixitv.tv.network.PixivException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in integration probe against the real Pixiv public endpoints through the local
 * v2rayN SOCKS inbound (127.0.0.1:10808). Run with PIXITV_LIVE_TEST=1 on a connected dev machine.
 */
class LivePixivIntegrationTest {
    @Test
    fun `reads real ranking search detail and image through local socks proxy`() {
        runBlocking {
            assumeTrue(System.getenv("PIXITV_LIVE_TEST") == "1")
            val temp = Files.createTempDirectory("pixitv-live-cache").toFile()
            val router = NetworkRouter { AppSettings(proxyMode = ProxyMode.LOCAL) }
            val api = PixivApi(router, ResponseCache(temp))

            val ranked = eventually { api.ranking(RankingMode.DAILY, page = 1, forceRefresh = true) }
            assertTrue("ranking should not be empty", ranked.value.works.size >= 10)
            assertTrue(ranked.value.works.all { it.id > 0L && it.coverUrl.isNotBlank() })
            val first = ranked.value.works.first()
            assertTrue(first.coverUrl.startsWith("https://i.pximg.net/c/540x540_70/"))

            val image = eventually { router.getImage(first.coverUrl) }
            assertTrue("image bytes", image.bytes.size > 2_000)

            val searched = eventually { api.search("初音ミク", SearchOrder.LATEST, page = 1, forceRefresh = true) }
            assertTrue(searched.value.works.size >= 10)
            assertTrue(searched.value.total > 10_000)

            val detail = eventually { api.illust(first.id, forceRefresh = true) }
            assertEquals(first.id, detail.value.summary.id)
            assertTrue(detail.value.summary.title.isNotBlank())
            assertTrue(detail.value.authorWorks.isNotEmpty())

            val pages = eventually { api.pages(first.id, forceRefresh = true) }
            assertTrue(pages.value.isNotEmpty())
            assertTrue(pages.value.first().regularUrl.isNotBlank())

            var report = api.diagnose()
            var diagnoseAttempts = 1
            while (!report.reachable && diagnoseAttempts < 3) {
                delay(450L * diagnoseAttempts)
                report = api.diagnose()
                diagnoseAttempts++
            }
            assertTrue(report.message, report.reachable)
            System.out.println(
                "LIVE OK ranking=${ranked.value.works.size} search=${searched.value.works.size} " +
                    "pages=${pages.value.size} image=${image.bytes.size} route=${report.route}",
            )
            temp.deleteRecursively()
        }
    }

    @Test
    fun `imported HTTPS proxy works through the loopback TLS tunnel`() {
        runBlocking {
            assumeTrue(System.getenv("PIXITV_LIVE_TEST") == "1")
            val endpoint = System.getenv("PIXITV_LIVE_HTTPS_PROXY").orEmpty().trim()
            assumeTrue("Set PIXITV_LIVE_HTTPS_PROXY=host:port to run", endpoint.isNotBlank())
            val separator = endpoint.lastIndexOf(':')
            val host = endpoint.substring(0, separator)
            val port = endpoint.substring(separator + 1).toInt()
            val settings = AppSettings(
                proxyMode = ProxyMode.IMPORTED,
                importedProxies = listOf(ProxyEndpoint(ProxyKind.HTTPS, host, port, "FanVPN live")),
                apiSourceMode = ApiSourceMode.HIBIAPI,
            )
            val router = NetworkRouter { settings }
            val result = eventually {
                router.getText(
                    "https://hibiapi.getloli.com/api/pixiv/rank?mode=day&page=1&size=${HibiParser.PAGE_SIZE}",
                    referer = "https://hibiapi.getloli.com/",
                )
            }
            val page = HibiParser.parseRanking(result.text(), RankingMode.DAILY, 1)
            assertTrue(page.works.size >= 10)
            assertTrue(result.route.contains("HTTPS"))
            System.out.println(
                "LIVE HTTPS OK node=$host:$port works=${page.works.size} bytes=${result.bytes.size} route=${result.route}",
            )
        }
    }

    @Test
    fun `HibiAPI data mirror and image mirrors work on direct connection`() {
        runBlocking {
            assumeTrue(System.getenv("PIXITV_LIVE_TEST") == "1")
            val temp = Files.createTempDirectory("pixitv-hibi-live").toFile()
            val hibiSettings = AppSettings(
                proxyMode = ProxyMode.DIRECT,
                apiSourceMode = ApiSourceMode.HIBIAPI,
            )
            val directRouter = NetworkRouter { hibiSettings }
            val hibiApi = PixivApi(directRouter, ResponseCache(temp)) { hibiSettings }

            val ranked = eventually { hibiApi.ranking(RankingMode.DAILY, page = 1, forceRefresh = true) }
            assertTrue("HibiAPI ranking should not be empty", ranked.value.works.size >= 10)
            assertEquals(0, ranked.value.rankTotal)
            val first = ranked.value.works.first()
            assertTrue(first.title.isNotBlank())
            assertTrue(first.coverUrl.startsWith("https://i.pximg.net/c/540x540_70/"))

            val searched = eventually {
                hibiApi.search("初音ミク", SearchOrder.LATEST, page = 1, forceRefresh = true)
            }
            assertTrue(searched.value.works.size >= 10)
            assertEquals(0, searched.value.total)
            assertTrue(searched.value.works.any { it.xRestrict == 0 })

            val detail = eventually { hibiApi.illust(first.id, forceRefresh = true) }
            assertEquals(first.id, detail.value.summary.id)
            assertTrue(detail.value.summary.title.isNotBlank())
            assertTrue(detail.value.summary.tags.isNotEmpty())

            val pages = eventually { hibiApi.pages(first.id, forceRefresh = true) }
            assertTrue(pages.value.isNotEmpty())
            assertTrue(pages.value.first().regularUrl.startsWith("https://i.pximg.net/"))

            val mirrorUrls = ImageSourceResolver.coverUrls(first, ImageSourceMode.PIXIV_RE)
            assertTrue(mirrorUrls.first().startsWith("https://i.pixiv.re/"))
            val mirrorImage = eventually { directRouter.getImage(mirrorUrls.first()) }
            assertTrue("image mirror bytes", mirrorImage.bytes.size > 2_000)

            val report = hibiApi.diagnose()
            assertTrue(report.message, report.reachable)
            assertTrue(report.message.contains("HibiAPI") || report.route.contains("HibiAPI"))

            // AUTO must finish even when the official API is not reachable from this PC without a proxy.
            val autoSettings = AppSettings(proxyMode = ProxyMode.DIRECT, apiSourceMode = ApiSourceMode.AUTO)
            val autoTemp = Files.createTempDirectory("pixitv-auto-live").toFile()
            val autoApi = PixivApi(NetworkRouter { autoSettings }, ResponseCache(autoTemp)) { autoSettings }
            val autoRanked = eventually { autoApi.ranking(RankingMode.DAILY, page = 1, forceRefresh = true) }
            assertTrue("AUTO fallback should return works", autoRanked.value.works.size >= 10)

            System.out.println(
                "LIVE MIRROR OK hibiRanking=${ranked.value.works.size} hibiSearch=${searched.value.works.size} " +
                    "pages=${pages.value.size} mirrorImage=${mirrorImage.bytes.size} report=${report.route} " +
                    "autoWorks=${autoRanked.value.works.size}",
            )
            temp.deleteRecursively()
            autoTemp.deleteRecursively()
        }
    }

    /**
     * The free upstream node intermittently drops TLS handshakes in bursts. Each router call already
     * retries 10 times per proxy; the live test adds a small outer retry so a long burst does not make
     * the opt-in integration evidence flaky.
     */
    private suspend fun <T> eventually(block: suspend () -> T): T {
        var last: PixivException? = null
        repeat(3) { attempt ->
            try {
                return block()
            } catch (error: PixivException) {
                last = error
                if (attempt < 2) delay(450L * (attempt + 1))
            }
        }
        throw last ?: IllegalStateException("No result")
    }
}
