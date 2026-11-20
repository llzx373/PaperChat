package com.paperchat.feature.chat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 资料架入口：手机全页会话列表与宽屏左栏的头部都要有一个「资料架」图标，
 * 让资料架不必再经过「设置 → 数据」才能进入。
 */
@RunWith(AndroidJUnit4::class)
class ConversationListEntryTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun conversationsPageHeaderExposesLibrary() {
        var opened = 0
        compose.setContent {
            PaperChatTheme {
                ConversationsPage(
                    conversations = emptyList(),
                    archivedConversations = emptyList(),
                    currentId = null,
                    query = "",
                    searchHistory = emptyList(),
                    excerptCount = 0,
                    onQueryChange = {},
                    onClearSearchHistory = {},
                    onOpenExcerpts = {},
                    onOpenLibrary = { opened++ },
                    onSelect = {},
                    onNew = {},
                    onDelete = {},
                    onRename = { _, _ -> },
                    onSetPinned = { _, _ -> },
                    onSetArchived = { _, _ -> },
                    onPrepareExport = { _, _ -> },
                    onPrepareBundleExport = { _, _ -> },
                    onClearAll = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithContentDescription("资料架").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun conversationPaneHeaderExposesLibrary() {
        var opened = 0
        compose.setContent {
            PaperChatTheme {
                ConversationPane(
                    conversations = emptyList(),
                    archivedConversations = emptyList(),
                    currentId = null,
                    query = "",
                    searchHistory = emptyList(),
                    excerptCount = 0,
                    onQueryChange = {},
                    onClearSearchHistory = {},
                    onOpenExcerpts = {},
                    onOpenLibrary = { opened++ },
                    onNew = {},
                    onOpenSettings = {},
                    onSelect = {},
                    onDelete = {},
                    onRename = { _, _ -> },
                    onSetPinned = { _, _ -> },
                    onSetArchived = { _, _ -> },
                    onPrepareExport = { _, _ -> },
                    onPrepareBundleExport = { _, _ -> },
                    onClearAll = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        compose.onNodeWithContentDescription("资料架").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }
}
