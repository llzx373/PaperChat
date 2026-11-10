package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.StorageUsage
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun onlyReducedAndFadeAreAvailable() {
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
                    onSave = {},
                    onRefreshStorage = {},
                    onClearCache = {},
                    onDeleteAllConversations = {},
                    onClearNotice = {},
                )
            }
        }

        compose.onNodeWithText("精简").assertIsSelected()
        compose.onNodeWithText("简洁").assertIsSelected()
        compose.onNodeWithText("全效").assertDoesNotExist()
        compose.onNodeWithText("关闭").assertDoesNotExist()
        compose.onNodeWithText("墨点模糊").assertDoesNotExist()
    }
}
