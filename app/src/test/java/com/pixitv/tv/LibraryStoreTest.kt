package com.pixitv.tv

import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.KeyValueStore
import com.pixitv.tv.data.LibraryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryStoreTest {
    private class MemoryStore : KeyValueStore {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private fun work(id: Long, pages: Int = 1) = ArtworkSummary(
        id = id,
        title = "作品 $id",
        authorName = "作者",
        pageCount = pages,
        coverUrl = "https://i.pximg.net/c/540x540_70/a.jpg",
    )

    @Test
    fun `toggle favorite keeps newest first and persists`() {
        val storage = MemoryStore()
        val store = LibraryStore(storage)
        assertTrue(store.toggleFavorite(work(1)))
        assertTrue(store.toggleFavorite(work(2)))
        assertEquals(listOf(2L, 1L), store.favorites().map { it.id })
        assertTrue(store.isFavorite(2))

        val reloaded = LibraryStore(storage)
        assertEquals(2, reloaded.favorites().size)
        assertFalse(reloaded.toggleFavorite(work(2)))
        assertEquals(listOf(1L), reloaded.favorites().map { it.id })
        assertFalse(reloaded.isFavorite(2))
    }

    @Test
    fun `history deduplicates newest first and preserves last page`() {
        var now = 1000L
        val store = LibraryStore(MemoryStore()) { now }
        store.recordViewed(work(1, pages = 5), page = 2)
        now = 2000L
        store.recordViewed(work(2, pages = 3), page = 1)
        now = 3000L
        store.recordViewed(work(1, pages = 5)) // 详情刷新未传页码，应保留 2

        val history = store.history()
        assertEquals(listOf(1L, 2L), history.map { it.artwork.id })
        assertEquals(2, history.first().lastPage)
        assertEquals(3000L, history.first().viewedAt)
        assertEquals(1, history[1].lastPage)
    }

    @Test
    fun `history caps at eighty items and clears separately`() {
        val store = LibraryStore(MemoryStore())
        repeat(90) { store.recordViewed(work(it.toLong() + 1), 0) }
        assertEquals(80, store.history().size)
        assertEquals(90L, store.history().first().artwork.id)
        assertEquals(11L, store.history().last().artwork.id)

        store.toggleFavorite(work(5))
        store.clearHistory()
        assertTrue(store.history().isEmpty())
        assertEquals(listOf(5L), store.favorites().map { it.id })
        store.clearFavorites()
        assertTrue(store.favorites().isEmpty())
    }
}
