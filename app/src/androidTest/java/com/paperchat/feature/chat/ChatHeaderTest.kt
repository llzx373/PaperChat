package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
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
    fun headingShowsTitleAndModel() {
        compose.setContent {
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

        compose.onNodeWithText("论文阅读").assertIsDisplayed()
        compose.onNodeWithText("deepseek-flash").assertIsDisplayed()
    }

    @Test
    fun searchIconTogglesSearch() {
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

        compose.onNodeWithContentDescription("搜索已关闭").performClick()

        assertThat(toggled).isTrue()
    }
}
