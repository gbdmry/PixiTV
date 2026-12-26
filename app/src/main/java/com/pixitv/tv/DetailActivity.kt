package com.pixitv.tv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.pixitv.tv.data.ArtworkPage
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.attempt
import com.pixitv.tv.databinding.ActivityDetailBinding
import com.pixitv.tv.image.ImageSourceResolver
import com.pixitv.tv.network.PixivException
import com.pixitv.tv.ui.ArtworkAdapter
import com.pixitv.tv.ui.PixiActivity
import com.pixitv.tv.ui.artworkTypeBadge
import com.pixitv.tv.ui.dp
import com.pixitv.tv.ui.formatCount
import com.pixitv.tv.ui.formatShortDate
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DetailActivity : PixiActivity() {
    private lateinit var binding: ActivityDetailBinding
    private lateinit var graph: AppGraph
    private lateinit var summary: ArtworkSummary
    private lateinit var authorAdapter: ArtworkAdapter
    private var pages: List<ArtworkPage> = emptyList()
    private var previewUrl = ""
    private var backdropUrl = ""
    private var detailLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        graph = applicationContext.graph
        val initial = parseArtwork(intent) ?: run {
            finish()
            return
        }
        summary = initial
        pages = fallbackPages(initial)

        authorAdapter = ArtworkAdapter(
            images = graph.images,
            coverHeightDp = 150,
            fixedWidthDp = 158,
            imageSourceMode = { graph.settings.imageSourceMode },
            onClick = { artwork -> startActivity(intent(this, artwork)) },
        )
        binding.sameAuthorList.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.sameAuthorList.adapter = authorAdapter
        binding.sameAuthorList.visibility = View.GONE
        binding.sameAuthorCount.text = "正在读取作者作品…"
        binding.detailAuthorWorksButton.isEnabled = false
        binding.detailAuthorWorksButton.isFocusable = false

        binding.detailOpenButton.setOnClickListener { openViewer() }
        binding.detailFavoriteButton.setOnClickListener { toggleFavorite() }
        binding.detailAuthorWorksButton.setOnClickListener { focusAuthorWorks() }
        binding.detailRetry.setOnClickListener { loadDetail(forceRefresh = true) }

        renderSummary(summary)
        binding.detailOpenButton.requestFocus()
        binding.root.post { if (currentFocus == null) binding.detailOpenButton.requestFocus() }
        graph.library.recordViewed(summary)
        loadDetail(forceRefresh = false)
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized && ::summary.isInitialized) updateFavoriteButton()
    }

    private fun renderSummary(artwork: ArtworkSummary) {
        binding.detailTitle.text = artwork.title.ifBlank { "无题" }
        binding.detailTypeBadge.text = artworkTypeBadge(artwork)
        binding.detailPageBadge.text = "共 ${artwork.pageCount} 页"
        binding.detailAuthorName.text = artwork.authorName.ifBlank { "未知作者" }
        binding.detailAuthorMeta.text = buildList {
            if (artwork.authorId > 0L) add("作者 ID · ${artwork.authorId}")
            formatShortDate(artwork.createDate).takeIf { it.isNotBlank() }?.let { add("发布于 $it") }
        }.joinToString("   ·   ")

        val stats = mutableListOf<String>()
        stats += "${artwork.pageCount} 页"
        stats += if (artwork.xRestrict == 0) "全年龄" else "含年龄提示"
        if (artwork.bookmarkCount > 0) stats += "♡ ${formatCount(artwork.bookmarkCount)} 收藏"
        if (artwork.likeCount > 0) stats += "♥ ${formatCount(artwork.likeCount)} 喜欢"
        if (artwork.viewCount > 0) stats += "◉ ${formatCount(artwork.viewCount)} 浏览"
        binding.detailStats.text = stats.joinToString("   ")

        if (artwork.description.isBlank()) {
            binding.detailDescription.visibility = View.GONE
        } else {
            binding.detailDescription.visibility = View.VISIBLE
            binding.detailDescription.text = artwork.description
        }
        renderTags(artwork.tags)
        renderAvatar(artwork)
        updateFavoriteButton()
        loadPreview(artwork.coverUrl, force = false)
        loadBackdrop(artwork.coverUrl, force = false)
    }

    private fun renderTags(tags: List<String>) {
        binding.detailTags.removeAllViews()
        val scroll = binding.detailTags.parent as? View
        if (tags.isEmpty()) {
            scroll?.visibility = View.GONE
            return
        }
        scroll?.visibility = View.VISIBLE
        tags.take(10).forEach { tag ->
            val chip = TextView(this).apply {
                text = "#$tag"
                textSize = 11f
                gravity = android.view.Gravity.CENTER
                includeFontPadding = false
                isFocusable = false
                setTextColor(0xFFBDEBFF.toInt())
                background = ContextCompat.getDrawable(context, R.drawable.bg_tag)
                setPadding(dp(10), 0, dp(10), 0)
            }
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(26)).apply {
                marginEnd = dp(6)
            }
            binding.detailTags.addView(chip, params)
        }
    }

    private fun renderAvatar(artwork: ArtworkSummary) {
        binding.detailAvatarFallback.visibility = View.VISIBLE
        binding.detailAvatarFallback.text = artwork.authorName.trim().take(1).ifEmpty { "P" }
        binding.detailAvatar.setImageDrawable(null)
        val avatarUrls = ImageSourceResolver.urlsFor(artwork.authorAvatar, graph.settings.imageSourceMode)
        graph.images.load(
            binding.detailAvatar,
            avatarUrls.firstOrNull().orEmpty(),
            maxDimension = 256,
            fallbackUrls = avatarUrls.drop(1),
        ) { success ->
            binding.detailAvatarFallback.visibility = if (success) View.GONE else View.VISIBLE
        }
    }

    private fun updateFavoriteButton() {
        val favorite = graph.library.isFavorite(summary.id)
        binding.detailFavoriteButton.text = if (favorite) "♥ 已收藏" else "♡ 收藏"
        binding.detailFavoriteButton.isSelected = favorite
    }

    private fun loadPreview(url: String, force: Boolean) {
        if (url.isBlank()) {
            binding.detailPreviewFallback.visibility = View.VISIBLE
            binding.detailPreviewLoading.visibility = View.GONE
            return
        }
        if (!force && url == previewUrl) return
        previewUrl = url
        binding.detailPreviewFallback.visibility = View.VISIBLE
        binding.detailPreviewFallback.text = summary.title.trim().take(1).ifEmpty { "P" }
        binding.detailPreviewFallback.textSize = 92f
        binding.detailPreviewLoading.visibility = View.VISIBLE
        binding.detailPreview.setImageDrawable(null)
        val urls = ImageSourceResolver.urlsFor(url, graph.settings.imageSourceMode)
        graph.images.load(
            binding.detailPreview,
            urls.firstOrNull().orEmpty(),
            maxDimension = 1080,
            fallbackUrls = urls.drop(1),
        ) { success ->
            binding.detailPreviewLoading.visibility = View.GONE
            if (success) {
                binding.detailPreviewFallback.visibility = View.GONE
            } else {
                binding.detailPreviewFallback.visibility = View.VISIBLE
                binding.detailPreviewFallback.text = "封面暂时无法加载\n仍可进入全屏重试"
                binding.detailPreviewFallback.textSize = 15f
            }
        }
    }

    private fun loadBackdrop(url: String, force: Boolean) {
        if (url.isBlank() || (!force && url == backdropUrl)) return
        backdropUrl = url
        binding.detailBackdrop.setImageDrawable(null)
        val urls = ImageSourceResolver.urlsFor(url, graph.settings.imageSourceMode)
        graph.images.load(
            binding.detailBackdrop,
            urls.firstOrNull().orEmpty(),
            maxDimension = 720,
            targetAlpha = 0.13f,
            fallbackUrls = urls.drop(1),
        )
    }

    private fun loadDetail(forceRefresh: Boolean) {
        if (detailLoading) return
        detailLoading = true
        binding.detailStatus.visibility = View.VISIBLE
        binding.detailStatus.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
        binding.detailStatus.text = "正在读取完整作品信息与分页…"
        binding.detailRetry.visibility = View.GONE
        val artworkId = summary.id
        lifecycleScope.launch {
            val detailTask = async { attempt { graph.api.illust(artworkId, forceRefresh) } }
            val pagesTask = async { attempt { graph.api.pages(artworkId, forceRefresh) } }
            val detailResult = detailTask.await()
            val pagesResult = pagesTask.await()
            detailLoading = false
            val messages = mutableListOf<String>()
            var detailFailed = false

            if (detailResult.isSuccess) {
                val loaded = detailResult.getOrThrow()
                val payload = loaded.value
                summary = payload.summary
                renderSummary(summary)
                if (graph.library.isFavorite(summary.id)) graph.library.refreshFavorite(summary)
                graph.library.recordViewed(summary)
                val works = payload.authorWorks.filter {
                    it.id != summary.id && (!graph.settings.onlySafe || it.xRestrict == 0)
                }
                authorAdapter.submit(works)
                binding.sameAuthorList.visibility = if (works.isEmpty()) View.GONE else View.VISIBLE
                binding.sameAuthorCount.text = if (works.isEmpty()) "当前数据源未提供同作者片单" else "共 ${works.size} 件"
                binding.detailAuthorWorksButton.isEnabled = works.isNotEmpty()
                binding.detailAuthorWorksButton.isFocusable = works.isNotEmpty()
                loadPreview(summary.coverUrl, force = forceRefresh)
                loadBackdrop(summary.coverUrl, force = forceRefresh)
            } else {
                detailFailed = true
                val error = detailResult.exceptionOrNull()
                messages += (error as? PixivException)?.userMessage ?: "作品详情加载失败，请稍后重试。"
                binding.sameAuthorList.visibility = View.GONE
                binding.sameAuthorCount.text = "详情未加载"
                binding.detailAuthorWorksButton.isEnabled = false
                binding.detailAuthorWorksButton.isFocusable = false
            }

            if (pagesResult.isSuccess) {
                val loaded = pagesResult.getOrThrow()
                if (loaded.value.isNotEmpty()) {
                    pages = loaded.value
                    if (loaded.fromCache) messages += "分页信息来自离线缓存。"
                } else {
                    pages = fallbackPages(summary)
                    messages += "没有读取到分页图片，已准备封面预览。"
                }
            } else {
                pages = fallbackPages(summary)
                messages += "分页图片加载失败，已准备封面预览。"
            }

            if (messages.isEmpty()) {
                binding.detailStatus.visibility = View.GONE
                binding.detailRetry.visibility = View.GONE
            } else {
                binding.detailStatus.visibility = View.VISIBLE
                binding.detailStatus.text = messages.joinToString("\n")
                binding.detailStatus.setTextColor(
                    ContextCompat.getColor(this@DetailActivity, if (detailFailed) R.color.danger else R.color.text_secondary),
                )
                binding.detailRetry.visibility = View.VISIBLE
            }
        }
    }

    private fun toggleFavorite() {
        val added = graph.library.toggleFavorite(summary)
        updateFavoriteButton()
        Toast.makeText(this, if (added) "已加入本地收藏" else "已取消收藏", Toast.LENGTH_SHORT).show()
    }

    private fun focusAuthorWorks() {
        if (authorAdapter.itemCount == 0) return
        binding.sameAuthorList.scrollToPosition(0)
        binding.sameAuthorList.post {
            val holder = binding.sameAuthorList.findViewHolderForAdapterPosition(0)
            val card = holder?.itemView?.findViewById<View>(R.id.card)
            if (card != null) card.requestFocus() else binding.detailAuthorWorksButton.requestFocus()
        }
    }

    private fun openViewer() {
        if (pages.isEmpty()) {
            Toast.makeText(this, "暂时没有可显示的图片，请按「重试加载详情」", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(ViewerActivity.intent(this, summary, pages))
    }

    private fun fallbackPages(artwork: ArtworkSummary): List<ArtworkPage> {
        if (artwork.coverUrl.isBlank()) return emptyList()
        return listOf(
            ArtworkPage(
                smallUrl = artwork.coverUrl,
                regularUrl = artwork.coverUrl,
                originalUrl = artwork.coverUrl,
                width = artwork.width,
                height = artwork.height,
            ),
        )
    }

    companion object {
        private const val EXTRA_ARTWORK = "pixitv_artwork"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun intent(context: Context, artwork: ArtworkSummary): Intent =
            Intent(context, DetailActivity::class.java).putExtra(EXTRA_ARTWORK, json.encodeToString(artwork))

        internal fun parseArtwork(intent: Intent): ArtworkSummary? {
            val raw = intent.getStringExtra(EXTRA_ARTWORK) ?: return null
            return runCatching { json.decodeFromString<ArtworkSummary>(raw) }.getOrNull()
        }
    }
}
