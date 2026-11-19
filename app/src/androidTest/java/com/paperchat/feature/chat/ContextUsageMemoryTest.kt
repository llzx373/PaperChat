package com.paperchat.feature.chat

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.context.ContextUsage
import com.paperchat.data.usage.ConversationUsage
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** R-09：上下文弹窗里的「其中长期记忆」只在 memoryTokens > 0 时出现。 */
@RunWith(AndroidJUnit4::class)
class ContextUsageMemoryTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun memoryRowIsShownBelowSystemRow() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ContextUsageDialog(
                    usage = ContextUsage(
                        usedTokens = 1_200,
                        limitTokens = 2_400,
                        contextWindow = 3_000,
                        outputReserve = 600,
                        systemTokens = 400,
                        historyTokens = 700,
                        memoryTokens = 120,
                    ),
                    conversationUsage = ConversationUsage(),
                    messageCount = 4,
                    compactedMessages = 0,
                    compacting = false,
                    compactEnabled = true,
                    notice = null,
                    onCompact = {},
                    onClearNotice = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag("context-usage-memory").assertExists()
        compose.onNodeWithText("其中长期记忆").assertExists()
        compose.onNodeWithText("≈ 120 tokens").assertExists()
        compose.onNodeWithText("系统 / 历史 / 摘要").assertExists()
    }

    @Test
    fun memoryRowStaysHiddenWithoutMemoryTokens() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ContextUsageDialog(
                    usage = ContextUsage(
                        usedTokens = 1_200,
                        limitTokens = 2_400,
                        contextWindow = 3_000,
                        outputReserve = 600,
                        systemTokens = 400,
                        historyTokens = 700,
                        memoryTokens = 0,
                    ),
                    conversationUsage = ConversationUsage(),
                    messageCount = 4,
                    compactedMessages = 0,
                    compacting = false,
                    compactEnabled = true,
                    notice = null,
                    onCompact = {},
                    onClearNotice = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag("context-usage-memory").assertDoesNotExist()
        compose.onNodeWithText("其中长期记忆").assertDoesNotExist()
    }

    @Test
    fun turningMemoryOffHidesTheRowImmediately() {
        var usage by mutableStateOf(ContextUsage(systemTokens = 400, memoryTokens = 90))
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ContextUsageDialog(
                    usage = usage,
                    conversationUsage = ConversationUsage(),
                    messageCount = 2,
                    compactedMessages = 0,
                    compacting = false,
                    compactEnabled = true,
                    notice = null,
                    onCompact = {},
                    onClearNotice = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag("context-usage-memory").assertExists()
        usage = usage.copy(memoryTokens = 0)
        compose.waitForIdle()
        compose.onNodeWithTag("context-usage-memory").assertDoesNotExist()
    }
}
