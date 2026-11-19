package com.paperchat.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.data.usage.CostLine
import com.paperchat.data.usage.MessageUsage
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageCostLineTest {
    @get:Rule
    val compose = createComposeRule()

    private val message = MessageEntity(
        id = "assistant-cost",
        conversationId = "c",
        role = MessageRole.ASSISTANT,
        content = "一段回答",
        status = MessageStatus.COMPLETED,
        createdAt = 1,
    )

    private fun usage(cost: CostLine?) = MessageUsage(
        inputTokens = 120,
        outputTokens = 200,
        totalTokens = 320,
        requestCount = 1,
        unreportedCount = 0,
        tokensPerSecond = 50.0,
        providerName = "DeepSeek",
        modelApiName = "deepseek-chat",
        cost = cost,
    )

    @Test
    fun usageLineAppendsEstimatedCostAfterSpeed() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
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
                    usage = usage(CostLine.Priced("CNY", 0.0042)),
                )
            }
        }

        compose.onNodeWithText("320 Token · 50.0 Token/秒 · ≈¥0.0042").assertExists()
        compose.onNodeWithContentDescription(
            "输入 120 Token，输出 200 Token，总计 320 Token，生成速度 50.0 Token/秒，" +
                "估算成本 约人民币 0.0042 元",
        ).assertExists()
    }

    @Test
    fun usageLineOmitsCostWhenPriceIsUnset() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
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
                    usage = usage(CostLine.Unpriced),
                )
            }
        }

        compose.onNodeWithText("320 Token · 50.0 Token/秒").assertExists()
        compose.onNodeWithText("未设置单价").assertDoesNotExist()
    }
}
