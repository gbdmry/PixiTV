package com.pixitv.tv

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.RankingMode
import com.pixitv.tv.databinding.ActivityMainBinding
import com.pixitv.tv.ui.PageController
import com.pixitv.tv.ui.PixiActivity

class MainActivity : PixiActivity() {
    enum class Page { HOME, RANKING, SEARCH, FAVORITES, HISTORY, ACCOUNT, SETTINGS }

    lateinit var binding: ActivityMainBinding
        private set
    private lateinit var homeController: HomeController
    private lateinit var rankingController: RankingController
    private lateinit var searchController: SearchController
    private lateinit var favoritesController: LibraryController
    private lateinit var historyController: LibraryController
    private lateinit var accountController: AccountController
    private lateinit var settingsController: SettingsController
    private val controllers = mutableMapOf<Page, PageController>()
    private var lastBackAt = 0L
    private val proxyFilePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && ::settingsController.isInitialized) settingsController.importProxyFile(uri)
    }

    var currentPage: Page = Page.HOME
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val appGraph = graph

        homeController = HomeController(this, binding.homePage, appGraph)
        rankingController = RankingController(this, binding.rankingPage, appGraph)
        searchController = SearchController(this, binding.searchPage, appGraph)
        favoritesController = LibraryController(this, binding.favoritesPage, appGraph, favorites = true)
        historyController = LibraryController(this, binding.historyPage, appGraph, favorites = false)
        accountController = AccountController(this, binding.accountPage, appGraph)
        settingsController = SettingsController(this, binding.settingsPage, appGraph) {
            proxyFilePicker.launch(arrayOf("*/*"))
        }
        controllers[Page.HOME] = homeController
        controllers[Page.RANKING] = rankingController
        controllers[Page.SEARCH] = searchController
        controllers[Page.FAVORITES] = favoritesController
        controllers[Page.HISTORY] = historyController
        controllers[Page.ACCOUNT] = accountController
        controllers[Page.SETTINGS] = settingsController

        binding.versionLabel.text = "v${BuildConfig.VERSION_NAME}"
        binding.navHome.setOnClickListener { selectPage(Page.HOME, focusNav = true) }
        binding.navRanking.setOnClickListener { selectPage(Page.RANKING, focusNav = true) }
        binding.navSearch.setOnClickListener { selectPage(Page.SEARCH, focusNav = true) }
        binding.navFavorites.setOnClickListener { selectPage(Page.FAVORITES, focusNav = true) }
        binding.navHistory.setOnClickListener { selectPage(Page.HISTORY, focusNav = true) }
        binding.navAccount.setOnClickListener { selectPage(Page.ACCOUNT, focusNav = true) }
        binding.navSettings.setOnClickListener { selectPage(Page.SETTINGS, focusNav = true) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })

        currentPage = Page.HOME
        applyPageVisibility()
        updateNavSelection()
        binding.navHome.requestFocus()
        binding.root.post { if (currentFocus == null) binding.navHome.requestFocus() }
        homeController.onShown()
        if (accountController.handleOAuthIntent(intent)) {
            switchTo(Page.ACCOUNT, focusNav = true)
        }
    }

    fun openArtwork(artwork: ArtworkSummary) {
        startActivity(DetailActivity.intent(this, artwork))
    }

    fun showRanking(mode: RankingMode) {
        rankingController.showMode(mode)
        switchTo(Page.RANKING, focusNav = false)
        rankingController.focusSelectedMode()
    }

    fun showHome() {
        switchTo(Page.HOME, focusNav = false)
        val hero = binding.homePage.hero
        if (hero.visibility == View.VISIBLE) hero.requestFocus() else binding.navHome.requestFocus()
    }

    fun isFocusInSidebar(): Boolean {
        val focused = binding.root.findFocus() ?: return false
        var current: View? = focused
        while (current != null) {
            if (current === binding.navList) return true
            current = current.parent as? View
        }
        return false
    }

    fun selectedNavView(): View = when (currentPage) {
        Page.HOME -> binding.navHome
        Page.RANKING -> binding.navRanking
        Page.SEARCH -> binding.navSearch
        Page.FAVORITES -> binding.navFavorites
        Page.HISTORY -> binding.navHistory
        Page.ACCOUNT -> binding.navAccount
        Page.SETTINGS -> binding.navSettings
    }

    /**
     * 设置页修改“全年龄过滤 / 原图 / 代理”后重新应用；网络设置变化时自动重试刚才失败的页面。
     */
    fun onSettingsChanged(networkChanged: Boolean) {
        val settings = graph.settings.snapshot()
        controllers.values.forEach { it.onSettingsChanged(settings) }
        if (networkChanged) {
            homeController.retryFailed()
            rankingController.retryIfEmpty()
            searchController.retryIfEmpty()
        }
    }

    override fun onResume() {
        super.onResume()
        controllers[currentPage]?.onResume()
    }

    override fun onPause() {
        controllers[currentPage]?.onPause()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (accountController.handleOAuthIntent(intent)) {
            switchTo(Page.ACCOUNT, focusNav = true)
            return
        }
        selectPage(Page.HOME, focusNav = true)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP &&
            (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_SETTINGS)
        ) {
            if (controllers[currentPage]?.onMenu() == true) return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode != KeyEvent.KEYCODE_BACK) {
            lastBackAt = 0L
        }
        return super.dispatchKeyEvent(event)
    }

    private fun selectPage(page: Page, focusNav: Boolean) {
        if (currentPage == page && controllers[page] != null) {
            if (focusNav) selectedNavView().requestFocus()
            controllers[page]?.onShown()
            return
        }
        switchTo(page, focusNav)
    }

    private fun switchTo(page: Page, focusNav: Boolean) {
        if (page == currentPage) {
            if (focusNav) selectedNavView().requestFocus()
            return
        }
        controllers[currentPage]?.onHidden()
        currentPage = page
        applyPageVisibility()
        updateNavSelection()
        if (focusNav) selectedNavView().requestFocus()
        controllers[page]?.onShown()
        lastBackAt = 0L
    }

    private fun applyPageVisibility() {
        binding.homePage.root.visibility = if (currentPage == Page.HOME) View.VISIBLE else View.GONE
        binding.rankingPage.root.visibility = if (currentPage == Page.RANKING) View.VISIBLE else View.GONE
        binding.searchPage.root.visibility = if (currentPage == Page.SEARCH) View.VISIBLE else View.GONE
        binding.favoritesPage.root.visibility = if (currentPage == Page.FAVORITES) View.VISIBLE else View.GONE
        binding.historyPage.root.visibility = if (currentPage == Page.HISTORY) View.VISIBLE else View.GONE
        binding.accountPage.root.visibility = if (currentPage == Page.ACCOUNT) View.VISIBLE else View.GONE
        binding.settingsPage.root.visibility = if (currentPage == Page.SETTINGS) View.VISIBLE else View.GONE
    }

    private fun updateNavSelection() {
        binding.navHome.isSelected = currentPage == Page.HOME
        binding.navRanking.isSelected = currentPage == Page.RANKING
        binding.navSearch.isSelected = currentPage == Page.SEARCH
        binding.navFavorites.isSelected = currentPage == Page.FAVORITES
        binding.navHistory.isSelected = currentPage == Page.HISTORY
        binding.navAccount.isSelected = currentPage == Page.ACCOUNT
        binding.navSettings.isSelected = currentPage == Page.SETTINGS
    }

    private fun handleBack() {
        if (controllers[currentPage]?.onBack() == true) return
        if (!isFocusInSidebar()) {
            selectedNavView().requestFocus()
            lastBackAt = 0L
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastBackAt in 0..DOUBLE_BACK_MS) {
            finish()
        } else {
            lastBackAt = now
            Toast.makeText(this, "再按一次返回键退出 PixiTV", Toast.LENGTH_SHORT).show()
        }
    }

    private companion object {
        const val DOUBLE_BACK_MS = 2000L
    }
}
