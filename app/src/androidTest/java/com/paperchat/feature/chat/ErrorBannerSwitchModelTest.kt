package com.paperchat.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ErrorBannerSwitchModelTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun retryableErrorShowsRetryThenSwitchThenSettings() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ErrorBanner(
                    message = "请求过于频繁，请稍后再试",
                    actionsEnabled = true,
                    onDismiss = {},
                    onRetry = {},
                    onOpenSettings = {},
                    showSwitchModel = ModelSwitchRules.shouldShowErrorAction(
                        message = "请求过于频繁，请稍后再试",
                        modelCount = 2,
                        clarifyBusy = false,
                    ),
                    onSwitchModel = {},
                )
            }
        }

        compose.onNodeWithText("重试").assertExists()
        compose.onNodeWithText("换模型").assertExists()
    }

    @Test
    fun nonRetryableErrorHidesSwitchModelEntry() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ErrorBanner(
                    message = "密钥无效或没有权限，请检查设置",
                    actionsEnabled = true,
                    onDismiss = {},
                    onRetry = {},
                    onOpenSettings = {},
                    showSwitchModel = ModelSwitchRules.shouldShowErrorAction(
                        message = "密钥无效或没有权限，请检查设置",
                        modelCount = 3,
                        clarifyBusy = false,
                    ),
                    onSwitchModel = {},
                )
            }
        }

        compose.onNodeWithText("重试").assertExists()
        compose.onNodeWithText("去设置").assertExists()
        compose.onNodeWithText("换模型").assertDoesNotExist()
    }

    @Test
    fun singleModelHidesSwitchModelEntry() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ErrorBanner(
                    message = "当前无网络，请检查连接后重试",
                    actionsEnabled = true,
                    onDismiss = {},
                    onRetry = {},
                    onOpenSettings = {},
                    showSwitchModel = ModelSwitchRules.shouldShowErrorAction(
                        message = "当前无网络，请检查连接后重试",
                        modelCount = 1,
                        clarifyBusy = false,
                    ),
                    onSwitchModel = {},
                )
            }
        }

        compose.onNodeWithText("重试").assertExists()
        compose.onNodeWithText("换模型").assertDoesNotExist()
    }
}
