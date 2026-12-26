package com.pixitv.tv.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class HistoryEntry(
    val artwork: ArtworkSummary,
    val viewedAt: Long,
    val lastPage: Int = 0,
)

@Serializable
private data class LibraryState(
    val favorites: List<ArtworkSummary> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
)

/**
 * “收藏 / 历史”是这台电视上的本地片单，不冒充 Pixiv 账号收藏。
 */
class LibraryStore(
    private val storage: KeyValueStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    fun favorites(): List<ArtworkSummary> = read().favorites

    @Synchronized
    fun history(): List<HistoryEntry> = read().history

    @Synchronized
    fun isFavorite(id: Long): Boolean = read().favorites.any { it.id == id }

    /**
     * 返回操作之后是否处于“已收藏”状态。
     */
    @Synchronized
    fun toggleFavorite(artwork: ArtworkSummary): Boolean {
        val state = read()
        val existing = state.favorites.any { it.id == artwork.id }
        val next = if (existing) {
            state.favorites.filterNot { it.id == artwork.id }
        } else {
            listOf(artwork) + state.favorites.filterNot { it.id == artwork.id }
        }
        write(state.copy(favorites = next))
        return !existing
    }

    @Synchronized
    fun removeFavorite(id: Long) {
        val state = read()
        if (state.favorites.none { it.id == id }) return
        write(state.copy(favorites = state.favorites.filterNot { it.id == id }))
    }

    /**
     * 详情接口通常比列表摘要更完整；已收藏的作品在详情加载后静默刷新本地摘要。
     */
    @Synchronized
    fun refreshFavorite(artwork: ArtworkSummary) {
        val state = read()
        if (state.favorites.none { it.id == artwork.id }) return
        write(state.copy(favorites = state.favorites.map { if (it.id == artwork.id) artwork else it }))
    }

    @Synchronized
    fun recordViewed(artwork: ArtworkSummary, page: Int = 0) {
        val state = read()
        val previousPage = state.history.firstOrNull { it.artwork.id == artwork.id }?.lastPage ?: 0
        val entry = HistoryEntry(
            artwork = artwork,
            viewedAt = clock(),
            lastPage = page.coerceAtLeast(0).coerceAtMost((artwork.pageCount - 1).coerceAtLeast(0)),
        )
        // 详情刷新后回写完整信息；未显式传入页码（0）时保留之前看到的页。
        val merged = if (page == 0 && previousPage > 0) entry.copy(lastPage = previousPage) else entry
        val next = (listOf(merged) + state.history.filterNot { it.artwork.id == artwork.id }).take(MAX_HISTORY)
        write(state.copy(history = next))
    }

    @Synchronized
    fun clearHistory() {
        write(read().copy(history = emptyList()))
    }

    @Synchronized
    fun clearFavorites() {
        write(read().copy(favorites = emptyList()))
    }

    private fun read(): LibraryState {
        val raw = storage.getString(KEY) ?: return LibraryState()
        return runCatching { json.decodeFromString<LibraryState>(raw) }.getOrElse { LibraryState() }
    }

    private fun write(state: LibraryState) {
        storage.putString(KEY, json.encodeToString(state))
    }

    companion object {
        private const val KEY = "library_v1"
        private const val MAX_HISTORY = 80
    }
}
