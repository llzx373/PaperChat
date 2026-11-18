package com.paperchat.data

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ConversationBundleFile(
    val entryName: String,
    val sourcePath: String,
)

/**
 * 直接持字节的附加条目（会话包里导出的地图静态图就是这样来的，不需要先落盘）。
 * 与 [ConversationBundleFile] 区分开：后者只是磁盘文件的路径引用，写 zip 时才读出来。
 */
data class ConversationBundleFileBytes(
    val entryName: String,
    val bytes: ByteArray,
)

data class ConversationBundle(
    val fileName: String,
    val markdown: String,
    val files: List<ConversationBundleFile>,
    val extraFiles: List<ConversationBundleFileBytes> = emptyList(),
)

/**
 * 导出名清洗：把路径分隔符与 Markdown / 文件系统敌意字符换成 `_`，去掉首尾下划线，
 * 空白时退回 [fallback]，最后按 [maxLength] 截断。附件与地图图片共用同一套规则。
 */
internal fun sanitizeExportName(
    raw: String,
    fallback: String,
    maxLength: Int = 80,
): String = raw
    .trim()
    .replace(Regex("[\\\\/:*?\"<>|\\s()\\[\\]]"), "_")
    .trim('_')
    .ifBlank { fallback }
    .take(maxLength)

object ConversationBundleBuilder {
    fun build(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
        citations: List<CitationEntity>,
        clarifications: List<ClarificationEntity> = emptyList(),
        attachments: List<AttachmentEntity> = emptyList(),
        mapImages: List<MapExportImage> = emptyList(),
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
            mapImageEntries = mapImages.associate { it.citationId to it.entryName },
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
            extraFiles = mapImages.map { image ->
                ConversationBundleFileBytes(entryName = image.entryName, bytes = image.bytes)
            },
        )
    }

    fun linkEntries(attachments: List<AttachmentEntity>): Map<String, String> =
        attachments.mapIndexed { index, attachment ->
            val prefix = (index + 1).toString().padStart(3, '0')
            attachment.id to "attachments/$prefix-${safeFileName(attachment)}"
        }.toMap()

    private fun safeFileName(attachment: AttachmentEntity): String {
        val cleaned = sanitizeExportName(attachment.fileName, "attachment")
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

            // 地图图片排在附件之后，不与磁盘附件抢编号；entry 名形如 maps/001-西湖.jpg。
            bundle.extraFiles.forEach { file ->
                zip.putNextEntry(ZipEntry(file.entryName))
                zip.write(file.bytes)
                zip.closeEntry()
            }
        }
    }
}
