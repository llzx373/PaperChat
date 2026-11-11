package com.paperchat.feature.chat

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.GenerationOverrides
import com.paperchat.network.ProviderProtocol
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GenerationParamsEditorTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun savesNumericParametersAndPreservesReasoningEffort() {
        var saved: GenerationOverrides? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                GenerationParamsEditor(
                    initial = GenerationOverrides(reasoningEffort = "high"),
                    protocol = ProviderProtocol.OPENAI.id,
                    modelSupportsReasoning = true,
                    onSave = { saved = it },
                )
            }
        }

        compose.onAllNodes(hasSetTextAction()).get(0).performTextInput("1.1")
        compose.onAllNodes(hasSetTextAction()).get(1).performTextInput("0.4")
        compose.onAllNodes(hasSetTextAction()).get(3).performTextInput("5000")
        compose.onNodeWithText("保存参数").performClick()

        assertThat(saved?.temperature).isEqualTo(1.1f)
        assertThat(saved?.topP).isEqualTo(0.4f)
        assertThat(saved?.maxOutputTokens).isEqualTo(5000)
        assertThat(saved?.reasoningEffort).isEqualTo("high")
    }

    @Test
    fun restoreDefaultsReturnsEmptyOverrides() {
        var saved: GenerationOverrides? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                GenerationParamsEditor(
                    initial = GenerationOverrides(temperature = 1.2f),
                    protocol = ProviderProtocol.OPENAI.id,
                    modelSupportsReasoning = false,
                    onSave = { saved = it },
                )
            }
        }

        compose.onNodeWithText("恢复默认").performClick()

        assertThat(saved?.isEmpty()).isTrue()
    }

    @Test
    fun conversationSettingsSavesTitleAndParametersTogether() {
        var savedTitle: String? = null
        var saved: GenerationOverrides? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ConversationSettingsDialog(
                    initialTitle = "论文阅读",
                    initial = GenerationOverrides(),
                    protocol = ProviderProtocol.OPENAI.id,
                    modelSupportsReasoning = false,
                    onDismiss = {},
                    onSave = { title, overrides ->
                        savedTitle = title
                        saved = overrides
                    },
                )
            }
        }

        compose.onNodeWithText("论文阅读").performTextInput("精读")
        compose.onAllNodes(hasSetTextAction()).get(1).performTextInput("1.1")
        compose.onNodeWithText("保存").performClick()

        assertThat(savedTitle).isEqualTo("精读论文阅读")
        assertThat(saved?.temperature).isEqualTo(1.1f)
    }
}
