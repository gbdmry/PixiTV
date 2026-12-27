package com.pixitv.tv

import android.app.Activity
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvImeInputDialogTest {
    private fun newActivity(): Activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    @Test
    fun `editor search action submits trimmed text and dismisses dialog`() {
        val activity = newActivity()
        var submitted: String? = null
        var dismissed = 0
        val dialog = TvImeInputDialog(
            host = activity,
            title = "用电视键盘搜索",
            hint = "输入关键词",
            initial = "  初音ミク  ",
            submitLabel = "搜索",
            onSubmit = { submitted = it },
            onDismissed = { dismissed++ },
        )
        dialog.show()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("初音ミク", dialog.input.text.toString())
        assertEquals(EditorInfo.IME_ACTION_SEARCH, dialog.input.imeOptions and EditorInfo.IME_MASK_ACTION)
        assertEquals(InputType.TYPE_CLASS_TEXT, dialog.input.inputType and InputType.TYPE_MASK_CLASS)
        assertTrue(dialog.input.isFocusable)
        assertTrue(dialog.isShowing)

        dialog.input.setText("  猫  ")
        dialog.input.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("猫", submitted)
        assertEquals(1, dismissed)
        assertTrue(!dialog.isShowing)
    }

    @Test
    fun `blank input does not submit and keeps dialog open`() {
        val activity = newActivity()
        var submitted: String? = null
        val dialog = TvImeInputDialog(
            host = activity,
            title = "用电视键盘搜索",
            hint = "输入关键词",
            initial = "",
            submitLabel = "搜索",
            onSubmit = { submitted = it },
        )
        dialog.show()
        shadowOf(Looper.getMainLooper()).idle()
        dialog.input.setText("   ")

        dialog.input.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(submitted)
        assertTrue(dialog.isShowing)
        assertTrue(dialog.input.error?.toString()?.contains("请先输入") == true)
        dialog.dismiss()
    }
}
