package com.huangder.lumibooks.util.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterTextCacheTest {
    @Test fun evictsLeastRecentlyUsedChapter() {
        val cache = ChapterTextCache(maxEntries = 2, maxCharacters = 100)
        cache.put(0, "first")
        cache.put(1, "second")
        assertEquals("first", cache[0])
        cache.put(2, "third")
        assertNull(cache[1])
        assertEquals("first", cache[0])
        assertEquals("third", cache[2])
    }

    @Test fun boundsTotalCharactersAndAccountsForReplacement() {
        val cache = ChapterTextCache(maxEntries = 10, maxCharacters = 6)
        cache.put(0, "aaaa")
        cache.put(0, "bb")
        cache.put(1, "cccc")
        assertEquals("bb", cache[0])
        assertEquals("cccc", cache[1])
        cache.put(2, "dd")
        assertNull(cache[0])
        assertEquals("cccc", cache[1])
    }

    @Test fun skipsBlankAndOversizedChaptersAndCanClear() {
        val cache = ChapterTextCache(maxCharacters = 4)
        cache.put(0, "okay")
        cache.put(1, "oversized")
        cache.put(2, "  ")
        assertNull(cache[1])
        assertNull(cache[2])
        assertEquals("okay", cache[0])
        cache.clear()
        assertNull(cache[0])
    }
}
