package com.paperchat.ui.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** R-05：相册导出文件名格式（`PaperChat-Mermaid-YYYYMMDD-HHmmss.png`）。 */
class GalleryFileNameTest {

    @Test
    fun mermaidNameUsesPaperChatPrefixAndSecondTimestamp() {
        val name = galleryExportFileName("Mermaid", timestamp = 1_763_500_000_000L)

        assertThat(name).matches("PaperChat-Mermaid-\\d{8}-\\d{6}\\.png")
    }

    @Test
    fun formulaNameUsesFormulaKind() {
        val name = galleryExportFileName("Formula", timestamp = 1_763_500_000_000L)

        assertThat(name).matches("PaperChat-Formula-\\d{8}-\\d{6}\\.png")
    }
}
