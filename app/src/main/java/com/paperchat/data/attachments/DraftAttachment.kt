package com.paperchat.data.attachments

data class DraftAttachment(
    val id: String,
    val kind: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String,
    val sendPath: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val extractedText: String? = null,
    val textTruncated: Boolean = false,
    val sortOrder: Int = 0,
)

data class ImportOutcome(
    val drafts: List<DraftAttachment> = emptyList(),
    val failures: List<String> = emptyList(),
    val notices: List<String> = emptyList(),
)
