package com.pixitv.tv

import android.app.AlertDialog
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ApiSourceMode
import com.pixitv.tv.data.ImageSourceMode
import com.pixitv.tv.data.ProxyConfigParser
import com.pixitv.tv.data.ProxyEndpoint
import com.pixitv.tv.data.ProxyImportException
import com.pixitv.tv.data.ProxyImportResult
import com.pixitv.tv.data.ProxyKind
import com.pixitv.tv.data.ProxyMode
import com.pixitv.tv.data.attempt
import com.pixitv.tv.databinding.PageSettingsBinding
import com.pixitv.tv.network.NetworkRouter
import com.pixitv.tv.ui.PageController
import com.pixitv.tv.ui.dp
import com.pixitv.tv.ui.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class SettingsController(
    private val host: MainActivity,
    private val binding: PageSettingsBinding,
    private val graph: AppGraph,
    private val onImportProxyFile: () -> Unit,
) : PageController {
    override val root: View get() = binding.settingsScroll
    private var diagnosing = false
    private var clearingCache = false

    init {
        binding.aboutVersion.text = "v${BuildConfig.VERSION_NAME}"
        binding.proxyModeButton.setOnClickListener { chooseProxyMode() }
        binding.customProxyButton.setOnClickListener { editCustomProxy() }
        binding.importProxyButton.setOnClickListener { onImportProxyFile() }
        binding.apiSourceButton.setOnClickListener { chooseApiSource() }
        binding.imageSourceButton.setOnClickListener { chooseImageSource() }
        binding.diagnoseButton.setOnClickListener { diagnose() }
        binding.safeToggle.setOnClickListener {
            graph.settings.onlySafe = !graph.settings.onlySafe
            refresh()
            host.onSettingsChanged(networkChanged = false)
        }
        binding.originalToggle.setOnClickListener {
            graph.settings.loadOriginal = !graph.settings.loadOriginal
            refresh()
            Toast.makeText(
                host,
                if (graph.settings.loadOriginal) "全屏查看将优先加载原图" else "全屏查看将使用标准高清图",
                Toast.LENGTH_SHORT,
            ).show()
        }
        binding.clearCacheButton.setOnClickListener { clearImageCache() }
        binding.aboutButton.setOnClickListener { showAbout() }
        refresh()
    }

    override fun onShown() {
        refresh()
    }

    override fun onResume() {
        if (root.visibility == View.VISIBLE) refreshCacheSize()
    }

    fun refresh() {
        val settings = graph.settings.snapshot()
        binding.proxyModeValue.text = settings.proxyMode.label
        binding.proxyModeDesc.text = settings.proxyMode.description
        binding.customProxyValue.text = settings.customProxy.ifBlank { "未设置" }
        binding.importProxyValue.text = settings.importedProxies.takeIf { it.isNotEmpty() }
            ?.let { "${it.size} 条线路" } ?: "未导入"
        binding.apiSourceValue.text = settings.apiSourceMode.label
        binding.imageSourceValue.text = settings.imageSourceMode.label
        binding.safeValue.text = if (settings.onlySafe) "已开启" else "已关闭"
        binding.safeValue.setTextColor(
            ContextCompat.getColor(host, if (settings.onlySafe) R.color.accent_bright else R.color.text_muted),
        )
        binding.originalValue.text = if (settings.loadOriginal) "已开启" else "已关闭"
        binding.originalValue.setTextColor(
            ContextCompat.getColor(host, if (settings.loadOriginal) R.color.accent_bright else R.color.text_muted),
        )
        refreshCacheSize()
    }

    private fun refreshCacheSize() {
        if (clearingCache) return
        binding.cacheSize.text = formatFileSize(graph.images.diskCacheBytes())
    }

    private fun chooseProxyMode() {
        val settings = graph.settings
        val modes = ProxyMode.entries
        val labels = modes.map { "${it.label} — ${it.description}" }.toTypedArray()
        val dialog = AlertDialog.Builder(host)
            .setTitle("网络代理")
            .setSingleChoiceItems(labels, settings.proxyMode.ordinal) { inner, which ->
                val selected = modes[which]
                inner.dismiss()
                when {
                    selected == ProxyMode.CUSTOM && settings.customProxy.isBlank() -> editCustomProxy()
                    selected == ProxyMode.IMPORTED && settings.importedProxies.isEmpty() -> onImportProxyFile()
                    else -> {
                        settings.proxyMode = selected
                        refresh()
                        host.onSettingsChanged(networkChanged = true)
                        Toast.makeText(host, "网络代理已切换为「${selected.label}」", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("取消", null)
            .create()
        dialog.show()
    }

    private fun chooseApiSource() {
        val settings = graph.settings
        val modes = ApiSourceMode.entries
        val labels = modes.map { "${it.label} — ${it.description}" }.toTypedArray()
        AlertDialog.Builder(host)
            .setTitle("Pixiv 数据源")
            .setSingleChoiceItems(labels, settings.apiSourceMode.ordinal) { inner, which ->
                val selected = modes[which]
                settings.apiSourceMode = selected
                inner.dismiss()
                refresh()
                host.onSettingsChanged(networkChanged = true)
                Toast.makeText(host, "数据源已切换为「${selected.label}」，按 MENU 可刷新当前页", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun chooseImageSource() {
        val settings = graph.settings
        val modes = ImageSourceMode.entries
        val labels = modes.map { "${it.label} — ${it.description}" }.toTypedArray()
        AlertDialog.Builder(host)
            .setTitle("Pixiv 图片镜像源")
            .setSingleChoiceItems(labels, settings.imageSourceMode.ordinal) { inner, which ->
                val selected = modes[which]
                settings.imageSourceMode = selected
                inner.dismiss()
                refresh()
                host.onSettingsChanged(networkChanged = false)
                Toast.makeText(host, "图片源已切换为「${selected.label}」", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 由 MainActivity 的系统文件选择器回调；读取过程在 IO 线程进行，解析失败给出可执行的中文提示。
     */
    fun importProxyFile(uri: Uri) {
        host.lifecycleScope.launch {
            val result = attempt { withContext(Dispatchers.IO) { readProxyFile(uri) } }
            result.onSuccess { (fileName, parsed) -> showImportPreview(fileName, parsed) }
                .onFailure { error -> showImportError(error.message ?: "无法读取所选文件") }
        }
    }

    private fun readProxyFile(uri: Uri): Pair<String, ProxyImportResult> {
        val resolver = host.contentResolver
        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "代理配置"
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > ProxyConfigParser.MAX_INPUT_CHARS * 4) {
                    throw ProxyImportException("配置文件过大（原始文件上限 1 MB）。")
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        } ?: throw ProxyImportException("无法打开所选文件，请确认文件仍然存在且允许读取。")
        return displayName to ProxyConfigParser.parse(bytes.toString(Charsets.UTF_8), displayName)
    }

    private fun showImportPreview(fileName: String, result: ProxyImportResult) {
        val lines = result.proxies.mapIndexed { index, proxy ->
            val kind = when (proxy.kind) {
                ProxyKind.SOCKS5 -> "SOCKS5"
                ProxyKind.HTTP -> "HTTP"
                ProxyKind.HTTPS -> "HTTPS"
            }
            val label = proxy.name.ifBlank { "未命名" }.take(24)
            "${index + 1}. $label · $kind ${proxy.host}:${proxy.port}"
        }.joinToString("\n")
        val message = buildString {
            append("文件：$fileName\n")
            append("格式：${result.format} · 识别到 ${result.proxies.size} 条 HTTP / HTTPS / SOCKS5 线路\n\n")
            append(lines)
            if (result.warnings.isNotEmpty()) {
                append("\n\n提示：\n")
                append(result.warnings.joinToString("\n") { "• $it" })
            }
            append("\n\n导入后将设为当前网络代理，按文件顺序尝试，首条可用线路生效。")
        }
        AlertDialog.Builder(host)
            .setTitle("导入代理配置")
            .setMessage(message)
            .setNegativeButton("取消", null)
            .setPositiveButton("导入并启用") { _, _ ->
                graph.settings.importedProxies = result.proxies
                graph.settings.proxyMode = ProxyMode.IMPORTED
                refresh()
                host.onSettingsChanged(networkChanged = true)
                Toast.makeText(host, "已导入 ${result.proxies.size} 条线路并启用「导入配置」", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showImportError(message: String) {
        AlertDialog.Builder(host)
            .setTitle("无法导入代理配置")
            .setMessage(message)
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun editCustomProxy() {
        val edit = EditText(host).apply {
            setText(graph.settings.customProxy)
            hint = "socks5://192.168.1.10:10808"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            textSize = 16f
            setTextColor(ContextCompat.getColor(host, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(host, R.color.text_muted))
            background = ContextCompat.getDrawable(host, R.drawable.bg_edittext)
            setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(12))
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val container = FrameLayout(host).apply {
            setPadding(host.dp(24), host.dp(8), host.dp(24), 0)
            addView(
                edit,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        val dialog = AlertDialog.Builder(host)
            .setTitle("自定义代理")
            .setView(container)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)
            .setNeutralButton("恢复智能", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val text = edit.text.toString().trim()
            if (text.isEmpty()) {
                graph.settings.customProxy = ""
                graph.settings.proxyMode = ProxyMode.AUTO
                dialog.dismiss()
                refresh()
                host.onSettingsChanged(networkChanged = true)
                Toast.makeText(host, "未填写地址，已恢复智能代理", Toast.LENGTH_SHORT).show()
            } else if (NetworkRouter.parseProxySpec(text) == null) {
                edit.error = "格式无效。示例：socks5://192.168.1.10:10808 或 http://192.168.1.10:7890"
                edit.requestFocus()
            } else {
                graph.settings.customProxy = text
                graph.settings.proxyMode = ProxyMode.CUSTOM
                dialog.dismiss()
                refresh()
                host.onSettingsChanged(networkChanged = true)
                Toast.makeText(host, "已保存自定义代理", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            graph.settings.customProxy = ""
            graph.settings.proxyMode = ProxyMode.AUTO
            dialog.dismiss()
            refresh()
            host.onSettingsChanged(networkChanged = true)
            Toast.makeText(host, "已恢复智能代理", Toast.LENGTH_SHORT).show()
        }
        edit.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    }

    private fun diagnose() {
        if (diagnosing) return
        diagnosing = true
        binding.diagnoseProgress.visibility = View.VISIBLE
        binding.diagnoseResult.text = "正在测试 Pixiv 连通性，请稍候…"
        binding.diagnoseResult.setTextColor(ContextCompat.getColor(host, R.color.text_muted))
        host.lifecycleScope.launch {
            val report = graph.api.diagnose()
            diagnosing = false
            binding.diagnoseProgress.visibility = View.GONE
            binding.diagnoseResult.text = buildString {
                append(if (report.reachable) "✓ " else "✕ ")
                append(report.message)
                append(" · ${report.elapsedMs} ms")
            }
            binding.diagnoseResult.setTextColor(
                ContextCompat.getColor(host, if (report.reachable) R.color.success else R.color.danger),
            )
        }
    }

    private fun clearImageCache() {
        if (clearingCache) return
        clearingCache = true
        binding.cacheSize.text = "清理中…"
        host.lifecycleScope.launch {
            val freed = withContext(Dispatchers.IO) { graph.images.clearDiskCache() }
            clearingCache = false
            refreshCacheSize()
            Toast.makeText(host, "已清除 ${formatFileSize(freed)} 图片缓存", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAbout() {
        val message = "PixiTV ${BuildConfig.VERSION_NAME}\n\n" +
            "第三方 Pixiv 大屏客户端，非官方项目，与 pixiv 没有隶属关系。\n\n" +
            "• 内容：匿名读取 Pixiv 公开接口；可选 HibiAPI 公共镜像作为备用数据源\n" +
            "• 本地：收藏、历史与偏好只保存在这台电视上\n" +
            "• 网络：支持智能 / 直连 / 本机 10808 / 自定义 / 导入配置文件；可配合系统 VPN\n" +
            "• 图片：i.pximg.net 官方源，可回退 i.pixiv.re / i.pixiv.nl / i.pixiv.cat 镜像\n" +
            "• 公共镜像由第三方提供，可用性与隐私政策可能变化；不要通过镜像提交账号凭据\n" +
            "• 不提供：登录、点赞、关注、评论、付费内容或 R-18 绕过\n\n" +
            "作品版权归原作者及权利人所有，请遵守平台条款与当地法律。"
        AlertDialog.Builder(host)
            .setTitle("关于 PixiTV")
            .setMessage(message)
            .setPositiveButton("知道了", null)
            .show()
    }
}
