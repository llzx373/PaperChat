package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-03 仪器测试（不需要有设备即可编译，提交时不运行）。
 *
 * 覆盖：查找入口显隐、查找栏组成与计数、上一个 / 下一个回调、无结果与未加载提示、目录展开 / 收起。
 */
@RunWith(AndroidJUnit4::class)
class ConversationFindTest {

    @get:Rule
    val compose = createComposeRule()

    // ---- 顶栏入口 ----

    @Test
    fun findEntryHiddenForShortConversation() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatTopBarEnd(
                    findOpen = false,
                    messageCount = 7,
                    insecure = false,
                    mapPlaceCount = 0,
                    opacity = 1f,
                    enabled = true,
                    onOpenFind = {},
                    onCloseFind = {},
                    onOpenMap = {},
                    onNewChat = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.onNodeWithContentDescription("在会话中查找").assertDoesNotExist()
    }

    @Test
    fun findEntryShownForLongConversation() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatTopBarEnd(
                    findOpen = false,
                    messageCount = 8,
                    insecure = false,
                    mapPlaceCount = 0,
                    opacity = 1f,
                    enabled = true,
                    onOpenFind = {},
                    onCloseFind = {},
                    onOpenMap = {},
                    onNewChat = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.onNodeWithContentDescription("在会话中查找").assertIsDisplayed()
        compose.onNodeWithContentDescription("新对话").assertIsDisplayed()
    }

