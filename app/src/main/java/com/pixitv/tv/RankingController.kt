package com.pixitv.tv

import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.RankingMode
import com.pixitv.tv.databinding.PageRankingBinding
import com.pixitv.tv.network.PixivException
import com.pixitv.tv.ui.ArtworkAdapter
import com.pixitv.tv.ui.PageController
import com.pixitv.tv.ui.formatCount
import com.pixitv.tv.ui.makeChip
import com.pixitv.tv.ui.visible
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class RankingController(
    private val host: MainActivity,
    private val binding: PageRankingBinding,
    private val graph: AppGraph,
) : PageController {
    override val root: View get() = binding.root
    private val modeChips = mutableListOf<TextView>()
    private var selectedMode = RankingMode.DAILY
    private val adapter = ArtworkAdapter(
        images = graph.images,
        coverHeightDp = 182,
        fixedWidthDp = null,
        imageSourceMode = { graph.settings.imageSourceMode },
        onClick = host::openArtwork,
    )
    private val rawWorks = mutableListOf<ArtworkSummary>()
    private val seenIds = mutableSetOf<Long>()
    private var nextPage = 2
    private var hasMore = false
    private var loading = false
    private var firstLoaded = false
    private var loadMoreFailed = false
    private var lastFromCache = false
    private var rankTotal = 0
    private var loadJob: Job? = null
    private var generation = 0

    init {
        binding.rankingGrid.layoutManager = GridLayoutManager(host, GRID_COLUMNS)
        binding.rankingGrid.adapter = adapter
        binding.rankingGrid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) maybeLoadMore()
            }
        })
        binding.rankingRetry.setOnClickListener {
            rawWorks.clear()
            seenIds.clear()
            adapter.submit(emptyList())
            loadFirst(forceRefresh = true)
        }
        RankingMode.entries.forEach { mode ->
            val chip = host.makeChip(mode.shortTitle)
            chip.setOnClickListener { showMode(mode) }
            modeChips += chip
            binding.modeChips.addView(chip)
        }
        updateChipSelection()
    }

    override fun onShown() {
        if (!firstLoaded && !loading) loadFirst(forceRefresh = false)
    }

    override fun onSettingsChanged(settings: AppSettings) {
        if (rawWorks.isNotEmpty()) render()
    }

    override fun onMenu(): Boolean {
        if (root.visibility != View.VISIBLE) return false
        if (loading) return true
        rawWorks.clear()
        seenIds.clear()
        firstLoaded = false
        adapter.submit(emptyList())
        binding.rankingEmpty.visibility = View.GONE
        binding.rankingError.visibility = View.GONE
        loadFirst(forceRefresh = true)
        Toast.makeText(host, "正在刷新${selectedMode.title}…", Toast.LENGTH_SHORT).show()
        return true
    }

    /**
     * 供首页「查看全部」和页内标签调用。若切到新榜单且页面已经可见，会立即拉取。
     */
    fun showMode(mode: RankingMode) {
        val changed = selectedMode != mode
        selectedMode = mode
        updateChipSelection()
        if (changed) resetResults()
        if (root.visibility == View.VISIBLE && !loading && (!firstLoaded || changed)) {
            loadFirst(forceRefresh = false)
        }
    }

    fun focusSelectedMode() {
        modeChips.getOrNull(selectedMode.ordinal)?.requestFocus()
    }

    fun retryIfEmpty() {
        if (rawWorks.isEmpty() && !loading) loadFirst(forceRefresh = true)
    }

    private fun updateChipSelection() {
        modeChips.forEachIndexed { index, chip ->
            chip.isSelected = RankingMode.entries[index] == selectedMode
        }
    }

    private fun resetResults() {
        generation++
        loadJob?.cancel()
        loadJob = null
        loading = false
        firstLoaded = false
        loadMoreFailed = false
        hasMore = false
        nextPage = 2
        lastFromCache = false
        rankTotal = 0
        rawWorks.clear()
        seenIds.clear()
        adapter.submit(emptyList())
        binding.rankingLoading.visibility = View.GONE
        binding.rankingLoadMore.visibility = View.GONE
        binding.rankingError.visibility = View.GONE
        binding.rankingEmpty.visibility = View.GONE
        binding.rankingStatus.text = "Pixiv 公共排行榜"
    }

    private fun loadFirst(forceRefresh: Boolean) {
        if (loading) return
        loading = true
        loadMoreFailed = false
        binding.rankingLoading.visibility = View.VISIBLE
        binding.rankingError.visibility = View.GONE
        binding.rankingEmpty.visibility = View.GONE
        binding.rankingStatus.text = "正在读取${selectedMode.shortTitle}…"
        val mode = selectedMode
        val runGeneration = generation
        loadJob = host.lifecycleScope.launch {
            try {
                val loaded = graph.api.ranking(mode, page = 1, forceRefresh = forceRefresh)
                if (runGeneration != generation) return@launch
                rawWorks.clear()
                seenIds.clear()
                loaded.value.works.forEach {
                    if (seenIds.add(it.id)) rawWorks += it
                }
                nextPage = 2
                hasMore = loaded.value.hasMore
                rankTotal = loaded.value.rankTotal.takeIf { it > 0 } ?: loaded.value.works.size
                lastFromCache = loaded.fromCache
                firstLoaded = true
                binding.rankingLoading.visibility = View.GONE
                render()
            } catch (error: PixivException) {
                if (runGeneration != generation) return@launch
                binding.rankingLoading.visibility = View.GONE
                if (rawWorks.isEmpty()) {
                    binding.rankingError.visibility = View.VISIBLE
                    binding.rankingErrorText.text = error.userMessage
                    binding.rankingEmpty.visibility = View.GONE
                    binding.rankingStatus.text = "加载失败"
                } else {
                    updateStatus(extra = "刷新失败，正在显示上次内容")
                }
            } finally {
                if (runGeneration == generation) loading = false
            }
        }
    }

    private fun loadMore() {
        if (loading || !hasMore) return
        loading = true
        loadMoreFailed = false
        binding.rankingLoadMore.visibility = View.VISIBLE
        val mode = selectedMode
        val page = nextPage
        val runGeneration = generation
        loadJob = host.lifecycleScope.launch {
            try {
                val loaded = graph.api.ranking(mode, page = page, forceRefresh = false)
                if (runGeneration != generation) return@launch
                loaded.value.works.forEach {
                    if (seenIds.add(it.id)) rawWorks += it
                }
                nextPage = page + 1
                hasMore = loaded.value.hasMore
                lastFromCache = loaded.fromCache
                binding.rankingLoadMore.visibility = View.GONE
                render()
            } catch (error: PixivException) {
                if (runGeneration != generation) return@launch
                loadMoreFailed = true
                binding.rankingLoadMore.visibility = View.GONE
                updateStatus(extra = "加载更多失败，按 MENU 重试")
            } finally {
                if (runGeneration == generation) loading = false
            }
        }
    }

    private fun maybeLoadMore() {
        if (loading || !hasMore || loadMoreFailed) return
        val manager = binding.rankingGrid.layoutManager as? LinearLayoutManager ?: return
        val lastVisible = manager.findLastVisibleItemPosition()
        if (lastVisible >= adapter.itemCount - 6) loadMore()
    }

    private fun render() {
        val visible = rawWorks.visible(graph.settings.snapshot())
        adapter.submit(visible)
        binding.rankingLoading.visibility = View.GONE
        binding.rankingError.visibility = View.GONE
        binding.rankingEmpty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        if (visible.isEmpty()) {
            binding.rankingEmpty.text = if (rawWorks.isEmpty()) {
                "这个榜单暂时没有可显示的作品"
            } else {
                "当前筛选条件下，这个榜单没有可显示的作品\n可在「设置 → 浏览偏好」中调整"
            }
        }
        updateStatus()
    }

    private fun updateStatus(extra: String? = null) {
        binding.rankingStatus.text = buildString {
            if (lastFromCache) append("离线缓存 · ")
            if (rankTotal > 0) append("共 ${formatCount(rankTotal.toLong())} 件 · ")
            append("已加载 ${adapter.itemCount} 件")
            if (firstLoaded && !hasMore) append(" · 已全部加载")
            if (!extra.isNullOrBlank()) append(" · $extra")
        }
    }

    private companion object {
        const val GRID_COLUMNS = 5
    }
}
