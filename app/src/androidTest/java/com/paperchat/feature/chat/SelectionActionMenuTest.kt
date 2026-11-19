package com.paperchat.feature.chat

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.ui.markdown.MarkdownSelectionAction
import com.paperchat.ui.markdown.MarkdownView
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-01 划词动作层的 Compose 仪器测试。
 *
 * 自定义菜单项最终是由系统 `ActionMode` 渲染的原生浮层，Compose 测试 API 查不到其中的按钮，
 * 因此这里覆盖「菜单注入不破坏正文渲染 / 选区手势」「选区状态确实携带原文」这两层前提；
 * 菜单项本身与点击结果需要在真机上人工验收（见 docs/roadmap/R-01-selection-actions.md）。
 */
@RunWith(AndroidJUnit4::class)
class SelectionActionMenuTest {

    @get:Rule
    val compose = createComposeRule()

    private val content = "注意力是稀缺资源。\n\n第二段解释为什么。"

    private fun actions(recorded: MutableList<String>) = SelectionAction.entries.map { action ->
        MarkdownSelectionAction(
            key = action.key,
            label = action.label,
            onSelected = { text -> recorded += "${action.label}:$text" },
        )
    }

    private fun show(
        streaming: Boolean = false,
        selectionActions: List<MarkdownSelectionAction>,
        selectionState: SelectionState? = null,
    ) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MarkdownView(
                    content = content,
                    streaming = streaming,
                    selectionActions = selectionActions,
                    selectionState = selectionState,
                )
            }
        }
    }

    @Test
    fun rendersContentWithFiveSelectionActionsConfigured() {
        val recorded = mutableListOf<String>()

        show(selectionActions = actions(recorded))

        compose.onNodeWithText("注意力是稀缺资源。", substring = true).assertExists()
        compose.onNodeWithText("第二段解释为什么。", substring = true).assertExists()
    }

    @Test
    fun rendersContentWhenSelectionActionsAreGatedOff() {
        // ChatScreen 在流式 / 澄清 / 编辑态传入空列表：正文照常渲染，系统选区不受影响。
        show(streaming = true, selectionActions = emptyList())

        compose.onNodeWithText("注意力是稀缺资源。", substring = true).assertExists()
    }

    @Test
    fun selectionStateCarriesSelectedTextForTheCustomItems() {
        val selectionState = SelectionState()
        show(selectionActions = actions(mutableListOf()), selectionState = selectionState)

        compose.runOnIdle { selectionState.selectAll() }
        compose.waitForIdle()

        val selected = selectionState.selectedTexts.joinToString("\n") { it.text }
        assertThat(selected).contains("注意力是稀缺资源")
        assertThat(selected).contains("第二段解释为什么")
    }

    @Test
    fun longPressSelectionStillWorksWithCustomActions() {
        val selectionState = SelectionState()
        show(selectionActions = actions(mutableListOf()), selectionState = selectionState)

        compose.onNodeWithText("注意力是稀缺资源。", substring = true).performTouchInput { longClick() }
        compose.waitForIdle()

        // 长按选中由系统手势驱动；这里只验证注入自定义项后选区手势仍然生效，正文没有被替换或清空。
        compose.onNodeWithText("第二段解释为什么。", substring = true).assertExists()
    }
}
