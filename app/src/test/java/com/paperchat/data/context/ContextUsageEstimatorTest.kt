package com.paperchat.data.context

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import org.junit.Test

class ContextUsageEstimatorTest {

    @Test
    fun systemPromptCountsTowardUsage() {
        val estimate = estimate(history = emptyList(), systemPrompt = "系统提示")

        assertThat(estimate.usage.systemTokens).isEqualTo(TokenEstimator.estimate("系统提示"))
        assertThat(estimate.usage.usedTokens).isEqualTo(estimate.usage.systemTokens)
        assertThat(estimate.usage.limitTokens).isEqualTo(102_400)
        assertThat(estimate.usage.contextWindow).isEqualTo(128_000)
        assertThat(estimate.usage.outputReserve).isEqualTo(8_192)
    }

    @Test
    fun toolReserveIsCountedWhenSearchIsActive() {
        val withoutSearch = estimate(history = emptyList(), searchActive = false)
        val withSearch = estimate(history = emptyList(), searchActive = true)

        assertThat(withSearch.usage.usedTokens - withoutSearch.usage.usedTokens)
            .isEqualTo(ContextBudget.TOOL_PROMPT_RESERVE_TOKENS)
        assertThat(withSearch.usage.toolReserveTokens)
            .isEqualTo(ContextBudget.TOOL_PROMPT_RESERVE_TOKENS)
    }

    @Test
    fun longHistoryIsTrimmedToTheNewestMessages() {
        val history = messages(count = 40, chars = 100)
        val estimate = estimate(
            history = history,
            contextWindow = 2_000,
            maxOutputTokens = 100,
            systemPrompt = "sys",
        )

        assertThat(estimate.plan.omitted).isGreaterThan(0)
        assertThat(estimate.plan.keptMessages.last().id).isEqualTo("m39")
        assertThat(estimate.usage.usedTokens).isAtMost(estimate.usage.limitTokens)
    }

    @Test
    fun disabledBudgetUsesModelWindowAndKeepsAll() {
        val history = messages(count = 20, chars = 100)
        val estimate = estimate(
            history = history,
            contextWindow = 128_000,
            budgetEnabled = false,
        )

        assertThat(estimate.plan.omitted).isEqualTo(0)
        assertThat(estimate.plan.keptMessages).hasSize(history.size)
        assertThat(estimate.usage.limitTokens).isEqualTo(128_000)
        assertThat(estimate.usage.budgetEnabled).isFalse()
    }

    @Test
    fun capsuleSummaryReplacesMessagesBeforeAnchor() {
        val history = messages(count = 10, chars = 20)
        val capsule = ContextCapsuleEntity(
            id = "capsule",
            conversationId = CONVERSATION_ID,
            startMessageId = "m0",
            anchorMessageId = "m4",
            summary = "此前对话的摘要",
            sourceMessageCount = 5,
            createdAt = 1,
        )

        val estimate = estimate(history = history, capsules = listOf(capsule))

        assertThat(estimate.plan.capsule?.id).isEqualTo("capsule")
        assertThat(estimate.plan.keptMessages.first().id).isEqualTo("m5")
        assertThat(estimate.usage.capsuleTokens).isGreaterThan(0)
    }

    @Test
    fun continuationNudgeCountsTowardUsage() {
        val withoutContinuation = estimate(history = emptyList(), continuation = false)
        val withContinuation = estimate(history = emptyList(), continuation = true)

        assertThat(withContinuation.usage.usedTokens - withoutContinuation.usage.usedTokens)
            .isEqualTo(TokenEstimator.estimate(CONTINUATION_NUDGE))
    }

    @Test
    fun percentClampsAtOneHundred() {
        val usage = ContextUsage(usedTokens = 200, limitTokens = 100)

        assertThat(usage.fraction).isEqualTo(1f)
        assertThat(usage.percent).isEqualTo(100)
        assertThat(usage.overBudget).isTrue()
    }

    @Test
    fun messageTokensIncludeAttachments() {
        val message = message("m1", MessageRole.USER, "带附件的消息", 1)
        val attachment = AttachmentEntity(
            id = "a1",
            messageId = message.id,
            kind = AttachmentKind.DOCUMENT,
            fileName = "doc.txt",
            mimeType = "text/plain",
            sizeBytes = 10,
            localPath = "/tmp/doc.txt",
            extractedText = "文档内容".repeat(20),
            createdAt = 1,
        )

        val withoutAttachment = ContextUsageEstimator.messageTokens(message)
        val withAttachment = ContextUsageEstimator.messageTokens(message, listOf(attachment))

        assertThat(withAttachment).isGreaterThan(withoutAttachment)
    }

    private fun estimate(
        history: List<MessageEntity>,
        capsules: List<ContextCapsuleEntity> = emptyList(),
        contextWindow: Int = 128_000,
        maxOutputTokens: Int = 8_192,
        budgetEnabled: Boolean = true,
        searchActive: Boolean = false,
        systemPrompt: String = "system",
        continuation: Boolean = false,
    ): ContextEstimate = ContextUsageEstimator.estimate(
        history = history,
        capsules = capsules,
        attachments = emptyMap(),
        clarificationBlocks = emptyMap(),
        systemPrompt = systemPrompt,
        contextWindow = contextWindow,
        maxOutputTokens = maxOutputTokens,
        budgetEnabled = budgetEnabled,
        searchActive = searchActive,
        minKeep = 4,
        recentToKeep = 8,
        continuation = continuation,
    )

    private fun messages(count: Int, chars: Int): List<MessageEntity> = List(count) { index ->
        message(
            id = "m$index",
            role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
            content = "历".repeat(chars),
            createdAt = index.toLong(),
        )
    }

    private fun message(
        id: String,
        role: String,
        content: String,
        createdAt: Long,
    ) = MessageEntity(
        id = id,
        conversationId = CONVERSATION_ID,
        role = role,
        content = content,
        createdAt = createdAt,
    )

    private companion object {
        const val CONVERSATION_ID = "conversation-1"
    }
}
