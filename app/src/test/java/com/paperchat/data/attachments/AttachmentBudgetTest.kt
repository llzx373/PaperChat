package com.paperchat.data.attachments

import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentBudgetTest {

    @Test
    fun emptyAttachmentsCostNothing() {
        assertEquals(0, AttachmentBudget.tokens(emptyList()))
    }

    @Test
    fun eachImageCostsFixedTokens() {
        val image = attachment(kind = AttachmentKind.IMAGE, text = null)
        assertEquals(
            AttachmentBudget.IMAGE_TOKENS * 2,
            AttachmentBudget.tokens(listOf(image, image.copy(id = "second"))),
        )
    }

    @Test
    fun documentCostScalesWithExtractedText() {
        val short = attachment(
            kind = AttachmentKind.DOCUMENT,
            text = "短文本",
        )
        val long = short.copy(
            id = "long",
            extractedText = "一段更长的文档内容。".repeat(200),
        )

        assertTrue(AttachmentBudget.tokens(listOf(long)) > AttachmentBudget.tokens(listOf(short)))
    }

    private fun attachment(kind: String, text: String?) = AttachmentEntity(
        id = "attachment",
        messageId = "message",
        kind = kind,
        fileName = "file",
        mimeType = "application/octet-stream",
        sizeBytes = 1,
        localPath = "/tmp/file",
        extractedText = text,
        createdAt = 0,
    )
}
