package com.github.tvbox.osc.mobile.ext.gallery

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.net.Uri
import android.provider.DocumentsContract
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** 通过 SAF 读取用户选中的目录。权限用 takePersistableUriPermission 持久化，重启后仍可读取。 */
internal object LocalImages {
    private val COLUMNS = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )

    fun persist(context: Context, tree: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // 有的文件提供方不支持持久授权；本次进程内仍可读取，只是重启后要重选。
        }
    }

    fun list(context: Context, tree: Uri): List<GalleryEntry> {
        val root = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val entries = ArrayList<GalleryEntry>()
        val cursor = try {
            context.contentResolver.query(children, COLUMNS, null, null, null)
        } catch (_: SecurityException) {
            throw IOException("目录授权已失效，请重新选择")
        } ?: throw IOException("无法读取目录")
        cursor.use {
            while (it.moveToNext()) {
                val id = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                val mime = it.getString(2)
                if (!isImage(mime, name)) continue
                entries.add(GalleryEntry(name, DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()))
            }
        }
        return entries.sortedBy { it.title.lowercase() }
    }

    private fun isImage(mime: String?, name: String): Boolean =
        mime?.startsWith("image/") == true || imageExtension(name) in IMAGE_EXTENSIONS
}

/** 抓取网页并用 jsoup 解析图片链接。 */
internal object WebImages {
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

    /** 补全用户省略的协议头，并拒绝非 http(s) 输入。 */
    fun normalize(input: String): String? {
        val value = input.trim()
        if (value.isEmpty()) return null
        val candidate = if (value.contains("://")) value else "https://$value"
        val scheme = candidate.substringBefore("://", "").lowercase()
        if (scheme != "http" && scheme != "https") return null
        return candidate
    }

    fun fetch(client: OkHttpClient, url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("网页返回 HTTP ${response.code()}")
            return response.body()?.string() ?: throw IOException("网页没有内容")
        }
    }

    fun images(client: OkHttpClient, url: String): List<GalleryEntry> =
        parsePageImages(fetch(client, url), url)
}

/**
 * 图库的会话状态。放在 Composable 的 remember 里，随页面一起创建和丢弃；
 * register() 里不建对象、不发请求、不扫磁盘。
 */
internal class GallerySession(context: Context) {
    private val appContext = context.applicationContext
    private val client = OkHttpClient()

    val store: GalleryStore = galleryPreferences(appContext)

    var source: GallerySource by mutableStateOf(store.defaultSource)
        private set
    var mode: GalleryMode by mutableStateOf(GalleryMode.SOURCE)
        private set
    var webUrl: String by mutableStateOf(store.webPage)
        private set

    var entries: List<GalleryEntry> by mutableStateOf(emptyList())
        private set
    var loading: Boolean by mutableStateOf(false)
        private set
    var error: String? by mutableStateOf(null)
        private set

    /** 当前来源是否已经选好（本地目录或网页地址）。 */
    val hasSource: Boolean
        get() = when (source) {
            GallerySource.LOCAL -> store.localTree != null
            GallerySource.WEB -> webUrl.isNotBlank()
        }

    /**
     * 页面上的切换只影响本次浏览；默认来源在设置页里改。
     * 返回 true 表示来源变了，调用方需要在 IO 线程重新加载。
     */
    fun selectSource(next: GallerySource): Boolean {
        if (source == next) return false
        source = next
        mode = GalleryMode.SOURCE
        entries = emptyList()
        error = null
        return true
    }

    /** 收藏和最近浏览只读本地存储；切回来源时由调用方重新加载。 */
    fun selectMode(next: GalleryMode) {
        mode = next
        error = null
        when (next) {
            GalleryMode.SOURCE -> entries = emptyList()
            GalleryMode.FAVORITES -> entries = store.favorites()
            GalleryMode.RECENTS -> entries = store.recents()
        }
    }

    fun refreshIfPossible() {
        when (source) {
            GallerySource.LOCAL -> store.localTree?.let { reloadLocal(Uri.parse(it)) }
            GallerySource.WEB -> if (webUrl.isNotBlank()) reloadWeb(webUrl)
        }
    }

    fun reloadLocal(tree: Uri) {
        loading = true
        error = null
        try {
            LocalImages.persist(appContext, tree)
            val found = LocalImages.list(appContext, tree)
            store.localTree = tree.toString()
            entries = found
            mode = GalleryMode.SOURCE
            if (found.isEmpty()) error = "这个目录里没有图片"
        } catch (e: IOException) {
            entries = emptyList()
            error = e.message ?: "读取目录失败"
        } catch (e: SecurityException) {
            entries = emptyList()
            error = "目录授权已失效，请重新选择"
        } finally {
            loading = false
        }
    }

    fun reloadWeb(input: String) {
        val url = WebImages.normalize(input)
        if (url == null) {
            error = "请输入网页地址"
            return
        }
        webUrl = url
        store.webPage = url
        loading = true
        error = null
        try {
            val found = WebImages.images(client, url)
            entries = found
            mode = GalleryMode.SOURCE
            if (found.isEmpty()) error = "没有在这个网页里找到图片"
        } catch (e: IOException) {
            entries = emptyList()
            error = e.message ?: "打开网页失败"
        } catch (e: IllegalArgumentException) {
            entries = emptyList()
            error = "网页地址无效"
        } finally {
            loading = false
        }
    }

    fun toggleFavorite(entry: GalleryEntry): Boolean {
        val added = store.toggleFavorite(entry)
        if (mode == GalleryMode.FAVORITES) entries = store.favorites()
        return added
    }

    /** 只写存储；「最近」页在切回来时重新读取，避免浏览中列表顺序跳动。 */
    fun recordRecent(entry: GalleryEntry) = store.recordRecent(entry)

    fun isFavorite(entry: GalleryEntry): Boolean = store.isFavorite(entry.url)

    fun clearRecents() {
        store.clearRecents()
        if (mode == GalleryMode.RECENTS) entries = emptyList()
    }

    /** 预取相邻页，翻页时不白屏。Coil 的预取请求不带 target，只写入内存和磁盘缓存。 */
    fun prefetch(entries: List<GalleryEntry>, page: Int) {
        val loader = coil3.SingletonImageLoader.get(appContext)
        for (index in neighborPages(page, entries.size)) {
            val request = coil3.request.ImageRequest.Builder(appContext).data(entries[index].url).build()
            loader.enqueue(request)
        }
    }
}
