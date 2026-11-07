package com.paperchat.network.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CitationParserTest {

    @Test
    fun extractsUniqueSortedIndexes() {
        val markdown = "核心结论[2]，补充说明[1]，再次引用[2]。"

        assertEquals(listOf(1, 2), CitationParser.indexes(markdown))
    }

    @Test
    fun ignoresMarkdownLinksAndCode() {
        val markdown = """
            参考 [1](https://example.com) 与 `[2]`，代码块里的内容不算：
            ```kotlin
            val citation = "[3]"
            ```
            但正文里的 [4] 有效。
        """.trimIndent()

        assertEquals(listOf(4), CitationParser.indexes(markdown))
    }

    @Test
    fun searchContextDeduplicatesAndNumbersGlobally() {
        val context = SearchContext()
        val first = context.register(
            listOf(
                result("https://a.example.com/post#section", "A"),
                result("https://b.example.com/post", "B"),
            ),
        )
        val second = context.register(
            listOf(
                result("https://a.example.com/post", "A duplicate"),
                result("https://c.example.com/post", "C"),
            ),
        )

        assertEquals(listOf(1, 2), first.map { it.index })
        assertEquals(listOf(3), second.map { it.index })
        assertEquals(3, context.results().size)
        assertEquals("B", context.cited("结论[2]")[0].result.title)
        assertTrue(CitationParser.indexes("越界[9]").contains(9))
    }

    @Test
    fun ignoresOutOfRangeAndMalformedMarkers() {
        val markdown = "[0] [1000] [12abc] [ 2 ] [] [999]"

        assertEquals(listOf(999), CitationParser.indexes(markdown))
    }

    private fun result(url: String, title: String) = SearchResult(
        title = title,
        url = url,
        snippet = "snippet",
        provider = SearchKind.DEEPSEEK,
    )
}
