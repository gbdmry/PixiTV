package com.pixitv.tv.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.pixitv.tv.R
import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ArtworkSummary
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

fun formatCount(value: Long): String = when {
    value >= 100_000_000L -> String.format(Locale.US, "%.1f 亿", value / 100_000_000.0)
    value >= 10_000L -> String.format(Locale.US, "%.1f 万", value / 10_000.0)
    else -> String.format(Locale.US, "%,d", value)
}

fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

fun formatShortDate(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
}.getOrDefault("")

fun artworkTypeLabel(artwork: ArtworkSummary): String = when {
    artwork.isUgoira -> "动图"
    artwork.isManga -> "漫画"
    else -> "插画"
}

fun artworkTypeBadge(artwork: ArtworkSummary): String = buildString {
    append(artworkTypeLabel(artwork))
    if (artwork.aiType == 2) append(" · AI 生成")
}

fun List<ArtworkSummary>.visible(settings: AppSettings): List<ArtworkSummary> =
    if (settings.onlySafe) filter { it.xRestrict == 0 } else this

fun Context.makeChip(label: String): TextView = TextView(this).apply {
    text = label
    textSize = 13.5f
    gravity = Gravity.CENTER
    includeFontPadding = false
    isFocusable = true
    isClickable = true
    defaultFocusHighlightEnabled = false
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setTextColor(ContextCompat.getColorStateList(context, R.color.chip_text))
    background = ContextCompat.getDrawable(context, R.drawable.bg_chip)
    setPadding(dp(18), 0, dp(18), 0)
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
        marginEnd = dp(8)
    }
}
