package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.StorageUsage
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.data.settings.PaperTone
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun animationChoicesAreHiddenAndPaperBackgroundCanBeChanged() {
        var saved: ChatSettings? = null
        compose.setContent {
            PaperChatTheme {
                SettingsPage(
                    initial = ChatSettings(
                        motionScale = MotionScale.FULL,
                        pageTransitionStyle = PageTransitionStyle.INK_BLUR,
                    ),
                    activeProvider = null,
                    activeModel = null,
                    storageUsage = StorageUsage(),
                    settingsNotice = null,
                    defaultExpertName = null,
                    onOpenProviders = {},
                    onOpenExperts = {},
                    onOpenSearchProviders = {},
                    onDismiss = {},
                    onSave = { saved = it },
                    onRefreshStorage = {},
                    onClearCache = {},
                    onDeleteAllConversations = {},
                    onClearNotice = {},
                    backupState = com.paperchat.feature.backup.BackupUiState(),
                    onBackup = {},
                    onInspectBackup = {},
                    onRestoreBackup = {},
                    onDismissBackupPreview = {},
                    onClearBackupNotice = {},
                )
            }
        }

        compose.onNodeWithText("动效强度").assertDoesNotExist()
        compose.onNodeWithText("页面转场").assertDoesNotExist()
        compose.onNodeWithText("精简").assertDoesNotExist()
        compose.onNodeWithText("翻页").assertDoesNotExist()

        listOf("晨纸", "米纸", "冷纸", "横线纸", "方格纸", "点阵纸", "牛皮纸", "羊皮纸", "柠檬便签", "薄荷便签")
            .forEach { label -> compose.onNodeWithText(label).assertExists() }
        compose.onNodeWithText("点阵纸").performScrollTo().performClick().assertIsSelected()
        compose.waitUntil(timeoutMillis = 2_000) { saved?.paperTone == PaperTone.DOT_GRID }

        assertEquals(PaperTone.DOT_GRID, saved?.paperTone)
        assertEquals(MotionScale.REDUCED, saved?.motionScale)
        assertEquals(PageTransitionStyle.PAGE_COVER, saved?.pageTransitionStyle)
    }

    @Test
    fun compactSettingsCanBeDisabledAndModelSelected() {
        var saved: ChatSettings? = null
        compose.setContent {
            PaperChatTheme {
                SettingsPage(
                    initial = ChatSettings(),
                    activeProvider = null,
                    activeModel = null,
                    storageUsage = StorageUsage(),
                    settingsNotice = null,
                    defaultExpertName = null,
                    onOpenProviders = {},
                    onOpenExperts = {},
                    onOpenSearchProviders = {},
                    onDismiss = {},
                    onSave = { saved = it },
                    onRefreshStorage = {},
                    onClearCache = {},
                    onDeleteAllConversations = {},
                    onClearNotice = {},
                    backupState = com.paperchat.feature.backup.BackupUiState(),
                    onBackup = {},
                    onInspectBackup = {},
                    onRestoreBackup = {},
                    onDismissBackupPreview = {},
                    onClearBackupNotice = {},
                )
            }
        }

        compose.onNodeWithContentDescription("自动压缩上下文").performScrollTo().performClick()
        compose.onNodeWithText("压缩模型").performScrollTo().performClick()
        compose.onAllNodesWithText("跟随当前会话模型").assertCountEquals(2)
        compose.onNodeWithText("取消").performClick()
        compose.waitUntil(timeoutMillis = 2_000) { saved?.autoCompactEnabled == false }

        assertEquals(false, saved?.autoCompactEnabled)
        assertEquals(8, saved?.compactRecentMessages)
        assertEquals("", saved?.compactModelId)

        compose.onNodeWithText("反馈").performScrollTo().performClick()
        compose.onNodeWithText("打开 Issue").assertExists()
    }
}
