package com.paperchat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationMarkdownTest {

    private val conversation = ConversationEntity(
        id = "conversation",
        title = "论文精读",
        createdAt = 1_000,
        updatedAt = 2_000,
    )

    @Test
    fun includesTitleMessagesAndCitations() {
        val messages = listOf(
            MessageEntity(
                id = "user",
                conversationId = conversation.id,
                role = MessageRole.USER,
                content = "这篇论文讲了什么？",
                createdAt = 1_000,
            ),
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "它提出了一个新的检索方法。[1]",
                createdAt = 2_000,
            ),
        )
        val citations = listOf(
            CitationEntity(
                id = "citation",
                messageId = "assistant",
                idx = 1,
                title = "论文首页",
                url = "https://example.com/paper",
                domain = "example.com",
                snippet = "摘要",
                provider = "deepseek",
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = citations,
            exportedAt = 0,
        )

        assertEquals("论文精读.md", export.fileName)
        assertTrue(export.markdown.contains("# 论文精读"))
        assertTrue(export.markdown.contains("## 用户"))
        assertTrue(export.markdown.contains("## 助手"))
        assertTrue(export.markdown.contains("它提出了一个新的检索方法。[1]"))
        assertTrue(export.markdown.contains("[论文首页](https://example.com/paper)"))
    }

    @Test
    fun skipsEmptyPlaceholderMessages() {
        val messages = listOf(
            MessageEntity(
                id = "empty",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "   ",
                status = MessageStatus.STOPPED,
                createdAt = 1_000,
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = emptyList(),
            exportedAt = 0,
        )

        assertFalse(export.markdown.contains("## 助手"))
    }

    @Test
    fun sanitizesFileName() {
        assertEquals("a_b_c_d.md", ConversationMarkdown.fileName("a/b:c*d"))
        assertEquals("PaperChat.md", ConversationMarkdown.fileName("   "))
        assertEquals(63, ConversationMarkdown.fileName("长".repeat(100)).length)
    }
}
