package com.paperchat.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ConversationEntity
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-11：宽屏双栏的 Compose 仪器测试（不需要设备也可编译；有设备时直接跑）。
 *
 * 覆盖 839dp 单栏 / 840dp 双栏、左栏选中态、搜索、新建、切换会话、断点切换保持输入与聊天页状态。
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveTwoPaneTest {

    @get:Rule
    val compose = createComposeRule()

    private val conversations = listOf(
        conversation("c1", "论文一", hoursAgo = 1),
        conversation("c2", "论文二", hoursAgo = 2),
        conversation("c3", "读书笔记", hoursAgo = 3),
    )

    private fun conversation(id: String, title: String, hoursAgo: Int) = ConversationEntity(
        id = id,
        title = title,
        createdAt = 0L,
        updatedAt = System.currentTimeMillis() - hoursAgo * 3_600_000L,
        preview = "预览",
    )

    @Composable
    private fun Harness(
        width: Dp,
        pane: @Composable () -> Unit,
        chat: @Composable (Boolean) -> Unit,
    ) {
        PaperChatTheme(motionScale = 0f) {
            Box(
                Modifier
                    .requiredWidth(width)
                    .fillMaxHeight(),
            ) {
                AdaptiveChatScaffold(pane = pane, chat = chat)
            }
        }
    }

    @Composable
    private fun TestPane(
        items: List<ConversationEntity>,
        currentId: String?,
        onSelect: (String) -> Unit,
        onNew: () -> Unit = {},
        query: String = "",
        onQueryChange: (String) -> Unit = {},
        searchHistory: List<String> = emptyList(),
    ) {
        ConversationPane(
            conversations = items,
            archivedConversations = emptyList(),
            snippets = emptyMap(),
            currentId = currentId,
            query = query,
            searchHistory = searchHistory,
            excerptCount = 2,
            onQueryChange = onQueryChange,
            onClearSearchHistory = {},
            onOpenExcerpts = {},
            onOpenLibrary = {},
            onNew = onNew,
            onOpenSettings = {},
            onSelect = onSelect,
            onDelete = {},
            onRename = { _, _ -> },
            onSetPinned = { _, _ -> },
            onSetArchived = { _, _ -> },
            onPrepareExport = { _, _ -> },
            onPrepareBundleExport = { _, _ -> },
            onClearAll = {},
        )
    }

    @Test
    fun narrowWidthKeepsSingleColumn() {
        compose.setContent {
            Harness(
                width = 839.dp,
                pane = { TestPane(conversations, "c1", {}) },
                chat = { twoPane -> Text(if (twoPane) "双栏正文" else "单栏正文") },
            )
        }

        compose.onNodeWithContentDescription("会话列表").assertDoesNotExist()
        compose.onNodeWithText("单栏正文").assertExists()
    }

    @Test
    fun atBreakpointShowsConversationPaneBesideChat() {
        compose.setContent {
            Harness(
                width = 840.dp,
                pane = { TestPane(conversations, "c1", {}) },
                chat = { twoPane ->
                    Box(Modifier.fillMaxSize().testTag("chat-pane")) {
                        Text(if (twoPane) "双栏正文" else "单栏正文")
                    }
                },
            )
        }

        compose.onNodeWithText("双栏正文").assertExists()
        val pane = compose.onNodeWithContentDescription("会话列表")
            .getUnclippedBoundsInRoot()
        // 左栏固定 280dp。
        assertThat((pane.right - pane.left).value).isWithin(0.5f).of(280f)
        val chat = compose.onNodeWithTag("chat-pane").getUnclippedBoundsInRoot()
        // 右栏紧接 1px 分隔线 + 24dp 间距之后，宽度为 840 - 280 - 1 - 24 = 535dp。
        assertThat(chat.left.value).isWithin(0.5f).of(pane.right.value + 25f)
        assertThat((chat.right - chat.left).value).isWithin(0.5f).of(535f)
    }

    @Test
    fun paneMarksSelectedConversationForAccessibility() {
        var selected by mutableStateOf<String?>("c2")
        compose.setContent {
            Harness(
                width = 840.dp,
                pane = {
                    TestPane(conversations, selected, onSelect = { selected = it })
                },
                chat = { Text("正文") },
            )
        }

        // 只允许一个选中项，且朗读「已选中」的语义挂在当前会话上。
        compose.onAllNodes(isSelected()).assertCountEquals(1)
        compose.onNode(hasText("论文二") and isSelected()).assertExists()
        compose.onNodeWithText("论文二").assertIsSelected()

        compose.onNodeWithText("论文一").performClick()
        compose.onNode(hasText("论文一") and isSelected()).assertExists()
        compose.onNode(hasText("论文二") and isSelected()).assertDoesNotExist()
    }

    @Test
    fun paneSearchFiltersAndKeepsQuery() {
        var query by mutableStateOf("")
        compose.setContent {
            val items = if (query.isBlank()) {
                conversations
            } else {
                conversations.filter { it.title.contains(query) }
            }
            Harness(
                width = 840.dp,
                pane = {
                    TestPane(
                        items = items,
                        currentId = "c1",
                        onSelect = {},
                        query = query,
                        onQueryChange = { query = it },
                        searchHistory = listOf("读书", "无关键词"),
                    )
                },
                chat = { Text("正文") },
            )
        }

        // 搜索无结果时给空状态，且不自动清空搜索词（最近搜索仍隐藏）。
        compose.onNodeWithText("无关键词").performClick()
        compose.onNodeWithText("没有匹配的会话").assertExists()
        compose.onNodeWithText("读书").assertDoesNotExist()
        compose.onNodeWithText("还没有纸页").assertDoesNotExist()

        compose.runOnIdle { query = "" }
        compose.onNodeWithText("读书").performClick()
        compose.onNodeWithText("读书笔记").assertExists()
        compose.onNodeWithText("论文一").assertDoesNotExist()
    }

    @Test
    fun paneNewConversationInvokesCallback() {
        var clicks = 0
        compose.setContent {
            Harness(
                width = 840.dp,
                pane = {
                    TestPane(
                        conversations,
                        currentId = "c1",
                        onSelect = {},
                        onNew = { clicks += 1 },
                    )
                },
                chat = { Text("正文") },
            )
        }

        compose.onNodeWithContentDescription("新对话").performClick()
        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun selectingConversationUpdatesSelectionAndChatPane() {
        var selected by mutableStateOf<String?>("c1")
        compose.setContent {
            Harness(
                width = 840.dp,
                pane = {
                    TestPane(conversations, selected, onSelect = { selected = it })
                },
                chat = {
                    val title = conversations.firstOrNull { it.id == selected }?.title
                    Text("当前：${title ?: "无"}")
                },
            )
        }

        compose.onNodeWithText("当前：论文一").assertExists()
        compose.onNodeWithText("论文二").performClick()

        // 右栏内容立即更新，选中态跟着走；整个过程没有离开聊天页。
        compose.onNodeWithText("当前：论文二").assertExists()
        compose.onNodeWithText("论文二").assertIsSelected()
        compose.onNodeWithContentDescription("会话列表").assertExists()
    }

    @Test
    fun breakpointSwitchKeepsChatStateAndInput() {
        var width by mutableStateOf(1_200.dp)
        var input by mutableStateOf("")
        val counter = mutableIntStateOf(0)
        compose.setContent {
            Harness(
                width = width,
                pane = { TestPane(conversations, "c1", {}) },
                chat = {
                    Column(Modifier.fillMaxSize()) {
                        Text("计数 ${counter.intValue}")
                        Text("加一", modifier = Modifier.clickable { counter.intValue += 1 })
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.testTag("chat-input"),
                        )
                    }
                },
            )
        }

        compose.onNodeWithText("加一").performClick()
        compose.onNodeWithText("计数 1").assertExists()
        compose.onNodeWithTag("chat-input").performClick()
        compose.onNodeWithTag("chat-input").performTextInput("草稿")
        compose.onNodeWithTag("chat-input").assertTextEquals("草稿")

        // 变窄：左栏消失、菜单入口恢复（由 ChatPage 参数控制），聊天页状态与输入都在。
        compose.runOnIdle { width = 700.dp }
        compose.onNodeWithContentDescription("会话列表").assertDoesNotExist()
        compose.onNodeWithText("计数 1").assertExists()
        compose.onNodeWithTag("chat-input").assertTextEquals("草稿")

        // 变宽：回到双栏，聊天页不重建，输入不丢。
        compose.runOnIdle { width = 1_200.dp }
        compose.onNodeWithContentDescription("会话列表").assertExists()
        compose.onNodeWithText("计数 1").assertExists()
        compose.onNodeWithTag("chat-input").assertTextEquals("草稿")
    }
}
