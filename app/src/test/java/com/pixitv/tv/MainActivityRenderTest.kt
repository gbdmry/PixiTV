package com.pixitv.tv

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.pixitv.tv.data.RankingMode
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Opt-in end-to-end visual smoke flow. Drives the real Activities, real Pixiv public
 * endpoints and local SOCKS proxy under Robolectric native graphics, then writes
 * 1920×1080 screenshots to docs/screenshots.
 *
 * Run with PIXITV_SCREENSHOT=1 PIXITV_TEST_PROXY=127.0.0.1:10808.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class MainActivityRenderTest {
    @Test
    fun fullTvFlowScreenshots() {
        assumeTrue(System.getenv("PIXITV_SCREENSHOT") == "1")
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        waitFor("home rows loaded", 100_000) {
            main.findViewById<View>(R.id.hero).visibility == View.VISIBLE &&
                main.findViewById<LinearLayout>(R.id.homeRows).childCount == 4
        }
        pump(6_000)
        focusForShot(main, main.findViewById(R.id.hero))
        println("HOME title=" + main.findViewById<TextView>(R.id.heroTitle).text + " rows=" +
            main.binding.homePage.homeRows.childCount)
        saveScreenshot(main, "home-live.png")

        // 排行榜：等真实日榜加载完，聚焦第一个标签。
        main.findViewById<View>(R.id.navRanking).performClick()
        waitFor("ranking loaded", 90_000) {
            val grid = main.findViewById<RecyclerView>(R.id.rankingGrid)
            (grid.adapter?.itemCount ?: 0) >= 10 &&
                main.findViewById<View>(R.id.rankingLoading).visibility != View.VISIBLE
        }
        pump(5_000)
        focusForShot(main, main.findViewById<LinearLayout>(R.id.modeChips).getChildAt(0))
        saveScreenshot(main, "ranking-live.png")
        println("RANKING count=" + main.findViewById<RecyclerView>(R.id.rankingGrid).adapter?.itemCount)

        // 搜索：发现态 + 热门标签结果态。
        main.findViewById<View>(R.id.navSearch).performClick()
        pump(600)
        saveScreenshot(main, "search-discover-live.png")
        val hotTags = main.findViewById<LinearLayout>(R.id.hotTags)
        hotTags.getChildAt(0).performClick()
        waitFor("search loaded", 100_000) {
            val grid = main.findViewById<RecyclerView>(R.id.searchGrid)
            (grid.adapter?.itemCount ?: 0) >= 10 &&
                main.findViewById<View>(R.id.searchLoading).visibility != View.VISIBLE
        }
        pump(6_000)
        focusForShot(main, hotTags.getChildAt(0))
        saveScreenshot(main, "search-results-live.png")
        println("SEARCH count=" + main.findViewById<RecyclerView>(R.id.searchGrid).adapter?.itemCount)

        // 设置页与空收藏页。
        main.findViewById<View>(R.id.navSettings).performClick()
        pump(700)
        focusForShot(main, main.findViewById(R.id.proxyModeButton))
        saveScreenshot(main, "settings-live.png")

        main.findViewById<View>(R.id.navFavorites).performClick()
        pump(500)
        saveScreenshot(main, "favorites-empty-live.png")

        // 选一张多页作品，走真实的详情 → 收藏 → 全屏鉴赏。
        val selected = runBlocking {
            main.graph.api.ranking(RankingMode.DAILY, page = 1).value.works
                .firstOrNull { it.pageCount > 1 && it.xRestrict == 0 }
        } ?: error("No multi-page artwork in daily ranking")
        println("DETAIL selected id=${selected.id} title=${selected.title} pages=${selected.pageCount}")
        val detailIntent = DetailActivity.intent(main, selected)
        val detail = Robolectric.buildActivity(DetailActivity::class.java, detailIntent).setup().get()
        waitFor("detail loaded", 100_000) {
            (detail.findViewById<RecyclerView>(R.id.sameAuthorList).adapter?.itemCount ?: 0) > 0 &&
                detail.findViewById<View>(R.id.detailRetry).visibility != View.VISIBLE
        }
        pump(7_000)
        focusForShot(detail, detail.findViewById(R.id.detailOpenButton))
        saveScreenshot(detail, "detail-live.png")
        detail.findViewById<View>(R.id.detailFavoriteButton).performClick()
        pump(300)
        detail.findViewById<View>(R.id.detailOpenButton).performClick()
        val viewerIntent = shadowOf(detail).nextStartedActivity
        assertNotNull("Viewer intent should be started", viewerIntent)
        val viewer = Robolectric.buildActivity(ViewerActivity::class.java, viewerIntent).setup().get()
        waitFor("viewer first page", 100_000) {
            viewer.findViewById<View>(R.id.viewerLoading).visibility != View.VISIBLE &&
                viewer.findViewById<View>(R.id.zoomImage).let { it is android.widget.ImageView && it.drawable != null }
        }
        pump(700)
        saveScreenshot(viewer, "viewer-live.png")

        // OK 放大到 1.6×。
        viewer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        pump(700)
        saveScreenshot(viewer, "viewer-zoom-live.png")
        // 回到适合屏幕，再翻到第 2 页（多页作品）。
        viewer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        pump(250)
        viewer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        pump(250)
        viewer.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        waitFor("viewer second page", 90_000) {
            viewer.findViewById<View>(R.id.viewerLoading).visibility != View.VISIBLE &&
                viewer.findViewById<TextView>(R.id.viewerCounter).text.startsWith("2 /") &&
                viewer.findViewById<View>(R.id.zoomImage).let { it is android.widget.ImageView && it.drawable != null }
        }
        pump(700)
        saveScreenshot(viewer, "viewer-page2-live.png")
        println("VIEWER counter=" + viewer.findViewById<TextView>(R.id.viewerCounter).text)

        // 回到主界面看已收藏与历史。
        main.findViewById<View>(R.id.navFavorites).performClick()
        pump(4_000)
        saveScreenshot(main, "favorites-live.png")
        main.findViewById<View>(R.id.navHistory).performClick()
        pump(4_000)
        saveScreenshot(main, "history-live.png")
        println("LIBRARY favorites=" + main.graph.library.favorites().size + " history=" + main.graph.library.history().size)
        assertTrue(main.graph.library.favorites().any { it.id == selected.id })
        assertTrue(main.graph.library.history().any { it.artwork.id == selected.id && it.lastPage == 1 })
    }

    /**
     * Robolectric 默认按触摸设备运行；电视上是非触摸模式。为了让截图里出现真实的焦点描边，
     * 仅对测试目标设置 focusableInTouchMode 后 requestFocus，不改生产代码。
     */
    private fun focusForShot(activity: Activity, view: View) {
        view.isFocusableInTouchMode = true
        view.requestFocus()
        pump(200)
        println("FOCUS target=${view.id} current=${activity.currentFocus?.id} heroShadow=" +
            runCatching { activity.findViewById<View>(R.id.hero)?.isFocused }.getOrNull())
    }

    private fun saveScreenshot(activity: Activity, name: String) {
        val decor = activity.window.decorView
        if (decor.width == 0 || decor.height == 0) {
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            )
            decor.layout(0, 0, 1920, 1080)
            pump(300)
        }
        val width = decor.width.coerceAtLeast(1)
        val height = decor.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        decor.draw(canvas)
        val directory = File("../docs/screenshots").apply { mkdirs() }
        val output = File(directory, name)
        FileOutputStream(output).use { stream -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream) }
        println("SCREENSHOT ${output.absolutePath} ${width}x${height} bytes=${output.length()}")
    }

    private fun pump(millis: Long) {
        val end = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitFor(label: String, timeoutMs: Long, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(80)
        }
        shadowOf(Looper.getMainLooper()).idle()
        if (!condition()) error("Timed out waiting for $label")
    }
}
