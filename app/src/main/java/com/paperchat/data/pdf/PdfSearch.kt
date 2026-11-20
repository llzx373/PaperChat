package com.paperchat.data.pdf

/** R-15C：PDF 查找范围。 */
enum class PdfSearchScope { DOCUMENT, CURRENT_PAGE }

/** 归一化文本中的一次命中。 */
data class PdfTextHit(val offset: Int, val length: Int)

/** 一页的查找结果；每页只保留前 1 条片段与命中总数。 */
data class PdfSearchResult(
    val pageIndex: Int,
    val hitCount: Int,
    val snippet: String,
)

object PdfSearchRules {
    const val MAX_QUERY_CHARS = 128
    const val MAX_RESULT_PAGES = 200
    const val MAX_HITS_PER_PAGE = 999
    const val SNIPPET_RADIUS = 40
    const val MAX_INDEX_CHARS = 8_000_000
    const val MAX_INDEX_PAGES = 5_000
    const val TIME_BUDGET_MS = 60_000L

    private val WHITESPACE = Regex("[\\s\\u00A0\\u3000]+")

    /** trim、折叠空白、最多 128 字；空查询返回 null。 */
    fun normalizeQuery(raw: String): String? {
        val normalized = WHITESPACE.replace(raw.trim(), " ")
        if (normalized.isBlank()) return null
        var end = minOf(normalized.length, MAX_QUERY_CHARS)
        if (end > 0 && normalized[end - 1].isHighSurrogate()) end--
        return normalized.substring(0, end).ifBlank { null }
    }

    /** PDF 文本层的换行与连续空白折叠，解决换行把词组拆开的问题。 */
    fun normalizeText(text: String): String =
        WHITESPACE.replace(
            text.replace("\r\n", "\n").replace('\r', '\n'),
            " ",
        ).trim()

    /**
     * 在已经 [normalizeText] 的文本里查找。
     *
     * 返回命中总数（最多 [MAX_HITS_PER_PAGE]）与第一条命中；忽略大小写。
     */
    fun findPage(text: String, query: String): Pair<Int, PdfTextHit?> {
        if (query.isEmpty()) return 0 to null
        var start = 0
        var count = 0
        var first: PdfTextHit? = null
        while (count < MAX_HITS_PER_PAGE) {
            val found = text.indexOf(query, start, ignoreCase = true)
            if (found < 0) break
            if (first == null) first = PdfTextHit(found, query.length)
            count++
            start = found + query.length.coerceAtLeast(1)
        }
        return count to first
    }

    /** 命中位置前后各 40 字，截断处加省略号。 */
    fun snippet(text: String, hit: PdfTextHit): String {
        val start = (hit.offset - SNIPPET_RADIUS).coerceAtLeast(0)
        val end = (hit.offset + hit.length + SNIPPET_RADIUS).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + text.substring(start, end).trim() + suffix
    }

    fun resultFor(pageIndex: Int, text: String, query: String): PdfSearchResult? {
        val (count, hit) = findPage(text, query)
        if (count == 0 || hit == null) return null
        return PdfSearchResult(
            pageIndex = pageIndex,
            hitCount = count,
            snippet = snippet(text, hit),
        )
    }
}

/**
 * R-15C：当前 PDF 阅读会话的页文本索引。
 *
 * 允许稀疏写入；`get(pageIndex) == ""` 表示该页已索引但没有文字，`null` 表示尚未索引。
 * 超过页数或字符上限后不再接受新页；单页超出剩余容量时截断该页，不丢弃整页。
 */
class PdfSearchIndex(
    private val maxChars: Int = PdfSearchRules.MAX_INDEX_CHARS,
    private val maxPages: Int = PdfSearchRules.MAX_INDEX_PAGES,
) {
    private val pages = mutableMapOf<Int, String>()
    private var chars = 0

    val indexedPages: Int get() = pages.size
    val charCount: Int get() = chars
    val isFull: Boolean get() = pages.size >= maxPages || chars >= maxChars

    fun get(pageIndex: Int): String? = pages[pageIndex]

    /** 返回 false 表示达到页数上限，或非空文本已无剩余容量。 */
    fun put(pageIndex: Int, text: String): Boolean {
        if (pages.containsKey(pageIndex)) return true
        if (pages.size >= maxPages) return false
        if (text.isEmpty()) {
            pages[pageIndex] = ""
            return true
        }
        val remaining = maxChars - chars
        if (remaining <= 0) return false
        val stored = if (text.length > remaining) text.take(remaining) else text
        pages[pageIndex] = stored
        chars += stored.length
        return true
    }

    fun clear() {
        pages.clear()
        chars = 0
    }
}
