package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 上下文与澄清页：从设置页拆出的压缩 / 澄清两组，行为与拆分前一致。
 */
@RunWith(AndroidJUnit4::class)
class ContextSettingsPageTest {

    @get:Rule
    val compose = createComposeRule()

    private fun SetContextPage(
        initial: ChatSettings = ChatSettings(),
        onSave: (ChatSettings) -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme {
                ContextSettingsPage(
                    initial = initial,
                    enabledModels = emptyList(),
                    onBack = onBack,
                    onSave = onSave,
                )
            }
        }
    }

    @Test
    fun clarifySettingsExposeModeLimitAndPrompt() {
        var saved: ChatSettings? = null
        SetContextPage(initial = ChatSettings(clarifyMaxQuestions = 7), onSave = { saved = it })

        compose.onNodeWithText("直接回答").assertDoesNotExist()
        compose.onNodeWithText("每轮问题上限").performScrollTo()
        compose.onNodeWithText("智能判断").assertIsSelected()
        compose.onNodeWithText("每轮必问").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("每轮必问").assertIsSelected()
        compose.onNodeWithText("7 题").performScrollTo().assertExists()
        compose.waitUntil(timeoutMillis = 5_000) {
            saved?.clarifyMode == ClarifyMode.ALWAYS && saved?.clarifyMaxQuestions == 7
        }
        assertEquals(ClarifyMode.ALWAYS, saved?.clarifyMode)
        assertEquals(7, saved?.clarifyMaxQuestions)
        compose.onNodeWithText("澄清提示词").performScrollTo().assertExists()
        compose.onNodeWithText("判定模型").performScrollTo().performClick()
        compose.onAllNodesWithText("跟随当前会话模型").assertCountEquals(2)
        compose.onNodeWithText("取消").performClick()
    }

    @Test
    fun compactSettingsCanBeDisabledAndModelSelected() {
        var saved: ChatSettings? = null
        SetContextPage(onSave = { saved = it })

        compose.onNodeWithContentDescription("自动压缩上下文").performScrollTo().performClick()
        compose.onNodeWithText("压缩模型").performScrollTo().performClick()
        compose.onAllNodesWithText("跟随当前会话模型").assertCountEquals(2)
        compose.onNodeWithText("取消").performClick()
        compose.waitUntil(timeoutMillis = 2_000) { saved?.autoCompactEnabled == false }

        assertEquals(false, saved?.autoCompactEnabled)
        assertEquals(8, saved?.compactRecentMessages)
        assertEquals("", saved?.compactModelId)
    }

    @Test
    fun backLeavesThePage() {
        var backs = 0
        SetContextPage(onBack = { backs++ })

        compose.onNodeWithContentDescription("返回").performClick()
        assertEquals(1, backs)
    }
}
