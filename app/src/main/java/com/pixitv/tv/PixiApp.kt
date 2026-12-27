package com.pixitv.tv

import android.app.Application
import android.content.Context
import com.pixitv.tv.data.LibraryStore
import com.pixitv.tv.data.AccountStore
import com.pixitv.tv.data.PixivApi
import com.pixitv.tv.data.PixivAccountClient
import com.pixitv.tv.data.ResponseCache
import com.pixitv.tv.data.SettingsStore
import com.pixitv.tv.data.SharedPreferencesStore
import com.pixitv.tv.image.ArtworkImageLoader
import com.pixitv.tv.network.NetworkRouter
import java.io.File

class PixiApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

class AppGraph(context: Context) {
    val settings = SettingsStore(context)
    val router = NetworkRouter(settings)
    val api = PixivApi(router, ResponseCache(File(context.cacheDir, "pixiv_json"))) { settings.snapshot() }
    val library = LibraryStore(SharedPreferencesStore(context, "pixitv_library"))
    val accountStore = AccountStore(context)
    val account = PixivAccountClient(router, accountStore)
    val images = ArtworkImageLoader(router, File(context.cacheDir, "pixiv_images"))
}

val Context.graph: AppGraph
    get() = (applicationContext as PixiApp).graph
