package com.paperchat.feature.experts

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ExpertDraft
import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRule
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test

class ExpertDetailPageTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun customExpertCanToggleClarifyRule() {
        var saved: ExpertDraft? = null
        rule.setContent {
            PaperChatTheme {
                ExpertDetailPage(
                    expert = ExpertEntity(
                        id = "custom",
                        name = "自定义",
                        prompt = "提示词",
                        rules = ExpertRule.DEFAULT_SET,
                        createdAt = 1,
                        updatedAt = 1,
                    ),
                    isNew = false,
                    isDefault = false,
                    error = null,
                    onBack = {},
                    onSave = { saved = it },
                    onSetDefault = {},
                    onDuplicate = {},
                    onDelete = {},
                )
            }
        }

        rule.onNodeWithText("澄清规则").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("澄清规则").performScrollTo().performClick()
        rule.onNodeWithText("保存").performClick()

        rule.waitForIdle()
        assertThat(saved).isNotNull()
        assertThat(ExpertRule.isEnabled(saved!!.rules, ExpertRule.CLARIFY)).isFalse()
    }

    @Test
    fun builtInExpertShowsClarifyRuleAsReadOnlyEnabled() {
        rule.setContent {
            PaperChatTheme {
                ExpertDetailPage(
                    expert = ExpertEntity(
                        id = "builtin",
                        name = "内置",
                        prompt = "提示词",
                        rules = ExpertRule.DEFAULT_SET,
                        builtIn = true,
                        createdAt = 1,
                        updatedAt = 1,
                    ),
                    isNew = false,
                    isDefault = false,
                    error = null,
                    onBack = {},
                    onSave = {},
                    onSetDefault = {},
                    onDuplicate = {},
                    onDelete = {},
                )
            }
        }

        rule.onNodeWithText("澄清规则").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("澄清规则").assertDoesNotExist()
        rule.onAllNodesWithText("已启用").assertCountEquals(ExpertRule.all.size)
    }
}
