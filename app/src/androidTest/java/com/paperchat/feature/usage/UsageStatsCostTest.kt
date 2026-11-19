package com.paperchat.feature.usage

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.usage.CostCalculator
import com.paperchat.data.usage.CostLine
import com.paperchat.data.usage.CostSummary
import com.paperchat.data.usage.UsageModelStat
import com.paperchat.data.usage.UsageSummary
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UsageStatsCostTest {
    @get:Rule
    val compose = createComposeRule()

    private val model = UsageModelStat(
        providerId = "p1",
        modelId = "m1",
        providerName = "DeepSeek",
        modelApiName = "deepseek-chat",
        modelDisplayName = "DeepSeek Chat",
        requestCount = 2,
        inputTokens = 1_000_000,
        outputTokens = 250_000,
        totalTokens = 1_250_000,
        unreportedCount = 0,
    )

    @Test
    fun summaryAndModelRowsShowEstimatedAmounts() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                UsageStatsPage(
                    state = UsageStatsUiState(
                        ready = true,
                        summary = UsageSummary(
                            requestCount = 2,
                            completedCount = 2,
                            totalTokens = 1_250_000,
                        ),
                        models = listOf(model),
                        cost = CostSummary(byCurrency = mapOf("CNY" to 3.42), pricedRequests = 2),
                        modelCosts = mapOf(
                            CostCalculator.keyOf("DeepSeek", "deepseek-chat") to
                                CostLine.Priced("CNY", 1.5),
                        ),
                    ),
                    onBack = {},
                    onSelectPeriod = {},
                    onSelectKind = {},
                    onSelectMetric = {},
                    onSelectDate = {},
                    onClear = {},
                    onOpenPrices = {},
                )
            }
        }

        compose.onNodeWithTag("usage-cost-summary").assertExists()
        compose.onNodeWithText("≈¥3.42").assertExists()
        compose.onNodeWithText("估算成本").assertExists()
        compose.onNodeWithTag("usage-stats-list")
            .performScrollToNode(hasText("≈¥1.50", substring = true))
        compose.onNodeWithText("≈¥1.50", substring = true).assertExists()
    }

    @Test
    fun unsetPriceShowsSetupEntry() {
        var opened = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                UsageStatsPage(
                    state = UsageStatsUiState(
                        ready = true,
                        summary = UsageSummary(requestCount = 2, completedCount = 2),
                        cost = CostSummary(unpricedRequests = 2),
                    ),
                    onBack = {},
                    onSelectPeriod = {},
                    onSelectKind = {},
                    onSelectMetric = {},
                    onSelectDate = {},
                    onClear = {},
                    onOpenPrices = { opened = true },
                )
            }
        }

        compose.onNodeWithText("未设置单价").assertExists()
        compose.onNodeWithText("去设置").performClick()

        assertThat(opened).isTrue()
    }

    @Test
    fun unreportedTokensShowUnreportedState() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                UsageStatsPage(
                    state = UsageStatsUiState(
                        ready = true,
                        summary = UsageSummary(requestCount = 2, unreportedCount = 2),
                        cost = CostSummary(unreportedRequests = 2),
                    ),
                    onBack = {},
                    onSelectPeriod = {},
                    onSelectKind = {},
                    onSelectMetric = {},
                    onSelectDate = {},
                    onClear = {},
                    onOpenPrices = {},
                )
            }
        }

        compose.onNodeWithText("用量未回报").assertExists()
        compose.onNodeWithText("去设置").assertDoesNotExist()
    }
}
