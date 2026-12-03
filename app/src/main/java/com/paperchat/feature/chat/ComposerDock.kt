package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.paper.LocalPaperGlassNestedQuiet
import com.paperchat.ui.paper.LocalPaperHazeState
import com.paperchat.ui.paper.PaperGlassTokens
import com.paperchat.ui.paper.PaperGlassWeight
import com.paperchat.ui.paper.paperGlass
import dev.chrisbanes.haze.HazeState

/**
 * 对话页底部的浮动玻璃输入条。
 *
 * 玻璃壳位于 `hazeSource` 之外，消息从它下方滚过时才会被采样成模糊背景。
 * 提示条、编辑提示与澄清状态都放在同一块玻璃里，出现时玻璃壳自然向上长高。
 *
 * [quiet] 表示背后没有内容经过（空会话 / 列表停在底部且无滚动），玻璃降到静息纸纱。
 */
@Composable
internal fun ComposerDock(
    hazeState: HazeState?,
    glassOpacity: Float,
    modifier: Modifier = Modifier,
    quiet: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val settle by animateFloatAsState(
        targetValue = if (quiet) 1f else 0f,
        animationSpec = tween(PaperGlassTokens.QuietSettleMillis, easing = PaperEase),
        label = "composerGlassQuiet",
    )
    CompositionLocalProvider(
        LocalPaperHazeState provides hazeState,
        LocalPaperGlassNestedQuiet provides settle,
    ) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(
                    start = PaperGlassTokens.ComposerSideMargin,
                    end = PaperGlassTokens.ComposerSideMargin,
                    bottom = PaperGlassTokens.ComposerBottomMargin,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .paperGlass(
                        shape = RoundedCornerShape(PaperGlassTokens.ComposerRadius),
                        opacity = glassOpacity,
                        blurRadius = PaperGlassTokens.ComposerBlur,
                        nested = false,
                        weight = PaperGlassWeight.Thick,
                        quiet = settle,
                    )
                    .padding(
                        horizontal = PaperGlassTokens.ComposerInnerHorizontal,
                        vertical = PaperGlassTokens.ComposerInnerVertical,
                    ),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    content = content,
                )
            }
        }
    }
}
