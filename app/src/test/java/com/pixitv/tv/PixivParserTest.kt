package com.pixitv.tv

import com.pixitv.tv.data.ArtworkPage
import com.pixitv.tv.data.PixivDataException
import com.pixitv.tv.data.PixivParser
import com.pixitv.tv.data.RankingMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PixivParserTest {
    @Test
    fun `parses daily ranking fixture with upgraded thumbnails`() {
        val page = PixivParser.parseRanking(fixture("ranking_daily.json"), RankingMode.DAILY)

        assertEquals(RankingMode.DAILY, page.mode)
        assertEquals(50, page.works.size)
        assertTrue(page.rankTotal >= 50)
        assertTrue(page.hasMore)
        val first = page.works.first()
        assertTrue(first.id > 0L)
        assertTrue(first.title.isNotBlank())
        assertTrue(first.authorName.isNotBlank())
        assertEquals(1, first.rank)
        assertTrue(first.coverUrl.startsWith("https://i.pximg.net/c/540x540_70/"))
        assertTrue(first.pageCount >= 1)
        assertTrue(first.tags.isNotEmpty())
    }

    @Test
    fun `parses search fixture and flags more pages`() {
        val page = PixivParser.parseSearch(fixture("search_miku.json"))

        assertEquals(60, page.works.size)
        assertTrue(page.total > 10000)
        assertTrue(page.hasMore)
        assertTrue(page.works.all { it.id > 0L })
        assertTrue(page.works.first().coverUrl.startsWith("https://i.pximg.net/c/540x540_70/"))
        assertTrue(page.works.any { it.isManga } || page.works.any { !it.isManga })
    }

    @Test
    fun `last ranking page does not claim another page when total is known`() {
        val original = Json.parseToJsonElement(fixture("ranking_daily.json")).jsonObject
        val lastPage = JsonObject(
            original + mapOf(
                "page" to JsonPrimitive(10),
                "next" to JsonPrimitive(""),
                "rank_total" to JsonPrimitive(500),
            ),
        )
        val page = PixivParser.parseRanking(lastPage.toString(), RankingMode.DAILY, requestedPage = 10)
        assertFalse(page.hasMore)
        assertEquals(50, page.works.size)
    }

    @Test
    fun `parses illustration detail including author works`() {
        val payload = PixivParser.parseIllustDetail(fixture("illust_detail.json"))

        val work = payload.summary
        assertEquals(153443488L, work.id)
        assertEquals("QUEEN", work.title)
        assertEquals("Mika Pikazo", work.authorName)
        assertEquals(4, work.pageCount)
        assertEquals(0, work.xRestrict)
        assertTrue(work.bookmarkCount > 1000)
        assertTrue(work.likeCount > 1000)
        assertTrue(work.viewCount > 1000)
        assertTrue(work.tags.contains("バーチャルYouTuber"))
        assertTrue(work.description.contains("REGALIA"))
        assertFalse(work.description.contains("<br"))
        assertTrue(work.coverUrl.contains("master1200"))
        assertTrue(work.authorAvatar.contains("_170."))
        // 公开详情响应只内嵌一小批同作者摘要（其余键值为 null），足够填满“同作者”横向片单。
        assertTrue(payload.authorWorks.size >= 10)
        assertTrue(payload.authorWorks.first().id > 0)
    }

    @Test
    fun `parses pages and selecting quality`() {
        val pages = PixivParser.parsePages(fixture("illust_pages.json"))

        assertEquals(4, pages.size)
        val first = pages.first()
        assertTrue(first.regularUrl.contains("img-master"))
        assertTrue(first.originalUrl.contains("img-original"))
        assertEquals(first.regularUrl, first.bestUrl(original = false))
        assertEquals(first.originalUrl, first.bestUrl(original = true))
        val fallback = ArtworkPage(smallUrl = "small", regularUrl = "", originalUrl = "")
        assertEquals("small", fallback.bestUrl(false))
        assertEquals("small", fallback.bestUrl(true))
    }

    @Test
    fun `upgrades old thumbnail and avatar urls`() {
        val oldSquare = "https://i.pximg.net/c/250x250_80_a2/img-master/img/2026/12/26/14/37/06/153736809_p0_square1200.jpg"
        assertEquals(
            "https://i.pximg.net/c/540x540_70/img-master/img/2026/12/26/14/37/06/153736809_p0_square1200.jpg",
            PixivParser.upgradeThumbUrl(oldSquare),
        )
        val oldRanking = "https://i.pximg.net/c/480x960/img-master/img/a_p0_master1200.jpg"
        assertTrue(PixivParser.upgradeThumbUrl(oldRanking).contains("/c/540x540_70/"))
        assertEquals(oldSquare.replace("250x250_80_a2", "540x540_70"), PixivParser.upgradeThumbUrl(oldSquare))
        assertEquals(
            "https://i.pximg.net/user-profile/img/2019/06/08/18/15/46/15864250_x_170.png",
            PixivParser.upgradeAvatarUrl("https://i.pximg.net/user-profile/img/2019/06/08/18/15/46/15864250_x_50.png"),
        )
        assertEquals("https://example.com/a.jpg", PixivParser.upgradeThumbUrl("https://example.com/a.jpg"))
    }

    @Test
    fun `cleans html safely and rejects malformed payload`() {
        val cleaned = PixivParser.cleanHtml("第一行<br />第二行<br><br>第三行 &amp; &lt;tag&gt;\n\n\n\n尾")
        assertEquals("第一行\n第二行\n\n第三行 & <tag>\n\n尾", cleaned)

        var threw = false
        try {
            PixivParser.parseSearch("not json")
        } catch (expected: PixivDataException) {
            threw = true
            assertNotNull(expected.message)
        }
        assertTrue(threw)
    }

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("fixtures/$name")
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Missing fixture $name")
}
