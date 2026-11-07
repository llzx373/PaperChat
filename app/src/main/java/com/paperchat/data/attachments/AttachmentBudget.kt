package com.paperchat.data.attachments

import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.context.TokenEstimator

object AttachmentBudget {
    const val IMAGE_TOKENS = 900

    fun tokens(attachments: List<AttachmentEntity>): Int = attachments.sumOf { attachment ->
        if (AttachmentKind.isImage(attachment.kind)) {
            IMAGE_TOKENS
        } else {
            TokenEstimator.estimate(attachment.extractedText.orEmpty()) + DOCUMENT_OVERHEAD_TOKENS
        }
    }

    private const val DOCUMENT_OVERHEAD_TOKENS = 24
}
