package com.paperchat.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HistoryMarkdownExportTest {

    @Test
    fun historySourcesAppendReadableLinesWithoutSnippetsOrIds() {
        val conversation = ConversationEntity(
            id = "c2",
            title = "新会话",
            createdAt = 10,
            updatedAt = 20,
        )
        val user = MessageEntity(
            id = "u-new",
            conversationId = "c2",
            role = MessageRole.USER,
            content = "上次讨论的结论是什么？",
            createdAt = 30,
        )
        val assistant = MessageEntity(
            id = "a-new",
            conversationId = "c2",
            role = MessageRole.ASSISTANT,
            content = "上次结论是 [h1]，另外参考 [1]。",
            createdAt = 40,
        )
        val citations = listOf(
            CitationEntity(
                id = "web",
                messageId = "a-new",
                idx = 1,
                title = "网页来源",
                url = "https://example.com",
                domain = "example.com",
                snippet = "网页摘要",
                provider = "deepseek",
            ),
            CitationEntity(
                id = "history-1",
                messageId = "a-new",
                idx = 1,
                title = "Room 迁移",
                url = "",
                domain = null,
                snippet = "助手 · 2026-11-08 09:12\n…迁移方案最后选了自动迁移…",
                provider = "history",
                kind = CitationKind.HISTORY,
                sourceConversationId = "c1",
                sourceMessageId = "a-old",
            ),
            CitationEntity(
                id = "history-2",
                messageId = "a-new",
                idx = 2,
                title = "论文阅读",
                url = "",
                domain = null,
                snippet = "用户 · 2026-11-12 14:30\n…注意力机制…",
                provider = "history",
                kind = CitationKind.HISTORY,
                sourceConversationId = "c3",
                sourceMessageId = "u-old",
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = listOf(user, assistant),
            citations = citations,
            exportedAt = 0,
        )

        val sourceBlock = export.markdown.substringAfter("**来源**")
        // 网页来源保持原有编号与链接。
        assertThat(sourceBlock).contains("1. [网页来源](https://example.com)")
        // 历史来源在末尾追加一行，只有标题、日期与角色。
        assertThat(sourceBlock).contains("- [h1] Room 迁移（2026-11-08，助手）")
        assertThat(sourceBlock).contains("- [h2] 论文阅读（2026-11-12，用户）")
        assertThat(sourceBlock).doesNotContain("迁移方案最后选了自动迁移")
        assertThat(sourceBlock).doesNotContain("c1")
        assertThat(sourceBlock).doesNotContain("a-old")
        // 历史行在网页行之后。
        assertThat(sourceBlock.indexOf("[h1]")).isGreaterThan(sourceBlock.indexOf("网页来源"))
    }

    @Test
    fun historyOnlySourcesStillRenderHeading() {
        val conversation = ConversationEntity(id = "c", title = "会话", createdAt = 1, updatedAt = 2)
        val assistant = MessageEntity(
            id = "a",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "见 [h1]。",
            createdAt = 3,
        )
        val citation = CitationEntity(
            id = "history",
            messageId = "a",
            idx = 1,
            title = "旧会话",
            url = "",
            domain = null,
            snippet = "助手 · 2026-11-08 09:12\n…片段…",
            provider = "history",
            kind = CitationKind.HISTORY,
            sourceConversationId = "old",
            sourceMessageId = "old-a",
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = listOf(assistant),
            citations = listOf(citation),
            exportedAt = 0,
        )

        assertThat(export.markdown).contains("**来源**")
        assertThat(export.markdown).contains("- [h1] 旧会话（2026-11-08，助手）")
    }
}
