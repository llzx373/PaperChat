package com.paperchat.data.context

import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole

data class ContextPlan(
    val capsule: ContextCapsuleEntity?,
    val keptMessages: List<MessageEntity>,
    val omitted: Int,
    val compacted: Int,
    val compactCandidates: List<MessageEntity>,
)

object ContextComposer {
    fun plan(
        history: List<MessageEntity>,
        capsules: List<ContextCapsuleEntity>,
        budget: Int,
        minKeep: Int,
        recentToKeep: Int,
        forceCompact: Boolean = false,
        estimate: (MessageEntity) -> Int,
    ): ContextPlan {
        val capsule = capsules.mapNotNull { candidate ->
            val anchorIndex = history.indexOfFirst { it.id == candidate.anchorMessageId }
            if (anchorIndex < 0 || candidate.summary.isBlank()) null else anchorIndex to candidate
        }.maxByOrNull { it.first }?.second
        val anchorIndex = capsule?.let { history.indexOfFirst { message -> message.id == it.anchorMessageId } }
            ?: -1
        val afterCapsule = if (anchorIndex >= 0) history.drop(anchorIndex + 1) else history
        val summaryTokens = capsule?.let { TokenEstimator.estimate(it.summary) } ?: 0
        val selection = ContextBudget.selectNewest(
            items = afterCapsule,
            budget = (budget - summaryTokens).coerceAtLeast(1),
            minKeep = minKeep,
            estimate = estimate,
        )
        val candidates = if (forceCompact || selection.omitted > 0) {
            val preferred = completeExchangePrefix(history.dropLast(recentToKeep.coerceIn(0, 20)))
            if (preferred.isEmpty()) completeExchangePrefix(history) else preferred
        } else {
            emptyList()
        }
        return ContextPlan(
            capsule = capsule,
            keptMessages = selection.kept,
            omitted = selection.omitted,
            compacted = capsule?.sourceMessageCount ?: 0,
            compactCandidates = candidates,
        )
    }

    fun compactSource(
        messages: List<MessageEntity>,
        attachments: Map<String, List<AttachmentEntity>>,
        previousSummary: String? = null,
        maxChars: Int = 60_000,
    ): String {
        val source = buildString {
            if (!previousSummary.isNullOrBlank()) {
                append("此前上下文摘要：\n")
                append(previousSummary.trim())
                append("\n\n")
            }
            messages.forEach { message ->
                append(if (message.role == MessageRole.USER) "### 用户\n" else "### 助手\n")
                append(message.content.trim())
                append('\n')
                attachments[message.id].orEmpty().forEach { attachment ->
                    if (AttachmentKind.isImage(attachment.kind)) {
                        append("[图片：${attachment.fileName}]\n")
                    } else if (!attachment.extractedText.isNullOrBlank()) {
                        append("<document name=\"${attachment.fileName.replace("\"", "'")}\">\n")
                        append(attachment.extractedText)
                        if (attachment.textTruncated) append("\n[内容已截断]")
                        append("\n</document>\n")
                    }
                }
                append('\n')
            }
        }.trim()
        if (source.length <= maxChars) return source
        return "[仅保留压缩输入的后半部分]\n" + source.takeLast(maxChars)
    }

    private fun completeExchangePrefix(messages: List<MessageEntity>): List<MessageEntity> {
        var end = messages.size
        while (end > 0 && messages[end - 1].role == MessageRole.USER) end--
        return messages.take(end)
    }
}
