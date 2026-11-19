package com.paperchat.data.pdf

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R-13：PDF 阅读页的纯逻辑单测。
 *
 * 覆盖 sourceKey、页码边界、跳页校验、文字截断、文件名拼接、页码偏好读写与
 * 「问这一页」草稿拼接；这些规则决定阅读页能否定位、能否写入输入框，全部不依赖 Android。
 */
class PdfReaderRulesTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun sourceKeySeparatesAttachmentAndLibrary() {
        assertThat(PdfReaderSource.Attachment("a-1").sourceKey).isEqualTo("attachment:a-1")
        assertThat(PdfReaderSource.Library("doc-9").sourceKey).isEqualTo("library:doc-9")
        assertThat(PdfReaderSource.Attachment("a-1").sourceKey)
            .isNotEqualTo(PdfReaderSource.Library("a-1").sourceKey)
    }

    @Test
    fun initialPageFallsBackToFirstWhenStoredIsInvalid() {
        assertThat(PdfReaderRules.initialPageNumber(null, 10)).isEqualTo(1)
        assertThat(PdfReaderRules.initialPageNumber(0, 10)).isEqualTo(1)
        assertThat(PdfReaderRules.initialPageNumber(-3, 10)).isEqualTo(1)
        assertThat(PdfReaderRules.initialPageNumber(11, 10)).isEqualTo(1)
        assertThat(PdfReaderRules.initialPageNumber(7, 10)).isEqualTo(7)
        assertThat(PdfReaderRules.initialPageNumber(1, 1)).isEqualTo(1)
        assertThat(PdfReaderRules.initialPageNumber(3, 0)).isEqualTo(1)
    }

    @Test
    fun pageIndexAndNeighboursStayInsideBounds() {
        assertThat(PdfReaderRules.pageIndexOf(1, 5)).isEqualTo(0)
        assertThat(PdfReaderRules.pageIndexOf(5, 5)).isEqualTo(4)
        assertThat(PdfReaderRules.pageIndexOf(99, 5)).isEqualTo(4)
        assertThat(PdfReaderRules.pageIndexOf(0, 5)).isEqualTo(0)

        assertThat(PdfReaderRules.previousPageIndex(0, 5)).isEqualTo(0)
        assertThat(PdfReaderRules.previousPageIndex(3, 5)).isEqualTo(2)
        assertThat(PdfReaderRules.nextPageIndex(4, 5)).isEqualTo(4)
        assertThat(PdfReaderRules.nextPageIndex(1, 5)).isEqualTo(2)
        assertThat(PdfReaderRules.nextPageIndex(0, 0)).isEqualTo(0)
    }

    @Test
    fun jumpInputAcceptsOnlyPagesInsideRange() {
        assertThat(PdfReaderRules.parseJump("3", 12)).isEqualTo(PdfJumpResult.Jump(3))
        assertThat(PdfReaderRules.parseJump(" 12 ", 12)).isEqualTo(PdfJumpResult.Jump(12))
        assertThat(PdfReaderRules.parseJump("13", 12))
            .isEqualTo(PdfJumpResult.Invalid("请输入 1–12"))
        assertThat(PdfReaderRules.parseJump("0", 12))
            .isEqualTo(PdfJumpResult.Invalid("请输入 1–12"))
        assertThat(PdfReaderRules.parseJump("", 12))
            .isEqualTo(PdfJumpResult.Invalid("请输入 1–12"))
        assertThat(PdfReaderRules.parseJump("2.5", 12))
            .isEqualTo(PdfJumpResult.Invalid("请输入 1–12"))
        assertThat(PdfReaderRules.parseJump("abc", 12))
            .isEqualTo(PdfJumpResult.Invalid("请输入 1–12"))
    }

    @Test
    fun jumpRangeIsCappedForOversizedDocuments() {
        // FR-R13-04：> 5,000 页仍允许打开，但跳页输入收敛到前 5,000 页。
        assertThat(PdfReaderRules.jumpablePageCount(12)).isEqualTo(12)
        assertThat(PdfReaderRules.jumpablePageCount(0)).isEqualTo(0)
        assertThat(PdfReaderRules.jumpablePageCount(PdfReaderRules.LARGE_DOCUMENT_PAGES + 200))
            .isEqualTo(PdfReaderRules.LARGE_DOCUMENT_PAGES)
        assertThat(PdfReaderRules.parseJump("6000", 8_000))
            .isEqualTo(PdfJumpResult.Invalid("请输入 1–5000"))
        assertThat(PdfReaderRules.parseJump("5000", 8_000))
            .isEqualTo(PdfJumpResult.Jump(5_000))
    }

    @Test
    fun pageFileNameJoinsNameAndPageNumber() {
        assertThat(PdfReaderRules.pageFileName("report.pdf", 3)).isEqualTo("report.pdf · 第 3 页")
        assertThat(PdfReaderRules.pageFileName("  paper.pdf  ", 1)).isEqualTo("paper.pdf · 第 1 页")
        assertThat(PdfReaderRules.pageFileName("", 2)).isEqualTo("PDF · 第 2 页")
    }

    @Test
    fun textLimitsTrimAndReportTruncation() {
        val long = "字".repeat(4_500)
        val ask = PdfReaderRules.limitText(long, PdfReaderRules.ASK_MAX_CHARS)
        assertThat(ask.text.length).isEqualTo(4_000)
        assertThat(ask.truncated).isTrue()

        val short = PdfReaderRules.limitText(" 短文本  ", PdfReaderRules.ASK_MAX_CHARS)
        assertThat(short.text).isEqualTo("短文本")
        assertThat(short.truncated).isFalse()

        val sheet = PdfReaderRules.limitText("段".repeat(20_500), PdfReaderRules.SHEET_MAX_CHARS)
        assertThat(sheet.text.length).isEqualTo(20_000)
        assertThat(sheet.truncated).isTrue()
    }

    @Test
    fun pageQuoteKeepsParagraphsAndPrefixesEveryLine() {
        val quote = PdfReaderRules.buildPageQuote(
            fileName = "论文.pdf",
            pageNumber = 4,
            text = "第一段\n\n第二段",
        )
        assertThat(quote.text).isEqualTo("> 《论文.pdf》第 4 页：\n> 第一段\n> \n> 第二段")
        assertThat(quote.truncated).isFalse()
    }

    @Test
    fun askPromptAppendsFixedInstructionWithoutSending() {
        val prompt = PdfReaderRules.buildPageAskPrompt(
            fileName = "paper.pdf",
            pageNumber = 2,
            text = "公式推导",
        )
        assertThat(prompt.text).isEqualTo(
            "> 《paper.pdf》第 2 页：\n> 公式推导\n\n请基于以上内容回答：",
        )
        assertThat(prompt.truncated).isFalse()
    }

    @Test
    fun askPromptTruncatesToAskLimitAndKeepsInstruction() {
        val prompt = PdfReaderRules.buildPageAskPrompt(
            fileName = "paper.pdf",
            pageNumber = 2,
            text = "a".repeat(5_000),
        )
        assertThat(prompt.truncated).isTrue()
        assertThat(prompt.text).endsWith("\n\n请基于以上内容回答：")
        assertThat(prompt.text.length).isLessThan(4_100)
    }

    @Test
    fun emptyPageTextProducesNothingToInsert() {
        assertThat(PdfReaderRules.buildPageQuote("paper.pdf", 1, "   ").text).isEmpty()
        assertThat(PdfReaderRules.buildPageAskPrompt("paper.pdf", 1, "").text).isEmpty()
    }

    @Test
    fun askDecisionPrefersTextThenVision() {
        assertThat(
            PdfReaderRules.decideAsk(hasConversation = false, hasTextLayer = true, supportsVision = true),
        ).isEqualTo(PdfAskAction.NO_CONVERSATION)
        assertThat(
            PdfReaderRules.decideAsk(hasConversation = true, hasTextLayer = true, supportsVision = false),
        ).isEqualTo(PdfAskAction.QUOTE_TEXT)
        assertThat(
            PdfReaderRules.decideAsk(hasConversation = true, hasTextLayer = false, supportsVision = true),
        ).isEqualTo(PdfAskAction.ATTACH_IMAGE)
        assertThat(
            PdfReaderRules.decideAsk(hasConversation = true, hasTextLayer = false, supportsVision = false),
        ).isEqualTo(PdfAskAction.NEED_VISION)
    }

    @Test
    fun imageLimitMatchesAttachmentPipeline() {
        assertThat(PdfReaderRules.imageLimit(0, 4, 10)).isEqualTo(PdfPageImageLimit.OK)
        assertThat(PdfReaderRules.imageLimit(3, 4, 10)).isEqualTo(PdfPageImageLimit.OK)
        assertThat(PdfReaderRules.imageLimit(4, 4, 10)).isEqualTo(PdfPageImageLimit.PER_MESSAGE)
        assertThat(PdfReaderRules.imageLimit(10, 4, 10)).isEqualTo(PdfPageImageLimit.TOTAL)
    }

    @Test
    fun pagePreferencesRoundTripAndRejectInvalid() {
        val store = InMemoryPageStore()
        val preferences = PdfPagePreferences(store)

        assertThat(preferences.resolvedPageNumber("attachment:a", 10)).isEqualTo(1)

        preferences.savePageNumber("attachment:a", 7)
        assertThat(store.readPage("attachment:a")).isEqualTo(7)
        assertThat(preferences.resolvedPageNumber("attachment:a", 10)).isEqualTo(7)
        // 文档被替换成更短的版本：记录仍在，但越界回第 1 页。
        assertThat(preferences.resolvedPageNumber("attachment:a", 5)).isEqualTo(1)

        preferences.savePageNumber("attachment:a", 0)
        assertThat(store.readPage("attachment:a")).isEqualTo(7)
        preferences.savePageNumber("", 3)
        assertThat(store.writes).isEqualTo(1)

        // 不同来源的键互不影响。
        assertThat(preferences.resolvedPageNumber("library:a", 10)).isEqualTo(1)
    }

    @Test
    fun pageTextCacheKeepsBothLimits() {
        val cache = PdfPageTextCache(maxPages = 3, maxChars = 10)
        cache.put(0, "0123456789")
        assertThat(cache.size).isEqualTo(1)
        assertThat(cache.charCount).isEqualTo(10)

        // 再加一页就超过 10 字符：最旧的 0 被淘汰。
        cache.put(1, "abcde")
        assertThat(cache.get(0)).isNull()
        assertThat(cache.get(1)).isEqualTo("abcde")
        assertThat(cache.charCount).isEqualTo(5)

        cache.put(2, "x")
        cache.put(3, "y")
        cache.put(4, "z")
        assertThat(cache.size).isEqualTo(3)
        assertThat(cache.charCount).isAtMost(10)
        assertThat(cache.get(4)).isEqualTo("z")
    }

    @Test
    fun readEntryOnlyForPdfWithReadableFile() {
        val pdf = temporaryFolder.newFile("paper.pdf")
        assertThat(PdfReaderRules.canReadPdf("application/pdf", pdf.absolutePath)).isTrue()
        assertThat(PdfReaderRules.canReadPdf("image/jpeg", pdf.absolutePath)).isFalse()
        assertThat(PdfReaderRules.canReadPdf("application/pdf", null)).isFalse()
        assertThat(
            PdfReaderRules.canReadPdf("application/pdf", "${pdf.absolutePath}.missing"),
        ).isFalse()
        assertThat(PdfReaderRules.canReadPdf("application/pdf", "  ")).isFalse()
    }

    @Test
    fun readerPageWidthIsScreenMinusInsetsAndCapped() {
        assertThat(PdfPageMetrics.contentWidthDp(412f)).isEqualTo(380f)
        assertThat(PdfPageMetrics.contentWidthDp(1_200f)).isEqualTo(1_000f)
        assertThat(PdfPageMetrics.clampZoom(9f)).isEqualTo(4f)
        assertThat(PdfPageMetrics.clampZoom(0.2f)).isEqualTo(1f)
        assertThat(PdfPageMetrics.doubleTapZoom(1f)).isEqualTo(2f)
        assertThat(PdfPageMetrics.doubleTapZoom(2f)).isEqualTo(1f)
    }

    private class InMemoryPageStore : PdfPagePreferenceStore {
        private val values = mutableMapOf<String, Int>()
        var writes: Int = 0
            private set

        override fun readPage(sourceKey: String): Int? = values[sourceKey]

        override fun writePage(sourceKey: String, pageNumber: Int) {
            values[sourceKey] = pageNumber
            writes++
        }
    }
}
