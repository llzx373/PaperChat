package com.paperchat.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.settings.ROUND_RAIL_MIN_ROUNDS_DEFAULT
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-16 仪器测试（不需要设备即可编译，提交时不运行）。
 *
 * 覆盖：刻度显隐门槛、面板展开 / 关闭、按行跳转回调、当前轮选中态、加载更早入口。
 */
@RunWith(AndroidJUnit4::class)
class RoundRailTest {

    @get:Rule
    val compose = createComposeRule()

    private fun message(id: String, role: String, content: String) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = role,
        content = content,
        createdAt = 0L,
    )

    private fun rounds(count: Int): List<ChatRound> = (1..count).map { index ->
        ChatRound(
            userMessageId = "u$index",
            index = index - 1,
            label = "第 $index 个问题",
            isStreaming = false,
        )
    }

    private fun showRail(
        rounds: List<ChatRound>,
        currentIndex: Int = 0,
        historyOmitted: Int = 0,
        minRounds: Int = ROUND_RAIL_MIN_ROUNDS_DEFAULT,
        onSelect: (ChatRound) -> Unit = {},
        onLoadEarlier: () -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                var panelOpen by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize()) {
                    RoundRail(
                        rounds = rounds,
                        currentIndex = currentIndex,
                        panelOpen = panelOpen,
                        historyOmitted = historyOmitted,
                        minRounds = minRounds,
                        onSelect = onSelect,
                        onLoadEarlier = onLoadEarlier,
                        onOpenPanel = { panelOpen = true },
                        onClosePanel = { panelOpen = false },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
    }

    @Test
    fun stripHiddenBelowMinimumRounds() {
        showRail(rounds(ROUND_RAIL_MIN_ROUNDS_DEFAULT + 1), minRounds = ROUND_RAIL_MIN_ROUNDS_DEFAULT + 2)
        compose.onNodeWithTag("round-rail-strip").assertDoesNotExist()
    }

    @Test
    fun stripShownAtMinimumRounds() {
        showRail(rounds(ROUND_RAIL_MIN_ROUNDS_DEFAULT), minRounds = ROUND_RAIL_MIN_ROUNDS_DEFAULT)
        compose.onNodeWithTag("round-rail-strip").assertIsDisplayed()
    }

    @Test
    fun stripAppearsWithTwoRoundsByDefault() {
        // 默认门槛是 1：两轮会话就必须出现刻度，这是本版修正的核心口径。
        showRail(rounds(2))
        compose.onNodeWithTag("round-rail-strip").assertIsDisplayed()
    }

    @Test
    fun stripStaysHiddenForEmptyConversation() {
        showRail(rounds(0))
        compose.onNodeWithTag("round-rail-strip").assertDoesNotExist()
    }

    @Test
    fun largerMinimumHidesRoundsBelowIt() {
        showRail(rounds(5), minRounds = 6)
        compose.onNodeWithTag("round-rail-strip").assertDoesNotExist()
    }

    @Test
    fun largerMinimumStillShowsAtThreshold() {
        showRail(rounds(6), minRounds = 6)
        compose.onNodeWithTag("round-rail-strip").assertIsDisplayed()
    }

    @Test
    fun stripAnnouncesCurrentRound() {
        showRail(rounds(8), currentIndex = 2)
        compose.onNodeWithContentDescription("回合导航，共 8 轮，当前第 3 轮").assertIsDisplayed()
    }

    @Test
    fun stripOpensPanel() {
        showRail(rounds(8))
        compose.onNodeWithTag("round-rail-strip").performClick()
        compose.onNodeWithTag("round-rail-panel").assertIsDisplayed()
        compose.onNodeWithText("回合 · 8 轮").assertIsDisplayed()
    }

    @Test
    fun panelShowsEveryRoundLabel() {
        showRail(rounds(8))
        compose.onNodeWithTag("round-rail-strip").performClick()
        // 行上设了 contentDescription，按语义描述断言比按子文本更稳。
        compose.onNodeWithContentDescription("第 1 轮，第 1 个问题").assertIsDisplayed()
        compose.onNodeWithContentDescription("第 8 轮，第 8 个问题").assertIsDisplayed()
    }

    @Test
    fun currentRoundRowIsSelected() {
        showRail(rounds(8), currentIndex = 3)
        compose.onNodeWithTag("round-rail-strip").performClick()
        compose.onNodeWithContentDescription("第 4 轮，第 4 个问题").assertIsSelected()
    }

    @Test
    fun everyRowAnnouncesItsLabel() {
        // 非当前行也要朗读标题，否则 TalkBack 用户无法按问题挑轮次。
        showRail(rounds(8), currentIndex = 0)
        compose.onNodeWithTag("round-rail-strip").performClick()
        compose.onNodeWithContentDescription("第 5 轮，第 5 个问题").assertIsDisplayed()
    }

    @Test
    fun tappingRowReportsSelection() {
        var selected: ChatRound? = null
        showRail(rounds(8), onSelect = { selected = it })
        compose.onNodeWithTag("round-rail-strip").performClick()
        compose.onNodeWithContentDescription("第 5 轮，第 5 个问题").performClick()
        assertThat(selected?.userMessageId).isEqualTo("u5")
    }

    @Test
    fun panelCloseButtonHidesPanel() {
        showRail(rounds(8))
        compose.onNodeWithTag("round-rail-strip").performClick()
        compose.onNodeWithTag("round-rail-panel").assertIsDisplayed()
        compose.onNodeWithTag("round-rail-close").performClick()
        compose.onNodeWithTag("round-rail-panel").assertDoesNotExist()
    }

    @Test
    fun loadEarlierHiddenWithoutOmittedHistory() {
        showRail(rounds(8), historyOmitted = 0)
        compose.onNodeWithTag("round-rail-strip").performClick()
        compose.onNodeWithTag("round-rail-load-earlier").assertDoesNotExist()
    }

    @Test
    fun loadEarlierShownWhenHistoryOmitted() {
        var loadCalls = 0
        showRail(rounds(8), historyOmitted = 12, onLoadEarlier = { loadCalls += 1 })
        compose.onNodeWithTag("round-rail-strip").performClick()
        compose.onNodeWithTag("round-rail-load-earlier").assertIsDisplayed()
        compose.onNodeWithText("加载更早的 12 条消息").performClick()
        assertThat(loadCalls).isEqualTo(1)
    }

    @Test
    fun panelSwallowsTouchesInsteadOfPassingThemThrough() {
        // 面板下面就是正文列表：面板必须自己吃掉指针事件，否则点面板会滚动 / 点击到正文。
        var backgroundClicks = 0
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                var panelOpen by remember { mutableStateOf(true) }
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clickable { backgroundClicks += 1 },
                    )
                    RoundRail(
                        rounds = rounds(8),
                        currentIndex = 0,
                        panelOpen = panelOpen,
                        historyOmitted = 0,
                        onSelect = {},
                        onLoadEarlier = {},
                        onOpenPanel = { panelOpen = true },
                        onClosePanel = { panelOpen = false },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
        compose.onNodeWithTag("round-rail-panel").performClick()
        compose.waitForIdle()
        assertThat(backgroundClicks).isEqualTo(0)
    }
}
