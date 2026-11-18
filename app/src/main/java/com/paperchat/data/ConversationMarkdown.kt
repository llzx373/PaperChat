package com.paperchat.data

import com.paperchat.data.clarify.ClarifyStatus
import com.paperchat.ui.markdown.mapFencesToReadableText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ConversationExport(
    val fileName: String,
    val markdown: String,
)

object ConversationMarkdown {
    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun build(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
        citations: List<CitationEntity>,
        clarifications: List<ClarificationEntity> = emptyList(),
        attachments: List<AttachmentEntity> = emptyList(),
        attachmentEntries: Map<String, String> = emptyMap(),
        exportedAt: Long = System.currentTimeMillis(),
    ): ConversationExport {
        val citationsByMessage = citations.groupBy { it.messageId }
        val attachmentsByMessage = attachments.groupBy { it.messageId }
        val clarificationsByMessage = clarifications
            .filter {
                it.status == ClarifyStatus.ANSWERED &&
                    it.messageId != null &&
                    !it.answersText.isNullOrBlank()
            }
            .groupBy { it.messageId.orEmpty() }

        val body = buildString {
            append("# ").append(conversation.title.ifBlank { "新纸" }).append("\n\n")
            append("> 导出时间：").append(formatTime(exportedAt)).append("\n\n")

            messages.filter {
                it.content.isNotBlank() || attachmentsByMessage[it.id].orEmpty().isNotEmpty()
            }.forEach { message ->
                append("## ").append(roleLabel(message.role)).append("\n\n")
                if (message.content.isNotBlank()) {
                    // ```map 围栏在正文里是地点卡，导出时换成「名称 · 地址」文本，避免读成一段 JSON。
                    append(mapFencesToReadableText(message.content.trim())).append("\n\n")
                }

                val messageAttachments = attachmentsByMessage[message.id].orEmpty()
                if (messageAttachments.isNotEmpty()) {
                    append("**附件**\n\n")
                    messageAttachments.forEach { attachment ->
                        val entry = attachmentEntries[attachment.id] ?: return@forEach
                        val label = attachment.fileName.ifBlank { "附件" }
                            .replace("[", "［")
                            .replace("]", "］")
                        if (AttachmentKind.isImage(attachment.kind)) {
                            append("![").append(label).append("](").append(entry).append(")\n")
                        } else {
                            append("- [").append(label).append("](").append(entry).append(")\n")
                        }
                    }
                    append("\n")
                }

                val messageClarifications = clarificationsByMessage[message.id].orEmpty()
                if (messageClarifications.isNotEmpty()) {
                    append("> **澄清记录**\n")
                    messageClarifications.forEach { clarification ->
                        clarification.answersText.orEmpty().lineSequence().forEach { line ->
                            append("> ").append(line).append("\n")
                        }
                    }
                    append("\n")
                }

                val messageCitations = citationsByMessage[message.id].orEmpty()
                if (messageCitations.isNotEmpty()) {
                    append("**来源**\n\n")
                    messageCitations.forEach { citation ->
                        append(citation.idx).append(". ")
                        when {
                            citation.isRoute -> {
                                append(citation.title)
                                append("（高德地图")
                                citation.snippet?.takeIf { it.isNotBlank() }?.let {
                                    append(" · ").append(it)
                                }
                                append("）\n")
                            }

                            citation.isPlace -> {
                                append("[")
                                append(citation.title.ifBlank { citation.url })
                                append("](")
                                append(citation.url)
                                append(")")
                                val details = listOfNotNull(
                                    citation.address?.takeIf { it.isNotBlank() },
                                    citation.distanceMeters?.let {
                                        "距离 ${com.paperchat.network.map.formatDistance(it)}"
                                    },
                                ).joinToString(" · ")
                                if (details.isNotEmpty()) append(" · ").append(details)
                                append("\n")
                            }

                            else -> {
                                append("[")
                                append(citation.title.ifBlank { citation.url })
                                append("](")
                                append(citation.url)
                                append(")\n")
                            }
                        }
                    }
                    append("\n")
                }
            }
        }

        return ConversationExport(
            fileName = fileName(conversation.title),
            markdown = body.trimEnd() + "\n",
        )
    }

    fun fileName(title: String): String {
        val base = title
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_")
            .ifBlank { "PaperChat" }
            .take(60)
        return "$base.md"
    }

    private fun roleLabel(role: String): String = when (role) {
        MessageRole.USER -> "用户"
        MessageRole.ASSISTANT -> "助手"
        else -> role
    }

    private fun formatTime(timestamp: Long): String =
        Instant.ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .format(timeFormatter)
}
