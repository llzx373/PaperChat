package com.paperchat.feature.chat

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.CitationEntity
import com.paperchat.data.MessageBranchInfo
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.data.usage.MessageUsage
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageItemTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun assistantMessageShowsSourcesAndAiLabel() {
        val message = MessageEntity(
            id = "assistant",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "这是回答。[1]",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        val citation = CitationEntity(
            id = "citation",
            messageId = "assistant",
            idx = 1,
            title = "来源标题",
            url = "https://example.com",
            domain = "example.com",
            snippet = "来源摘要",
            provider = "deepseek",
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = listOf(citation),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                )
            }
        }

        compose.onNodeWithText("[1] 来源标题").assertExists()
        compose.onNodeWithText("内容由 AI 生成，请自行核实").assertExists()
        compose.onNodeWithText("来源 · 1").assertExists()
    }

    @Test
    fun userMessageShowsDocumentAttachmentAndOpensIt() {
        var opened: AttachmentEntity? = null
        val attachment = AttachmentEntity(
            id = "attachment",
            messageId = "user",
            kind = AttachmentKind.DOCUMENT,
            fileName = "论文.pdf",
            mimeType = "application/pdf",
            sizeBytes = 2048,
            localPath = "/tmp/论文.pdf",
            extractedText = "论文正文",
            createdAt = 1,
        )
        val message = MessageEntity(
            id = "user",
            conversationId = "c",
            role = MessageRole.USER,
            content = "看看这个",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = listOf(attachment),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = { opened = it },
                )
            }
        }

        compose.onNodeWithText("论文.pdf").assertExists()
        val rootBounds = compose.onRoot().getUnclippedBoundsInRoot()
        val messageBounds = compose.onNodeWithTag("user-message-user").getUnclippedBoundsInRoot()
        assertThat(messageBounds.right.value).isEqualTo(rootBounds.right.value)
        assertThat(
            (messageBounds.right - messageBounds.left).value /
                (rootBounds.right - rootBounds.left).value,
        ).isAtMost(0.79f)
        compose.onNodeWithText("论文.pdf").performClick()

        assertThat(opened).isEqualTo(attachment)
    }

    @Test
    fun branchSwitcherShowsPositionAndHonorsEnabledState() {
        var selected: String? = null
        val message = MessageEntity(
            id = "assistant-2",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "第二个回答",
            createdAt = 2,
            parentId = "user",
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    branchInfo = MessageBranchInfo(
                        index = 1,
                        count = 3,
                        previousId = "assistant-1",
                        nextId = "assistant-3",
                    ),
                    branchSwitchEnabled = false,
                    onSwitchBranch = { selected = it },
                )
            }
        }

        compose.onNodeWithText("2 / 3").assertExists()
        compose.onNodeWithContentDescription("下一个分支").assertIsNotEnabled()
        assertThat(selected).isNull()
    }

    @Test
    fun reasoningIsCollapsedByDefaultAndExpandsOnTap() {
        val message = MessageEntity(
            id = "assistant-reasoning",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "最终回答",
            reasoning = "先读题，再作答。",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                )
            }
        }

        compose.onNodeWithText("思考过程").assertExists()
        compose.onNodeWithText("先读题，再作答。").assertDoesNotExist()

        compose.onNodeWithTag("reasoning-toggle").performClick()

        compose.onNodeWithText("先读题，再作答。").assertExists()
    }

    @Test
    fun userMessageMenuOpensOnLongPressOnly() {
        val message = MessageEntity(
            id = "user-menu",
            conversationId = "c",
            role = MessageRole.USER,
            content = "问题",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                )
            }
        }

        // 单击留给滚动 / 阅读：点气泡不再弹菜单，避免误触。
        compose.onNodeWithTag("user-message-user-menu").performClick()
        compose.onNodeWithText("编辑并重发").assertDoesNotExist()

        // 语义里没有「点击」，读屏不会把气泡读成可点击；长按动作带 label，读屏能发现。
        val config = compose.onNodeWithTag("user-message-user-menu").fetchSemanticsNode().config
        assertThat(config.getOrNull(SemanticsActions.OnClick)).isNull()
        assertThat(config[SemanticsActions.OnLongClick].label).isEqualTo("打开消息操作")

        // 长按（读屏的操作菜单走的就是这条语义动作）打开「复制 / 引用 / 编辑并重发」。
        compose.onNodeWithTag("user-message-user-menu")
            .performSemanticsAction(SemanticsActions.OnLongClick)
        compose.onNodeWithText("编辑并重发").assertExists()
    }

    @Test
    fun copyingUserMessageShowsInlineHint() {
        var clipboard: android.content.ClipboardManager? = null
        val message = MessageEntity(
            id = "user-copy",
            conversationId = "c",
            role = MessageRole.USER,
            content = "复制我",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        compose.setContent {
            clipboard = androidx.compose.ui.platform.LocalContext.current
                .getSystemService(android.content.ClipboardManager::class.java)
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                )
            }
        }

        compose.onNodeWithTag("user-message-copied").assertDoesNotExist()
        compose.onNodeWithTag("user-message-user-copy").performTouchInput { longClick() }
        compose.onNodeWithText("复制").performClick()

        // 行内提示替代 Toast，1.5 秒后自行消失。
        compose.onNodeWithTag("user-message-copied").assertExists()
        compose.runOnIdle {
            assertThat(
                clipboard?.primaryClip?.getItemAt(0)?.text?.toString(),
            ).isEqualTo("复制我")
        }
    }

    @Test
    fun disabledActionsBlockUserMessageMenu() {
        val message = MessageEntity(
            id = "user-actions",
            conversationId = "c",
            role = MessageRole.USER,
            content = "问题",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    actionsEnabled = false,
                )
            }
        }

        compose.onNodeWithText("问题").performClick()
        compose.onNodeWithTag("user-message-user-actions").performTouchInput { longClick() }
        compose.onNodeWithText("编辑并重发").assertDoesNotExist()
        // 动作禁用时连语义动作一起撤掉，读屏不会发现一个按了没反应的入口。
        assertThat(
            compose.onNodeWithTag("user-message-user-actions")
                .fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.OnLongClick),
        ).isNull()
    }

    @Test
    fun disabledActionsDimAssistantQuoteAndRewrite() {
        val message = MessageEntity(
            id = "assistant-actions",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "回答",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    actionsEnabled = false,
                )
            }
        }

        compose.onNodeWithText("复制").assertIsEnabled()
        compose.onNodeWithText("引用").assertIsNotEnabled()
        compose.onNodeWithText("重写").assertIsNotEnabled()
    }

    @Test
    fun assistantMessageShowsTokenUsageAndSpeed() {
        val message = MessageEntity(
            id = "assistant-usage",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "带用量的回答",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    usage = MessageUsage(
                        inputTokens = 120,
                        outputTokens = 200,
                        totalTokens = 320,
                        requestCount = 1,
                        unreportedCount = 0,
                        tokensPerSecond = 50.0,
                    ),
                )
            }
        }

        compose.onNodeWithText("320 Token · 50.0 Token/秒").assertExists()
        compose.onNodeWithContentDescription(
            "输入 120 Token，输出 200 Token，总计 320 Token，生成速度 50.0 Token/秒",
        ).assertExists()
    }

    @Test
    fun assistantMessageMarksUnreportedUsage() {
        val message = MessageEntity(
            id = "assistant-unreported",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "没有用量",
            status = MessageStatus.COMPLETED,
            createdAt = 1,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = null,
                    streamingReasoning = null,
                    isStreaming = false,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                    usage = MessageUsage(
                        inputTokens = 0,
                        outputTokens = 0,
                        totalTokens = 0,
                        requestCount = 1,
                        unreportedCount = 1,
                        tokensPerSecond = null,
                    ),
                )
            }
        }

        compose.onNodeWithText("用量未回报").assertExists()
    }

    @Test
    fun streamingReasoningReplacesAnswerPlaceholder() {
        val message = MessageEntity(
            id = "assistant-streaming",
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "",
            status = MessageStatus.STREAMING,
            createdAt = 1,
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                MessageItem(
                    message = message,
                    streamingContent = "",
                    streamingReasoning = "正在拆解问题。",
                    isStreaming = true,
                    citations = emptyList(),
                    attachments = emptyList(),
                    isSearching = false,
                    canContinue = false,
                    onRegenerate = {},
                    onContinue = {},
                    onQuote = {},
                    onEdit = {},
                    onOpenAttachment = {},
                )
            }
        }

        compose.onNodeWithText("正在思考…").assertDoesNotExist()
        compose.onNodeWithTag("reasoning-toggle").performClick()
        compose.onNodeWithText("正在拆解问题。").assertExists()
    }
}
