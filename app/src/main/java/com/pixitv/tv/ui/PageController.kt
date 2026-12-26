package com.pixitv.tv.ui

import android.view.View
import com.pixitv.tv.data.AppSettings

interface PageController {
    val root: View
    fun onShown()
    fun onHidden() {}
    fun onResume() {}
    fun onPause() {}
    fun onSettingsChanged(settings: AppSettings) {}
    /** 返回 true 表示页面自己消费了返回键（例如关闭手机输入浮层）。 */
    fun onBack(): Boolean = false
    /** 返回 true 表示页面自己消费了 MENU / 设置键（例如强制刷新）。 */
    fun onMenu(): Boolean = false
}
