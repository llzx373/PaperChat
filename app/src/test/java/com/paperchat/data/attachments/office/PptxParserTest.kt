package com.paperchat.data.attachments.office

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.fail
import org.junit.Test

/** FR-R10-04 验收：页序、段落、空页占位、100 页截断。 */
class PptxParserTest {

    @Test
    fun slidesFollowNumericFileOrder() {
        val file = OfficeFixtures.zip(
            "order.pptx",
            linkedMapOf(
                "ppt/slides/slide10.xml" to OfficeFixtures.slide(
                    OfficeFixtures.paragraph(OfficeFixtures.run("第十页")),
                ),
                "ppt/slides/slide2.xml" to OfficeFixtures.slide(
                    OfficeFixtures.paragraph(OfficeFixtures.run("第二页")),
                ),
                "ppt/slides/slide1.xml" to OfficeFixtures.slide(
                    OfficeFixtures.paragraph(OfficeFixtures.run("第一页")),
                ),
            ),
        )

        val document = PptxParser.parse(file)

        assertThat(document.text).contains("### 第 1 页\n\n第一页")
        assertThat(document.text).contains("### 第 2 页\n\n第二页")
        assertThat(document.text).contains("### 第 3 页\n\n第十页")
        // 页序错位会让「第 N 页」与内容对不上。
        assertThat(document.text.indexOf("第一页")).isLessThan(document.text.indexOf("第二页"))
        assertThat(document.text.indexOf("第二页")).isLessThan(document.text.indexOf("第十页"))
    }

    @Test
    fun paragraphsJoinWithNewlineAndBlankParagraphsAreSkipped() {
        val file = OfficeFixtures.zip(
            "paragraphs.pptx",
            mapOf(
                "ppt/slides/slide1.xml" to OfficeFixtures.slide(
                    OfficeFixtures.paragraph(OfficeFixtures.run("标题")),
                    "<a:p/>",
                    OfficeFixtures.paragraph(
                        OfficeFixtures.run("要点"),
                        OfficeFixtures.run("一"),
                    ),
                    OfficeFixtures.paragraph("<a:r><a:t>   </a:t></a:r>"),
                ),
            ),
        )

        val document = PptxParser.parse(file)

        assertThat(document.text).contains("### 第 1 页\n\n标题\n要点一")
        assertThat(document.text).doesNotContain("   ")
    }

    @Test
    fun blankSlideKeepsPlaceholderLine() {
        val file = OfficeFixtures.zip(
            "blank.pptx",
            mapOf(
                "ppt/slides/slide1.xml" to OfficeFixtures.slide(
                    OfficeFixtures.paragraph(OfficeFixtures.run("有字")),
                ),
                "ppt/slides/slide2.xml" to OfficeFixtures.slide(),
                "ppt/slides/slide3.xml" to OfficeFixtures.slide(
                    OfficeFixtures.paragraph(OfficeFixtures.run("第三页")),
                ),
            ),
        )

        val document = PptxParser.parse(file)

        assertThat(document.text).contains("### 第 2 页\n\n${OfficeMessages.EMPTY_SLIDE}")
        assertThat(document.text.indexOf("有字")).isLessThan(document.text.indexOf("第三页"))
    }

    @Test
    fun moreThanOneHundredSlidesTruncates() {
        val slides = linkedMapOf<String, String>()
        for (index in 1..105) {
            slides["ppt/slides/slide$index.xml"] = OfficeFixtures.slide(
                OfficeFixtures.paragraph(OfficeFixtures.run("第 $index 页内容")),
            )
        }
        val file = OfficeFixtures.zip("long.pptx", slides)

        val document = PptxParser.parse(file)

        assertThat(document.truncated).isTrue()
        assertThat(document.text).contains("[演示文稿较大，仅保留前 100 页]")
        assertThat(document.text.lines().count { it.startsWith("### 第 ") }).isEqualTo(100)
        assertThat(document.text).contains("### 第 100 页")
        assertThat(document.text).doesNotContain("### 第 101 页")
    }

    @Test
    fun packageWithoutSlidesFailsAsUnreadable() {
        val file = OfficeFixtures.zip(
            "no-slides.pptx",
            mapOf("docProps/core.xml" to "<coreProperties/>"),
        )

        try {
            PptxParser.parse(file)
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.UNREADABLE)
        }
    }

    @Test
    fun deckWithoutAnyTextFailsAsEmpty() {
        val file = OfficeFixtures.zip(
            "silent.pptx",
            mapOf(
                "ppt/slides/slide1.xml" to OfficeFixtures.slide(),
                "ppt/slides/slide2.xml" to OfficeFixtures.slide("<a:p/>"),
            ),
        )

        try {
            PptxParser.parse(file)
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.EMPTY)
        }
    }

    @Test
    fun corruptArchiveIsReportedAsUnreadable() {
        val file = OfficeFixtures.raw("corrupt.pptx", byteArrayOf(1, 2, 3, 4, 5))

        try {
            PptxParser.parse(file)
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.UNREADABLE)
        }
    }
}
