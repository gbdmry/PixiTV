package com.pixitv.tv

import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.SearchOrder
import com.pixitv.tv.databinding.PageSearchBinding
import com.pixitv.tv.network.PixivException
import com.pixitv.tv.ui.ArtworkAdapter
import com.pixitv.tv.ui.PageController
import com.pixitv.tv.ui.formatCount
import com.pixitv.tv.ui.makeChip
import com.pixitv.tv.ui.visible
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class SearchController(
    private val host: MainActivity,
    private val binding: PageSearchBinding,
    private val graph: AppGraph,
) : PageController {
    override val root: View get() = binding.root
    private val adapter = ArtworkAdapter(
        images = graph.images,
        coverHeightDp = 182,
        fixedWidthDp = null,
        imageSourceMode = { graph.settings.imageSourceMode },
        onClick = host::openArtwork,
    )
    private val rawWorks = mutableListOf<ArtworkSummary>()
    private val seenIds = mutableSetOf<Long>()
    private var currentQuery = ""
    private var nextPage = 2
    private var hasMore = false
    private var loading = false
    private var hasSearched = false
    private var loadMoreFailed = false
    private var fromCache = false
    private var total = 0
    private var generation = 0
    private var searchJob: Job? = null
    private var phoneJob: Job? = null
    private var keyboard: TvKeyboardDialog? = null
    private var tvImeDialog: TvImeInputDialog? = null
    private var phonePanelOpen = false

    init {
        binding.searchGrid.layoutManager = GridLayoutManager(host, GRID_COLUMNS)
        binding.searchGrid.adapter = adapter
        binding.searchGrid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) maybeLoadMore()
            }
        })
        binding.searchBox.setOnClickListener { openTvKeyboard() }
        binding.tvKeyboardToggle.setOnClickListener { openTvKeyboard() }
        binding.keyboardToggle.setOnClickListener { openKeyboard() }
        binding.searchConfirm.setOnClickListener {
            if (currentQuery.isNotBlank()) submitSearch(currentQuery, forceRefresh = true) else openTvKeyboard()
        }
        binding.phoneToggle.setOnClickListener { togglePhonePanel() }
        binding.phoneClose.setOnClickListener { closePhonePanel() }
        binding.searchRetry.setOnClickListener {
            if (currentQuery.isNotBlank()) submitSearch(currentQuery, forceRefresh = true) else openTvKeyboard()
        }
        HOT_TAGS.forEach { tag ->
            val chip = host.makeChip("#$tag")
            chip.setOnClickListener { submitSearch(tag) }
            binding.hotTags.addView(chip)
        }
        showDiscover()
    }

    override fun onShown() {
        if (currentQuery.isNotBlank() && hasSearched) updateInput()
    }

    override fun onHidden() {
        closeKeyboard()
        closeTvKeyboard()
        if (phonePanelOpen) closePhonePanel(focusToggle = false)
    }

    override fun onResume() {
        if (phonePanelOpen) startPhoneSearch()
    }

    override fun onPause() {
        stopPhoneSearch()
    }

    override fun onSettingsChanged(settings: AppSettings) {
        if (hasSearched && rawWorks.isNotEmpty()) renderResults()
    }

    override fun onBack(): Boolean {
        if (phonePanelOpen) {
            closePhonePanel()
            return true
        }
        return false
    }

    override fun onMenu(): Boolean {
        if (root.visibility != View.VISIBLE) return false
        if (keyboard != null || phonePanelOpen || loading) return true
        if (currentQuery.isNotBlank()) {
            submitSearch(currentQuery, forceRefresh = true)
            Toast.makeText(host, "正在刷新搜索结果…", Toast.LENGTH_SHORT).show()
        } else {
            openTvKeyboard()
        }
        return true
    }

    fun retryIfEmpty() {
        if (hasSearched && rawWorks.isEmpty() && !loading && currentQuery.isNotBlank()) {
            submitSearch(currentQuery, forceRefresh = true)
        }
    }

    private fun openKeyboard() {
        closeTvKeyboard()
        if (keyboard != null) return
        val dialog = TvKeyboardDialog(
            host = host,
            initial = currentQuery,
            onSearch = { keyword -> submitSearch(keyword) },
            onDismissed = {
                keyboard = null
                if (root.visibility == View.VISIBLE && !phonePanelOpen) binding.searchBox.requestFocus()
            },
        )
        keyboard = dialog
        dialog.show()
    }

    private fun closeKeyboard() {
        keyboard?.dismiss()
        keyboard = null
    }

    /** 打开电视系统键盘（InputMethodManager），提交后走同一套搜索流程。 */
    private fun openTvKeyboard() {
        if (tvImeDialog != null) return
        val dialog = TvImeInputDialog(
            host = host,
            title = "用电视键盘搜索",
            hint = "输入关键词，支持中文 / 日文",
            initial = currentQuery,
            submitLabel = "搜索",
            onSubmit = { keyword -> submitSearch(keyword) },
            onDismissed = {
                tvImeDialog = null
                if (root.visibility == View.VISIBLE && !phonePanelOpen) {
                    binding.searchBox.requestFocus()
                }
            },
        )
        tvImeDialog = dialog
        dialog.show()
    }

    private fun closeTvKeyboard() {
        tvImeDialog?.dismiss()
        tvImeDialog = null
    }

    private fun showDiscover() {
        hasSearched = false
        binding.searchDiscover.visibility = View.VISIBLE
        binding.searchGrid.visibility = View.INVISIBLE
        binding.searchLoading.visibility = View.GONE
        binding.searchError.visibility = View.GONE
        binding.searchEmpty.visibility = View.GONE
        binding.searchLoadMore.visibility = View.GONE
        binding.searchStatus.text = "在 Pixiv 寻找喜欢的作品"
        updateInput()
    }

    private fun updateInput() {
        if (currentQuery.isBlank()) {
            binding.searchInput.text = "按 OK 用电视键盘输入关键词"
            binding.searchInput.setTextColor(ContextCompat.getColor(host, R.color.text_muted))
        } else {
            binding.searchInput.text = currentQuery
            binding.searchInput.setTextColor(ContextCompat.getColor(host, R.color.text_primary))
        }
    }

    private fun resetResults() {
        generation++
        searchJob?.cancel()
        searchJob = null
        loading = false
        hasMore = false
        nextPage = 2
        fromCache = false
        total = 0
        loadMoreFailed = false
        rawWorks.clear()
        seenIds.clear()
        adapter.submit(emptyList())
        binding.searchLoadMore.visibility = View.GONE
        binding.searchError.visibility = View.GONE
        binding.searchEmpty.visibility = View.GONE
        binding.searchGrid.visibility = View.INVISIBLE
    }

    private fun submitSearch(keyword: String, forceRefresh: Boolean = false) {
        val query = keyword.trim()
        if (query.isEmpty()) {
            openTvKeyboard()
            return
        }
        currentQuery = query
        updateInput()
        resetResults()
        hasSearched = true
        loading = true
        binding.searchDiscover.visibility = View.GONE
        binding.searchLoading.visibility = View.VISIBLE
        binding.searchStatus.text = "正在搜索「$query」…"
        val runGeneration = generation
        searchJob = host.lifecycleScope.launch {
            try {
                val loaded = graph.api.search(query, SearchOrder.LATEST, page = 1, forceRefresh = forceRefresh)
                if (runGeneration != generation) return@launch
                loaded.value.works.forEach {
                    if (seenIds.add(it.id)) rawWorks += it
                }
                nextPage = 2
                hasMore = loaded.value.hasMore
                total = loaded.value.total
                fromCache = loaded.fromCache
                binding.searchLoading.visibility = View.GONE
                renderResults()
            } catch (error: PixivException) {
                if (runGeneration != generation) return@launch
                binding.searchLoading.visibility = View.GONE
                binding.searchGrid.visibility = View.INVISIBLE
                binding.searchError.visibility = View.VISIBLE
                binding.searchErrorText.text = error.userMessage
                binding.searchEmpty.visibility = View.GONE
                binding.searchStatus.text = "搜索失败"
            } finally {
                if (runGeneration == generation) loading = false
            }
        }
    }

    private fun loadMore() {
        if (loading || !hasMore) return
        loading = true
        loadMoreFailed = false
        binding.searchLoadMore.visibility = View.VISIBLE
        val query = currentQuery
        val page = nextPage
        val runGeneration = generation
        searchJob = host.lifecycleScope.launch {
            try {
                val loaded = graph.api.search(query, SearchOrder.LATEST, page = page, forceRefresh = false)
                if (runGeneration != generation) return@launch
                loaded.value.works.forEach {
                    if (seenIds.add(it.id)) rawWorks += it
                }
                nextPage = page + 1
                hasMore = loaded.value.hasMore
                fromCache = loaded.fromCache
                binding.searchLoadMore.visibility = View.GONE
                renderResults()
            } catch (error: PixivException) {
                if (runGeneration != generation) return@launch
                loadMoreFailed = true
                binding.searchLoadMore.visibility = View.GONE
                updateStatus(extra = "加载更多失败，按 MENU 重试")
            } finally {
                if (runGeneration == generation) loading = false
            }
        }
    }

    private fun maybeLoadMore() {
        if (loading || !hasMore || loadMoreFailed) return
        val manager = binding.searchGrid.layoutManager as? LinearLayoutManager ?: return
        val lastVisible = manager.findLastVisibleItemPosition()
        if (lastVisible >= adapter.itemCount - 6) loadMore()
    }

    private fun renderResults() {
        val visible = rawWorks.visible(graph.settings.snapshot())
        adapter.submit(visible)
        binding.searchLoading.visibility = View.GONE
        binding.searchDiscover.visibility = View.GONE
        binding.searchError.visibility = View.GONE
        binding.searchGrid.visibility = if (visible.isEmpty()) View.INVISIBLE else View.VISIBLE
        binding.searchEmpty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        if (visible.isEmpty()) {
            binding.searchEmpty.text = if (rawWorks.isEmpty()) {
                "没有找到「$currentQuery」相关的作品\n试试更短的关键词、切换热门标签，或检查是否开启了全年龄过滤"
            } else {
                "当前筛选条件下没有可显示的作品\n可在「设置 → 浏览偏好」中调整"
            }
        }
        updateStatus()
    }

    private fun updateStatus(extra: String? = null) {
        binding.searchStatus.text = buildString {
            if (fromCache) append("离线缓存 · ")
            if (total > 0) append("找到约 ${formatCount(total.toLong())} 件 · ")
            append("已加载 ${adapter.itemCount} 件")
            if (hasSearched && !hasMore) append(" · 已全部加载")
            if (!extra.isNullOrBlank()) append(" · $extra")
        }
    }

    private fun togglePhonePanel() {
        if (phonePanelOpen) closePhonePanel() else openPhonePanel()
    }

    private fun openPhonePanel() {
        closeKeyboard()
        closeTvKeyboard()
        phonePanelOpen = true
        binding.phonePanel.visibility = View.VISIBLE
        binding.phoneQr.visibility = View.GONE
        binding.phoneQrLoading.visibility = View.VISIBLE
        binding.phoneUrl.visibility = View.GONE
        binding.phoneHelp.text = "正在准备二维码…"
        binding.phoneClose.requestFocus()
        startPhoneSearch()
    }

    private fun closePhonePanel(focusToggle: Boolean = true) {
        phonePanelOpen = false
        stopPhoneSearch()
        binding.phonePanel.visibility = View.GONE
        binding.phoneQr.setImageBitmap(null)
        binding.phoneQr.visibility = View.GONE
        binding.phoneQrLoading.visibility = View.GONE
        binding.phoneUrl.visibility = View.GONE
        if (focusToggle && root.visibility == View.VISIBLE) binding.phoneToggle.requestFocus()
    }

    private fun startPhoneSearch() {
        if (phoneJob?.isActive == true) return
        binding.phoneQrLoading.visibility = View.VISIBLE
        binding.phoneQr.visibility = View.GONE
        binding.phoneHelp.text = "正在准备二维码…"
        phoneJob = host.lifecycleScope.launch {
            runPhoneSearch(
                context = host,
                onReady = { url, qr ->
                    if (phonePanelOpen) {
                        binding.phoneQr.setImageBitmap(qr)
                        binding.phoneQr.visibility = View.VISIBLE
                        binding.phoneQrLoading.visibility = View.GONE
                        binding.phoneUrl.text = url
                        binding.phoneUrl.visibility = View.VISIBLE
                        binding.phoneHelp.text = "请用手机相机或浏览器扫码，在网页中输入关键词并发送。"
                    }
                },
                onKeyword = { keyword ->
                    if (phonePanelOpen) {
                        closePhonePanel()
                        submitSearch(keyword)
                        Toast.makeText(host, "已收到手机输入：$keyword", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            if (phonePanelOpen) {
                binding.phoneQrLoading.visibility = View.GONE
                binding.phoneUrl.visibility = View.GONE
                binding.phoneHelp.text = "无法启动手机输入。请确认电视已连接 Wi-Fi 或以太网，然后关闭重试。"
            }
        }
    }

    private fun stopPhoneSearch() {
        phoneJob?.cancel()
        phoneJob = null
    }

    private companion object {
        const val GRID_COLUMNS = 5
        val HOT_TAGS = listOf(
            "初音ミク",
            "風景",
            "オリジナル",
            "猫",
            "ファンタジー",
            "ブルーアーカイブ",
            "初音未来",
            "插画",
        )
    }
}
