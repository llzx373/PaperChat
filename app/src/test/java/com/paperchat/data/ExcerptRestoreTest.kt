package com.paperchat.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExcerptRestoreTest {
    @Test
    fun mergeRewritesSourceIdsAndSkipsExistingKeys() {
        val imported = excerpt(
            id = "e1",
            text = "注意力是稀缺资源",
            messageId = "u1",
            conversationId = "c1",
        )
        val messageId = "new-u1"
        val planned = ExcerptRestore.plan(
            imported = imported,
            conversationIdMap = mapOf("c1" to "new-c1"),
            messageIdMap = mapOf("u1" to messageId),
            existingDedupeKeys = emptySet(),
            newId = "new-e1",
            replace = false,
        )

        assertThat(planned).isNotNull()
        assertThat(planned!!.id).isEqualTo("new-e1")
        assertThat(planned.conversationId).isEqualTo("new-c1")
        assertThat(planned.messageId).isEqualTo(messageId)
        assertThat(planned.dedupeKey).isEqualTo(ExcerptRules.dedupeKey(messageId, imported.text))
        assertThat(planned.sourceTitle).isEqualTo(imported.sourceTitle)

        val skipped = ExcerptRestore.plan(
            imported = imported,
            conversationIdMap = mapOf("c1" to "new-c1"),
            messageIdMap = mapOf("u1" to messageId),
            existingDedupeKeys = setOf(planned.dedupeKey),
            newId = "another",
            replace = false,
        )
        assertThat(skipped).isNull()
    }

    @Test
    fun mergeNullsUnmappedSourceButKeepsSnapshot() {
        val planned = ExcerptRestore.plan(
            imported = excerpt(id = "e1", text = "句子", messageId = "gone", conversationId = "gone"),
            conversationIdMap = emptyMap(),
            messageIdMap = emptyMap(),
            existingDedupeKeys = emptySet(),
            newId = "new-e1",
            replace = false,
        )

        assertThat(planned).isNotNull()
        assertThat(planned!!.conversationId).isNull()
        assertThat(planned.messageId).isNull()
        assertThat(planned.sourceTitle).isEqualTo("论文甲")
        assertThat(planned.dedupeKey).isEqualTo(ExcerptRules.dedupeKey(null, "句子"))
    }

    @Test
    fun replaceKeepsIdsAndRewritesReferences() {
        val imported = excerpt(
            id = "e1",
            text = "句子",
            messageId = "u1",
            conversationId = "c1",
        )

        val planned = ExcerptRestore.plan(
            imported = imported,
            conversationIdMap = mapOf("c1" to "restored-c1"),
            messageIdMap = mapOf("u1" to "restored-u1"),
            existingDedupeKeys = setOf(imported.dedupeKey),
            newId = "ignored",
            replace = true,
        )

        assertThat(planned).isNotNull()
        assertThat(planned!!.id).isEqualTo("e1")
        assertThat(planned.dedupeKey).isEqualTo(imported.dedupeKey)
        assertThat(planned.conversationId).isEqualTo("restored-c1")
        assertThat(planned.messageId).isEqualTo("restored-u1")
    }

    @Test
    fun replaceKeepsDanglingSnapshotIds() {
        val planned = ExcerptRestore.plan(
            imported = excerpt(id = "e1", text = "句子", messageId = "gone", conversationId = "gone"),
            conversationIdMap = emptyMap(),
            messageIdMap = emptyMap(),
            existingDedupeKeys = emptySet(),
            newId = "ignored",
            replace = true,
        )

        assertThat(planned).isNotNull()
        assertThat(planned!!.conversationId).isEqualTo("gone")
        assertThat(planned.messageId).isEqualTo("gone")
    }

    private fun excerpt(
        id: String,
        text: String,
        messageId: String?,
        conversationId: String?,
    ) = ExcerptEntity(
        id = id,
        text = text,
        dedupeKey = ExcerptRules.dedupeKey(messageId, text),
        conversationId = conversationId,
        messageId = messageId,
        sourceTitle = "论文甲",
        sourceRole = MessageRole.ASSISTANT,
        createdAt = 1_700_000_000_000,
        updatedAt = 1_700_000_000_000,
    )
}
