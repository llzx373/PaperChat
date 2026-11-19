package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * FR-R10-01：选择器过滤与解析分支必须同时更新。
 *
 * 这里的列表就是 `ChatScreen` 传给 `OpenMultipleDocuments` 的 MIME；
 * `AttachmentProcessor` 的分支由 `CsvParserTest` / `XlsxParserTest` / `PptxParserTest` 覆盖。
 */
class DocumentPickerMimeTypesTest {

    @Test
    fun officeMimeTypesAreSelectable() {
        val values = DocumentPickerMimeTypes.values.toList()

        assertThat(values).containsAtLeast(
            "text/csv",
            "text/comma-separated-values",
            "application/csv",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        )
    }

    @Test
    fun existingDocumentAndImageTypesArePreserved() {
        val values = DocumentPickerMimeTypes.values.toList()

        assertThat(values).containsAtLeast(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "text/plain",
            "text/markdown",
            "image/*",
        )
    }

    @Test
    fun pickerHasNoDuplicateEntries() {
        assertThat(DocumentPickerMimeTypes.values.toList()).containsNoDuplicates()
    }
}
