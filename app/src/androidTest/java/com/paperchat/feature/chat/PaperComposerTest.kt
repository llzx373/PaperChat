package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
class PaperComposerTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun sendButtonInvokesCallback() {
        var sent = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                Box(Modifier.fillMaxWidth()) {
                    val focusRequester = remember { FocusRequester() }
                    PaperComposer(
                        value = "你好",
                        onValueChange = {},
                        isStreaming = false,
                        hasHistory = true,
                        searchMode = SearchMode.OFF,
                        searchProvider = SearchKind.DEEPSEEK,
                        searchCount = 5,
                        bochaConfigured = false,
                        deepSeekSearchEnabled = true,
                        bochaSearchEnabled = true,
                        activeModelName = "Test",
                        activeModelId = "model",
                        modelOptions = emptyList(),
                        supportsVision = true,
                        draftAttachments = emptyList(),
                        attachmentsBusy = false,
                        editing = false,
                        onToggleSearch = {},
                        onSelectProvider = {},
                        onSelectCount = {},
                        onSelectModel = { _, _ -> },
                        onPickImages = {},
                        onTakePhoto = {},
                        onPickDocuments = {},
                        onRemoveAttachment = {},
                        onSend = { sent = true },
                        onStop = {},
                        focusRequester = focusRequester,
                        onFocusStateChanged = {},
                    )
                }
            }
        }

        compose.onNodeWithContentDescription("发送").performClick()

        assertThat(sent).isTrue()
    }

    @Test
    fun stopButtonInvokesCallback() {
        var stopped = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                val focusRequester = remember { FocusRequester() }
                PaperComposer(
                    value = "",
                    onValueChange = {},
                    isStreaming = true,
                    hasHistory = true,
                    searchMode = SearchMode.OFF,
                    searchProvider = SearchKind.DEEPSEEK,
                    searchCount = 5,
                    bochaConfigured = false,
                    deepSeekSearchEnabled = true,
                    bochaSearchEnabled = true,
                    activeModelName = "Test",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    supportsVision = true,
                    draftAttachments = emptyList(),
                    attachmentsBusy = false,
                    editing = false,
                    onToggleSearch = {},
                    onSelectProvider = {},
                    onSelectCount = {},
                    onSelectModel = { _, _ -> },
                    onPickImages = {},
                    onTakePhoto = {},
                    onPickDocuments = {},
                    onRemoveAttachment = {},
                    onSend = {},
                    onStop = { stopped = true },
                    focusRequester = focusRequester,
                    onFocusStateChanged = {},
                )
            }
        }

        compose.onNodeWithContentDescription("停止").performClick()

        assertThat(stopped).isTrue()
    }

    @Test
    fun attachmentMenuPicksImages() {
        var picked = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                val focusRequester = remember { FocusRequester() }
                PaperComposer(
                    value = "",
                    onValueChange = {},
                    isStreaming = false,
                    hasHistory = false,
                    searchMode = SearchMode.OFF,
                    searchProvider = SearchKind.DEEPSEEK,
                    searchCount = 5,
                    bochaConfigured = false,
                    deepSeekSearchEnabled = true,
                    bochaSearchEnabled = true,
                    activeModelName = "Test",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    supportsVision = true,
                    draftAttachments = emptyList(),
                    attachmentsBusy = false,
                    editing = false,
                    onToggleSearch = {},
                    onSelectProvider = {},
                    onSelectCount = {},
                    onSelectModel = { _, _ -> },
                    onPickImages = { picked = true },
                    onTakePhoto = {},
                    onPickDocuments = {},
                    onRemoveAttachment = {},
                    onSend = {},
                    onStop = {},
                    focusRequester = focusRequester,
                    onFocusStateChanged = {},
                )
            }
        }

        compose.onNodeWithContentDescription("添加附件").performClick()
        compose.onNodeWithText("从相册选择").performClick()

        assertThat(picked).isTrue()
    }

    @Test
    fun searchChipTogglesSearch() {
        var toggled = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                val focusRequester = remember { FocusRequester() }
                PaperComposer(
                    value = "",
                    onValueChange = {},
                    isStreaming = false,
                    hasHistory = false,
                    searchMode = SearchMode.OFF,
                    searchProvider = SearchKind.DEEPSEEK,
                    searchCount = 5,
                    bochaConfigured = false,
                    deepSeekSearchEnabled = true,
                    bochaSearchEnabled = true,
                    activeModelName = "Test",
                    activeModelId = "model",
                    modelOptions = emptyList(),
                    supportsVision = true,
                    draftAttachments = emptyList(),
                    attachmentsBusy = false,
                    editing = false,
                    onToggleSearch = { toggled = true },
                    onSelectProvider = {},
                    onSelectCount = {},
                    onSelectModel = { _, _ -> },
                    onPickImages = {},
                    onTakePhoto = {},
                    onPickDocuments = {},
                    onRemoveAttachment = {},
                    onSend = {},
                    onStop = {},
                    focusRequester = focusRequester,
                    onFocusStateChanged = {},
                )
            }
        }

        compose.onNodeWithText("不搜索").performClick()

        assertThat(toggled).isTrue()
    }
}
