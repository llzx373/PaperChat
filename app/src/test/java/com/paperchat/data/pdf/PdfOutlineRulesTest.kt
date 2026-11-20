package com.paperchat.data.pdf

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** R-15C：PDF 目录的标题归一、未解析页码处理、深度与数量上限。 */
class PdfOutlineRulesTest {

    @Test
    fun flattensNestedOutlineWithDepth() {
        val roots = listOf(
            RawOutlineItem(
                title = "1 Introduction",
                pageIndex = 0,
                children = listOf(
                    RawOutlineItem("1.1 Background", 1),
                    RawOutlineItem("1.2 Motivation", 2),
                ),
            ),
            RawOutlineItem("2 Method", 3),
        )

        assertThat(PdfOutlineRules.flatten(roots)).containsExactly(
            PdfOutlineEntry("1 Introduction", 0, 0),
            PdfOutlineEntry("1.1 Background", 1, 1),
            PdfOutlineEntry("1.2 Motivation", 2, 1),
            PdfOutlineEntry("2 Method", 3, 0),
        ).inOrder()
    }

    @Test
    fun unresolvedParentIsSkippedAndChildrenKeepItsDepth() {
        val roots = listOf(
            RawOutlineItem(
                title = "Named destination",
                pageIndex = null,
                children = listOf(
                    RawOutlineItem("Resolved child", 4),
                ),
            ),
        )

        assertThat(PdfOutlineRules.flatten(roots)).containsExactly(
            PdfOutlineEntry("Resolved child", 4, 0),
        )
    }

    @Test
    fun skipsNegativePages() {
        val roots = listOf(
            RawOutlineItem("broken", -1),
            RawOutlineItem("ok", 2),
        )

        assertThat(PdfOutlineRules.flatten(roots)).containsExactly(
            PdfOutlineEntry("ok", 2, 0),
        )
    }

    @Test
    fun capsDepthAtThreeLevels() {
        val roots = listOf(
            RawOutlineItem(
                "d0", 0,
                listOf(
                    RawOutlineItem(
                        "d1", 1,
                        listOf(
                            RawOutlineItem(
                                "d2", 2,
                                listOf(
                                    RawOutlineItem(
                                        "d3", 3,
                                        listOf(RawOutlineItem("d4", 4)),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        assertThat(PdfOutlineRules.flatten(roots).map { it.title })
            .containsExactly("d0", "d1", "d2", "d3")
            .inOrder()
        assertThat(PdfOutlineRules.flatten(roots).map { it.depth })
            .containsExactly(0, 1, 2, 3)
            .inOrder()
    }

    @Test
    fun capsItemCount() {
        val roots = (0 until PdfOutlineRules.MAX_ITEMS + 20).map { index ->
            RawOutlineItem("chapter $index", index)
        }

        assertThat(PdfOutlineRules.flatten(roots)).hasSize(PdfOutlineRules.MAX_ITEMS)
    }

    @Test
    fun normalizesTitleAndFallsBackToPlaceholder() {
        assertThat(PdfOutlineRules.normalizeTitle("  A   long\nchapter  "))
            .isEqualTo("A long chapter")
        assertThat(PdfOutlineRules.normalizeTitle("   "))
            .isEqualTo(PdfOutlineRules.FALLBACK_TITLE)
        assertThat(PdfOutlineRules.normalizeTitle("x".repeat(200)).length)
            .isEqualTo(PdfOutlineRules.MAX_TITLE_CHARS)
    }
}
