package com.paperchat.ui.markdown

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownViewTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(content: String, streaming: Boolean = false) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MarkdownView(content = content, streaming = streaming)
            }
        }
    }

    @Test
    fun rendersTaskListCheckboxes() {
        show("- [x] 已完成项\n- [ ] 未完成项")

        compose.onAllNodesWithContentDescription("已完成").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("未完成").assertCountEquals(1)
        compose.onNodeWithText("已完成项").assertExists()
        compose.onNodeWithText("未完成项").assertExists()
    }

    @Test
    fun rendersTableAndBareUrl() {
        show(
            """
            | A | B | C |
            | :-- | :-: | --: |
            | 1 | 2 | 3 |

            参考 https://example.com 的说明。
            """.trimIndent(),
        )

        listOf("A", "B", "C", "1", "2", "3").forEach { text ->
            compose.onNodeWithText(text).assertExists()
        }
        compose.onNodeWithText("https://example.com", substring = true).assertExists()
    }

    @Test
    fun rendersInlineHtmlWithoutLiteralTags() {
        show("第一行<br>第二行 H<sub>2</sub>O x<sup>2</sup>")

        compose.onNodeWithText("第一行", substring = true).assertExists()
        compose.onAllNodesWithText("<br>", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("<sub>", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("<sup>", substring = true).assertCountEquals(0)
    }

    @Test
    fun rendersInlineImageContent() {
        val png = "data:image/png;base64," +
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
        show("前 ![点]($png) 后")

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("点").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("前", substring = true).assertExists()
    }

    @Test
    fun rendersStreamingContentAfterBackgroundParse() {
        show("## 流式标题\n\n正文内容", streaming = true)

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("流式标题", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("正文内容", substring = true).assertExists()
    }

    @Test
    fun streamingAppendKeepsPreviousText() {
        val content = androidx.compose.runtime.mutableStateOf("已经出现的文字")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MarkdownView(content = content.value, streaming = true)
            }
        }
        compose.onNodeWithText("已经出现的文字").assertExists()

        compose.runOnIdle { content.value = "已经出现的文字，加上新到达的文字" }

        compose.onNodeWithText("已经出现的文字", substring = true).assertExists()
        compose.onNodeWithText("加上新到达的文字", substring = true).assertExists()
    }

    @Test
    fun rendersCodeBlockWithCopyAction() {
        show("```kotlin\nfun answer(): Int = 42\n```")

        compose.onNodeWithText("fun answer(): Int = 42", substring = true).assertExists()
        compose.onNodeWithContentDescription("复制代码").assertExists()
    }
}
