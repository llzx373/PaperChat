package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsNotEnabled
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

    private fun setComposer(
        value: String = "",
        isStreaming: Boolean = false,
        onSend: () -> Unit = {},
        onStop: () -> Unit = {},
        onPickImages: () -> Unit = {},
        supportsTools: Boolean = true,
        online: Boolean = true,
    ) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                Box(Modifier.fillMaxWidth()) {
                    val focusRequester = remember { FocusRequester() }
                    PaperComposer(
                        value = value,
                        onValueChange = {},
                        isStreaming = isStreaming,
                        hasHistory = true,
                        supportsVision = true,
                        supportsTools = supportsTools,
                        online = online,
                        draftAttachments = emptyList(),
                        attachmentsBusy = false,
                        editing = false,
                        experts = emptyList(),
                        activeExpertId = null,
                        allowsAttachments = true,
                        allowsSearch = true,
                        onSelectExpert = {},
                        onManageExperts = {},
                        searchMode = SearchMode.OFF,
                        searchProvider = SearchKind.DEEPSEEK,
                        searchCount = 5,
                        bochaConfigured = false,
                        deepSeekSearchEnabled = true,
                        bochaSearchEnabled = true,
                        onToggleSearch = {},
                        onSelectProvider = {},
                        onSelectCount = {},
                        onPickImages = onPickImages,
                        onTakePhoto = {},
                        onPickDocuments = {},
                        onRemoveAttachment = {},
                        onSend = onSend,
                        onStop = onStop,
                        focusRequester = focusRequester,
                        onFocusStateChanged = {},
                    )
                }
            }
        }
    }

    @Test
    fun sendButtonInvokesCallback() {
        var sent = false
        setComposer(value = "你好", onSend = { sent = true })

        compose.onNodeWithContentDescription("发送").performClick()

        assertThat(sent).isTrue()
    }

    @Test
    fun stopButtonInvokesCallback() {
        var stopped = false
        setComposer(isStreaming = true, onStop = { stopped = true })

        compose.onNodeWithContentDescription("停止").performClick()

        assertThat(stopped).isTrue()
    }

    @Test
    fun inputStaysVisibleWhileStreaming() {
        setComposer(value = "下一句草稿", isStreaming = true)

        compose.onNodeWithText("下一句草稿").assertExists()
        compose.onNodeWithContentDescription("停止").assertExists()
    }

    @Test
    fun attachmentMenuPicksImages() {
        var picked = false
        setComposer(onPickImages = { picked = true })

        compose.onNodeWithContentDescription("添加附件").performClick()
        compose.onNodeWithText("从相册选择").performClick()

        assertThat(picked).isTrue()
    }

    @Test
    fun searchIsHiddenWhenModelDoesNotSupportTools() {
        setComposer(supportsTools = false)

        compose.onNodeWithContentDescription("搜索已关闭").assertDoesNotExist()
    }

    @Test
    fun offlineStateDisablesSendAndExplainsWhy() {
        setComposer(value = "离线草稿", online = false)

        compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
        compose.onNodeWithText("当前无网络，可阅读历史消息").assertExists()
    }
}
