package com.paperchat.feature.backup

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.backup.BackupPreview
import com.paperchat.data.backup.BackupRestoreMode
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRestoreDialogTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun mergeRestoreUsesPreviewAndReturnsMergeMode() {
        var selected: BackupRestoreMode? = null
        compose.setContent {
            PaperChatTheme {
                BackupRestoreDialog(
                    preview = preview(),
                    busy = false,
                    onRestore = { selected = it },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("恢复这份备份？").assertExists()
        compose.onNodeWithText("合并恢复", substring = true).assertExists()
        compose.onNodeWithText("合并恢复").performClick()

        assertThat(selected).isEqualTo(BackupRestoreMode.MERGE)
    }

    @Test
    fun replaceRestoreRequiresSecondConfirmation() {
        var selected: BackupRestoreMode? = null
        compose.setContent {
            PaperChatTheme {
                BackupRestoreDialog(
                    preview = preview(),
                    busy = false,
                    onRestore = { selected = it },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("替换恢复").performClick()
        assertThat(selected).isNull()
        compose.onNodeWithText("清空当前数据并替换？").assertExists()
        compose.onNodeWithText("清空并恢复").performClick()

        assertThat(selected).isEqualTo(BackupRestoreMode.REPLACE)
    }

    private fun preview() = BackupPreview(
        appVersion = "test",
        exportedAt = 1,
        conversationCount = 2,
        messageCount = 4,
        attachmentCount = 1,
        attachmentBytes = 1024,
    )
}
