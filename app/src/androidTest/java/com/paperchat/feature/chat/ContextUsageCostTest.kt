package com.paperchat.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.context.ContextUsage
import com.paperchat.data.usage.ConversationUsage
import com.paperchat.data.usage.CostSummary
import com.paperchat.data.usage.UsageSummary
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContextUsageCostTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun conversationDialogShowsEstimatedCost() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ContextUsageDialog(
                    usage = ContextUsage(
                        usedTokens = 1_200,
                        limitTokens = 2_400,
                        contextWindow = 3_000,
                        outputReserve = 600,
                    ),
                    conversationUsage = ConversationUsage(
                        total = UsageSummary(requestCount = 3, completedCount = 3, totalTokens = 1_500),
                        cost = CostSummary(byCurrency = mapOf("CNY" to 3.42), pricedRequests = 3),
                    ),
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

        compose.onNodeWithTag("context-usage-cost").assertExists()
        compose.onNodeWithText("本会话估算成本").assertExists()
        compose.onNodeWithText("≈¥3.42").assertExists()
        compose.onNodeWithText("本地估算，不作为账单依据").assertExists()
    }

    @Test
    fun conversationDialogKeepsUnsetPriceExplicit() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ContextUsageDialog(
                    usage = ContextUsage(
                        usedTokens = 1_200,
                        limitTokens = 2_400,
                        contextWindow = 3_000,
                        outputReserve = 600,
                    ),
                    conversationUsage = ConversationUsage(
                        total = UsageSummary(requestCount = 2, completedCount = 2, totalTokens = 900),
                        cost = CostSummary(unpricedRequests = 2),
                    ),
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

        compose.onNodeWithText("未设置单价").assertExists()
        compose.onNodeWithText("≈¥0").assertDoesNotExist()
    }
}
