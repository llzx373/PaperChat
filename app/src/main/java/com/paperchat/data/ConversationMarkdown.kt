package com.paperchat.data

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
        exportedAt: Long = System.currentTimeMillis(),
    ): ConversationExport {
        val citationsByMessage = citations.groupBy { it.messageId }

        val body = buildString {
            append("# ").append(conversation.title.ifBlank { "新纸" }).append("\n\n")
            append("> 导出时间：").append(formatTime(exportedAt)).append("\n\n")

            messages.filter { it.content.isNotBlank() }.forEach { message ->
                append("## ").append(roleLabel(message.role)).append("\n\n")
                append(message.content.trim()).append("\n\n")

                val messageCitations = citationsByMessage[message.id].orEmpty()
                if (messageCitations.isNotEmpty()) {
                    append("**来源**\n\n")
                    messageCitations.forEach { citation ->
                        append(citation.idx)
                            .append(". [")
                            .append(citation.title.ifBlank { citation.url })
                            .append("](")
                            .append(citation.url)
                            .append(")\n")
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
