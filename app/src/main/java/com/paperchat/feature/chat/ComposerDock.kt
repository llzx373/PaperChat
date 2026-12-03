package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.paper.LocalPaperGlassNestedQuiet
import com.paperchat.ui.paper.LocalPaperHazeState
import com.paperchat.ui.paper.PaperGlassTokens
import com.paperchat.ui.paper.PaperGlassWeight
import com.paperchat.ui.paper.paperGlass
import com.paperchat.ui.theme.PaperTheme
import dev.chrisbanes.haze.HazeState

/**
 * 对话页底部的浮动玻璃输入条。
 *
 * 玻璃壳位于 `hazeSource` 之外，消息从它下方滚过时才会被采样成模糊背景。
 * 提示条、编辑提示与澄清状态都放在同一块玻璃里，出现时玻璃壳自然向上长高。
 *
 * [quiet] 表示背后没有内容经过（空会话 / 列表停在底部且无滚动），玻璃降到静息纸纱。
 * [atMax] 为 true 时玻璃顶边亮起一条金色细线，标示当前处于最高思考强度。
 */
@Composable
internal fun ComposerDock(
    hazeState: HazeState?,
    glassOpacity: Float,
    modifier: Modifier = Modifier,
    quiet: Boolean = false,
    atMax: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val settle by animateFloatAsState(
        targetValue = if (quiet) 1f else 0f,
        animationSpec = tween(PaperGlassTokens.QuietSettleMillis, easing = PaperEase),
        label = "composerGlassQuiet",
    )
    val motion = LocalMotionScale.current.coerceIn(0f, 1f)
    val goldLine by animateFloatAsState(
        targetValue = if (atMax) 1f else 0f,
        animationSpec = if (motion <= 0f) {
            snap()
        } else {
            tween((ReasoningTrackTokens.GlowMillis * motion).toInt().coerceAtLeast(1), easing = PaperEase)
        },
        label = "composerGoldLine",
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
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = PaperGlassTokens.ComposerInnerHorizontal,
                            vertical = PaperGlassTokens.ComposerInnerVertical,
                        ),
                    content = content,
                )
                if (goldLine > 0.001f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = PaperGlassTokens.ComposerRadius)
                            .fillMaxWidth()
                            .height(ReasoningTrackTokens.GoldLineHeight)
                            .background(
                                Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    0.35f to PaperTheme.colors.gold.copy(
                                        alpha = ReasoningTrackTokens.GoldLineAlpha * goldLine,
                                    ),
                                    0.65f to PaperTheme.colors.gold.copy(
                                        alpha = ReasoningTrackTokens.GoldLineAlpha * goldLine,
                                    ),
                                    1f to Color.Transparent,
                                ),
                            ),
                    )
                }
            }
        }
    }
}
