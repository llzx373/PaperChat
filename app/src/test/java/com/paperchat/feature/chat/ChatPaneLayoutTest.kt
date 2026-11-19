package com.paperchat.feature.chat

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * R-11：断点判定与双栏尺寸的纯逻辑测试（JVM，无设备）。
 */
class ChatPaneLayoutTest {

    @Test
    fun breakpointIsExactly840dp() {
        assertThat(isTwoPaneWidth(411.dp)).isFalse()
        assertThat(isTwoPaneWidth(759.dp)).isFalse()
        assertThat(isTwoPaneWidth(839.dp)).isFalse()
        assertThat(isTwoPaneWidth(840.dp)).isTrue()
        assertThat(isTwoPaneWidth(1_280.dp)).isTrue()

        assertThat(chatPaneFrame(839.dp).twoPane).isFalse()
        assertThat(chatPaneFrame(840.dp).twoPane).isTrue()
    }

    @Test
    fun belowBreakpointKeepsSingleColumnLikeAdaptivePage() {
        val phone = chatPaneFrame(411.dp)
        assertThat(phone.outerInset).isEqualTo(0.dp)
        assertThat(phone.conversationPaneWidth).isEqualTo(0.dp)
        assertThat(phone.dividerWidth).isEqualTo(0.dp)
        assertThat(phone.gutterWidth).isEqualTo(0.dp)
        assertThat(phone.readingPaneWidth).isEqualTo(411.dp)
        assertThat(phone.totalWidth).isEqualTo(411.dp)

        // 839dp 仍然单栏：沿用 760dp 阅读列，(839 - 760) / 2 = 39.5dp 内边距。
        val nearlyWide = chatPaneFrame(839.dp)
        assertThat(nearlyWide.outerInset).isEqualTo(39.5.dp)
        assertThat(nearlyWide.readingPaneWidth).isEqualTo(760.dp)
    }

    @Test
    fun exactly840dpProducesReadableRightPane() {
        val frame = chatPaneFrame(840.dp)
        assertThat(frame.outerInset).isEqualTo(0.dp)
        assertThat(frame.conversationPaneWidth).isEqualTo(280.dp)
        assertThat(frame.dividerWidth).isEqualTo(1.dp)
        assertThat(frame.gutterWidth).isEqualTo(24.dp)
        // 840 - 280 - 1 - 24 = 535，仍在 480..760 之内。
        assertThat(frame.readingPaneWidth).isEqualTo(535.dp)
        assertThat(frame.totalWidth).isEqualTo(840.dp)
    }

    @Test
    fun wideScreenClampsReadingPaneAndCentersWholeBlock() {
        val at1200 = chatPaneFrame(1_200.dp)
        assertThat(at1200.outerInset).isEqualTo(40.dp)
        assertThat(at1200.readingPaneWidth).isEqualTo(760.dp)
        assertThat(at1200.totalWidth).isEqualTo(1_065.dp)

        // 更宽时整块不再变宽：外内边距吸收多余宽度，总宽固定在 1,065dp ≤ 1,120dp。
        val at1600 = chatPaneFrame(1_600.dp)
        assertThat(at1600.outerInset).isEqualTo(240.dp)
        assertThat(at1600.readingPaneWidth).isEqualTo(760.dp)
        assertThat(at1600.totalWidth).isEqualTo(1_065.dp)
    }

    @Test
    fun largeFontScaleWidensConversationPane() {
        assertThat(chatPaneFrame(840.dp, fontScale = 1f).conversationPaneWidth).isEqualTo(280.dp)
        assertThat(chatPaneFrame(840.dp, fontScale = 1.49f).conversationPaneWidth).isEqualTo(280.dp)
        assertThat(chatPaneFrame(840.dp, fontScale = 1.5f).conversationPaneWidth).isEqualTo(320.dp)
        assertThat(chatPaneFrame(840.dp, fontScale = 2f).conversationPaneWidth).isEqualTo(320.dp)

        // 字体 200% 时右栏仍是 840 - 320 - 1 - 24 = 495，不跌破 480dp。
        val largeFont = chatPaneFrame(840.dp, fontScale = 2f)
        assertThat(largeFont.readingPaneWidth).isEqualTo(495.dp)
        assertThat(largeFont.totalWidth).isEqualTo(840.dp)
    }

    @Test
    fun rightPaneAlwaysWithinBounds() {
        var width = 840.dp
        while (width <= 2_400.dp) {
            for (fontScale in listOf(1f, 1.5f, 2f)) {
                val frame = chatPaneFrame(width, fontScale)
                assertThat(frame.twoPane).isTrue()
                assertThat(frame.readingPaneWidth.value)
                    .isAtLeast(ChatPaneTokens.MinReadingPaneWidth.value)
                assertThat(frame.readingPaneWidth.value)
                    .isAtMost(ChatPaneTokens.MaxReadingPaneWidth.value)
                // 双栏内容不能超出可用宽度（扣掉居中内边距之后）。
                val usable = width - frame.outerInset * 2
                assertThat(frame.totalWidth.value).isAtMost(usable.value + 0.01f)
                assertThat(usable.value)
                    .isAtMost(ChatPaneTokens.MaxContentWidth.value + 0.01f)
            }
            width += 40.dp
        }
    }

    @Test
    fun singleColumnWidthNeverExceedsReadableColumn() {
        val widths = listOf(320.dp, 411.dp, 600.dp, 760.dp, 800.dp, 839.dp)
        widths.forEach { width: Dp ->
            val frame = chatPaneFrame(width)
            assertThat(frame.twoPane).isFalse()
            assertThat(frame.readingPaneWidth.value)
                .isAtMost(ChatPaneTokens.SingleColumnMaxWidth.value + 0.01f)
            assertThat(frame.totalWidth).isEqualTo(frame.readingPaneWidth)
        }
    }
}
