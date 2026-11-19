package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageSwitchModelEntryTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun assistantFooterShowsSwitchModelAfterRewriteAndInvokesCallback() {
        var switched = false
        setMessage(content = "回答正文", showSwitchModel = true, onSwitchModel = { switched = true })

        compose.onNodeWithText("复制").assertExists()
        compose.onNodeWithText("引用").assertExists()
        compose.onNodeWithText("重写").assertExists()
        compose.onNodeWithTag("message-switch-model").assertIsEnabled()
        compose.onNodeWithTag("message-switch-model").performClick()
        assertThat(switched).isTrue()
    }

    @Test
    fun switchModelEntryIsHiddenWhenGateIsClosed() {
        setMessage(content = "回答正文", showSwitchModel = false)

        compose.onNodeWithText("重写").assertExists()
        compose.onNodeWithTag("message-switch-model").assertDoesNotExist()
    }

    @Test
    fun failedMessageWithoutContentStillOffersSwitchModel() {
        var switched = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = MessageEntity(
                        id = "assistant-failed",
                        conversationId = "c",
                        role = MessageRole.ASSISTANT,
                        content = "",
                        status = MessageStatus.FAILED,
                        error = "请求过于频繁，请稍后再试",
                        createdAt = 1,
                    ),
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    showSwitchModel = true,
                    onSwitchModel = { switched = true },
                )
            }
        }

        compose.onNodeWithText("已停止").assertDoesNotExist()
        compose.onNodeWithTag("message-switch-model").assertExists()
        compose.onNodeWithTag("message-switch-model").performClick()
        assertThat(switched).isTrue()
    }

    @Test
    fun userMessageNeverShowsSwitchModel() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = MessageEntity(
                        id = "user",
                        conversationId = "c",
                        role = MessageRole.USER,
                        content = "问题",
                        status = MessageStatus.COMPLETED,
                        createdAt = 1,
                    ),
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    showSwitchModel = false,
                    onSwitchModel = {},
                )
            }
        }

        compose.onNodeWithTag("message-switch-model").assertDoesNotExist()
    }

    private fun setMessage(
        content: String,
        showSwitchModel: Boolean,
        onSwitchModel: () -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = MessageEntity(
                        id = "assistant",
                        conversationId = "c",
                        role = MessageRole.ASSISTANT,
                        content = content,
                        status = MessageStatus.COMPLETED,
                        createdAt = 1,
                    ),
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    showSwitchModel = showSwitchModel,
                    onSwitchModel = onSwitchModel,
                )
            }
        }
    }
}
