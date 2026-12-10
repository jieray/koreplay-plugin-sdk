package com.github.tvbox.osc.mobile.ext.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryLogicTest {
    @Test fun imageExtensionReadsPathOnly() {
        assertEquals("jpg", imageExtension("https://a.example/p/1.JPG?x=1"))
        assertEquals("webp", imageExtension("https://a.example/p/1.webp#frag"))
        assertEquals("png", imageExtension("1.png"))
        assertNull(imageExtension("https://a.example/p/no-extension"))
        assertNull(imageExtension("https://a.example/p/.png"))
        assertNull(imageExtension("https://a.example/p/1.png."))
    }

    @Test fun onlyHttpImagesCount() {
        assertTrue(isImageUrl("https://a.example/1.jpg"))
        assertTrue(isImageUrl("http://a.example/1.avif"))
        assertFalse(isImageUrl("ftp://a.example/1.jpg"))
        assertFalse(isImageUrl("https://a.example/page.html"))
        assertFalse(isImageUrl("file:///sdcard/1.jpg"))
    }

    @Test fun resolveUrlHandlesRelativeForms() {
        val base = "https://a.example/dir/page.html"
        assertEquals("https://a.example/other.jpg", resolveUrl(base, "/other.jpg"))
        assertEquals("https://a.example/dir/same.jpg", resolveUrl(base, "same.jpg"))
        assertEquals("https://a.example/dir/sub/deep.jpg", resolveUrl(base, "sub/deep.jpg"))
        assertEquals("https://cdn.example/x.jpg", resolveUrl(base, "//cdn.example/x.jpg"))
        assertEquals("https://b.example/x.jpg", resolveUrl(base, "https://b.example/x.jpg"))
        assertNull(resolveUrl(base, ""))
        assertNull(resolveUrl(base, "#top"))
        assertNull(resolveUrl(base, "javascript:void(0)"))
    }

    @Test fun parsePageImagesCollectsImgAnchorAndOgImage() {
        val html = """
            <html><head><meta property="og:image" content="/cover.jpg"></head>
            <body>
              <img src="a.png" alt="图一">
              <img data-src="lazy/b.webp">
              <img src="a.png" alt="重复">
              <img src="icon.svg">
              <a href="c.gif">链接</a>
              <a href="page2.html">下一页</a>
            </body></html>
        """.trimIndent()
        val images = parsePageImages(html, "https://a.example/dir/page.html")
        assertEquals(
            listOf(
                "https://a.example/dir/a.png",
                "https://a.example/dir/lazy/b.webp",
                "https://a.example/dir/c.gif",
                "https://a.example/cover.jpg",
            ),
            images.map { it.url },
        )
        assertEquals("图一", images.first().title)
        assertEquals("b.webp", images[1].title)
    }

    @Test fun parsePageImagesFallsBackToSrcsetAndEmptyOnGarbage() {
        val html = """<html><body><img srcset="x/1.jpg 1x, x/2.jpg 2x"></body></html>"""
        assertEquals(listOf("https://a.example/x/1.jpg"), parsePageImages(html, "https://a.example/").map { it.url })
        assertTrue(parsePageImages("", "https://a.example/").isEmpty())
    }

    @Test fun clampPageStaysInsideBounds() {
        assertEquals(0, clampPage(3, 0))
        assertEquals(0, clampPage(-2, 5))
        assertEquals(4, clampPage(9, 5))
        assertEquals(2, clampPage(2, 5))
    }

    @Test fun neighborPagesSkipEdges() {
        assertEquals(listOf(1), neighborPages(0, 5))
        assertEquals(listOf(2, 4), neighborPages(3, 5))
        assertEquals(listOf(3), neighborPages(4, 5))
        assertEquals(emptyList<Int>(), neighborPages(0, 1))
    }

    @Test fun sourceSummaryDescribesState() {
        assertEquals("本地 · 12 张", sourceSummary(12, GallerySource.LOCAL))
        assertEquals("尚未选择网页图片", sourceSummary(0, GallerySource.WEB))
    }
}
