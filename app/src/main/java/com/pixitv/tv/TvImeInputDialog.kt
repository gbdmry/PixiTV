package com.pixitv.tv

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.pixitv.tv.ui.dp

/**
 * 使用电视系统输入法（IME）的文本输入对话框。
 *
 * 与 TvKeyboardDialog 的应用内遥控器键盘不同：这里放一个真正的 EditText，
 * 弹出系统当前启用的输入法（Android TV 自带键盘或用户安装的输入法），
 * 系统键盘上的「搜索 / 完成」键以及硬件回车键都会直接提交。
 */
class TvImeInputDialog(
    private val host: Activity,
    private val title: String,
    private val hint: String,
    initial: String = "",
    private val submitLabel: String = "确定",
    private val help: String = "使用电视自带的输入法；遥控器返回键可收起键盘",
    private val inputType: Int = InputType.TYPE_CLASS_TEXT,
    private val imeAction: Int = EditorInfo.IME_ACTION_SEARCH,
    private val maxLength: Int = 200,
    private val onSubmit: (String) -> Unit,
    private val onDismissed: () -> Unit = {},
) {
    private val dialog = Dialog(host, android.R.style.Theme_Material_Dialog_NoActionBar_MinWidth)
    private val initialText = initial.trim()
    private var dismissed = false
    lateinit var input: EditText
        private set
    val isShowing: Boolean get() = dialog.isShowing

    fun show() {
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(host, R.drawable.bg_dialog)
            setPadding(host.dp(24), host.dp(20), host.dp(24), host.dp(18))
            isFocusableInTouchMode = true
        }
        root.addView(TextView(host).apply {
            text = "PIXITV · TV KEYBOARD"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(ContextCompat.getColor(host, R.color.accent_bright))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
        })
        root.addView(TextView(host).apply {
            text = title
            textSize = 23f
            setTextColor(ContextCompat.getColor(host, R.color.text_primary))
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            includeFontPadding = false
            setPadding(0, host.dp(4), 0, 0)
        })
        root.addView(TextView(host).apply {
            text = help
            textSize = 12f
            setTextColor(ContextCompat.getColor(host, R.color.text_muted))
            includeFontPadding = false
            setPadding(0, host.dp(8), 0, 0)
        })
        input = EditText(host).apply {
            id = android.R.id.edit
            hint = this@TvImeInputDialog.hint
            this.inputType = this@TvImeInputDialog.inputType
            imeOptions = this@TvImeInputDialog.imeAction
            setImeActionLabel(submitLabel, this@TvImeInputDialog.imeAction)
            filters = arrayOf(InputFilter.LengthFilter(maxLength))
            setSingleLine(true)
            maxLines = 1
            textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(ContextCompat.getColor(host, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(host, R.color.text_muted))
            background = ContextCompat.getDrawable(host, R.drawable.bg_edittext)
            setPadding(host.dp(14), 0, host.dp(14), 0)
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setText(this@TvImeInputDialog.initialText)
            setSelection(this@TvImeInputDialog.initialText.length)
        }
        root.addView(
            input,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, host.dp(56)).apply {
                topMargin = host.dp(12)
            },
        )

        val bottom = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        bottom.addView(TextView(host).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        bottom.addView(makeButton("取消", primary = false) { dialog.dismiss() })
        bottom.addView(makeButton(submitLabel, primary = true) { submit() })
        root.addView(
            bottom,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = host.dp(14)
            },
        )

        input.setOnEditorActionListener { _, actionId, event ->
            val hardwareEnter = event != null &&
                event.action == KeyEvent.ACTION_DOWN &&
                (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
            val acceptedAction = actionId == imeAction ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_DONE
            if (hardwareEnter || acceptedAction) {
                submit()
                true
            } else {
                false
            }
        }

        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener {
            hideIme()
            if (!dismissed) {
                dismissed = true
                onDismissed()
            }
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(host.dp(760), ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
            attributes = attributes.apply {
                dimAmount = 0.72f
                y = host.dp(22)
            }
        }
        input.requestFocus()
        input.postDelayed({
            if (dialog.isShowing) {
                val imm = host.getSystemService(Activity.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }, 180L)
    }

    private fun makeButton(label: String, primary: Boolean, action: () -> Unit): TextView = TextView(host).apply {
        text = label
        gravity = Gravity.CENTER
        includeFontPadding = false
        isFocusable = true
        isClickable = true
        defaultFocusHighlightEnabled = false
        textSize = 15f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = ContextCompat.getDrawable(host, if (primary) R.drawable.bg_button_primary else R.drawable.bg_key)
        setTextColor(
            ContextCompat.getColorStateList(
                host,
                if (primary) R.color.accent_button_text else R.color.key_text,
            ),
        )
        layoutParams = LinearLayout.LayoutParams(host.dp(128), host.dp(44)).apply {
            marginStart = host.dp(10)
        }
        setOnClickListener { action() }
    }

    private fun submit() {
        val value = input.text?.toString().orEmpty().trim()
        if (value.isEmpty()) {
            input.error = "请先输入内容"
            input.requestFocus()
            return
        }
        dialog.dismiss()
        onSubmit(value)
    }

    private fun hideIme() {
        if (::input.isInitialized) {
            val imm = host.getSystemService(Activity.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(input.windowToken, 0)
        }
    }

    fun dismiss() {
        dialog.dismiss()
    }
}
