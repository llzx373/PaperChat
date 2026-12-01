package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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
        onOpenContextUsage: () -> Unit = {},
        onNewChat: () -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                Box(Modifier.fillMaxWidth()) {
                    val focusRequester = remember { FocusRequester() }
                    var input by remember { mutableStateOf(value) }
                    PaperComposer(
                        value = input,
                        onValueChange = { input = it },
                        isStreaming = isStreaming,
                        hasHistory = true,
                        supportsVision = true,
                        supportsTools = supportsTools,
                        online = online,
                        draftAttachments = emptyList(),
                        attachmentsBusy = false,
                        editing = false,
                        allowsAttachments = true,
                        allowsSearch = true,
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
                        onNewChat = onNewChat,
                        onSend = onSend,
                        onStop = onStop,
                        focusRequester = focusRequester,
                        onFocusStateChanged = {},
                        onOpenContextUsage = onOpenContextUsage,
                    )
                }
            }
        }
    }

    private fun assertActionsBesideInput(text: String) {
        val inputBounds = compose.onNodeWithText(text).getUnclippedBoundsInRoot()
        val attachmentBounds = compose.onNodeWithContentDescription("添加附件")
            .getUnclippedBoundsInRoot()
        val searchBounds = compose.onNodeWithContentDescription("搜索设置，当前已关闭")
            .getUnclippedBoundsInRoot()

        assertThat(attachmentBounds.left).isAtLeast(inputBounds.right)
        assertThat(searchBounds.left).isAtLeast(inputBounds.right)
    }

    private fun assertActionsAboveInput(text: String) {
        val inputBounds = compose.onNodeWithText(text).getUnclippedBoundsInRoot()
        val attachmentBounds = compose.onNodeWithContentDescription("添加附件")
            .getUnclippedBoundsInRoot()
        val searchBounds = compose.onNodeWithContentDescription("搜索设置，当前已关闭")
            .getUnclippedBoundsInRoot()

        assertThat(attachmentBounds.bottom).isAtMost(inputBounds.top)
        assertThat(searchBounds.bottom).isAtMost(inputBounds.top)
    }

    @Test
    fun singleLineKeepsActionsBesideInput() {
        setComposer(value = "一行输入")

        assertActionsBesideInput("一行输入")
    }

    @Test
    fun multipleLinesMoveActionsAboveInput() {
        setComposer(value = "第一行\n第二行")

        assertActionsAboveInput("第一行\n第二行")
    }

    @Test
    fun wrappedTextMovesActionsAboveInput() {
        val text = "这是一段会自动换行的长文本".repeat(12)
        setComposer(value = text)

        assertActionsAboveInput(text)
    }

    @Test
    fun returningToSingleLineRestoresSideActions() {
        setComposer(value = "第一行\n第二行")

        compose.onNodeWithText("第一行\n第二行").performTextReplacement("一行输入")

        assertActionsBesideInput("一行输入")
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

        compose.onNodeWithContentDescription("搜索设置，当前已关闭").assertDoesNotExist()
    }

    @Test
    fun contextRingSitsRightOfSearchAndOpens() {
        var opened = false
        setComposer(value = "一行输入", onOpenContextUsage = { opened = true })

        val searchBounds = compose.onNodeWithContentDescription("搜索设置，当前已关闭")
            .getUnclippedBoundsInRoot()
        val ring = compose.onNodeWithContentDescription("上下文预算已用 0%，点击查看用量详情")
        val ringBounds = ring.getUnclippedBoundsInRoot()

        assertThat(ringBounds.left).isAtLeast(searchBounds.right)
        ring.performClick()
        assertThat(opened).isTrue()
    }

    @Test
    fun newChatButtonSitsLeftOfInputAndInvokesCallback() {
        var newChat = false
        setComposer(value = "一行输入", onNewChat = { newChat = true })

        val inputBounds = compose.onNodeWithText("一行输入").getUnclippedBoundsInRoot()
        val button = compose.onNodeWithContentDescription("新对话")
        val buttonBounds = button.getUnclippedBoundsInRoot()

        assertThat(buttonBounds.right).isAtMost(inputBounds.left)
        button.performClick()
        assertThat(newChat).isTrue()
    }

    @Test
    fun offlineStateDisablesSendAndExplainsWhy() {
        setComposer(value = "离线草稿", online = false)

        compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
        compose.onNodeWithText("当前无网络，可阅读历史消息").assertExists()
    }
}
