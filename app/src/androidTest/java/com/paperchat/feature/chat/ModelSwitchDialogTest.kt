package com.paperchat.feature.chat

import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.EnabledModel
import com.paperchat.data.ModelEntity
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModelSwitchDialogTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun incompatibleModelShowsReasonAndIsNotClickable() {
        var selected: Pair<String, String>? = null
        val options = ModelSwitchRules.planOptions(
            models = listOf(
                model(id = "text", displayName = "纯文本模型", supportsVision = false),
                model(id = "vision", displayName = "视觉模型", supportsVision = true),
            ),
            currentModelId = "text",
            historyHasImages = true,
            searchActive = false,
            estimatedHistoryTokens = 0,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelSwitchDialog(
                    options = options,
                    loading = false,
                    error = null,
                    onDismiss = {},
                    onSelect = { providerId, modelId -> selected = providerId to modelId },
                    onOpenSettings = {},
                )
            }
        }

        compose.onNodeWithText(ModelSwitchRules.DIALOG_TITLE).assertExists()
        compose.onNodeWithText(ModelSwitchRules.BLOCK_NEEDS_VISION).assertExists()
        compose.onNodeWithTag("model-switch-row-text").assertIsNotEnabled()
        compose.onNodeWithTag("model-switch-row-vision").assertIsEnabled()

        compose.onNodeWithTag("model-switch-row-text").performClick()
        assertThat(selected).isNull()

        compose.onNodeWithTag("model-switch-row-vision").performClick()
        assertThat(selected).isEqualTo("provider-供应商" to "vision")
    }

    @Test
    fun currentModelIsMarkedAsSelected() {
        val options = ModelSwitchRules.planOptions(
            models = listOf(
                model(id = "current", displayName = "当前模型"),
                model(id = "other", displayName = "其他模型"),
            ),
            currentModelId = "current",
            historyHasImages = false,
            searchActive = false,
            estimatedHistoryTokens = 0,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelSwitchDialog(
                    options = options,
                    loading = false,
                    error = null,
                    onDismiss = {},
                    onSelect = { _, _ -> },
                    onOpenSettings = {},
                )
            }
        }

        compose.onNodeWithTag("model-switch-row-current")
            .assertContentDescriptionContains("已选中", substring = true)
        compose.onNodeWithTag("model-switch-row-other")
            .assertContentDescriptionContains("其他模型", substring = true)
    }

    @Test
    fun toolAndContextWarningsDoNotBlockSelection() {
        val options = ModelSwitchRules.planOptions(
            models = listOf(
                model(
                    id = "small",
                    displayName = "小窗口模型",
                    contextWindow = 4_000,
                    supportsTools = false,
                ),
            ),
            currentModelId = null,
            historyHasImages = false,
            searchActive = true,
            estimatedHistoryTokens = 20_000,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelSwitchDialog(
                    options = options,
                    loading = false,
                    error = null,
                    onDismiss = {},
                    onSelect = { _, _ -> },
                    onOpenSettings = {},
                )
            }
        }

        compose.onNodeWithText(ModelSwitchRules.NOTICE_SEARCH_UNAVAILABLE).assertExists()
        compose.onNodeWithText(ModelSwitchRules.NOTICE_CONTEXT_TIGHT).assertExists()
        compose.onNodeWithTag("model-switch-row-small").assertIsEnabled()
    }

    @Test
    fun cancelClosesDialogWithoutSelecting() {
        var dismissed = false
        var selected: Pair<String, String>? = null
        val options = ModelSwitchRules.planOptions(
            models = listOf(model(id = "a", displayName = "模型甲")),
            currentModelId = null,
            historyHasImages = false,
            searchActive = false,
            estimatedHistoryTokens = 0,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelSwitchDialog(
                    options = options,
                    loading = false,
                    error = null,
                    onDismiss = { dismissed = true },
                    onSelect = { providerId, modelId -> selected = providerId to modelId },
                    onOpenSettings = {},
                )
            }
        }

        compose.onNodeWithText("取消").performClick()

        assertThat(dismissed).isTrue()
        assertThat(selected).isNull()
    }

    @Test
    fun emptyListShowsLoadingOrSettingsEntry() {
        var settingsOpened = false

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelSwitchDialog(
                    options = emptyList(),
                    loading = false,
                    error = null,
                    onDismiss = {},
                    onSelect = { _, _ -> },
                    onOpenSettings = { settingsOpened = true },
                )
            }
        }

        compose.onNodeWithText("暂无可用模型").assertExists()
        compose.onNodeWithText("去设置").performClick()
        assertThat(settingsOpened).isTrue()
    }

    @Test
    fun loadingStateShowsLoadingHint() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelSwitchDialog(
                    options = emptyList(),
                    loading = true,
                    error = null,
                    onDismiss = {},
                    onSelect = { _, _ -> },
                    onOpenSettings = {},
                )
            }
        }

        compose.onNodeWithText("正在加载模型…").assertExists()
    }

    @Test
    fun inlineErrorIsShown() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelSwitchDialog(
                    options = emptyList(),
                    loading = true,
                    error = "模型不可用，请重新选择",
                    onDismiss = {},
                    onSelect = { _, _ -> },
                    onOpenSettings = {},
                )
            }
        }

        compose.onNodeWithTag("model-switch-error").assertExists()
        compose.onNodeWithText(ModelSwitchRules.DIALOG_FOOTNOTE).assertExists()
    }

    private fun model(
        id: String,
        displayName: String,
        providerName: String = "供应商",
        contextWindow: Int = 128_000,
        supportsVision: Boolean = false,
        supportsTools: Boolean = true,
        supportsReasoning: Boolean = false,
    ) = EnabledModel(
        model = ModelEntity(
            id = id,
            providerId = "provider-$providerName",
            apiName = id,
            displayName = displayName,
            enabled = true,
            available = true,
            hidden = false,
            contextWindow = contextWindow,
            supportsVision = supportsVision,
            supportsTools = supportsTools,
            supportsReasoning = supportsReasoning,
            createdAt = 1,
            updatedAt = 1,
        ),
        providerName = providerName,
        providerProtocol = "openai",
    )
}
