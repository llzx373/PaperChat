package com.paperchat.feature.chat

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paperchat.ui.component.paperPageInset

/**
 * R-11：平板与横屏双栏的尺寸令牌。
 *
 * 所有断点、栏宽、间距集中在这里；调用点（`ChatScreen` / `AdaptiveChatScaffold`）不要写死数字。
 * 这些量都是纯计算，由 `ChatPaneLayoutTest` 在 JVM 上覆盖。
 */
object ChatPaneTokens {
    /** 进入双栏的断点：可用宽度 ≥ 840dp，低于它保持现有单栏布局。 */
    val Breakpoint = 840.dp

    /** 双栏内容整体最大宽度，超出后水平居中。 */
    val MaxContentWidth = 1120.dp

    /** 左栏固定宽度。 */
    val ConversationPaneWidth = 280.dp

    /** 系统字体放大到 ≥ [WideFontScale]（含 200%）时左栏允许增宽到 320dp，避免标题截断。 */
    val ConversationPaneWideFontWidth = 320.dp
    const val WideFontScale = 1.5f

    /** 左栏与右栏之间的 1px 淡墨分隔线。 */
    val DividerWidth = 1.dp

    /** 左右栏之间的间距。 */
    val GutterWidth = 24.dp

    /** 右栏阅读列的上下限。 */
    val MinReadingPaneWidth = 480.dp
    val MaxReadingPaneWidth = 760.dp

    /** 单栏模式沿用 760dp 阅读列。 */
    val SingleColumnMaxWidth = 760.dp
}

/**
 * 一次布局计算的结果。
 *
 * 单栏时 [conversationPaneWidth] / [dividerWidth] / [gutterWidth] 均为 0，
 * [readingPaneWidth] 就是整列宽度（等于扣掉 [outerInset] 之后的可用宽度）。
 */
data class ChatPaneFrame(
    val twoPane: Boolean,
    val outerInset: Dp,
    val conversationPaneWidth: Dp,
    val dividerWidth: Dp,
    val gutterWidth: Dp,
    val readingPaneWidth: Dp,
    val totalWidth: Dp,
)

/** 断点判定：可用宽度 ≥ 840dp 进入双栏。 */
fun isTwoPaneWidth(availableWidth: Dp): Boolean = availableWidth >= ChatPaneTokens.Breakpoint

/**
 * 按可用宽度（已扣掉系统栏）算出双栏 / 单栏的具体尺寸。
 *
 * - 单栏：沿用 [paperPageInset] + 760dp 阅读列，与 [com.paperchat.ui.component.PaperAdaptivePage] 一致。
 * - 双栏：左右内边距按 1,120dp 上限居中（不使用 760dp 限制）；
 *   右栏宽度 = 可用宽度 − 左栏 − 分隔线 − 间距，夹在 480dp..760dp。
 */
fun chatPaneFrame(
    availableWidth: Dp,
    fontScale: Float = 1f,
): ChatPaneFrame {
    if (!isTwoPaneWidth(availableWidth)) {
        val inset = paperPageInset(availableWidth, ChatPaneTokens.SingleColumnMaxWidth)
        val inner = (availableWidth - inset * 2).coerceAtLeast(0.dp)
        return ChatPaneFrame(
            twoPane = false,
            outerInset = inset,
            conversationPaneWidth = 0.dp,
            dividerWidth = 0.dp,
            gutterWidth = 0.dp,
            readingPaneWidth = inner,
            totalWidth = inner,
        )
    }
    val inset = paperPageInset(availableWidth, ChatPaneTokens.MaxContentWidth)
    val usable = (availableWidth - inset * 2).coerceAtLeast(0.dp)
    val paneWidth = if (fontScale >= ChatPaneTokens.WideFontScale) {
        ChatPaneTokens.ConversationPaneWideFontWidth
    } else {
        ChatPaneTokens.ConversationPaneWidth
    }
    val free = (usable - paneWidth - ChatPaneTokens.DividerWidth - ChatPaneTokens.GutterWidth)
        .coerceAtLeast(0.dp)
    val reading = free.coerceIn(
        ChatPaneTokens.MinReadingPaneWidth,
        ChatPaneTokens.MaxReadingPaneWidth,
    )
    return ChatPaneFrame(
        twoPane = true,
        outerInset = inset,
        conversationPaneWidth = paneWidth,
        dividerWidth = ChatPaneTokens.DividerWidth,
        gutterWidth = ChatPaneTokens.GutterWidth,
        readingPaneWidth = reading,
        totalWidth = paneWidth + ChatPaneTokens.DividerWidth + ChatPaneTokens.GutterWidth + reading,
    )
}
