package com.paperchat.ui.markdown

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownParserPerformanceTest {

    @Test
    fun collectFullAndIncrementalParsingTimings() {
        val document = benchmarkDocument()
        repeat(2) {
            runStreaming(document, incremental = false)
            runStreaming(document, incremental = true)
        }
        val fullTimings = mutableListOf<Long>()
        val incrementalTimings = mutableListOf<Long>()
        var fullBlocks: List<MdBlock> = emptyList()
        var incrementalBlocks: List<MdBlock> = emptyList()
        repeat(3) {
            val fullStart = System.nanoTime()
            fullBlocks = runStreaming(document, incremental = false)
            fullTimings += System.nanoTime() - fullStart

            val incrementalStart = System.nanoTime()
            incrementalBlocks = runStreaming(document, incremental = true)
            incrementalTimings += System.nanoTime() - incrementalStart
        }

        assertThat(incrementalBlocks).isEqualTo(fullBlocks)
        val fullMedianMs = fullTimings.sorted()[1] / 1_000_000.0
        val incrementalMedianMs = incrementalTimings.sorted()[1] / 1_000_000.0
        System.out.println(
            "MARKDOWN_PARSER_BENCHMARK fullMedianMs=$fullMedianMs " +
                "incrementalMedianMs=$incrementalMedianMs " +
                "speedup=${fullMedianMs / incrementalMedianMs}",
        )
    }

    @Test
    fun parsesLongSingleLineParagraphWithoutQuadraticScan() {
        val paragraph = buildString {
            repeat(20_000) { append('字') }
            append(" 公式 ")
            append("${'$'}x^2${'$'}")
        }

        val blocks = MarkdownParser.parse(paragraph)

        assertThat(blocks).isNotEmpty()
        assertThat(blocks.first()).isInstanceOf(MdBlock.Paragraph::class.java)
    }

    private fun runStreaming(document: String, incremental: Boolean): List<MdBlock> {
        var parsed: ParsedMarkdown? = null
        var end = 0
        while (end < document.length) {
            end = (end + 320).coerceAtMost(document.length)
            parsed = MarkdownParser.parseStreaming(
                previous = parsed.takeIf { incremental },
                markdown = document.substring(0, end),
            )
        }
        return parsed?.blocks.orEmpty()
    }

    private fun benchmarkDocument(): String = buildString {
        repeat(40) { index ->
            append("## Section $index\n\n")
            append("Paragraph with **bold**, *italic*, `inline code`, ")
            append("a [link](https://example.com) and citation [1]. ")
            append("Formula ${'$'}x_{$index} = \\frac{$index}{2}${'$'}.\n\n")
            append("- first item\n- [x] done item\n- [ ] open item\n\n")
            append("| Name | Value | Notes |\n")
            append("| :-- | :-: | --: |\n")
            append("| Alpha | 12 | short |\n")
            append("| Beta | 3456 | longer note |\n\n")
            append("```kotlin\n")
            append("fun demo$index(value: Int): Int {\n")
            append("    val doubled = value * 2 // inline note\n")
            append("    return doubled + 1\n")
            append("}\n")
            append("```\n\n")
        }
    }
}
