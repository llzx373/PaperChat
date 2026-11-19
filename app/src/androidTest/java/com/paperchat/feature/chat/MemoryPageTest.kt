package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.settings.MemoryText
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** R-09：长期记忆页的开关、编辑、字数、清空确认与自动保存。 */
@RunWith(AndroidJUnit4::class)
class MemoryPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun switchAndEditorAutosaveMemory() {
        var savedEnabled: Boolean? = null
        var savedText: String? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MemoryPage(
                    initial = ChatSettings(),
                    onBack = {},
                    onSave = { enabled, text ->
                        savedEnabled = enabled
                        savedText = text
                    },
                )
            }
        }

        compose.onNodeWithText("在回答中参考我的偏好").assertExists()
        compose.onNodeWithText("例如：称呼、语言、职业、回答偏好").assertExists()
        compose.onNodeWithText("这段内容会随每次对话请求发送给当前模型供应商，只保存在本机与备份中。")
            .assertExists()

        compose.onNodeWithContentDescription("在回答中参考我的偏好").performClick()
        compose.waitUntil(timeoutMillis = 3_000) { savedEnabled == true }

        compose.onNodeWithTag("memory-editor").performTextInput("称呼我老师")
        compose.waitUntil(timeoutMillis = 3_000) { savedText == "称呼我老师" }
        assertEquals(true, savedEnabled)
        assertEquals("称呼我老师", savedText)
    }

    @Test
    fun counterShowsCharactersAndTokenEstimate() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MemoryPage(
                    initial = ChatSettings(memoryText = "称呼我老师"),
                    onBack = {},
                    onSave = { _, _ -> },
                )
            }
        }

        compose.onNodeWithTag("memory-counter").assertTextContains("5 / 4,000 字", substring = true)
        compose.onNodeWithTag("memory-counter").assertTextContains("tokens", substring = true)

        compose.onNodeWithTag("memory-editor").performTextReplacement("称呼我老师，用简体中文")
        compose.waitForIdle()
        compose.onNodeWithTag("memory-counter").assertTextContains("11 / 4,000 字", substring = true)
    }

    @Test
    fun editorClampsInputToFourThousandCharactersAndShowsNotice() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MemoryPage(
                    initial = ChatSettings(),
                    onBack = {},
                    onSave = { _, _ -> },
                )
            }
        }

        compose.onNodeWithTag("memory-editor")
            .performTextInput("偏".repeat(MemoryText.MAX_CHARS + 200))
        compose.waitForIdle()

        compose.onNodeWithText("最多 4,000 字").assertExists()
        compose.onNodeWithTag("memory-counter").assertTextContains(
            "${MemoryText.MAX_CHARS} / 4,000 字",
            substring = true,
        )
    }

    @Test
    fun clearAsksForConfirmationBeforeErasing() {
        var savedText: String? = "称呼我老师"
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MemoryPage(
                    initial = ChatSettings(memoryText = "称呼我老师"),
                    onBack = {},
                    onSave = { _, text -> savedText = text },
                )
            }
        }

        compose.onNodeWithText("清空").performClick()
        compose.onNodeWithText("清空长期记忆？").assertExists()
        compose.onNodeWithText("此操作不可撤销。").assertExists()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("清空长期记忆？").assertDoesNotExist()
        compose.onNodeWithTag("memory-editor").assertTextContains("称呼我老师", substring = true)

        compose.onNodeWithText("清空").performClick()
        compose.onNodeWithText("清空长期记忆？").assertExists()
        compose.onNode(hasText("清空") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(timeoutMillis = 3_000) { savedText == "" }
        compose.onNodeWithText("例如：称呼、语言、职业、回答偏好").assertExists()
        compose.onNodeWithTag("memory-counter").assertTextContains("0 / 4,000 字", substring = true)
    }

    @Test
    fun switchStateFromSettingsIsReflected() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MemoryPage(
                    initial = ChatSettings(memoryEnabled = true, memoryText = "称呼我老师"),
                    onBack = {},
                    onSave = { _, _ -> },
                )
            }
        }

        compose.onNodeWithContentDescription("在回答中参考我的偏好").assertIsOn()
        compose.onNodeWithContentDescription("在回答中参考我的偏好").performClick()
        compose.onNodeWithContentDescription("在回答中参考我的偏好").assertIsOff()
    }
}