    @Test
    fun findEntrySitsLeftOfMapEntry() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChatTopBarEnd(
                        findOpen = false,
                        messageCount = 20,
                        insecure = false,
                        mapPlaceCount = 2,
                        opacity = 1f,
                        enabled = true,
                        onOpenFind = {},
                        onCloseFind = {},
                        onOpenMap = {},
                        onNewChat = {},
                        onOpenSettings = {},
                    )
                }
            }
        }
        val find = compose.onNodeWithContentDescription("在会话中查找")
            .fetchSemanticsNode().boundsInRoot
        val map = compose.onNodeWithContentDescription("会话地图")
            .fetchSemanticsNode().boundsInRoot
        assertThat(find.left).isLessThan(map.left)
    }

    @Test
    fun openFindHidesOtherTopBarActions() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatTopBarEnd(
                    findOpen = true,
                    messageCount = 20,
                    insecure = false,
                    mapPlaceCount = 2,
                    opacity = 1f,
                    enabled = true,
                    onOpenFind = {},
                    onCloseFind = {},
                    onOpenMap = {},
                    onNewChat = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.onNodeWithContentDescription("关闭查找").assertIsDisplayed()
        compose.onNodeWithContentDescription("在会话中查找").assertDoesNotExist()
        compose.onNodeWithContentDescription("会话地图").assertDoesNotExist()
        compose.onNodeWithContentDescription("新对话").assertDoesNotExist()
        compose.onNodeWithContentDescription("设置").assertDoesNotExist()
    }

    // ---- 查找栏 ----

    @Test
    fun findBarHiddenWhenNotVisible() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationFindBar(
                    visible = false,
                    query = "",
                    matchedCount = 0,
                    currentIndex = 0,
                    searching = false,
                    historyOmitted = false,
                    notice = null,
                    onQueryChange = {},
                    onPrevious = {},
                    onNext = {},
                    onClose = {},
                    focusRequester = remember { FocusRequester() },
                )
            }
        }
        compose.onNodeWithTag("conversation-find-bar").assertDoesNotExist()
    }

    @Test
    fun findBarShowsPlaceholderWhenQueryEmpty() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationFindBar(
                    visible = true,
                    query = "",
                    matchedCount = 0,
                    currentIndex = 0,
                    searching = false,
                    historyOmitted = false,
                    notice = null,
                    onQueryChange = {},
                    onPrevious = {},
                    onNext = {},
                    onClose = {},
                    focusRequester = remember { FocusRequester() },
                )
            }
        }
        compose.onNodeWithText("在会话中查找").assertIsDisplayed()
        compose.onNodeWithTag("conversation-find-count").assertDoesNotExist()
    }

    @Test
    fun findBarShowsCurrentPositionAndTotal() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationFindBar(
                    visible = true,
                    query = "Room",
                    matchedCount = 3,
                    currentIndex = 1,
                    searching = false,
                    historyOmitted = false,
                    notice = null,
                    onQueryChange = {},
                    onPrevious = {},
                    onNext = {},
                    onClose = {},
                    focusRequester = remember { FocusRequester() },
                )
            }
        }
        compose.onNodeWithText("第 2 / 共 3 条").assertIsDisplayed()
    }

    @Test
    fun findBarShowsNoMatch() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationFindBar(
                    visible = true,
                    query = "不存在",
                    matchedCount = 0,
                    currentIndex = 0,
                    searching = false,
                    historyOmitted = false,
                    notice = null,
                    onQueryChange = {},
                    onPrevious = {},
                    onNext = {},
                    onClose = {},
                    focusRequester = remember { FocusRequester() },
                )
            }
        }
        compose.onNodeWithText("无匹配").assertIsDisplayed()
        compose.onNodeWithTag("conversation-find-history-hint").assertDoesNotExist()
    }

    @Test
    fun findBarExplainsUnloadedHistoryInsteadOfNoMatch() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationFindBar(
                    visible = true,
                    query = "不存在的词",
                    matchedCount = 0,
                    currentIndex = 0,
                    searching = false,
                    historyOmitted = true,
                    notice = null,
                    onQueryChange = {},
                    onPrevious = {},
                    onNext = {},
                    onClose = {},
                    focusRequester = remember { FocusRequester() },
                )
            }
        }
        compose.onNodeWithText("更早的消息尚未加载，向上滑动加载后再试").assertIsDisplayed()
        compose.onNodeWithText("无匹配").assertDoesNotExist()
    }

    @Test
    fun findBarButtonsInvokeCallbacks() {
        var previous = 0
        var next = 0
        var closed = 0
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationFindBar(
                    visible = true,
                    query = "Room",
                    matchedCount = 2,
                    currentIndex = 0,
                    searching = false,
                    historyOmitted = false,
                    notice = null,
                    onQueryChange = {},
                    onPrevious = { previous += 1 },
                    onNext = { next += 1 },
                    onClose = { closed += 1 },
                    focusRequester = remember { FocusRequester() },
                )
            }
        }
        compose.onNodeWithTag("conversation-find-previous").performClick()
        compose.onNodeWithTag("conversation-find-next").performClick()
        compose.onNodeWithTag("conversation-find-close").performClick()
        assertThat(previous).isEqualTo(1)
        assertThat(next).isEqualTo(1)
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun findBarTruncatesInputTo128Chars() {
        var latest = ""
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationFindBar(
                    visible = true,
                    query = "",
                    matchedCount = 0,
                    currentIndex = 0,
                    searching = false,
                    historyOmitted = false,
                    notice = null,
                    onQueryChange = { latest = it },
                    onPrevious = {},
                    onNext = {},
                    onClose = {},
                    focusRequester = remember { FocusRequester() },
                )
            }
        }
        compose.onNodeWithTag("conversation-find-field").performTextInput("a".repeat(140))
        assertThat(latest).hasLength(FIND_QUERY_MAX_LENGTH)
    }

    // ---- 目录 ----

    private fun longAnswer(): String {
        // 控制在 2,000 字以内：走同步解析分支，目录在同一帧就能算出来，测试不用等异步解析。
        val body = "这是一段用于凑长度的正文，讨论为什么选择 Room 作为本地数据库。".repeat(14)
        return buildString {
            append("# 第一部分\n\n")
            append(body).append("\n\n")
            append("## ").append("超长标题".repeat(12)).append("\n\n")
            append(body).append("\n\n")
            append("### 第三部分\n\n")
            append(body)
        }
    }

    private fun assistantMessage(content: String) = MessageEntity(
        id = "assistant",
        conversationId = "conversation",
        role = MessageRole.ASSISTANT,
        content = content,
        status = MessageStatus.COMPLETED,
        createdAt = 0L,
    )

    @Test
    fun outlineExpandsAndCollapses() {
        val content = longAnswer()
        val longHeading = "超长标题".repeat(12)
        val truncated = truncateOutlineTitle(longHeading)
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                var expanded by remember { mutableStateOf(false) }
                MessageItem(
                    message = assistantMessage(content),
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
                    outlineExpanded = expanded,
                    onOutlineExpandedChange = { expanded = it },
                )
            }
        }
        // 目录在 Dispatchers.Default 里算，等它出现再断言。
        compose.waitUntil(3_000) {
            compose.onAllNodesWithText("目录 · 3").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("目录 · 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("目录，3 个标题").performClick()
        compose.waitUntil(3_000) {
            compose.onAllNodesWithText(truncated).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(truncated).assertIsDisplayed()

        compose.onNodeWithContentDescription("H2，$longHeading").performClick()
        compose.waitUntil(3_000) {
            compose.onAllNodesWithText(truncated).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("目录 · 3").assertIsDisplayed()
    }

    @Test
    fun shortAnswerHasNoOutline() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = assistantMessage("# 标题\n\n很短的回答。"),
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
                )
            }
        }
        compose.onNodeWithContentDescription("目录，1 个标题").assertDoesNotExist()
        compose.onNodeWithText("目录 · 1").assertDoesNotExist()
    }

    @Test
    fun streamingAnswerHasNoOutline() {
        val content = longAnswer()
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = assistantMessage(content),
                    streamingContent = content,
                    streamingReasoning = null,
                    isStreaming = true,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                )
            }
        }
        compose.onNodeWithContentDescription("目录，3 个标题").assertDoesNotExist()
        compose.onNodeWithText("目录 · 3").assertDoesNotExist()
    }
}
