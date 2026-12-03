package com.paperchat.feature.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRule
import com.paperchat.data.SearchMode
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatHeaderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun headingShowsTitleAndModelAndOpensConversationSettings() {
        var opened = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatHeading(
                    title = "论文阅读",
                    activeModelName = "deepseek-flash",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    onSelectModel = { _, _ -> },
                    onOpenConversationSettings = { opened = true },
                )
            }
        }

        compose.onNodeWithText("论文阅读").assertIsDisplayed()
        compose.onNodeWithContentDescription("选择模型，当前 deepseek-flash").assertIsDisplayed()
        compose.onNodeWithContentDescription("对话设置").performClick()

        assertThat(opened).isTrue()
    }

    @Test
    fun modelMenuSelectsReasoningEffort() {
        var selected: String? = "unset"
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatHeading(
                    title = "论文阅读",
                    activeModelName = "deepseek-reasoner",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    onSelectModel = { _, _ -> },
                    reasoningEffort = "medium",
                    supportsReasoningEffort = true,
                    onSelectReasoningEffort = { selected = it },
                )
            }
        }

        compose.onNodeWithContentDescription("选择模型，当前 deepseek-reasoner").performClick()
        compose.onNodeWithText("思考强度").assertIsDisplayed()
        compose.onNodeWithText("高").performClick()

        assertThat(selected).isEqualTo("high")
    }

    @Test
    fun reasoningTrackClearsOverrideWithDefaultChip() {
        var selected: String? = "unset"
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatHeading(
                    title = "论文阅读",
                    activeModelName = "deepseek-reasoner",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    onSelectModel = { _, _ -> },
                    reasoningEffort = "high",
                    inheritedReasoningEffort = "low",
                    supportsReasoningEffort = true,
                    onSelectReasoningEffort = { selected = it },
                )
            }
        }

        compose.onNodeWithContentDescription("选择模型，当前 deepseek-reasoner").performClick()
        compose.onNodeWithText("默认").performClick()

        assertThat(selected).isNull()
    }

    @Test
    fun reasoningTrackHiddenWhenModelDoesNotSupportIt() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatHeading(
                    title = "论文阅读",
                    activeModelName = "deepseek-reasoner",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    onSelectModel = { _, _ -> },
                )
            }
        }

        compose.onNodeWithContentDescription("选择模型，当前 deepseek-reasoner").performClick()
        compose.onNodeWithText("思考强度").assertDoesNotExist()
    }

    @Test
    fun expertLabelShowsActiveExpertAndOpensMenu() {
        var selected: String? = "unset"
        val expert = ExpertEntity(
            id = "expert",
            name = "翻译",
            description = "",
            prompt = "只输出译文。",
            rules = ExpertRule.DEFAULT_SET,
            builtIn = true,
            sortOrder = 0,
            createdAt = 0L,
            updatedAt = 0L,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatHeading(
                    title = "论文阅读",
                    activeModelName = "deepseek-flash",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    onSelectModel = { _, _ -> },
                    activeExpert = expert,
                    experts = listOf(expert),
                    onSelectExpert = { selected = it },
                    onManageExperts = {},
                )
            }
        }

        compose.onNodeWithText("翻译").assertIsDisplayed()
        compose.onNodeWithContentDescription("选择专家").performClick()
        compose.onNodeWithText("不使用专家").performClick()

        assertThat(selected).isNull()
    }

    @Test
    fun headingKeepsAllSelectorsAtLargeFontScale() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                PaperChatTheme(motionScale = 0f) {
                    ChatHeading(
                        title = "论文阅读",
                        activeModelName = "deepseek-flash",
                        activeModelId = "model",
                        modelOptions = emptyList(),
                        onSelectModel = { _, _ -> },
                    )
                }
            }
        }

        compose.onNodeWithText("论文阅读").assertIsDisplayed()
        compose.onNodeWithText("专家").assertIsDisplayed()
        val modelButton = compose.onNodeWithContentDescription("选择模型，当前 deepseek-flash")
        modelButton.assertIsDisplayed()
        val modelBounds = modelButton.getUnclippedBoundsInRoot()
        assertThat((modelBounds.right - modelBounds.left).value).isAtMost(48f)
    }

    @Test
    fun disabledHeadingDoesNotOpenExpertOrModelMenus() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ChatHeading(
                    title = "论文阅读",
                    activeModelName = "deepseek-flash",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    onSelectModel = { _, _ -> },
                    enabled = false,
                )
            }
        }

        compose.onNodeWithText("专家").performClick()
        compose.onNodeWithText("管理专家…").assertDoesNotExist()

        compose.onNodeWithContentDescription("选择模型，当前 deepseek-flash").performClick()
        compose.onNodeWithText("还没有启用模型").assertDoesNotExist()
    }

    @Test
    fun searchSettingsUseSwitchToToggleSearch() {
        var toggled = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                SearchAction(
                    searchMode = SearchMode.OFF,
                    provider = SearchKind.DEEPSEEK,
                    count = 5,
                    bochaConfigured = false,
                    deepSeekSearchEnabled = true,
                    bochaSearchEnabled = true,
                    onToggleSearch = { toggled = true },
                    onSelectProvider = {},
                    onSelectCount = {},
                )
            }
        }

        compose.onNodeWithContentDescription("搜索设置，当前已关闭").performClick()
        compose.onNodeWithText("搜索服务").assertIsDisplayed()
        compose.onNodeWithText("返回条目").assertIsDisplayed()
        compose.onNodeWithContentDescription("搜索开关").performClick()

        assertThat(toggled).isTrue()
        compose.onNodeWithText("搜索服务").assertIsDisplayed()
    }
}
