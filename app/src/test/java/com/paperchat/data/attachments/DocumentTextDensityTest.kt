package com.paperchat.data.attachments

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DocumentTextDensityTest {

    @Test
    fun pageWithEnoughCharactersHasTextLayer() {
        assertThat(DocumentTextDensity.hasTextLayer(1, "字".repeat(30))).isTrue()
        assertThat(DocumentTextDensity.hasTextLayer(1, "字".repeat(29))).isFalse()
    }

    @Test
    fun scannedPdfIsRejectedByTextDensity() {
        // 5 页、每页不足 30 字：判定为扫描版（无文本层）。
        assertThat(DocumentTextDensity.hasTextLayer(5, "字".repeat(149))).isFalse()
        assertThat(DocumentTextDensity.hasTextLayer(5, "字".repeat(150))).isTrue()
        // 空白页（只有换行 / 空格）同样视为没有文本层。
        assertThat(DocumentTextDensity.hasTextLayer(3, "  \n\n   \n")).isFalse()
        assertThat(DocumentTextDensity.hasTextLayer(0, "字".repeat(1000))).isFalse()
    }

    @Test
    fun onlyFirstTenPagesCountTowardsDensity() {
        assertThat(DocumentTextDensity.readablePages(3)).isEqualTo(3)
        assertThat(DocumentTextDensity.readablePages(20)).isEqualTo(10)
        // 20 页的 PDF 只读前 10 页，10 × 30 字即达到阈值。
        assertThat(DocumentTextDensity.hasTextLayer(20, "字".repeat(300))).isTrue()
        assertThat(DocumentTextDensity.hasTextLayer(20, "字".repeat(299))).isFalse()
    }

    @Test
    fun limitTextNormalizesNewlinesAndTruncates() {
        val (short, shortTruncated) = DocumentTextDensity.limitText("a\r\nb\rc")
        assertThat(short).isEqualTo("a\nb\nc")
        assertThat(shortTruncated).isFalse()

        val (long, longTruncated) = DocumentTextDensity.limitText("字".repeat(41_000))
        assertThat(long).hasLength(DocumentTextDensity.MAX_TEXT_CHARS)
        assertThat(longTruncated).isTrue()

        val (exact, exactTruncated) =
            DocumentTextDensity.limitText("字".repeat(DocumentTextDensity.MAX_TEXT_CHARS))
        assertThat(exact).hasLength(DocumentTextDensity.MAX_TEXT_CHARS)
        assertThat(exactTruncated).isFalse()
    }

    @Test
    fun thresholdsMatchAttachmentPipeline() {
        assertThat(DocumentTextDensity.MAX_PDF_PAGES)
            .isEqualTo(AttachmentProcessor.MAX_PDF_PAGES)
        assertThat(DocumentTextDensity.MAX_TEXT_CHARS)
            .isEqualTo(AttachmentProcessor.MAX_TEXT_CHARS)
        assertThat(DocumentTextDensity.PDF_TEXT_CHARS_PER_PAGE)
            .isEqualTo(AttachmentProcessor.PDF_TEXT_CHARS_PER_PAGE)
    }
}
