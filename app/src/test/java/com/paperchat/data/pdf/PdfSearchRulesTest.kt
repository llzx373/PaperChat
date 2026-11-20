package com.paperchat.data.pdf

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** R-15C：PDF 文本层查找的归一化、命中计数、片段与上限。 */
class PdfSearchRulesTest {

    @Test
    fun normalizeQueryTrimsCollapsesAndBounds() {
        assertThat(PdfSearchRules.normalizeQuery("  machine   learning  "))
            .isEqualTo("machine learning")
        assertThat(PdfSearchRules.normalizeQuery("  \n\t ")).isNull()
        assertThat(PdfSearchRules.normalizeQuery("x".repeat(200))?.length)
            .isEqualTo(PdfSearchRules.MAX_QUERY_CHARS)
    }

    @Test
    fun normalizeTextFoldsNewlinesAndWhitespace() {
        assertThat(PdfSearchRules.normalizeText(" machine\nlearning\tmodels \r\n"))
            .isEqualTo("machine learning models")
        assertThat(PdfSearchRules.normalizeText("a\r\nb\rc")).isEqualTo("a b c")
        assertThat(PdfSearchRules.normalizeText("a\u00A0b\u3000c")).isEqualTo("a b c")
        assertThat(PdfSearchRules.normalizeText("   ")).isEmpty()
    }

    @Test
    fun findPageIsCaseInsensitiveAndCountsHits() {
        val text = PdfSearchRules.normalizeText("Ablation study. ABLATION again. no match.")
        val (count, hit) = PdfSearchRules.findPage(text, "ablation")

        assertThat(count).isEqualTo(2)
        assertThat(hit).isNotNull()
        assertThat(text.substring(hit!!.offset, hit.offset + hit.length))
            .isEqualTo("Ablation")
    }

    @Test
    fun findPageDoesNotLoopOnRepeatedText() {
        val (count, hit) = PdfSearchRules.findPage("aaaaaaaaaa", "aa")

        assertThat(count).isEqualTo(5)
        assertThat(hit?.offset).isEqualTo(0)
        assertThat(hit?.length).isEqualTo(2)
    }

    @Test
    fun findPageCapsHitCount() {
        val (count, _) = PdfSearchRules.findPage("a".repeat(2_500), "a")

        assertThat(count).isEqualTo(PdfSearchRules.MAX_HITS_PER_PAGE)
    }

    @Test
    fun snippetAddsEllipsisOnBothSides() {
        val text = PdfSearchRules.normalizeText("prefix ".repeat(20) + "needle " + "suffix ".repeat(20))
        val (_, hit) = PdfSearchRules.findPage(text, "needle")
        val snippet = PdfSearchRules.snippet(text, hit!!)

        assertThat(snippet).startsWith("…")
        assertThat(snippet).endsWith("…")
        assertThat(snippet).contains("needle")
    }

    @Test
    fun snippetAtEdgesHasNoLeadingOrTrailingEllipsis() {
        val text = "needle at start"
        val (_, hit) = PdfSearchRules.findPage(text, "needle")

        assertThat(PdfSearchRules.snippet(text, hit!!)).isEqualTo("needle at start")
    }

    @Test
    fun resultForReturnsNullWhenNoMatch() {
        assertThat(PdfSearchRules.resultFor(0, "some text", "missing")).isNull()
        assertThat(PdfSearchRules.resultFor(3, "some text", "text"))
            .isEqualTo(
                PdfSearchResult(
                    pageIndex = 3,
                    hitCount = 1,
                    snippet = "some text",
                ),
            )
    }
}

/** R-15C：稀疏页索引的页数 / 字符上限与空页语义。 */
class PdfSearchIndexTest {

    @Test
    fun distinguishesUnindexedFromEmptyPage() {
        val index = PdfSearchIndex()

        assertThat(index.get(0)).isNull()
        assertThat(index.put(0, "")).isTrue()
        assertThat(index.get(0)).isEmpty()
        assertThat(index.indexedPages).isEqualTo(1)
        assertThat(index.charCount).isEqualTo(0)
    }

    @Test
    fun capsPageCount() {
        val index = PdfSearchIndex(maxPages = 2)

        assertThat(index.put(0, "a")).isTrue()
        assertThat(index.put(1, "b")).isTrue()
        assertThat(index.put(2, "c")).isFalse()
        assertThat(index.isFull).isTrue()
        assertThat(index.indexedPages).isEqualTo(2)
    }

    @Test
    fun clipsPageAtRemainingCharCapacity() {
        val index = PdfSearchIndex(maxChars = 4)

        assertThat(index.put(0, "abcdef")).isTrue()
        assertThat(index.get(0)).isEqualTo("abcd")
        assertThat(index.charCount).isEqualTo(4)
        assertThat(index.isFull).isTrue()
        assertThat(index.put(1, "x")).isFalse()
    }

    @Test
    fun emptyPageCanStillBeIndexedWhenCharsAreFull() {
        val index = PdfSearchIndex(maxChars = 2)
        index.put(0, "ab")

        assertThat(index.put(1, "")).isTrue()
        assertThat(index.get(1)).isEmpty()
        assertThat(index.indexedPages).isEqualTo(2)
    }

    @Test
    fun clearReleasesAllEntries() {
        val index = PdfSearchIndex()
        index.put(0, "a")
        index.put(1, "b")

        index.clear()

        assertThat(index.indexedPages).isEqualTo(0)
        assertThat(index.charCount).isEqualTo(0)
        assertThat(index.get(0)).isNull()
        assertThat(index.isFull).isFalse()
    }
}
