package com.pixitv.tv.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import android.view.View
import android.widget.ImageView
import com.pixitv.tv.R
import com.pixitv.tv.data.Hashing
import com.pixitv.tv.network.NetworkRouter
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 轻量图片加载器：复用 NetworkRouter 的直连 / 本机 SOCKS / 自定义代理，
 * 自带 Referer、内存 LRU 与磁盘缓存。把加载任务挂在 ImageView 的 tag 上，列表复用不会串图。
 */
class ArtworkImageLoader(
    private val router: NetworkRouter,
    private val diskDirectory: File,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val memory = object : LruCache<String, Bitmap>(memoryBudgetKb()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun load(
        imageView: ImageView,
        url: String,
        maxDimension: Int = 720,
        targetAlpha: Float = 1f,
        fallbackUrls: List<String> = emptyList(),
        keepExisting: Boolean = false,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        cancel(imageView)
        val candidates = (listOf(url) + fallbackUrls).filter { it.isNotBlank() }.distinct()
        if (candidates.isEmpty()) {
            imageView.setImageDrawable(null)
            onResult?.invoke(false)
            return
        }
        val requestKey = candidates.joinToString("||") + "#max$maxDimension"
        imageView.setTag(R.id.tag_image_key, requestKey)
        for (candidate in candidates) {
            memory.get(memoryKey(candidate, maxDimension))?.let { bitmap ->
                imageView.alpha = targetAlpha
                imageView.setImageBitmap(bitmap)
                onResult?.invoke(true)
                return
            }
        }
        if (!keepExisting) imageView.setImageDrawable(null)
        val job = scope.launch {
            var bitmap: Bitmap? = null
            var loadedKey: String? = null
            var lastError: Throwable? = null
            for (candidate in candidates) {
                try {
                    bitmap = loadBitmap(candidate, maxDimension)
                    loadedKey = memoryKey(candidate, maxDimension)
                    break
                } catch (error: Throwable) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    lastError = error
                    Log.w(TAG, "Image source failed (${hostOf(candidate)}): ${error.javaClass.simpleName}")
                }
            }
            withContext(Dispatchers.Main.immediate) {
                if (imageView.getTag(R.id.tag_image_key) != requestKey) return@withContext
                val loaded = bitmap
                if (loaded != null && loadedKey != null) {
                    memory.put(loadedKey, loaded)
                    if (keepExisting) {
                        // 渐进式原图：保持当前标准高清画面，直到原图已经完整解码再一次性替换。
                        imageView.alpha = targetAlpha
                        imageView.setImageBitmap(loaded)
                    } else {
                        imageView.alpha = 0f
                        imageView.setImageBitmap(loaded)
                        imageView.animate().alpha(targetAlpha).setDuration(180L).start()
                    }
                    onResult?.invoke(true)
                } else {
                    Log.w(TAG, "Image failed after ${candidates.size} source(s): ${lastError?.javaClass?.simpleName}")
                    onResult?.invoke(false)
                }
            }
        }
        imageView.setTag(R.id.tag_image_job, job)
    }

    /**
     * 预取相邻页 / 下一批图片到磁盘与内存缓存，不绑定 ImageView、不改变当前画面。
     * 只预取调用方指定的尺寸（例如标准高清）；原图仍只在查看某一页时按需获取。
     */
    fun prefetch(urls: List<String>, maxDimension: Int = 2200) {
        val candidates = urls.filter { it.isNotBlank() }.distinct()
        if (candidates.isEmpty()) return
        scope.launch {
            if (candidates.any { memory.get(memoryKey(it, maxDimension)) != null }) return@launch
            if (candidates.any { synchronized(lock) { diskFile(it).isFile } }) return@launch
            var loadedKey: String? = null
            for (candidate in candidates) {
                try {
                    val bitmap = loadBitmap(candidate, maxDimension)
                    loadedKey = memoryKey(candidate, maxDimension)
                    memory.put(loadedKey, bitmap)
                    break
                } catch (error: Throwable) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    Log.w(TAG, "Image prefetch failed (${hostOf(candidate)}): ${error.javaClass.simpleName}")
                }
            }
            if (loadedKey == null) Log.w(TAG, "Image prefetch failed for ${candidates.size} source(s)")
        }
    }

    fun cancel(imageView: ImageView) {
        (imageView.getTag(R.id.tag_image_job) as? Job)?.cancel()
        imageView.setTag(R.id.tag_image_job, null)
        imageView.setTag(R.id.tag_image_key, null)
    }

    fun diskCacheBytes(): Long = synchronized(lock) {
        diskDirectory.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clearDiskCache(): Long = synchronized(lock) {
        val before = diskDirectory.listFiles()?.sumOf { it.length() } ?: 0L
        diskDirectory.listFiles()?.forEach { it.delete() }
        before
    }

    private fun loadBitmap(url: String, maxDimension: Int): Bitmap {
        val file = diskFile(url)
        val fromDisk = synchronized(lock) {
            if (!file.isFile) return@synchronized null
            file.setLastModified(System.currentTimeMillis())
            runCatching { file.readBytes() }.getOrNull()
        }
        if (fromDisk != null && fromDisk.isNotEmpty()) {
            val decoded = runCatching { decode(fromDisk, maxDimension) }.getOrNull()
            if (decoded != null) return decoded
            synchronized(lock) { file.delete() }
        }
        val response = router.getImage(url)
        val bytes = response.bytes
        if (bytes.isEmpty()) throw IOException("Empty image")
        val bitmap = decode(bytes, maxDimension)
        synchronized(lock) {
            runCatching {
                diskDirectory.mkdirs()
                val temp = File(diskDirectory, file.name + ".tmp")
                temp.writeBytes(bytes)
                if (!temp.renameTo(file)) {
                    file.writeBytes(bytes)
                    temp.delete()
                }
                file.setLastModified(System.currentTimeMillis())
                pruneLocked()
            }
        }
        return bitmap
    }

    private fun decode(bytes: ByteArray, maxDimension: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported image")
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxDimension) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IOException("Image decode failed")
    }

    private fun diskFile(url: String): File = File(diskDirectory, Hashing.sha256(url) + ".img")

    private fun memoryKey(url: String, maxDimension: Int): String = "$url#max$maxDimension"

    private fun hostOf(url: String): String = runCatching { java.net.URI(url).host }.getOrNull() ?: "image"

    private fun pruneLocked() {
        val files = diskDirectory.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        var remaining = files.size
        val iterator = files.iterator()
        while (iterator.hasNext() && (remaining > MAX_FILES || total > MAX_BYTES)) {
            val file = iterator.next()
            total -= file.length()
            remaining--
            file.delete()
        }
    }

    private companion object {
        const val TAG = "PixiImages"
        const val MAX_FILES = 240
        const val MAX_BYTES = 140L * 1024 * 1024

        fun memoryBudgetKb(): Int {
            val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
            return (maxKb / 5).coerceIn(18 * 1024, 72 * 1024)
        }
    }
}
