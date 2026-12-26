package com.pixitv.tv

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.pixitv.tv.ui.dp

/**
 * 遥控器友好的屏幕键盘。拉丁字母、数字与常见符号可在电视上直接输入；
 * 中文 / 日文关键词交给热门标签或手机扫码输入。
 */
class TvKeyboardDialog(
    private val host: MainActivity,
    initial: String,
    private val onSearch: (String) -> Unit,
    private val onDismissed: () -> Unit = {},
) {
    private val dialog = Dialog(host, android.R.style.Theme_Material_Dialog_NoActionBar_MinWidth)
    private var input: String = initial.trim()
    private lateinit var preview: TextView
    private var firstKey: TextView? = null
    private var dismissed = false

    fun show() {
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(host, R.drawable.bg_dialog)
            setPadding(host.dp(24), host.dp(20), host.dp(24), host.dp(20))
            isFocusableInTouchMode = true
        }
        val eyebrow = TextView(host).apply {
            text = "PIXITV · ON-SCREEN KEYBOARD"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(ContextCompat.getColor(host, R.color.accent_bright))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
        }
        root.addView(eyebrow)
        root.addView(TextView(host).apply {
            text = "屏幕键盘"
            textSize = 23f
            setTextColor(ContextCompat.getColor(host, R.color.text_primary))
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            includeFontPadding = false
            setPadding(0, host.dp(4), 0, 0)
        })
        preview = TextView(host).apply {
            background = ContextCompat.getDrawable(host, R.drawable.bg_edittext)
            textSize = 19f
            setTextColor(ContextCompat.getColor(host, R.color.text_primary))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.START
            setPadding(host.dp(14), 0, host.dp(14), 0)
        }
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, host.dp(46)).apply {
            topMargin = host.dp(10)
        })
        root.addView(TextView(host).apply {
            text = "支持英文、数字与符号；中文 / 日文关键词请用「手机输入」或热门标签"
            textSize = 11.5f
            setTextColor(ContextCompat.getColor(host, R.color.text_muted))
            includeFontPadding = false
            setPadding(0, host.dp(6), 0, host.dp(2))
        })
        refreshPreview()

        val rows = listOf(
            "1234567890".toList(),
            "qwertyuiop".toList(),
            "asdfghjkl-".toList(),
            "zxcvbnm._/".toList(),
        )
        firstKey = null
        rows.forEach { chars ->
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = host.dp(6)
                }
            }
            chars.forEach { char ->
                val key = makeKey(char.toString(), 1f, accent = false) { append(char.toString()) }
                if (firstKey == null) firstKey = key
                row.addView(key)
            }
            root.addView(row)
        }

        val bottom = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = host.dp(8)
            }
        }
        bottom.addView(makeKey("空格", 3.2f) { append(" ") })
        bottom.addView(makeKey("删除", 1.8f) {
            if (input.isNotEmpty()) {
                input = input.dropLast(1)
                refreshPreview()
            }
        })
        bottom.addView(makeKey("清空", 1.8f) {
            input = ""
            refreshPreview()
        })
        bottom.addView(makeKey("关闭", 1.8f) { dialog.dismiss() })
        bottom.addView(makeKey("搜索", 2.3f, accent = true) { submit() })
        root.addView(bottom)

        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener {
            if (!dismissed) {
                dismissed = true
                onDismissed()
            }
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(host.dp(660), ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.72f }
        }
        firstKey?.requestFocus()
    }

    private fun append(text: String) {
        if (input.length >= MAX_LENGTH) return
        input += text
        refreshPreview()
    }

    private fun refreshPreview() {
        if (input.isEmpty()) {
            preview.text = "输入关键词…"
            preview.setTextColor(ContextCompat.getColor(host, R.color.text_muted))
        } else {
            preview.text = input
            preview.setTextColor(ContextCompat.getColor(host, R.color.text_primary))
        }
    }

    private fun submit() {
        val keyword = input.trim()
        if (keyword.isEmpty()) {
            preview.text = "请先输入关键词"
            preview.setTextColor(ContextCompat.getColor(host, R.color.danger))
            return
        }
        dialog.dismiss()
        onSearch(keyword)
    }

    private fun makeKey(
        label: String,
        weight: Float,
        accent: Boolean = false,
        action: () -> Unit,
    ): TextView = TextView(host).apply {
        text = label
        gravity = Gravity.CENTER
        includeFontPadding = false
        isFocusable = true
        isClickable = true
        defaultFocusHighlightEnabled = false
        textSize = if (label.length > 1) 13f else 16f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = ContextCompat.getDrawable(host, if (accent) R.drawable.bg_button_primary else R.drawable.bg_key)
        setTextColor(
            ContextCompat.getColorStateList(
                host,
                if (accent) R.color.accent_button_text else R.color.key_text,
            ),
        )
        layoutParams = LinearLayout.LayoutParams(0, host.dp(40), weight).apply {
            marginStart = host.dp(3)
            marginEnd = host.dp(3)
        }
        setOnClickListener { action() }
    }

    private companion object {
        const val MAX_LENGTH = 80
    }

    fun dismiss() {
        dialog.dismiss()
    }
}
