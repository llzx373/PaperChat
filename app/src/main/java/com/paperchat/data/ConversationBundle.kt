package com.paperchat.data

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ConversationBundleFile(
    val entryName: String,
    val sourcePath: String,
)

data class ConversationBundle(
    val fileName: String,
    val markdown: String,
    val files: List<ConversationBundleFile>,
)

object ConversationBundleBuilder {
    fun build(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
        citations: List<CitationEntity>,
        clarifications: List<ClarificationEntity> = emptyList(),
        attachments: List<AttachmentEntity> = emptyList(),
        exportedAt: Long = System.currentTimeMillis(),
    ): ConversationBundle {
        val messageOrder = messages.mapIndexed { index, message -> message.id to index }.toMap()
        val included = attachments
            .filter { it.messageId in messageOrder }
            .sortedWith(
                compareBy(
                    { messageOrder[it.messageId] ?: Int.MAX_VALUE },
                    { it.sortOrder },
                    { it.createdAt },
                ),
            )
        val entries = linkEntries(included)
        val markdown = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = citations,
            clarifications = clarifications,
            attachments = included,
            attachmentEntries = entries,
            exportedAt = exportedAt,
        )
        return ConversationBundle(
            fileName = markdown.fileName.removeSuffix(".md") + ".zip",
            markdown = markdown.markdown,
            files = included.mapNotNull { attachment ->
                entries[attachment.id]?.let { entry ->
                    ConversationBundleFile(entryName = entry, sourcePath = attachment.localPath)
                }
            },
        )
    }

    fun linkEntries(attachments: List<AttachmentEntity>): Map<String, String> =
        attachments.mapIndexed { index, attachment ->
            val prefix = (index + 1).toString().padStart(3, '0')
            attachment.id to "attachments/$prefix-${safeFileName(attachment)}"
        }.toMap()

    private fun safeFileName(attachment: AttachmentEntity): String {
        val cleaned = attachment.fileName
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s()\\[\\]]"), "_")
            .trim('_')
            .ifBlank { "attachment" }
            .take(80)
        val extension = cleaned.substringAfterLast('.', "")
        if (extension.isNotEmpty() && extension.length <= 8) return cleaned
        return "$cleaned.${extensionFor(attachment.mimeType)}"
    }

    private fun extensionFor(mimeType: String): String = when (mimeType.lowercase()) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/heic", "image/heif" -> "heic"
        "application/pdf" -> "pdf"
        "text/plain" -> "txt"
        "text/markdown" -> "md"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        else -> "bin"
    }
}

object ConversationBundleWriter {
    const val MARKDOWN_ENTRY = "会话.md"

    fun write(output: OutputStream, bundle: ConversationBundle) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(MARKDOWN_ENTRY))
            zip.write(bundle.markdown.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            bundle.files.forEach { file ->
                val source = File(file.sourcePath)
                if (!source.isFile) return@forEach
                zip.putNextEntry(ZipEntry(file.entryName))
                source.inputStream().use { input -> input.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}
