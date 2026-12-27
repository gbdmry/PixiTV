package com.pixitv.tv

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.pixitv.tv.data.AccountTab
import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.PixivAccountException
import com.pixitv.tv.databinding.PageAccountBinding
import com.pixitv.tv.image.ImageSourceResolver
import com.pixitv.tv.ui.ArtworkAdapter
import com.pixitv.tv.ui.PageController
import com.pixitv.tv.ui.makeChip
import com.pixitv.tv.ui.visible
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「账号」页：Pixiv OAuth 登录后查看自己账号的公开收藏、私密收藏与关注画师的新作。
 * 本地「收藏 / 历史」仍是独立的本机片单，不受这里的登录影响。
 */
class AccountController(
    private val host: MainActivity,
    private val binding: PageAccountBinding,
    private val graph: AppGraph,
) : PageController {
    override val root: View get() = binding.root

    private val adapter = ArtworkAdapter(
        images = graph.images,
        coverHeightDp = 182,
        fixedWidthDp = null,
        imageSourceMode = { graph.settings.imageSourceMode },
        onClick = host::openArtwork,
    )
    private val tabChips = mutableListOf<TextView>()
    private var selectedTab = AccountTab.PUBLIC_BOOKMARKS
    private val rawWorks = mutableListOf<ArtworkSummary>()
    private val seenIds = mutableSetOf<Long>()
    private var nextUrl: String? = null
    private var loading = false
    private var firstLoaded = false
    private var loadMoreFailed = false
    private var loggingIn = false
    private var authError: String? = null
    private var generation = 0
    private var loadJob: Job? = null
    private var loginJob: Job? = null

    init {
        binding.accountGrid.layoutManager = GridLayoutManager(host, GRID_COLUMNS)
        binding.accountGrid.adapter = adapter
        binding.accountGrid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) maybeLoadMore()
            }
        })
        AccountTab.entries.forEach { tab ->
            val chip = host.makeChip(tab.label)
            chip.setOnClickListener { showTab(tab) }
            tabChips += chip
            binding.accountTabs.addView(chip)
        }
        binding.accountLoginButton.setOnClickListener { startBrowserLogin() }
        binding.accountPasteButton.setOnClickListener { editCallbackUrl() }
        binding.accountLogout.setOnClickListener { confirmLogout() }
        binding.accountRetry.setOnClickListener {
            if (graph.accountStore.isLoggedIn) loadFirst() else renderAuthState()
        }
        updateTabSelection()
        renderAuthState()
    }

    override fun onShown() {
        renderAuthState()
        if (graph.accountStore.isLoggedIn && !firstLoaded && !loading) loadFirst()
    }

    override fun onResume() {
        if (root.visibility == View.VISIBLE && graph.accountStore.isLoggedIn && !firstLoaded && !loading) {
            loadFirst()
        }
    }

    override fun onSettingsChanged(settings: AppSettings) {
        if (graph.accountStore.isLoggedIn) {
            renderAuthState()
            if (rawWorks.isNotEmpty()) renderWorks()
        }
    }

    override fun onMenu(): Boolean {
        if (root.visibility != View.VISIBLE) return false
        if (!graph.accountStore.isLoggedIn) return false
        if (loading || loggingIn) return true
        loadFirst()
        Toast.makeText(host, "正在刷新「${selectedTab.label}」…", Toast.LENGTH_SHORT).show()
        return true
    }

    /**
     * 处理浏览器登录完成后的 pixiv://account/login?code=... 回调。
     * 返回 true 表示该 intent 是 OAuth 回调，MainActivity 应切到「账号」页。
     */
    fun handleOAuthIntent(intent: Intent?): Boolean {
        val uri = intent?.data ?: return false
        val scheme = uri.scheme?.lowercase()
        if (scheme !in setOf("pixiv", "pixiv-inner")) return false
        if (!uri.host.equals("account", ignoreCase = true)) return false
        if (!uri.path.orEmpty().startsWith("/login")) return false
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            authError = "Pixiv 登录未授权或已取消（$error）。"
            loggingIn = false
            renderAuthState()
            return true
        }
        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            authError = "Pixiv 没有返回授权码，请重新点击登录。"
            loggingIn = false
            renderAuthState()
            return true
        }
        completeLogin(code)
        return true
    }

    private fun startBrowserLogin() {
        if (loggingIn) return
        authError = null
        val url = try {
            graph.account.createLoginUrl()
        } catch (error: Exception) {
            authError = "无法发起 Pixiv 登录：${error.message ?: "未知错误"}"
            renderAuthState()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            host.startActivity(intent)
            Toast.makeText(host, "已打开浏览器，请在 Pixiv 官方页面完成登录", Toast.LENGTH_LONG).show()
        } catch (_: ActivityNotFoundException) {
            authError = "电视上没有可用的浏览器，无法打开 Pixiv 登录页。请先安装电视浏览器后重试。"
            renderAuthState()
        } catch (error: Exception) {
            authError = "无法打开浏览器：${error.message ?: "未知错误"}"
            renderAuthState()
        }
    }

    private fun editCallbackUrl() {
        TvImeInputDialog(
            host = host,
            title = "粘贴登录回调链接",
            hint = "pixiv://account/login?code=…",
            submitLabel = "完成登录",
            help = "如果浏览器没有自动返回 PixiTV，把登录后地址栏里的完整链接粘贴到这里。",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            imeAction = EditorInfo.IME_ACTION_GO,
            maxLength = 4096,
            onSubmit = { raw ->
                val code = graph.account.extractCodeFromCallback(raw)
                if (code.isNullOrBlank()) {
                    authError = "无法从链接里识别授权码，请复制完整的 pixiv:// 登录回调链接。"
                    loggingIn = false
                    renderAuthState()
                } else {
                    completeLogin(code)
                }
            },
        ).show()
    }

    private fun completeLogin(code: String) {
        if (loggingIn) return
        loggingIn = true
        authError = null
        renderAuthState()
        loginJob = host.lifecycleScope.launch {
            try {
                val user = withContext(Dispatchers.IO) { graph.account.completeLogin(code) }
                loggingIn = false
                authError = null
                resetResults()
                renderAuthState()
                Toast.makeText(host, "已登录：${user.name}", Toast.LENGTH_SHORT).show()
                loadFirst()
            } catch (error: PixivAccountException) {
                loggingIn = false
                authError = error.message ?: "Pixiv 登录失败，请重新登录。"
                renderAuthState()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                loggingIn = false
                authError = "Pixiv 登录失败：${error.message ?: "未知错误"}"
                renderAuthState()
            }
        }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(host)
            .setTitle("退出 Pixiv 账号？")
            .setMessage("退出后会清除本机保存的 Pixiv 登录令牌，账号收藏与关注将不再显示。本机收藏与浏览历史不受影响。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出登录") { _, _ ->
                loginJob?.cancel()
                loginJob = null
                graph.account.logout()
                loggingIn = false
                authError = null
                resetResults()
                renderAuthState()
                binding.accountLoginButton.requestFocus()
                Toast.makeText(host, "已退出 Pixiv 账号", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showTab(tab: AccountTab) {
        if (selectedTab == tab) return
        selectedTab = tab
        updateTabSelection()
        if (graph.accountStore.isLoggedIn) {
            resetResults()
            loadFirst()
        }
    }

    private fun updateTabSelection() {
        tabChips.forEachIndexed { index, chip ->
            chip.isSelected = AccountTab.entries[index] == selectedTab
        }
    }

    private fun resetResults() {
        generation++
        loadJob?.cancel()
        loadJob = null
        loading = false
        firstLoaded = false
        loadMoreFailed = false
        nextUrl = null
        rawWorks.clear()
        seenIds.clear()
        adapter.submit(emptyList())
        binding.accountLoading.visibility = View.GONE
        binding.accountError.visibility = View.GONE
        binding.accountEmpty.visibility = View.GONE
        binding.accountGrid.visibility = View.INVISIBLE
    }

    private fun loadFirst() {
        if (loading) return
        if (!graph.accountStore.isLoggedIn) {
            renderAuthState()
            return
        }
        loading = true
        loadMoreFailed = false
        binding.accountLoading.visibility = View.VISIBLE
        binding.accountError.visibility = View.GONE
        binding.accountEmpty.visibility = View.GONE
        binding.accountLoggedOut.visibility = View.GONE
        val tab = selectedTab
        val runGeneration = generation
        loadJob = host.lifecycleScope.launch {
            try {
                val page = withContext(Dispatchers.IO) { graph.account.fetchPage(tab, null) }
                if (runGeneration != generation) return@launch
                rawWorks.clear()
                seenIds.clear()
                page.works.forEach { if (seenIds.add(it.id)) rawWorks += it }
                nextUrl = page.nextUrl
                firstLoaded = true
                binding.accountLoading.visibility = View.GONE
                renderWorks()
            } catch (error: PixivAccountException) {
                if (runGeneration != generation) return@launch
                binding.accountLoading.visibility = View.GONE
                handleLoadError(error)
            } catch (error: Exception) {
                if (runGeneration != generation) return@launch
                binding.accountLoading.visibility = View.GONE
                handleLoadError(PixivAccountException(error.message ?: "加载失败，请稍后再试。", error))
            } finally {
                if (runGeneration == generation) loading = false
            }
        }
    }

    private fun loadMore() {
        val url = nextUrl ?: return
        if (loading) return
        loading = true
        loadMoreFailed = false
        binding.accountLoading.visibility = View.VISIBLE
        val tab = selectedTab
        val runGeneration = generation
        loadJob = host.lifecycleScope.launch {
            try {
                val page = withContext(Dispatchers.IO) { graph.account.fetchPage(tab, url) }
                if (runGeneration != generation) return@launch
                page.works.forEach { if (seenIds.add(it.id)) rawWorks += it }
                nextUrl = page.nextUrl
                if (page.works.isEmpty()) nextUrl = null
                binding.accountLoading.visibility = View.GONE
                renderWorks()
            } catch (error: PixivAccountException) {
                if (runGeneration != generation) return@launch
                binding.accountLoading.visibility = View.GONE
                loadMoreFailed = true
                updateStatus("加载更多失败，按 MENU 重试")
            } catch (_: Exception) {
                if (runGeneration != generation) return@launch
                binding.accountLoading.visibility = View.GONE
                loadMoreFailed = true
                updateStatus("加载更多失败，按 MENU 重试")
            } finally {
                if (runGeneration == generation) loading = false
            }
        }
    }

    private fun maybeLoadMore() {
        if (loading || nextUrl == null || loadMoreFailed) return
        val manager = binding.accountGrid.layoutManager as? LinearLayoutManager ?: return
        val lastVisible = manager.findLastVisibleItemPosition()
        if (lastVisible >= adapter.itemCount - 6) loadMore()
    }

    private fun handleLoadError(error: PixivAccountException) {
        if (!graph.accountStore.isLoggedIn) {
            authError = error.message ?: "Pixiv 登录已过期，请重新登录。"
            firstLoaded = false
            rawWorks.clear()
            seenIds.clear()
            adapter.submit(emptyList())
            renderAuthState()
            return
        }
        binding.accountGrid.visibility = View.INVISIBLE
        binding.accountEmpty.visibility = View.GONE
        binding.accountError.visibility = View.VISIBLE
        binding.accountErrorText.text = error.message ?: "加载失败，请稍后再试。"
        binding.accountStatus.text = "加载失败"
    }

    private fun renderAuthState() {
        val loggedIn = graph.accountStore.isLoggedIn
        if (!loggedIn) {
            binding.accountProfile.visibility = View.GONE
            binding.accountTabs.visibility = View.GONE
            binding.accountLoggedOut.visibility = View.VISIBLE
            binding.accountGrid.visibility = View.INVISIBLE
            binding.accountLoading.visibility = View.GONE
            binding.accountError.visibility = View.GONE
            binding.accountEmpty.visibility = View.GONE
            binding.accountLoginButton.visibility = if (loggingIn) View.GONE else View.VISIBLE
            binding.accountPasteButton.visibility = if (loggingIn) View.GONE else View.VISIBLE
            binding.accountLoggedOutTitle.text = when {
                loggingIn -> "正在完成 Pixiv 登录…"
                authError != null -> "登录未完成"
                else -> "登录 Pixiv 账号"
            }
            binding.accountLoggedOutHint.text = when {
                loggingIn -> "正在与 Pixiv 交换登录凭据，请稍候…"
                authError != null ->
                    "${authError}\n\n可重新点击「用电视浏览器登录」；如果已经登录成功但浏览器没有自动返回，可点「粘贴回调链接」。"
                else ->
                    "登录后可查看自己账号的公开收藏、私密收藏，以及已关注画师的新作。\n" +
                        "点击「用电视浏览器登录」，在 Pixiv 官方页面完成登录；成功后会自动返回 PixiTV。\n" +
                        "本机收藏与浏览历史不受影响。"
            }
            binding.accountStatus.text = if (loggingIn) "登录中…" else "未登录"
            binding.accountStatus.setTextColor(ContextCompat.getColor(host, R.color.text_muted))
            return
        }
        binding.accountLoggedOut.visibility = View.GONE
        binding.accountProfile.visibility = View.VISIBLE
        binding.accountTabs.visibility = View.VISIBLE
        binding.accountStatus.text = "已登录"
        binding.accountStatus.setTextColor(ContextCompat.getColor(host, R.color.accent_bright))
        binding.accountName.text = graph.accountStore.userName.ifBlank { "Pixiv 用户 ${graph.accountStore.userId}" }
        binding.accountMeta.text = buildString {
            append("Pixiv ID ${graph.accountStore.userId}")
            if (graph.accountStore.isPremium) append(" · 高级会员")
            append(" · ").append(selectedTab.description)
        }
        val avatarUrls = ImageSourceResolver.urlsFor(
            graph.accountStore.userAvatar,
            graph.settings.imageSourceMode,
        )
        if (avatarUrls.isNotEmpty()) {
            binding.accountAvatar.imageTintList = null
            graph.images.load(
                binding.accountAvatar,
                avatarUrls.first(),
                maxDimension = 160,
                fallbackUrls = avatarUrls.drop(1),
            )
        }
        updateTabSelection()
    }

    private fun renderWorks() {
        val visible = rawWorks.visible(graph.settings.snapshot())
        adapter.submit(visible)
        binding.accountLoading.visibility = View.GONE
        binding.accountError.visibility = View.GONE
        binding.accountLoggedOut.visibility = View.GONE
        binding.accountEmpty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        binding.accountGrid.visibility = if (visible.isEmpty()) View.INVISIBLE else View.VISIBLE
        if (visible.isEmpty()) {
            binding.accountEmpty.text = when (selectedTab) {
                AccountTab.PUBLIC_BOOKMARKS -> "公开收藏里暂时没有可显示的作品\n可能还没有公开收藏，或作品被当前筛选条件隐藏"
                AccountTab.PRIVATE_BOOKMARKS -> "私密收藏里暂时没有可显示的作品\n可能还没有私密收藏，或作品被当前筛选条件隐藏"
                AccountTab.FOLLOWING -> "已关注画师最近没有可显示的新作品\n或作品被当前筛选条件隐藏"
            }
        }
        updateStatus()
    }

    private fun updateStatus(extra: String? = null) {
        binding.accountStatus.text = buildString {
            append("${selectedTab.label} · 已加载 ${adapter.itemCount} 件")
            if (firstLoaded && nextUrl == null) append(" · 已全部加载")
            if (!extra.isNullOrBlank()) append(" · $extra")
        }
        binding.accountStatus.setTextColor(ContextCompat.getColor(host, R.color.accent_bright))
        binding.accountMeta.text = buildString {
            append("Pixiv ID ${graph.accountStore.userId}")
            if (graph.accountStore.isPremium) append(" · 高级会员")
            append(" · ").append(selectedTab.description)
        }
    }

    private companion object {
        const val GRID_COLUMNS = 5
    }
}
