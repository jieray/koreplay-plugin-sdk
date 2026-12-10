package com.github.tvbox.osc.mobile.ext.gallery

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI

/** 图片扩展名白名单；判断时只看路径，忽略查询串和锚点。 */
internal val IMAGE_EXTENSIONS = setOf(
    "jpg", "jpeg", "jfif", "png", "gif", "webp", "bmp", "avif", "heic", "heif",
)

/** 懒加载图片常用的属性，按优先级排列。 */
private val IMAGE_ATTRIBUTES = listOf(
    "src", "data-src", "data-original", "data-lazy-src", "data-actualsrc", "data-url",
)

/** 取 URL 路径部分的扩展名（小写，不含点）。 */
internal fun imageExtension(url: String): String? {
    val path = url.substringBefore('#').substringBefore('?')
    val name = path.substringAfterLast('/')
    val dot = name.lastIndexOf('.')
    if (dot <= 0 || dot == name.length - 1) return null
    return name.substring(dot + 1).lowercase()
}

internal fun isImageUrl(url: String): Boolean {
    val scheme = url.substringBefore("://", "").lowercase()
    if (scheme != "http" && scheme != "https") return false
    return imageExtension(url) in IMAGE_EXTENSIONS
}

/**
 * 把页面里的相对地址补全成绝对地址。
 *
 * 用 [URI] 而不是宿主的 okhttp：这里只做字符串拼接，不发起请求，
 * 这样解析逻辑可以在 JVM 单元测试里直接跑。
 */
internal fun resolveUrl(baseUrl: String, reference: String): String? {
    val ref = reference.trim()
    if (ref.isEmpty() || ref.startsWith("#") || ref.startsWith("javascript:")) return null
    if (ref.startsWith("http://") || ref.startsWith("https://")) return ref
    val base = try {
        URI(baseUrl)
    } catch (_: Exception) {
        return null
    }
    return try {
        base.resolve(ref).toString()
    } catch (_: Exception) {
        null
    }
}

/** 从 srcset 里挑第一个候选地址。 */
private fun firstSrcsetCandidate(value: String): String? =
    value.split(',').firstOrNull()?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }

private fun Element.imageSource(): String? {
    for (attribute in IMAGE_ATTRIBUTES) {
        val value = attr(attribute).trim()
        if (value.isNotEmpty()) return value
    }
    return firstSrcsetCandidate(attr("srcset"))
}

/**
 * 解析网页里的图片链接：先看 <img>，再看指向图片文件的 <a href>，最后看 og:image。
 * 结果按出现顺序去重。
 */
internal fun parsePageImages(html: String, pageUrl: String): List<GalleryEntry> {
    val document = Jsoup.parse(html).apply { setBaseUri(pageUrl) }
    val body = document.body() ?: return emptyList()
    val found = ArrayList<GalleryEntry>()
    val seen = HashSet<String>()

    fun add(raw: String?, title: String) {
        val resolved = resolveUrl(pageUrl, raw ?: return) ?: return
        if (!isImageUrl(resolved)) return
        if (!seen.add(resolved)) return
        found.add(GalleryEntry(title.ifBlank { resolved.substringAfterLast('/') }, resolved))
    }

    for (image in body.select("img")) {
        add(image.imageSource(), image.attr("alt").trim())
    }
    for (anchor in body.select("a[href]")) {
        add(anchor.attr("href"), anchor.attr("title").trim())
    }
    document.selectFirst("meta[property=og:image]")?.let { add(it.attr("content"), "") }
    return found
}

/** 把页码夹到 [0, count) 内；空列表返回 0。 */
internal fun clampPage(page: Int, count: Int): Int {
    if (count <= 0) return 0
    return page.coerceIn(0, count - 1)
}

/** 当前页前后需要预取的页；越界的直接不返回。 */
internal fun neighborPages(page: Int, count: Int): List<Int> =
    listOf(page - 1, page + 1).filter { it in 0 until count }

/** 设置页里显示来源与数量的短文本。 */
internal fun sourceSummary(entries: Int, source: GallerySource): String = when {
    entries == 0 -> "尚未选择${source.label}图片"
    else -> "${source.label} · $entries 张"
}
