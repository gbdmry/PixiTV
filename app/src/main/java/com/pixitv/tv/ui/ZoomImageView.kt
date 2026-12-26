package com.pixitv.tv.ui

import android.content.Context
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.widget.ImageView
import kotlin.math.max
import kotlin.math.min

/**
 * 给遥控器用的极简图片缩放视图：适合屏幕为 1×，OK 在 1× / 1.6× / 2.4× 间循环，
 * 放大后方向键平移并限制在图片边界内。没有嵌套手势库，也不拦截滑动事件。
 */
class ZoomImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ImageView(context, attrs, defStyleAttr) {
    private val drawMatrix = Matrix()
    private var baseScale = 1f
    private var baseTx = 0f
    private var baseTy = 0f
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f

    val isZoomed: Boolean get() = zoom > 1.01f
    val zoomLevel: Float get() = zoom

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        post { fitToView() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToView()
    }

    fun resetToFit() {
        fitToView()
    }

    /**
     * 翻页时立刻丢弃上一张图的缩放 / 平移状态。不能等新 drawable 的 post(fitToView)，
     * 否则“下一张已加载但旧 zoom 仍为 2.4×”会短暂误导方向键逻辑和自动隐藏计时。
     */
    fun clearZoomState() {
        zoom = 1f
        panX = 0f
        panY = 0f
        drawMatrix.reset()
        imageMatrix = drawMatrix
    }

    fun zoomStep() {
        if (drawable == null) return
        zoom = when {
            zoom < 1.45f -> 1.6f
            zoom < 2.25f -> 2.4f
            else -> 1f
        }
        panX = 0f
        panY = 0f
        applyMatrix()
    }

    fun panBy(dx: Float, dy: Float) {
        if (!isZoomed) return
        panX += dx
        panY += dy
        clampPan()
        applyMatrix()
    }

    private fun fitToView() {
        val current = drawable ?: return
        if (width <= 0 || height <= 0) return
        val drawableWidth = current.intrinsicWidth
        val drawableHeight = current.intrinsicHeight
        if (drawableWidth <= 0 || drawableHeight <= 0) return
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        baseScale = min(viewWidth / drawableWidth, viewHeight / drawableHeight)
        baseTx = (viewWidth - drawableWidth * baseScale) / 2f
        baseTy = (viewHeight - drawableHeight * baseScale) / 2f
        zoom = 1f
        panX = 0f
        panY = 0f
        applyMatrix()
    }

    private fun clampPan() {
        val current = drawable ?: return
        val scaledWidth = current.intrinsicWidth * baseScale * zoom
        val scaledHeight = current.intrinsicHeight * baseScale * zoom
        val maxPanX = max(0f, (scaledWidth - width) / 2f)
        val maxPanY = max(0f, (scaledHeight - height) / 2f)
        panX = panX.coerceIn(-maxPanX, maxPanX)
        panY = panY.coerceIn(-maxPanY, maxPanY)
    }

    private fun applyMatrix() {
        if (drawable == null) return
        val centerX = width / 2f
        val centerY = height / 2f
        val scale = baseScale * zoom
        drawMatrix.reset()
        drawMatrix.postScale(scale, scale)
        val translateX = centerX + zoom * (baseTx - centerX) + panX
        val translateY = centerY + zoom * (baseTy - centerY) + panY
        drawMatrix.postTranslate(translateX, translateY)
        imageMatrix = drawMatrix
    }
}
