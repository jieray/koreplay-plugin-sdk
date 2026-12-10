package com.github.tvbox.osc.mobile.ext.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryStoreTest {
    private class MemoryStore : KeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }

    private val entry = GalleryEntry("海边.jpg", "https://a.example/1.jpg")
    private val other = GalleryEntry("with\ttab", "https://a.example/2.jpg?x=1&y=2")

    @Test fun favoritesRoundTripAndKeepSpecialCharacters() {
        val store = GalleryStore(MemoryStore())
        assertTrue(store.favorites().isEmpty())

        assertTrue(store.toggleFavorite(entry))
        assertTrue(store.toggleFavorite(other))
        assertEquals(listOf(other, entry), store.favorites())
        assertTrue(store.isFavorite(entry.url))
        assertFalse(store.isFavorite("https://a.example/other.jpg"))
        assertEquals("海边.jpg", store.favorites().last().title)
    }

    @Test fun toggleRemovesExistingFavorite() {
        val backing = MemoryStore()
        val store = GalleryStore(backing)
        store.toggleFavorite(entry)
        assertFalse(store.toggleFavorite(entry))
        assertTrue(store.favorites().isEmpty())
        assertFalse(store.isFavorite(entry.url))
    }

    @Test fun recentsDeduplicateNewestFirstAndClear() {
        val store = GalleryStore(MemoryStore())
        store.recordRecent(entry)
        store.recordRecent(other)
        store.recordRecent(entry)
        assertEquals(listOf(entry, other), store.recents())

        store.clearRecents()
        assertTrue(store.recents().isEmpty())
    }

    @Test fun recentsAreCappedAtSixty() {
        val store = GalleryStore(MemoryStore())
        repeat(70) { index ->
            store.recordRecent(GalleryEntry("p$index", "https://a.example/$index.jpg"))
        }
        val recents = store.recents()
        assertEquals(60, recents.size)
        assertEquals("https://a.example/69.jpg", recents.first().url)
        assertEquals("https://a.example/10.jpg", recents.last().url)
    }

    @Test fun corruptedRecordsAreSkipped() {
        val backing = MemoryStore()
        backing.putString("favorites", "no-tab-line\n\n" + "a%09b\tc%09d")
        val store = GalleryStore(backing)
        assertEquals(listOf(GalleryEntry("a\tb", "c\td")), store.favorites())
    }

    @Test fun defaultSourceAndWebPagePersist() {
        val backing = MemoryStore()
        val store = GalleryStore(backing)
        assertEquals(GallerySource.LOCAL, store.defaultSource)

        store.defaultSource = GallerySource.WEB
        store.webPage = "https://a.example/"
        assertEquals(GallerySource.WEB, store.defaultSource)
        assertEquals("https://a.example/", store.webPage)

        store.webPage = "   "
        assertNull(backing.getString("webPage"))
        assertEquals("", store.webPage)
    }
}
