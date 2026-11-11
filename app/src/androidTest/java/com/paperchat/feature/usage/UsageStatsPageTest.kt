package com.paperchat.feature.usage

import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.usage.UsageDayStat
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class UsageStatsPageTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun heatmapSelectsDayAndSwitchesMetric() {
        val today = LocalDate.now()
        var selectedDate: LocalDate? = null
        var metric: UsageMetric? = null
        compose.setContent {
            PaperChatTheme {
                UsageStatsPage(
                    state = UsageStatsUiState(
                        ready = true,
                        selectedDate = today,
                        days = listOf(
                            UsageDayStat(
                                day = today.toString(),
                                requestCount = 3,
                                completedCount = 3,
                                failedCount = 0,
                                stoppedCount = 0,
                                inputTokens = 120,
                                outputTokens = 60,
                                totalTokens = 180,
                                unreportedCount = 0,
                            ),
                        ),
                    ),
                    onBack = {},
                    onSelectPeriod = {},
                    onSelectKind = {},
                    onSelectMetric = { metric = it },
                    onSelectDate = { selectedDate = it },
                    onClear = {},
                )
            }
        }

        compose.onNodeWithText("使用统计").assertExists()
        compose.onNodeWithText("颜色按当日总 Token 深浅变化").assertExists()
        compose.onNodeWithTag("usage-day-$today")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
            .performClick()
        compose.onNodeWithText("请求次数").performClick()

        assertThat(selectedDate).isEqualTo(today)
        assertThat(metric).isEqualTo(UsageMetric.REQUESTS)
    }

    @Test
    fun clearStatsRequiresConfirmation() {
        var cleared = false
        compose.setContent {
            PaperChatTheme {
                UsageStatsPage(
                    state = UsageStatsUiState(ready = true),
                    onBack = {},
                    onSelectPeriod = {},
                    onSelectKind = {},
                    onSelectMetric = {},
                    onSelectDate = {},
                    onClear = { cleared = true },
                )
            }
        }

        compose.onNodeWithTag("usage-stats-list")
            .performScrollToNode(hasText("清除统计数据"))
        compose.onNodeWithText("清除统计数据").performClick()
        compose.onNodeWithText("清除全部使用统计？").assertExists()
        compose.onNodeWithText("清除", substring = false).performClick()

        assertThat(cleared).isTrue()
    }
}
