package com.paperchat.data.attachments

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** FR-R10-01：扩展名 → MIME 与 mimeType 兜底。 */
class AttachmentMimeTypesTest {

    @Test
    fun officeExtensionsMapToSharedMimeConstants() {
        assertThat(AttachmentMimeTypes.fromFileName("预算.csv")).isEqualTo(AttachmentMimeTypes.CSV)
        assertThat(AttachmentMimeTypes.fromFileName("预算.XLSX")).isEqualTo(AttachmentMimeTypes.XLSX)
        assertThat(AttachmentMimeTypes.fromFileName("汇报.pptx")).isEqualTo(AttachmentMimeTypes.PPTX)
    }

    @Test
    fun existingDocumentExtensionsStillMap() {
        assertThat(AttachmentMimeTypes.fromFileName("论文.pdf")).isEqualTo(AttachmentMimeTypes.PDF)
        assertThat(AttachmentMimeTypes.fromFileName("报告.docx")).isEqualTo(AttachmentMimeTypes.DOCX)
        assertThat(AttachmentMimeTypes.fromFileName("笔记.md")).isEqualTo("text/markdown")
        assertThat(AttachmentMimeTypes.fromFileName("说明.txt")).isEqualTo("text/plain")
        assertThat(AttachmentMimeTypes.fromFileName("未知.bin")).isNull()
    }

    @Test
    fun canonicalMimePrefersProviderValueAndFallsBackToExtension() {
        assertThat(AttachmentMimeTypes.canonicalMime("csv", "text/csv")).isEqualTo("text/csv")
        assertThat(AttachmentMimeTypes.canonicalMime("csv", "text/plain")).isEqualTo("text/plain")
        assertThat(AttachmentMimeTypes.canonicalMime("xlsx", "application/octet-stream"))
            .isEqualTo(AttachmentMimeTypes.XLSX)
        assertThat(AttachmentMimeTypes.canonicalMime("pptx", null)).isEqualTo(AttachmentMimeTypes.PPTX)
    }
}
