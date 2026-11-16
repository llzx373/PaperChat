package com.paperchat.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContextCapsuleViewTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun compactBarStartsManualCompact() {
        var clicked = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ContextCompactBar(
                    compacting = false,
                    enabled = true,
                    compactedMessages = 4,
                    notice = null,
                    onCompact = { clicked = true },
                    onClearNotice = {},
                )
            }
        }

        compose.onNodeWithText("已压缩 4 条较早消息，原文仍保留").assertExists()
        compose.onNodeWithText("压缩上下文").performClick()
        assertThat(clicked).isTrue()
    }

    @Test
    fun capsuleSupportsRecompactAndConfirmedDeletion() {
        var recompact = false
        var deleted = false
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ContextCapsuleView(
                    capsule = ContextCapsuleEntity(
                        id = "capsule",
                        conversationId = "conversation",
                        startMessageId = "u1",
                        anchorMessageId = "a2",
                        summary = "summary",
                        sourceMessageCount = 4,
                        createdAt = 1,
                    ),
                    recompacting = false,
                    enabled = true,
                    onRecompact = { recompact = true },
                    onDelete = { deleted = true },
                )
            }
        }

        compose.onNodeWithText("重新压缩").performClick()
        assertThat(recompact).isTrue()
        compose.onNodeWithText("删除摘要").performClick()
        compose.onNodeWithText("删除这段摘要？").assertExists()
        compose.onNodeWithText("删除").performClick()
        assertThat(deleted).isTrue()
    }
}
