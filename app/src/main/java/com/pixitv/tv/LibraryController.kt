package com.pixitv.tv

import android.app.AlertDialog
import android.view.View
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import com.pixitv.tv.databinding.PageLibraryBinding
import com.pixitv.tv.ui.ArtworkAdapter
import com.pixitv.tv.ui.PageController
import java.util.Locale

class LibraryController(
    private val host: MainActivity,
    private val binding: PageLibraryBinding,
    private val graph: AppGraph,
    private val favorites: Boolean,
) : PageController {
    override val root: View get() = binding.root
    private var historyBadges: Map<Long, String> = emptyMap()
    private val adapter = ArtworkAdapter(
        images = graph.images,
        coverHeightDp = 182,
        fixedWidthDp = null,
        badgeOverride = { artwork -> if (favorites) null else historyBadges[artwork.id] },
        imageSourceMode = { graph.settings.imageSourceMode },
        onClick = host::openArtwork,
    )

    init {
        binding.libraryList.layoutManager = GridLayoutManager(host, GRID_COLUMNS)
        binding.libraryList.adapter = adapter
        binding.libraryTitle.text = if (favorites) "收藏" else "历史"
        binding.librarySubtitle.text = if (favorites) {
            "保存在这台电视上的 Pixiv 收藏 · FAVORITES"
        } else {
            "最近浏览过的作品，按时间倒序 · HISTORY"
        }
        binding.libraryEmptyIcon.setImageResource(if (favorites) R.drawable.ic_heart else R.drawable.ic_history)
        binding.libraryEmptyTitle.text = if (favorites) "还没有收藏" else "还没有浏览记录"
        binding.libraryEmptyHint.text = if (favorites) {
            "在作品详情页收藏喜欢的作品\n它们会留在这台电视上，不需要登录。"
        } else {
            "打开任意作品后会自动记录在这里\n下次可以从历史继续欣赏。"
        }
        binding.libraryClear.setOnClickListener { confirmClear() }
        binding.libraryEmptyAction.setOnClickListener { host.showHome() }
    }

    override fun onShown() {
        refresh()
    }

    override fun onResume() {
        if (root.visibility == View.VISIBLE) refresh()
    }

    fun refresh() {
        val items: List<com.pixitv.tv.data.ArtworkSummary>
        if (favorites) {
            items = graph.library.favorites()
            historyBadges = emptyMap()
        } else {
            val history = graph.library.history()
            historyBadges = history.associate { entry ->
                entry.artwork.id to if (entry.lastPage > 0) "P${entry.lastPage + 1}" else ""
            }
            items = history.map { it.artwork }
        }
        adapter.submit(items)
        binding.libraryCount.text = String.format(Locale.US, "%d 件作品", items.size)
        binding.libraryClear.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        binding.libraryEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        binding.libraryList.visibility = if (items.isEmpty()) View.INVISIBLE else View.VISIBLE
        if (items.isEmpty()) binding.libraryList.scrollToPosition(0)
    }

    private fun confirmClear() {
        val isFavorites = favorites
        AlertDialog.Builder(host)
            .setTitle(if (isFavorites) "清空本地收藏？" else "清空浏览历史？")
            .setMessage(
                if (isFavorites) "只会删除这台电视上的收藏记录，不影响 Pixiv 账号，也不会删除已缓存的图片。"
                else "只会清空这台电视上的浏览记录，不影响收藏与缓存。",
            )
            .setNegativeButton("取消", null)
            .setPositiveButton("清空") { _, _ ->
                if (isFavorites) graph.library.clearFavorites() else graph.library.clearHistory()
                refresh()
                binding.libraryEmptyAction.requestFocus()
                Toast.makeText(host, if (isFavorites) "已清空本地收藏" else "已清空浏览历史", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private companion object {
        const val GRID_COLUMNS = 5
    }
}
