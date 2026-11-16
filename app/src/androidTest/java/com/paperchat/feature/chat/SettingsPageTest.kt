package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.StorageUsage
import com.paperchat.data.clarify.ClarifyMode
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
    fun chatButtonOpacityAndBackgroundBlurCanBeAdjusted() {
        var saved: ChatSettings? = null
        compose.setContent {
            PaperChatTheme {
                SettingsPage(
                    initial = ChatSettings(chatBackgroundUri = "file:///tmp/background.jpg"),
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

        compose.onNodeWithContentDescription("对话按钮不透明度")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.35f) }
        compose.onNodeWithContentDescription("对话背景模糊度")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(18f) }
        compose.waitUntil(timeoutMillis = 2_000) {
            saved?.chatButtonOpacity == 0.35f && saved?.chatBackgroundBlur == 18f
        }

        compose.onNodeWithText("移除背景").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 2_000) { saved?.chatBackgroundUri?.isEmpty() == true }
        assertEquals(0f, saved?.chatBackgroundBlur)
    }

    @Test
    fun clarifySettingsExposeModeLimitAndPrompt() {
        var saved: ChatSettings? = null
        compose.setContent {
            PaperChatTheme {
                SettingsPage(
                    initial = ChatSettings(clarifyMaxQuestions = 7),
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

        compose.onNodeWithText("直接回答").assertDoesNotExist()
        compose.onNodeWithText("每轮问题上限").performScrollTo()
        compose.onNodeWithText("智能判断").assertIsSelected()
        compose.onNodeWithText("每轮必问").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("每轮必问").assertIsSelected()
        compose.onNodeWithText("7 题").performScrollTo().assertExists()
        compose.waitUntil(timeoutMillis = 5_000) {
            saved?.clarifyMode == ClarifyMode.ALWAYS && saved?.clarifyMaxQuestions == 7
        }
        assertEquals(ClarifyMode.ALWAYS, saved?.clarifyMode)
        assertEquals(7, saved?.clarifyMaxQuestions)
        compose.onNodeWithText("澄清提示词").performScrollTo().assertExists()
        compose.onNodeWithText("判定模型").performScrollTo().performClick()
        compose.onAllNodesWithText("跟随当前会话模型").assertCountEquals(2)
        compose.onNodeWithText("取消").performClick()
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
