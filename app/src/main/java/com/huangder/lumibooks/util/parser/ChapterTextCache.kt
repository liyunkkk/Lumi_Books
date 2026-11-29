package com.huangder.lumibooks.util.parser

/** Bounded raw-text LRU. A very large chapter is readable but is not retained in memory. */
internal class ChapterTextCache(
    private val maxEntries: Int = 12,
    private val maxCharacters: Int = 1_000_000
) {
    init {
        require(maxEntries > 0 && maxCharacters > 0)
    }

    private val entries = LinkedHashMap<Int, String>(16, 0.75f, true)
    private var characters = 0

    @Synchronized
    operator fun get(index: Int): String? = entries[index]

    @Synchronized
    fun put(index: Int, text: String) {
        entries.remove(index)?.let { characters -= it.length }
        if (text.isBlank() || text.length > maxCharacters) return
        entries[index] = text
        characters += text.length
        val iterator = entries.entries.iterator()
        while (entries.size > maxEntries || characters > maxCharacters) {
            characters -= iterator.next().value.length
            iterator.remove()
        }
    }

    @Synchronized
    fun clear() {
        entries.clear()
        characters = 0
    }
}
