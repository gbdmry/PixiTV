package com.pixitv.tv

import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.PixivApi
import com.pixitv.tv.data.RankingMode
import com.pixitv.tv.databinding.ItemHomeRowBinding
import com.pixitv.tv.databinding.PageHomeBinding
import com.pixitv.tv.image.ImageSourceResolver
import com.pixitv.tv.network.PixivException
import com.pixitv.tv.ui.ArtworkAdapter
import com.pixitv.tv.ui.PageController
import com.pixitv.tv.ui.formatCount
import com.pixitv.tv.ui.visible
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class HomeController(
    private val host: MainActivity,
    private val binding: PageHomeBinding,
    private val graph: AppGraph,
) : PageController {
    override val root: View get() = binding.root
    private val rows = mutableListOf<RowState>()
    private var featured: ArtworkSummary? = null
    private var started = false
    private var lastRefreshAt = 0L
    private var heroFocusedOnce = false

    private class RowState(
        val mode: RankingMode,
        val binding: ItemHomeRowBinding,
        val adapter: ArtworkAdapter,
    ) {
        var rawWorks: List<ArtworkSummary> = emptyList()
        var loading = false
        var loaded = false
        var fromCache = false
        var job: Job? = null
    }

    init {
        binding.homeDate.text = DateTimeFormatter.ofPattern("M月d日 · EEEE", Locale.SIMPLIFIED_CHINESE)
            .format(LocalDate.now())
        binding.hero.setOnClickListener { featured?.let(host::openArtwork) }
        binding.hero.setOnFocusChangeListener { view, focused ->
            view.animate().cancel()
            view.animate().scaleX(if (focused) 1.012f else 1f).scaleY(if (focused) 1.012f else 1f)
                .setDuration(120L).start()
            view.translationZ = if (focused) 8f * view.resources.displayMetrics.density else 0f
        }
        binding.homeHint.text = "按 MENU 刷新发现页 · 更多精彩请向下浏览"
        binding.homeHint.visibility = View.VISIBLE
        RankingMode.entries.forEach { rows += createRow(it) }
    }

    private fun createRow(mode: RankingMode): RowState {
        val rowBinding = ItemHomeRowBinding.inflate(host.layoutInflater, binding.homeRows, false)
        val adapter = ArtworkAdapter(
            images = graph.images,
            coverHeightDp = 166,
            fixedWidthDp = 158,
            imageSourceMode = { graph.settings.imageSourceMode },
            onClick = host::openArtwork,
        )
        rowBinding.rowList.layoutManager = LinearLayoutManager(host, LinearLayoutManager.HORIZONTAL, false)
        rowBinding.rowList.adapter = adapter
        rowBinding.rowTitle.text = mode.title
        rowBinding.rowSubtitle.text = mode.subtitle
        binding.homeRows.addView(rowBinding.root)
        val state = RowState(mode, rowBinding, adapter)
        rowBinding.rowMore.setOnClickListener { host.showRanking(mode) }
        rowBinding.rowError.setOnClickListener { loadRow(state, forceRefresh = true) }
        return state
    }

    override fun onShown() {
        if (!started) {
            started = true
            lastRefreshAt = System.currentTimeMillis()
            rows.forEach { loadRow(it) }
        } else if (System.currentTimeMillis() - lastRefreshAt > PixivApi.TTL_RANKING) {
            lastRefreshAt = System.currentTimeMillis()
            rows.forEach { loadRow(it) }
        }
    }

    override fun onSettingsChanged(settings: AppSettings) {
        rows.forEach { state ->
            if (state.rawWorks.isNotEmpty()) {
                renderRow(state)
                if (state.mode == RankingMode.DAILY) updateHero(state)
            }
        }
    }

    override fun onMenu(): Boolean {
        val jobs = rows.mapNotNull { it.job?.takeIf(Job::isActive) }
        if (jobs.isNotEmpty()) return true
        lastRefreshAt = System.currentTimeMillis()
        rows.forEach { loadRow(it, forceRefresh = true) }
        Toast.makeText(host, "正在刷新发现页…", Toast.LENGTH_SHORT).show()
        return true
    }

    fun retryFailed() {
        rows.filter { it.rawWorks.isEmpty() && !it.loading }.forEach { loadRow(it, forceRefresh = true) }
    }

    private fun loadRow(state: RowState, forceRefresh: Boolean = false) {
        if (state.loading) return
        state.loading = true
        state.binding.rowProgress.visibility = View.VISIBLE
        state.binding.rowError.visibility = View.GONE
        if (state.rawWorks.isEmpty()) state.binding.rowList.visibility = View.INVISIBLE
        state.job = host.lifecycleScope.launch {
            try {
                val loaded = graph.api.ranking(state.mode, page = 1, forceRefresh = forceRefresh)
                state.rawWorks = loaded.value.works
                state.fromCache = loaded.fromCache
                state.loaded = true
                state.binding.rowProgress.visibility = View.GONE
                renderRow(state)
                if (state.mode == RankingMode.DAILY) updateHero(state)
            } catch (error: PixivException) {
                state.binding.rowProgress.visibility = View.GONE
                if (state.rawWorks.isEmpty()) {
                    state.binding.rowList.visibility = View.INVISIBLE
                    state.binding.rowError.visibility = View.VISIBLE
                    state.binding.rowError.text = "${error.userMessage}\n\n按 OK 重试 · ${state.mode.title}"
                } else {
                    state.binding.rowSubtitle.text = "${state.mode.subtitle} · 刷新失败，正在显示上次内容"
                }
            } finally {
                state.loading = false
            }
        }
    }

    private fun renderRow(state: RowState) {
        val visible = state.rawWorks.visible(graph.settings.snapshot())
        state.adapter.submit(visible)
        state.binding.rowList.visibility = if (visible.isEmpty()) View.INVISIBLE else View.VISIBLE
        state.binding.rowSubtitle.text = buildString {
            append(state.mode.subtitle)
            if (state.fromCache) append(" · 离线缓存")
        }
        if (visible.isEmpty()) {
            state.binding.rowError.visibility = View.VISIBLE
            state.binding.rowError.text = "当前筛选条件下，这个榜单暂时没有可显示的作品。\n\n可在「设置 → 浏览偏好」中调整。"
        } else {
            state.binding.rowError.visibility = View.GONE
        }
        val hint = "按 MENU 刷新发现页 · 更多精彩请向下浏览"
        binding.homeHint.text = hint
    }

    private fun updateHero(state: RowState) {
        val visible = state.rawWorks.visible(graph.settings.snapshot())
        val top = visible.firstOrNull()
        featured = top
        if (top == null) {
            binding.hero.visibility = View.INVISIBLE
            return
        }
        binding.hero.visibility = View.VISIBLE
        binding.heroBadge.text = buildString {
            append("今日热门 · NO.${top.rank ?: 1}")
            if (state.fromCache) append(" · 离线缓存")
        }
        binding.heroTitle.text = top.title
        binding.heroAuthor.text = buildString {
            append(top.authorName.ifBlank { "未知作者" })
            if (top.tags.isNotEmpty()) append("  ·  #" + top.tags.take(2).joinToString(" #"))
        }
        binding.heroMeta.text = buildString {
            if (top.likeCount > 0) append("♡ ${formatCount(top.likeCount)} 人气   ")
            if (top.viewCount > 0) append("◉ ${formatCount(top.viewCount)} 浏览   ")
            append("共 ${top.pageCount} 页")
        }
        binding.heroPosterFallback.text = top.title.trim().take(1).ifEmpty { "P" }
        binding.heroPosterFallback.visibility = View.VISIBLE
        binding.heroPoster.setImageDrawable(null)
        binding.heroBackdrop.setImageDrawable(null)
        val heroUrls = ImageSourceResolver.coverUrls(top, graph.settings.imageSourceMode)
        graph.images.load(
            binding.heroPoster,
            heroUrls.firstOrNull().orEmpty(),
            maxDimension = 720,
            fallbackUrls = heroUrls.drop(1),
        ) { success ->
            binding.heroPosterFallback.visibility = if (success) View.GONE else View.VISIBLE
        }
        graph.images.load(
            binding.heroBackdrop,
            heroUrls.firstOrNull().orEmpty(),
            maxDimension = 720,
            targetAlpha = 0.66f,
            fallbackUrls = heroUrls.drop(1),
        )

        if (!heroFocusedOnce) {
            heroFocusedOnce = true
            binding.hero.post {
                if (host.currentPage == MainActivity.Page.HOME &&
                    host.isFocusInSidebar() &&
                    binding.hero.visibility == View.VISIBLE
                ) {
                    binding.hero.requestFocus()
                }
            }
        }
    }
}
