package com.pixitv.tv

import com.pixitv.tv.data.HibiParser
import com.pixitv.tv.data.PixivDataException
import com.pixitv.tv.data.RankingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HibiParserTest {
    @Test
    fun `parses HibiAPI ranking into TV summaries`() {
        val page = HibiParser.parseRanking(fixture("hibi_rank.json"), RankingMode.DAILY, 1)

        assertEquals(30, page.works.size)
        assertTrue(page.hasMore)
        assertEquals(0, page.rankTotal)
        val first = page.works.first()
        assertEquals(1, first.rank)
        assertEquals(30, page.works.last().rank!!)
        assertEquals(153607983L, first.id)
        assertEquals("ファム・スール", first.title)
        assertEquals("Mika Pikazo", first.authorName)
        assertEquals(1039353L, first.authorId)
        assertTrue(first.authorAvatar.contains("_170."))
        assertTrue(first.coverUrl.startsWith("https://i.pximg.net/c/540x540_70/"))
        assertEquals(1, first.pageCount)
        assertTrue(first.tags.contains("ファム・スール"))
        assertTrue(first.bookmarkCount > 1000)
        assertTrue(first.viewCount > 1000)
        assertTrue(first.description.contains("ファムちゃん"))
        assertEquals("day", HibiParser.rankingModeApiValue(RankingMode.DAILY))
        assertEquals("week_rookie", HibiParser.rankingModeApiValue(RankingMode.ROOKIE))
    }

    @Test
    fun `parses HibiAPI search and keeps R18 flags for client side filter`() {
        val page = HibiParser.parseSearch(fixture("hibi_search.json"), 1)

        assertEquals(30, page.works.size)
        assertEquals(0, page.total)
        assertTrue(page.hasMore)
        assertTrue(page.works.all { it.id > 0L })
        assertTrue(page.works.any { it.xRestrict != 0 })
        assertTrue(page.works.any { it.isManga })
        assertTrue(page.works.first().coverUrl.startsWith("https://i.pximg.net/c/540x540_70/"))
    }

    @Test
    fun `parses HibiAPI detail and multi page URLs`() {
        val payload = HibiParser.parseIllust(fixture("hibi_illust.json"))
        val work = payload.summary

        assertEquals(153667911L, work.id)
        assertEquals("大切", work.title)
        assertEquals(743604L, work.authorId)
        assertEquals("幸永", work.authorName)
        assertEquals(3, work.pageCount)
        assertEquals(0, work.xRestrict)
        assertEquals(2658L, work.bookmarkCount)
        assertEquals(33638L, work.viewCount)
        assertTrue(work.description.isEmpty())
        assertTrue(work.tags.contains("幼児化"))
        assertTrue(payload.authorWorks.isEmpty())

        val pages = HibiParser.parsePages(fixture("hibi_illust.json"))
        assertEquals(3, pages.size)
        assertTrue(pages.first().regularUrl.contains("_p0_"))
        assertTrue(pages.first().originalUrl.contains("img-original"))
        assertTrue(pages[2].originalUrl.contains("_p2."))
    }

    @Test
    fun `rejects malformed HibiAPI payload`() {
        var threw = false
        try {
            HibiParser.parseRanking("not json", RankingMode.DAILY, 1)
        } catch (error: PixivDataException) {
            threw = true
            assertTrue(error.message.orEmpty().contains("HibiAPI"))
        }
        assertTrue(threw)
        assertFalse(runCatching { HibiParser.parseSearch("""{"illusts":[]}""", 1) }.isFailure)
    }

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("fixtures/$name")
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Missing fixture $name")
}
