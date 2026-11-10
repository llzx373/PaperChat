package com.paperchat.ui.motion

import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.PageTransitionStyle

val LocalPageTransitionStyle = staticCompositionLocalOf { PageTransitionStyle.FADE }

object InkTransitionDefaults {
    const val DurationMillis = 500
    const val PageCoverDurationMillis = 280
    const val OutFraction = 0.48f
    const val InDelayFraction = 0.52f
    const val HandoffFraction = 0.65f
    const val StaggerFraction = 0.22f
    const val OutSeed = 0.37f
    const val InSeed = 0.81f
    const val CoverShadowAlpha = 0.16f
    val MaxBlur = 4.dp
    val Travel = 5.dp
    val CoverShadowWidth = 20.dp
}

/**
 * 在同一张纸上切换页面，转场期间两层页面均拦截指针事件。
 *
 * [PageTransitionStyle.FADE] 使用原位淡出、轻微下沉与反向浮现。
 * [PageTransitionStyle.PAGE_COVER] 按导航事件覆盖进入或退出显露。
 * 纸面本身不参与转场，单个元素可以使用 [inkDissolve] 控制进出。
 */
@Composable
fun <T> InkPageTransition(
    target: T,
    modifier: Modifier = Modifier,
    durationMillis: Int? = null,
    easing: Easing = InkEase,
    style: PageTransitionStyle = LocalPageTransitionStyle.current,
    transition: PageTransitionMotion = PageTransitionMotion.COVER_FROM_RIGHT,
    content: @Composable (T) -> Unit,
) {
    when (style) {
        PageTransitionStyle.FADE -> FadePageTransition(
            target = target,
            modifier = modifier,
            durationMillis = durationMillis ?: InkTransitionDefaults.DurationMillis,
            easing = easing,
            content = content,
        )

        PageTransitionStyle.PAGE_COVER -> if (transition == PageTransitionMotion.FADE) {
            FadePageTransition(
                target = target,
                modifier = modifier,
                durationMillis = durationMillis ?: InkTransitionDefaults.DurationMillis,
                easing = easing,
                content = content,
            )
        } else {
            PageCoverPageTransition(
                target = target,
                transition = transition,
                modifier = modifier,
                durationMillis = durationMillis ?: InkTransitionDefaults.PageCoverDurationMillis,
                easing = easing,
                content = content,
            )
        }

        PageTransitionStyle.INK_BLUR -> InkBlurPageTransition(
            target = target,
            modifier = modifier,
            durationMillis = durationMillis ?: InkTransitionDefaults.DurationMillis,
            easing = easing,
            content = content,
        )
    }
}
