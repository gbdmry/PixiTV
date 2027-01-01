package com.pixitv.tv

import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import com.pixitv.tv.data.ArtworkPage
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.databinding.ActivityViewerBinding
import com.pixitv.tv.image.ImageSourceResolver
import com.pixitv.tv.ui.PixiActivity
import com.pixitv.tv.ui.dp
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 全屏图片鉴赏：适合屏幕 / 1.6× / 2.4× 缩放，放大后方向键平移。
 * 所有交互只依赖遥控器：OK 缩放，左右翻页，上下显示/隐藏信息，MENU 切换信息，BACK 退出。
 */
class ViewerActivity : PixiActivity() {
    private lateinit var binding: ActivityViewerBinding
    private lateinit var graph: AppGraph
    private lateinit var summary: ArtworkSummary
    private var pages: List<ArtworkPage> = emptyList()
    private var index = 0
    private var loadGeneration = 0
    private var loading = false
    private var pageLoaded = false
    private var chromeVisible = true
    private val handler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        if (!loading && pageLoaded && !binding.zoomImage.isZoomed) setChromeVisible(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        keepScreenOn()
        graph = applicationContext.graph
        val incoming = parseIntent(intent)
        if (incoming == null) {
            finish()
            return
        }
        summary = incoming.artwork
        pages = incoming.pages.ifEmpty {
            if (summary.coverUrl.isBlank()) emptyList() else listOf(
                ArtworkPage(
                    smallUrl = summary.coverUrl,
                    regularUrl = summary.coverUrl,
                    originalUrl = summary.coverUrl,
                    width = summary.width,
                    height = summary.height,
                ),
            )
        }
        if (pages.isEmpty()) {
            finish()
            return
        }
        index = incoming.index.coerceIn(pages.indices)
        binding.viewerTitle.text = summary.title.ifBlank { "无题" }
        binding.viewerAuthor.text = summary.authorName.ifBlank { "" }
        binding.viewerRoot.setOnClickListener { toggleChromeByTouch() }
        if (summary.coverUrl.isNotBlank()) {
            val backdropUrls = ImageSourceResolver.coverUrls(summary, graph.settings.imageSourceMode)
            graph.images.load(
                binding.viewerBackdrop,
                backdropUrls.firstOrNull().orEmpty(),
                maxDimension = 720,
                targetAlpha = 0.2f,
                fallbackUrls = backdropUrls.drop(1),
            )
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.zoomImage.isZoomed) {
                    binding.zoomImage.resetToFit()
                    showChrome(autoHide = true)
                } else {
                    finish()
                }
            }
        })
        updateChromeInfo()
        loadPage(index, allowOriginal = true)
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized && pageLoaded) scheduleHide(3200L)
    }

    override fun onPause() {
        handler.removeCallbacks(hideRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideRunnable)
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_BUTTON_A -> {
                    handleCenter()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    handleDirection(event.keyCode, event.repeatCount)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (event.repeatCount == 0) goToPage(index + 1)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_PAGE_UP,
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (event.repeatCount == 0) goToPage(index - 1)
                    return true
                }
                KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_SETTINGS -> {
                    toggleChromeByKey()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (!pageLoaded && !loading) loadPage(index, allowOriginal = true) else toggleChromeByKey()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleCenter() {
        if (loading) {
            showChrome(autoHide = false)
            return
        }
        if (!pageLoaded) {
            loadPage(index, allowOriginal = true)
            return
        }
        binding.zoomImage.zoomStep()
        showChrome(autoHide = true)
    }

    private fun handleDirection(keyCode: Int, repeatCount: Int) {
        if (loading) {
            if (repeatCount == 0) showChrome(autoHide = false)
            return
        }
        if (!pageLoaded) {
            if (repeatCount == 0) showChrome(autoHide = false)
            return
        }
        if (binding.zoomImage.isZoomed) {
            showChrome(autoHide = false)
            val stepX = binding.viewerRoot.width * 0.14f
            val stepY = binding.viewerRoot.height * 0.14f
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> binding.zoomImage.panBy(stepX, 0f)
                KeyEvent.KEYCODE_DPAD_RIGHT -> binding.zoomImage.panBy(-stepX, 0f)
                KeyEvent.KEYCODE_DPAD_UP -> binding.zoomImage.panBy(0f, stepY)
                KeyEvent.KEYCODE_DPAD_DOWN -> binding.zoomImage.panBy(0f, -stepY)
            }
            updateChromeInfo()
            return
        }
        if (repeatCount > 0) return
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (pages.size > 1) goToPage(index - 1) else showChrome(autoHide = true)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (pages.size > 1) goToPage(index + 1) else showChrome(autoHide = true)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (chromeVisible) setChromeVisible(false) else showChrome(autoHide = true)
            }
        }
    }

    private fun goToPage(target: Int) {
        if (target !in pages.indices || target == index) return
        loadPage(target, allowOriginal = true)
        showChrome(autoHide = false)
    }

    private fun loadPage(target: Int, allowOriginal: Boolean) {
        val page = pages.getOrNull(target) ?: return
        index = target
        loadGeneration++
        val token = loadGeneration
        loading = true
        pageLoaded = false
        binding.zoomImage.setImageDrawable(null)
        binding.zoomImage.clearZoomState()
        binding.viewerLoading.visibility = View.VISIBLE
        binding.viewerError.visibility = View.GONE
        val wantOriginal = allowOriginal && graph.settings.loadOriginal &&
            page.originalUrl.isNotBlank() && page.originalUrl != page.regularUrl
        val previewUrls = ImageSourceResolver.pageUrls(page, false, graph.settings.imageSourceMode)
        if (previewUrls.isEmpty()) {
            onPageFailed(token)
            return
        }
        binding.viewerQuality.text = when {
            wantOriginal -> "标准"
            page.regularUrl == summary.coverUrl -> "封面"
            else -> "标准"
        }
        updateChromeInfo()
        binding.viewerQuality.post {
            if (token != loadGeneration) return@post
            // 渐进式加载：先显示标准高清（约 1200px 级别），立刻可看、可翻页、可放大；
            // 开启「全屏查看时加载原图」时，再在后台把当前页换成原图。
            graph.images.load(
                binding.zoomImage,
                previewUrls.firstOrNull().orEmpty(),
                maxDimension = 2200,
                fallbackUrls = previewUrls.drop(1),
            ) { success ->
                if (token != loadGeneration) return@load
                if (success) {
                    onPageLoaded(token)
                    prefetchAdjacentStandard(target)
                    if (wantOriginal) upgradeToOriginal(target, token)
                } else if (wantOriginal) {
                    // 标准图源偶尔失败时仍尝试一次原图，避免直接报错。
                    loadOriginalFallback(target, token)
                } else {
                    onPageFailed(token)
                }
            }
        }
    }

    /**
     * 标准高清已显示后，在后台下载当前页原图；下载并解码完成前不替换 ImageView，
     * 因此不会出现重新转圈 / 空白；失败则继续保留标准高清。
     */
    private fun upgradeToOriginal(target: Int, token: Int) {
        val page = pages.getOrNull(target) ?: return
        if (token != loadGeneration || index != target) return
        val originalUrls = ImageSourceResolver.pageUrls(page, true, graph.settings.imageSourceMode)
        if (originalUrls.isEmpty()) return
        graph.images.load(
            binding.zoomImage,
            originalUrls.firstOrNull().orEmpty(),
            maxDimension = 3600,
            fallbackUrls = originalUrls.drop(1),
            keepExisting = true,
        ) { success ->
            if (token != loadGeneration || index != target) return@load
            if (success) {
                binding.viewerQuality.text = "原图"
            } else {
                binding.viewerQuality.text = "标准"
            }
        }
    }

    private fun loadOriginalFallback(target: Int, token: Int) {
        val page = pages.getOrNull(target) ?: return
        if (token != loadGeneration) return
        val originalUrls = ImageSourceResolver.pageUrls(page, true, graph.settings.imageSourceMode)
        if (originalUrls.isEmpty()) {
            onPageFailed(token)
            return
        }
        binding.viewerQuality.text = "原图"
        graph.images.load(
            binding.zoomImage,
            originalUrls.firstOrNull().orEmpty(),
            maxDimension = 3600,
            fallbackUrls = originalUrls.drop(1),
        ) { success ->
            if (token != loadGeneration) return@load
            if (success) {
                onPageLoaded(token)
                prefetchAdjacentStandard(target)
            } else {
                onPageFailed(token)
            }
        }
    }

    /** 只预取相邻页的标准高清图；不预取相邻页原图，原图仍由当前页按需补齐。 */
    private fun prefetchAdjacentStandard(target: Int) {
        if (pages.size <= 1) return
        for (neighbor in listOf(target - 1, target + 1)) {
            if (neighbor !in pages.indices) continue
            val urls = ImageSourceResolver.pageUrls(
                pages[neighbor],
                original = false,
                mode = graph.settings.imageSourceMode,
            )
            graph.images.prefetch(urls, maxDimension = 2200)
        }
    }

    private fun onPageLoaded(token: Int) {
        if (token != loadGeneration) return
        loading = false
        pageLoaded = true
        binding.viewerLoading.visibility = View.GONE
        binding.viewerError.visibility = View.GONE
        binding.zoomImage.resetToFit()
        graph.library.recordViewed(summary, index)
        showChrome(autoHide = true)
    }

    private fun onPageFailed(token: Int) {
        if (token != loadGeneration) return
        loading = false
        pageLoaded = false
        binding.viewerLoading.visibility = View.GONE
        binding.viewerError.visibility = View.VISIBLE
        binding.viewerError.text = "这张图片暂时无法加载\n按 OK 重试 · 按 MENU 切换信息 · 按返回退出"
        binding.viewerQuality.text = "加载失败"
        showChrome(autoHide = false)
    }

    private fun toggleChromeByKey() {
        if (chromeVisible) {
            if (pageLoaded && !loading) setChromeVisible(false) else showChrome(autoHide = false)
        } else {
            showChrome(autoHide = true)
        }
    }

    private fun toggleChromeByTouch() {
        if (chromeVisible) setChromeVisible(false) else showChrome(autoHide = true)
    }

    private fun setChromeVisible(visible: Boolean) {
        chromeVisible = visible
        handler.removeCallbacks(hideRunnable)
        binding.viewerChrome.animate().cancel()
        binding.viewerChrome.animate().alpha(if (visible) 1f else 0f).setDuration(180L).start()
        if (visible) updateChromeInfo()
    }

    private fun showChrome(autoHide: Boolean) {
        handler.removeCallbacks(hideRunnable)
        binding.viewerChrome.animate().cancel()
        chromeVisible = true
        binding.viewerChrome.animate().alpha(1f).setDuration(160L).start()
        updateChromeInfo()
        if (autoHide && pageLoaded && !loading && !binding.zoomImage.isZoomed) scheduleHide(3200L)
    }

    private fun scheduleHide(delayMillis: Long) {
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, delayMillis)
    }

    private fun updateChromeInfo() {
        binding.viewerTitle.text = summary.title.ifBlank { "无题" }
        binding.viewerAuthor.text = summary.authorName.ifBlank { "" }
        binding.viewerCounter.text = "${index + 1} / ${pages.size}"
        val showDots = pages.size in 2..12
        binding.viewerDots.visibility = if (showDots) View.VISIBLE else View.GONE
        binding.viewerDots.removeAllViews()
        if (showDots) {
            for (pageIndex in pages.indices) {
                val active = pageIndex == index
                val dot = View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(4).toFloat()
                        setColor(if (active) 0xFF45BDFF.toInt() else 0x66FFFFFF)
                    }
                }
                binding.viewerDots.addView(
                    dot,
                    LinearLayout.LayoutParams(dp(if (active) 22 else 8), dp(8)).apply {
                        marginEnd = dp(6)
                        gravity = Gravity.CENTER_VERTICAL
                    },
                )
            }
        }
        binding.viewerHint.text = when {
            !pageLoaded && loading -> "正在加载第 ${index + 1} 张图片…"
            !pageLoaded -> "按 OK 重试加载 · 按返回退出"
            binding.zoomImage.isZoomed -> "方向键平移画面 · OK 继续放大 / 还原 · BACK 退出"
            pages.size > 1 -> "← → 切换分页   ·   OK 放大   ·   ↑ ↓ 显示 / 隐藏信息   ·   BACK 退出"
            else -> "OK 放大   ·   ↑ ↓ 显示 / 隐藏信息   ·   BACK 退出"
        }
    }

    private data class Incoming(
        val artwork: ArtworkSummary,
        val pages: List<ArtworkPage>,
        val index: Int,
    )

    companion object {
        private const val EXTRA_ARTWORK = "pixitv_viewer_artwork"
        private const val EXTRA_PAGES = "pixitv_viewer_pages"
        private const val EXTRA_INDEX = "pixitv_viewer_index"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun intent(
            context: Context,
            artwork: ArtworkSummary,
            pages: List<ArtworkPage>,
            startIndex: Int = 0,
        ): Intent = Intent(context, ViewerActivity::class.java)
            .putExtra(EXTRA_ARTWORK, json.encodeToString(artwork))
            .putExtra(EXTRA_PAGES, json.encodeToString(pages))
            .putExtra(EXTRA_INDEX, startIndex)

        private fun parseIntent(intent: Intent): Incoming? {
            val artwork = intent.getStringExtra(EXTRA_ARTWORK)?.let {
                runCatching { json.decodeFromString<ArtworkSummary>(it) }.getOrNull()
            } ?: return null
            val pages = intent.getStringExtra(EXTRA_PAGES)?.let {
                runCatching { json.decodeFromString<List<ArtworkPage>>(it) }.getOrNull()
            }.orEmpty()
            return Incoming(artwork, pages, intent.getIntExtra(EXTRA_INDEX, 0))
        }
    }
}
