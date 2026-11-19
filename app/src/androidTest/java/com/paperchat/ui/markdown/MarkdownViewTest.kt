package com.paperchat.ui.markdown

import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
    fun rendersBlockMathWithCopyAndAccessibilitySource() {
        show("${'$'}${'$'}\\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}${'$'}${'$'}")

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("数学公式：", substring = true)
                .fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("公式渲染中…").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription(
            "数学公式：\\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}",
        ).assertExists()
        compose.onNodeWithContentDescription("公式操作").assertExists()
        compose.onAllNodesWithText("公式渲染中…").assertCountEquals(0)
        compose.onAllNodesWithText("\\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}")
            .assertCountEquals(0)
    }

    @Test
    fun nativeRendererProducesNonTransparentFormulaBitmap() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        listOf(
            "\\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}",
            "\\begin{matrix} a & b \\\\ c & d \\end{matrix}",
            "x_i^2 + y_i^2",
            "\\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}",
            "\\begin{cases} x + 1, & x \\geq 0 \\\\ 0, & x < 0 \\end{cases}",
        ).forEach { latex ->
            val rendered = kotlinx.coroutines.runBlocking {
                renderMath(context, latex, 48f, android.graphics.Color.BLACK, true)
            }
            val pixels = IntArray(rendered.bitmap.width * rendered.bitmap.height)
            rendered.bitmap.getPixels(pixels, 0, rendered.bitmap.width, 0, 0, rendered.bitmap.width, rendered.bitmap.height)

            com.google.common.truth.Truth.assertThat(rendered.bitmap.width).isGreaterThan(0)
            com.google.common.truth.Truth.assertThat(pixels.any { it ushr 24 != 0 }).isTrue()
        }
    }

    @Test
    fun nativeRendererSupportsAllPaperTones() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.paperchat.data.settings.PaperTone.all.forEach { tone ->
            val rendered = kotlinx.coroutines.runBlocking {
                renderMath(
                    context,
                    "x_i^2 + \\frac{1}{2}",
                    48f,
                    com.paperchat.ui.theme.paperColorsFor(tone, false).ink.toArgb(),
                    true,
                )
            }
            val pixels = IntArray(rendered.bitmap.width * rendered.bitmap.height)
            rendered.bitmap.getPixels(pixels, 0, rendered.bitmap.width, 0, 0, rendered.bitmap.width, rendered.bitmap.height)
            com.google.common.truth.Truth.assertThat(pixels.any { it ushr 24 != 0 }).isTrue()
        }
    }

    @Test
    fun copiesBlockMathLatexSource() {
        var clipboard: android.content.ClipboardManager? = null
        compose.setContent {
            clipboard = androidx.compose.ui.platform.LocalContext.current
                .getSystemService(android.content.ClipboardManager::class.java)
            PaperChatTheme(motionScale = 0f) {
                MarkdownView("${'$'}${'$'}\\frac{1}{2}${'$'}${'$'}")
            }
        }

        compose.runOnIdle {
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("probe", "clipboard_probe"))
            com.google.common.truth.Truth.assertThat(
                clipboard?.primaryClip?.getItemAt(0)?.text?.toString(),
            ).isEqualTo("clipboard_probe")
        }

        compose.onNodeWithContentDescription("公式操作")
            .performClick()
        compose.onNodeWithText("复制公式源码").performClick()

        compose.onNodeWithText("已复制").assertExists()
        compose.runOnIdle {
            com.google.common.truth.Truth.assertThat(
                clipboard?.primaryClip?.getItemAt(0)?.text?.toString(),
            ).isEqualTo("\\frac{1}{2}")
        }
    }

    @Test
    fun rendersInlineMathWithSurroundingTextAndTalkBackSource() {
        show("圆的面积 ${'$'}S = \\pi r^2${'$'}，其中 ${'$'}r${'$'} 是半径。")

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("数学公式：S = \\pi r^2", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("数学公式：r", substring = true).assertExists()
        compose.onNodeWithContentDescription("圆的面积", substring = true).assertExists()
    }

    @Test
    fun invalidMathFallsBackToLatexSource() {
        show("${'$'}${'$'}\\definitelynotacommand{x}${'$'}${'$'}")

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("\\definitelynotacommand{x}")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("公式操作").assertExists()
    }

    @Test
    fun wideMathCanScrollAndSupportsLargeTextAndDarkTheme() {
        compose.setContent {
            PaperChatTheme(darkTheme = true, paperTone = "morning", fontScale = 2f, motionScale = 0f) {
                MarkdownView("${'$'}${'$'}\\sum_{i=1}^{100} \\frac{a_i + b_i + c_i + d_i}{\\sqrt{x_i^2 + y_i^2}}${'$'}${'$'}")
            }
        }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("数学公式：", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("数学公式：", substring = true)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
    }

    @Test
    fun streamingMathAppearsOnlyAfterClosingDelimiter() {
        val content = androidx.compose.runtime.mutableStateOf("计算 ${'$'}${'$'}\\frac{1}{2")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MarkdownView(content = content.value, streaming = true)
            }
        }
        compose.onNodeWithContentDescription("数学公式：", substring = true).assertDoesNotExist()

        compose.runOnIdle { content.value = "计算 ${'$'}${'$'}\\frac{1}{2}${'$'}${'$'}" }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("数学公式：\\frac{1}{2}", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun mixedLongAnswerRendersFiftyOfflineFormulas() {
        val content = buildString {
            append("| 项目 | 值 |\n| --- | --- |\n| 数列 | 50 |\n\n")
            append("```text\noffline math\n```\n\n")
            repeat(50) { index ->
                append("第 $index 项 ${'$'}x_{$index} = \\frac{$index}{2}${'$'}。\n\n")
            }
            append("${'$'}${'$'}\\begin{cases} x + 1, & x \\geq 0 \\\\ 0, & x < 0 \\end{cases}${'$'}${'$'}")
        }
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.verticalScroll(
                        androidx.compose.foundation.rememberScrollState(),
                    ),
                ) {
                    MarkdownView(content)
                }
            }
        }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("数学公式：", substring = true)
                .fetchSemanticsNodes().size >= 51
        }
        compose.onNodeWithText("offline math", substring = true).assertExists()
        compose.onNodeWithContentDescription("公式操作")
            .performScrollTo()
            .assertExists()
    }

    @Test
    fun rendersCodeBlockWithCopyAction() {
        show("```kotlin\nfun answer(): Int = 42\n```")

        compose.onNodeWithText("fun answer(): Int = 42", substring = true).assertExists()
        compose.onNodeWithContentDescription("复制代码").assertExists()
    }

    @Test
    fun rendersMermaidDiagramBlock() {
        show(
            """
            ```mermaid
            flowchart LR
              A[开始] --> B[结束]
            ```
            """.trimIndent(),
        )

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription("Mermaid 图表")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Mermaid 图表").assertExists()
        compose.onNodeWithContentDescription("Mermaid 图表操作")
            .performClick()
        compose.onNodeWithText("复制源码").assertExists()
        compose.onNodeWithText("存为图片").assertExists()
    }
}
