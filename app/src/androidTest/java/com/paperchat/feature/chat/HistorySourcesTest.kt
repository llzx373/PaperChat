package com.paperchat.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.CitationEntity
import com.paperchat.data.CitationKind
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistorySourcesTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun historyCitationShowsSeparateGroupAndOpensSource() {
        var opened: CitationEntity? = null
        val message = MessageEntity(
            id = "assistant",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "上次讨论过这件事。[h1]",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        val history = CitationEntity(
            id = "history-citation",
            messageId = "assistant",
            idx = 1,
            title = "旧会话",
            url = "",
            domain = null,
            snippet = "助手 · 2026-11-12 14:30\n…命中片段…",
            provider = "history",
            kind = CitationKind.HISTORY,
            sourceConversationId = "old-conversation",
            sourceMessageId = "old-message",
        )
        val web = CitationEntity(
            id = "web-citation",
            messageId = "assistant",
            idx = 1,
            title = "网页来源",
            url = "https://example.com",
            domain = "example.com",
            snippet = "摘要",
            provider = "deepseek",
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = listOf(web, history),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    onOpenHistory = { opened = it },
                )
            }
        }

        compose.onNodeWithText("来源 · 1").assertExists()
        compose.onNodeWithText("历史会话 · 1").assertExists()
        compose.onNodeWithTag("history-source-1").performClick()
        compose.runOnIdle {
            assertThat(opened?.sourceConversationId).isEqualTo("old-conversation")
            assertThat(opened?.sourceMessageId).isEqualTo("old-message")
        }
    }
}
