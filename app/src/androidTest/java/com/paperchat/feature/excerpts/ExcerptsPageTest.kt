package com.paperchat.feature.excerpts

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExcerptsPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun emptyStateShowsHowToCreateExcerpts() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ExcerptsPage(
                    state = ExcerptsUiState(loading = false),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onUpdateNote = { _, _ -> },
                    onDelete = {},
                    onClearAll = {},
                    onQuote = {},
                    onOpenSource = {},
                    onBuildExport = {},
                    onClearNotice = {},
                )
            }
        }

        compose.onNodeWithText("还没有摘抄。在回答里选中一段，点「摘抄」。").assertExists()
        compose.onNodeWithText("0 条").assertExists()
    }

    @Test
    fun searchWithoutMatchesOffersClearingTheQuery() {
        var cleared = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ExcerptsPage(
                    state = ExcerptsUiState(query = "没有的", totalCount = 2, loading = false),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = { cleared = true },
                    onUpdateNote = { _, _ -> },
                    onDelete = {},
                    onClearAll = {},
                    onQuote = {},
                    onOpenSource = {},
                    onBuildExport = {},
                    onClearNotice = {},
                )
            }
        }

        compose.onNodeWithText("没有匹配的摘抄").assertExists()
        compose.onNodeWithText("清除搜索").performClick()

        assertThat(cleared).isTrue()
    }

    @Test
    fun cardShowsNoteDeletedSourceAndDeleteConfirmation() {
        var deleted: String? = null
        val item = ExcerptItem(
            id = "e1",
            text = "注意力是稀缺资源",
            note = "关于写作",
            conversationId = "c1",
            messageId = "m1",
            sourceTitle = "论文甲",
            createdAt = 1_700_000_000_000,
            sourceValid = false,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ExcerptsPage(
                    state = ExcerptsUiState(
                        totalCount = 1,
                        sections = listOf(ExcerptSection("今天", listOf(item))),
                        loading = false,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onUpdateNote = { _, _ -> },
                    onDelete = { deleted = it },
                    onClearAll = {},
                    onQuote = {},
                    onOpenSource = {},
                    onBuildExport = {},
                    onClearNotice = {},
                )
            }
        }

        compose.onNodeWithText("注意力是稀缺资源").assertExists()
        compose.onNodeWithText("批注 · 关于写作").assertExists()
        compose.onNodeWithText("来源已删除", substring = true).assertExists()

        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithText("删除这条摘抄？").assertExists()
        compose.onNodeWithText("删除").performClick()

        assertThat(deleted).isEqualTo("e1")
    }

    @Test
    fun longExcerptCanBeExpandedAndCollapsed() {
        val item = ExcerptItem(
            id = "e1",
            text = (1..40).joinToString("\n") { "第 $it 行摘抄内容" },
            note = null,
            conversationId = "c1",
            messageId = "m1",
            sourceTitle = "论文甲",
            createdAt = 1_700_000_000_000,
            sourceValid = true,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ExcerptsPage(
                    state = ExcerptsUiState(
                        totalCount = 1,
                        sections = listOf(ExcerptSection("今天", listOf(item))),
                        loading = false,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onUpdateNote = { _, _ -> },
                    onDelete = {},
                    onClearAll = {},
                    onQuote = {},
                    onOpenSource = {},
                    onBuildExport = {},
                    onClearNotice = {},
                )
            }
        }

        // 「展开」由首次文本布局的 hasVisualOverflow 触发，等按钮出现再点击。
        compose.waitUntil(3_000) {
            compose.onAllNodesWithText("展开").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("展开").performScrollTo().performClick()
        // 展开后按钮被推到 40 行文本末尾，必须先滚进视口再点，否则点击不会生效。
        compose.onNodeWithText("收起").performScrollTo().assertExists()
        compose.onNodeWithText("收起").performScrollTo().performClick()
        compose.waitUntil(3_000) {
            compose.onAllNodesWithText("展开").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun editingNoteSavesTrimmedText() {
        var updated: Pair<String, String?>? = null
        val item = ExcerptItem(
            id = "e1",
            text = "注意力是稀缺资源",
            note = null,
            conversationId = "c1",
            messageId = "m1",
            sourceTitle = "论文甲",
            createdAt = 1_700_000_000_000,
            sourceValid = true,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ExcerptsPage(
                    state = ExcerptsUiState(
                        totalCount = 1,
                        sections = listOf(ExcerptSection("今天", listOf(item))),
                        loading = false,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onUpdateNote = { id, note -> updated = id to note },
                    onDelete = {},
                    onClearAll = {},
                    onQuote = {},
                    onOpenSource = {},
                    onBuildExport = {},
                    onClearNotice = {},
                )
            }
        }

        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("编辑批注").performClick()
        compose.onNodeWithText("编辑批注").assertExists()
        compose.onNodeWithTag("excerpt-note-input").performTextInput("关于写作")
        compose.onNodeWithText("保存").performClick()

        assertThat(updated).isEqualTo("e1" to "关于写作")
    }
}
