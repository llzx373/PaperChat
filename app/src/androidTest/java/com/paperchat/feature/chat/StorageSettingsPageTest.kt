package com.paperchat.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.StorageUsage
import com.paperchat.feature.backup.BackupUiState
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 存储与备份页：从设置页拆出的备份 / 恢复 / 占用 / 清理 / 删除全部。
 */
@RunWith(AndroidJUnit4::class)
class StorageSettingsPageTest {

    @get:Rule
    val compose = createComposeRule()

    private fun SetStoragePage(
        storageUsage: StorageUsage = StorageUsage(),
        settingsNotice: String? = null,
        backupState: BackupUiState = BackupUiState(),
        onRefreshStorage: () -> Unit = {},
        onClearCache: () -> Unit = {},
        onDeleteAllConversations: () -> Unit = {},
        onClearNotice: () -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme {
                StorageSettingsPage(
                    storageUsage = storageUsage,
                    settingsNotice = settingsNotice,
                    backupState = backupState,
                    onBack = onBack,
                    onRefreshStorage = onRefreshStorage,
                    onClearCache = onClearCache,
                    onDeleteAllConversations = onDeleteAllConversations,
                    onClearNotice = onClearNotice,
                    onBackup = {},
                    onInspectBackup = {},
                    onRestoreBackup = {},
                    onDismissBackupPreview = {},
                    onClearBackupNotice = {},
                )
            }
        }
    }

    @Test
    fun storageUsageIsReported() {
        SetStoragePage(
            storageUsage = StorageUsage(
                databaseBytes = 1024,
                attachmentBytes = 2 * 1024 * 1024,
                libraryBytes = 512,
            ),
        )

        compose.onNodeWithText("存储占用").performScrollTo().assertExists()
        compose.onNodeWithText(
            "会话数据 1 KB · 附件与缓存 2.0 MB · 资料架 512 B",
        ).assertExists()
    }

    @Test
    fun cacheCanBeCleared() {
        var cleared = 0
        SetStoragePage(onClearCache = { cleared++ })

        compose.onNodeWithText("清理缓存").performScrollTo().performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun deletingAllConversationsNeedsConfirmation() {
        var deleted = 0
        SetStoragePage(onDeleteAllConversations = { deleted++ })

        compose.onNodeWithText("删除全部会话").performScrollTo().performClick()
        compose.onNodeWithText("所有会话与消息都会从本机删除，且无法恢复。").assertExists()
        assertEquals(0, deleted)

        compose.onNodeWithText("取消").performClick()
        assertEquals(0, deleted)

        compose.onNodeWithText("删除全部会话").performScrollTo().performClick()
        compose.onNodeWithText("删除").performClick()
        assertEquals(1, deleted)
    }

    @Test
    fun noticeCanBeDismissed() {
        var notices = 0
        SetStoragePage(
            settingsNotice = "已清理 12 KB 缓存",
            onClearNotice = { notices++ },
        )

        compose.onNodeWithText("已清理 12 KB 缓存").performScrollTo().assertExists()
        compose.onNodeWithText("知道了").performScrollTo().performClick()
        assertEquals(1, notices)
    }
}
