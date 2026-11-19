package com.paperchat.data.pdf

/**
 * R-13：本页文字的内存缓存，最多 50 页或 1MB 字符，先到先淘汰。
 *
 * 纯 Kotlin 的 LRU（`LinkedHashMap(accessOrder = true)`），翻回已读页不重复提取；
 * 不写数据库、不落盘。
 */
class PdfPageTextCache(
    private val maxPages: Int = PdfReaderRules.TEXT_CACHE_MAX_PAGES,
    private val maxChars: Int = PdfReaderRules.TEXT_CACHE_MAX_CHARS,
) {
    private val entries = object : LinkedHashMap<Int, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, String>?): Boolean = false
    }

    private var cachedChars = 0

    val size: Int get() = entries.size

    val charCount: Int get() = cachedChars

    fun get(pageIndex: Int): String? = entries[pageIndex]

    fun put(pageIndex: Int, text: String) {
        if (maxPages <= 0 || maxChars <= 0) return
        entries.remove(pageIndex)?.let { cachedChars -= it.length }
        val clipped = if (text.length > maxChars) text.take(maxChars) else text
        entries[pageIndex] = clipped
        cachedChars += clipped.length
        trim()
    }

    fun clear() {
        entries.clear()
        cachedChars = 0
    }

    private fun trim() {
        while (entries.size > maxPages || cachedChars > maxChars) {
            val eldest = entries.entries.iterator()
            if (!eldest.hasNext()) return
            val entry = eldest.next()
            cachedChars -= entry.value.length
            eldest.remove()
        }
    }
}
