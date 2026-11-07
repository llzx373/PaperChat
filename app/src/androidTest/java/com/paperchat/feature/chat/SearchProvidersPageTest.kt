package com.paperchat.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchProvidersPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun disablingDeepSeekFallsBackToBochaOnSave() {
        var saved: ChatSettings? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                SearchProvidersPage(
                    initial = ChatSettings(
                        bochaApiKey = "bocha-key",
                        searchProvider = SearchKind.DEEPSEEK.id,
                        deepSeekSearchEnabled = true,
                        bochaSearchEnabled = true,
                    ),
                    testState = SearchTestState.Idle,
                    onBack = {},
                    onSave = { saved = it },
                    onTest = {},
                )
            }
        }

        compose.onNodeWithContentDescription("启用 DeepSeek 搜索")
            .performClick()
        compose.onNodeWithText("保存").performClick()

        assertThat(saved).isNotNull()
        assertThat(saved!!.deepSeekSearchEnabled).isFalse()
        assertThat(saved!!.searchProvider).isEqualTo(SearchKind.BOCHA.id)
    }

    @Test
    fun bothProvidersCanBeDisabled() {
        var saved: ChatSettings? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                SearchProvidersPage(
                    initial = ChatSettings(
                        bochaApiKey = "bocha-key",
                        searchProvider = SearchKind.DEEPSEEK.id,
                        deepSeekSearchEnabled = true,
                        bochaSearchEnabled = true,
                    ),
                    testState = SearchTestState.Idle,
                    onBack = {},
                    onSave = { saved = it },
                    onTest = {},
                )
            }
        }

        compose.onNodeWithContentDescription("启用 DeepSeek 搜索")
            .performClick()
        compose.onNodeWithContentDescription("启用 Bocha 搜索")
            .performScrollTo()
            .performClick()
        compose.onNodeWithText("保存").performClick()

        assertThat(saved).isNotNull()
        assertThat(saved!!.deepSeekSearchEnabled).isFalse()
        assertThat(saved!!.bochaSearchEnabled).isFalse()
    }
}
