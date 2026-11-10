package com.paperchat.data.context

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import org.junit.Test

class ContextComposerTest {
    private val messages = listOf(
        message("u1", MessageRole.USER, "question-1"),
        message("a1", MessageRole.ASSISTANT, "answer-1"),
        message("u2", MessageRole.USER, "question-2"),
        message("a2", MessageRole.ASSISTANT, "answer-2"),
        message("u3", MessageRole.USER, "question-3"),
        message("a3", MessageRole.ASSISTANT, "answer-3"),
    )

    @Test
    fun overflowCreatesCompleteCandidatesAndKeepsConfiguredSuffix() {
        val plan = ContextComposer.plan(
            history = messages + message("u4", MessageRole.USER, "latest"),
            capsules = emptyList(),
            budget = 10,
            minKeep = 1,
            recentToKeep = 2,
            estimate = { it.content.length },
        )

        assertThat(plan.omitted).isGreaterThan(0)
        assertThat(plan.compactCandidates.map { it.id }).containsExactly("u1", "a1", "u2", "a2")
        assertThat(plan.compactCandidates.last().role).isEqualTo(MessageRole.ASSISTANT)
    }

    @Test
    fun zeroRecentMessagesDoesNotSummarizeCurrentUserQuestion() {
        val plan = ContextComposer.plan(
            history = messages + message("u4", MessageRole.USER, "latest"),
            capsules = emptyList(),
            budget = 10,
            minKeep = 1,
            recentToKeep = 0,
            estimate = { it.content.length },
        )

        assertThat(plan.compactCandidates.map { it.id }).containsExactly("u1", "a1", "u2", "a2", "u3", "a3")
        assertThat(plan.compactCandidates.map { it.id }).doesNotContain("u4")
    }

    @Test
    fun twentyRecentMessagesStillAllowsManualCompact() {
        val plan = ContextComposer.plan(
            history = messages,
            capsules = emptyList(),
            budget = 1_000,
            minKeep = 1,
            recentToKeep = 20,
            forceCompact = true,
            estimate = { it.content.length },
        )

        assertThat(plan.omitted).isEqualTo(0)
        assertThat(plan.compactCandidates.map { it.id })
            .containsExactly("u1", "a1", "u2", "a2", "u3", "a3")
    }

    @Test
    fun capsuleOnlyAppliesToItsBranchAndDeepestAnchorWins() {
        val shallow = capsule("shallow", "a1", "short", createdAt = 100)
        val deep = capsule("deep", "a2", "deep summary", createdAt = 50)
        val otherBranch = capsule("other", "other-message", "other summary", createdAt = 200)

        val plan = ContextComposer.plan(
            history = messages,
            capsules = listOf(shallow, deep, otherBranch),
            budget = 1_000,
            minKeep = 1,
            recentToKeep = 2,
            estimate = { it.content.length },
        )

        assertThat(plan.capsule?.id).isEqualTo("deep")
        assertThat(plan.keptMessages.map { it.id }).containsExactly("u3", "a3")
        assertThat(plan.compacted).isEqualTo(2)
    }

    @Test
    fun summaryTokensAreIncludedInBudget() {
        val capsule = capsule("deep", "a2", "x".repeat(50), createdAt = 1)

        val plan = ContextComposer.plan(
            history = messages,
            capsules = listOf(capsule),
            budget = 25,
            minKeep = 1,
            recentToKeep = 2,
            estimate = { it.content.length },
        )

        assertThat(plan.keptMessages.map { it.id }).containsExactly("a3")
    }

    @Test
    fun compactSourceIncludesDocumentsImagesAndPreviousSummary() {
        val attachment = AttachmentEntity(
            id = "attachment",
            messageId = "u1",
            kind = AttachmentKind.DOCUMENT,
            fileName = "paper.pdf",
            mimeType = "application/pdf",
            sizeBytes = 10,
            localPath = "/tmp/paper.pdf",
            extractedText = "document body",
            createdAt = 1,
        )
        val image = attachment.copy(id = "image", kind = AttachmentKind.IMAGE, extractedText = null)

        val source = ContextComposer.compactSource(
            messages = listOf(messages.first()),
            attachments = mapOf("u1" to listOf(attachment, image)),
            previousSummary = "previous summary",
        )

        assertThat(source).contains("previous summary")
        assertThat(source).contains("document body")
        assertThat(source).contains("[图片：paper.pdf]")
        assertThat(source).doesNotContain("base64")
    }

    private fun message(id: String, role: String, content: String) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = role,
        content = content,
        createdAt = messagesCreatedAt(id),
        parentId = null,
    )

    private fun messagesCreatedAt(id: String) = id.filter { it.isDigit() }.toLong()

    private fun capsule(id: String, anchor: String, summary: String, createdAt: Long) = ContextCapsuleEntity(
        id = id,
        conversationId = "conversation",
        startMessageId = "u1",
        anchorMessageId = anchor,
        summary = summary,
        sourceMessageCount = 2,
        createdAt = createdAt,
    )
}
