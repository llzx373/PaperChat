package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.paperchat.ui.component.LocalPaperPageWidth
import com.paperchat.ui.theme.PaperTheme

/**
 * R-11 聊天页的自适应容器。
 *
 * 用 `BoxWithConstraints` 读取可用宽度（系统栏与页面内边距已在外层扣掉），
 * 按 [chatPaneFrame] 决定单栏还是双栏：
 * - 单栏：与 [com.paperchat.ui.component.PaperAdaptivePage] 一致，760dp 阅读列居中。
 * - 双栏：左栏 [com.paperchat.feature.chat.ConversationPane] + 1px 淡墨分隔线 + 24dp 间距 + 右栏。
 *
 * 聊天内容始终位于 [Row] 的同一个 `key` 分组里，断点切换只改变左右兄弟节点，
 * 不重建聊天页自身的组合状态（输入框焦点、查找栏、滚动位置都留在这里）。
 */
@Composable
internal fun AdaptiveChatScaffold(
    modifier: Modifier = Modifier,
    pane: @Composable () -> Unit,
    chat: @Composable (twoPane: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val containerWidth = maxWidth
        val fontScale = LocalDensity.current.fontScale
        val frame = chatPaneFrame(containerWidth, fontScale)
        val colors = PaperTheme.colors

        CompositionLocalProvider(LocalPaperPageWidth provides containerWidth) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = frame.outerInset),
                horizontalArrangement = Arrangement.Center,
            ) {
                if (frame.twoPane) {
                    key("conversation-pane") {
                        Box(
                            Modifier
                                .width(frame.conversationPaneWidth)
                                .fillMaxHeight(),
                        ) {
                            // 左栏顶栏只铺满左栏，不能按整窗宽度撑开。
                            CompositionLocalProvider(
                                LocalPaperPageWidth provides frame.conversationPaneWidth,
                            ) {
                                pane()
                            }
                        }
                    }
                    key("conversation-pane-divider") {
                        Box(
                            Modifier
                                .width(frame.dividerWidth)
                                .fillMaxHeight()
                                .background(colors.rule),
                        )
                    }
                    key("conversation-pane-gutter") {
                        Spacer(Modifier.width(frame.gutterWidth))
                    }
                }
                key("chat-pane") {
                    Box(
                        Modifier
                            .width(frame.readingPaneWidth)
                            .fillMaxHeight(),
                    ) {
                        // 顶栏在自己的栏内横向铺满：宽屏时不能按整窗宽度撑开。
                        CompositionLocalProvider(
                            LocalPaperPageWidth provides if (frame.twoPane) {
                                frame.readingPaneWidth
                            } else {
                                containerWidth
                            },
                        ) {
                            chat(frame.twoPane)
                        }
                    }
                }
            }
        }
    }
}
