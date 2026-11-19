package com.paperchat.ui.markdown

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-05：表格工具条与图表 / 公式「更多」菜单的 Compose 仪器测试。
 *
 * 只验证入口与显隐，不真正写相册（存图为挂起操作，需真机手动验收）。
 */
@RunWith(AndroidJUnit4::class)
class TableActionsTest {

    @get:Rule
    val compose = createComposeRule()

    private val tableMarkdown = """
        | 指标 | 数值 |
        | :--- | ---: |
        | 延迟 | 12 ms |
    """.trimIndent()

    private val mermaidMarkdown = """
        ```mermaid
        flowchart LR
          A[开始] --> B[结束]
        ```
    """.trimIndent()

    private fun show(content: String, streaming: Boolean = false) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MarkdownView(content = content, streaming = streaming)
            }
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun completeTableShowsToolbar() {
        show(tableMarkdown)
        waitForText("延迟")

        compose.onNodeWithText("表格").assertIsDisplayed()
        compose.onNodeWithContentDescription("表格操作").assertExists()
    }

    @Test
    fun toolbarMenuListsBothCopyActions() {
        show(tableMarkdown)
        waitForText("延迟")

        compose.onNodeWithContentDescription("表格操作").performClick()

        compose.onNodeWithText("复制为 Markdown").assertExists()
        compose.onNodeWithText("复制为 CSV").assertExists()
    }

    @Test
    fun streamingTableHidesToolbar() {
        show(tableMarkdown, streaming = true)
        waitForText("延迟")

        compose.onAllNodesWithContentDescription("表格操作").assertCountEquals(0)
        compose.onAllNodesWithText("表格").assertCountEquals(0)
    }

    @Test
    fun headerOnlyTableHidesToolbar() {
        show("| A | B |\n| :--- | :--- |")
        waitForText("A")

        compose.onAllNodesWithContentDescription("表格操作").assertCountEquals(0)
    }

    @Test
    fun mermaidReadyBlockOffersSaveImage() {
        show(mermaidMarkdown)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("Mermaid 图表").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithContentDescription("Mermaid 图表操作").performClick()

        compose.onNodeWithText("复制源码").assertExists()
        compose.onNodeWithText("存为图片").assertExists()
    }

    @Test
    fun streamingMermaidKeepsOnlyCopySource() {
        show(mermaidMarkdown, streaming = true)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("Mermaid 图表").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithContentDescription("Mermaid 图表操作").performClick()

        compose.onNodeWithText("复制源码").assertExists()
        compose.onAllNodesWithText("存为图片").assertCountEquals(0)
    }

    @Test
    fun renderedFormulaOffersCopyAndSave() {
        show("${'$'}${'$'}\\frac{1}{2}${'$'}${'$'}")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("公式渲染中…").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithContentDescription("数学公式：", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithContentDescription("公式操作").performClick()

        compose.onNodeWithText("复制公式源码").assertExists()
        compose.onNodeWithText("存为图片").assertExists()
    }

    @Test
    fun failedFormulaKeepsOnlyCopySource() {
        show("${'$'}${'$'}\\definitelynotacommand{x}${'$'}${'$'}")
        waitForText("\\definitelynotacommand{x}")

        compose.onNodeWithContentDescription("公式操作").performClick()

        compose.onNodeWithText("复制公式源码").assertExists()
        compose.onAllNodesWithText("存为图片").assertCountEquals(0)
    }
}
