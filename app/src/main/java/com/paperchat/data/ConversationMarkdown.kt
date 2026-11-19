package com.paperchat.data

import com.paperchat.data.clarify.ClarifyStatus
import com.paperchat.data.history.HistoryCitationText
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

    /**
     * 生成 Markdown 正文。
     *
     * [mapImageEntries] 是 `citationId → zip 内 entry`（如 `maps/001-西湖.jpg`），只有「导出会话包」
     * （[ConversationBundleBuilder]）才传：有 entry 时在地点 / 路线来源行之后追加
     * `![标题](maps/00x-….jpg)`。单文件 Markdown 导出（[ConversationRepository.buildConversationMarkdown]）
     * 不传，保持只写链接与地址 / 距离文本、不生成图片。
     *
     * 图片一律用 zip 内相对路径引用，导出的 Markdown 里不出现高德 Web Key。
     */
    fun build(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
        citations: List<CitationEntity>,
        clarifications: List<ClarificationEntity> = emptyList(),
        attachments: List<AttachmentEntity> = emptyList(),
        attachmentEntries: Map<String, String> = emptyMap(),
        mapImageEntries: Map<String, String> = emptyMap(),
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
                    messageCitations.filterNot { it.isHistory }.forEach { citation ->
                        append(citation.idx).append(". ")
                        when {
                            citation.isRoute -> {
                                append(citation.title)
                                append("（高德地图")
                                citation.snippet?.takeIf { it.isNotBlank() }?.let {
                                    append(" · ").append(it)
                                }
                                append("）\n")
                                appendMapImage(mapImageEntries[citation.id], citation.title)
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
                                appendMapImage(mapImageEntries[citation.id], citation.title)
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
                    // R-14：历史来源追加在来源列表末尾，只有标题、日期与角色，不含片段与内部 ID。
                    messageCitations.filter { it.isHistory }
                        .sortedBy { it.idx }
                        .forEach { citation ->
                            append(HistoryCitationText.exportLine(citation)).append("\n")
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

    /**
     * 在地点 / 路线来源行之后追加地图图片。没有 entry（单文件 Markdown 导出、Key 未配置、
     * 该张渲染失败）时什么都不做，来源行保持纯文本形态。
     */
    private fun StringBuilder.appendMapImage(entry: String?, title: String) {
        if (entry.isNullOrBlank()) return
        val label = title.ifBlank { "地图" }
            .replace("[", "［")
            .replace("]", "］")
        append("![").append(label).append("](").append(entry).append(")\n")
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
