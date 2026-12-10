package com.github.tvbox.osc.mobile.ext.gallery

import android.content.Context
import android.content.SharedPreferences
import java.net.URLDecoder
import java.net.URLEncoder

/** 一个可浏览的图片：标题只用于无障碍描述与列表提示。 */
internal data class GalleryEntry(val title: String, val url: String)

internal enum class GallerySource(val label: String) {
    LOCAL("本地"),
    WEB("网页"),
}

/** 列表展示的是当前来源，还是收藏 / 最近浏览。 */
internal enum class GalleryMode { SOURCE, FAVORITES, RECENTS }

/** 让收藏与最近浏览的存储脱离 Android，测试里换成内存实现即可。 */
internal interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

internal class PreferencesStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String?) {
        val edit = prefs.edit()
        if (value == null) edit.remove(key) else edit.putString(key, value)
        edit.apply()
    }
}

/**
 * 收藏与最近浏览的持久化。
 *
 * 记录按行保存，字段用制表符分隔并做 URL 编码：插件交付物只有 DEX，
 * 不想为几十条记录引入 JSON 依赖，也不希望 Android 的 org.json 混进单元测试。
 */
internal class GalleryStore(private val store: KeyValueStore) {
    fun favorites(): List<GalleryEntry> = decode(store.getString(FAVORITES))

    fun isFavorite(url: String): Boolean = favorites().any { it.url == url }

    /** 切换收藏，返回切换后的状态。 */
    fun toggleFavorite(entry: GalleryEntry): Boolean {
        val current = favorites()
        val existing = current.firstOrNull { it.url == entry.url }
        val next = if (existing == null) listOf(entry) + current else current.filter { it.url != entry.url }
        store.putString(FAVORITES, encode(next))
        return existing == null
    }

    fun recents(): List<GalleryEntry> = decode(store.getString(RECENTS))

    fun recordRecent(entry: GalleryEntry) {
        val next = (listOf(entry) + recents().filter { it.url != entry.url }).take(RECENT_LIMIT)
        store.putString(RECENTS, encode(next))
    }

    fun clearRecents() = store.putString(RECENTS, null)

    var defaultSource: GallerySource
        get() = GallerySource.values().firstOrNull { it.name == store.getString(SOURCE) } ?: GallerySource.LOCAL
        set(value) = store.putString(SOURCE, value.name)

    var webPage: String
        get() = store.getString(WEB_PAGE).orEmpty()
        set(value) = store.putString(WEB_PAGE, value.ifBlank { null })

    /** 上一次选中的本地目录，重启后用来恢复列表。 */
    var localTree: String?
        get() = store.getString(LOCAL_TREE)
        set(value) = store.putString(LOCAL_TREE, value)

    private fun decode(raw: String?): List<GalleryEntry> = raw.orEmpty()
        .lineSequence()
        .mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 2) null else GalleryEntry(decodePart(parts[0]), decodePart(parts[1]))
        }
        .filter { it.url.isNotBlank() }
        .toList()

    private fun encode(entries: List<GalleryEntry>): String =
        entries.joinToString("\n") { encodePart(it.title) + "\t" + encodePart(it.url) }

    private fun encodePart(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decodePart(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private companion object {
        const val FAVORITES = "favorites"
        const val RECENTS = "recents"
        const val SOURCE = "source"
        const val WEB_PAGE = "webPage"
        const val LOCAL_TREE = "localTree"
        const val RECENT_LIMIT = 60
    }
}

internal fun galleryPreferences(context: Context): GalleryStore =
    GalleryStore(PreferencesStore(context.getSharedPreferences("gallery.state", Context.MODE_PRIVATE)))
