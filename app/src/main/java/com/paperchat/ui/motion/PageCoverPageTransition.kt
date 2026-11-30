package com.paperchat.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import com.paperchat.data.settings.MotionScale

enum class PageTransitionMotion {
    FADE,
    COVER_FROM_LEFT,
    COVER_FROM_RIGHT,
    EXIT_TO_LEFT,
    EXIT_TO_RIGHT,
}

@Composable
internal fun <T> PageCoverPageTransition(
    target: T,
    transition: PageTransitionMotion,
    modifier: Modifier = Modifier,
    durationMillis: Int = InkTransitionDefaults.PageCoverDurationMillis,
    easing: Easing = InkEase,
    content: @Composable (T) -> Unit,
) {
    var current by remember { mutableStateOf(target) }
    var outgoing by remember { mutableStateOf<T?>(null) }
    var activeMotion by remember { mutableStateOf(transition) }
    val progress = remember { Animatable(1f) }
    val motion = LocalMotionScale.current.coerceIn(0f, 1f)

    LaunchedEffect(target, transition, motion) {
        if (target == current) {
            if (outgoing != null) {
                progress.snapTo(1f)
                outgoing = null
            }
            return@LaunchedEffect
        }
        activeMotion = transition
        outgoing = current
        current = target
        progress.snapTo(0f)
        if (motion <= 0f) {
            progress.snapTo(1f)
        } else if (transition == PageTransitionMotion.FADE) {
            withFrameNanos {}
            withFrameNanos {}
            progress.animateTo(
                targetValue = InkTransitionDefaults.HandoffFraction,
                animationSpec = tween(
                    durationMillis = (
                        durationMillis * InkTransitionDefaults.HandoffFraction * motion
                    ).toInt().coerceAtLeast(1),
                    easing = easing,
                ),
            )
            withFrameNanos {}
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = (
                        durationMillis * (1f - InkTransitionDefaults.HandoffFraction) * motion
                    ).toInt().coerceAtLeast(1),
                    easing = easing,
                ),
            )
        } else {
            withFrameNanos {}
            withFrameNanos {}
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = (durationMillis * motion).toInt().coerceAtLeast(1),
                    easing = easing,
                ),
            )
        }
        outgoing = null
    }

    val transitioning = outgoing != null
    val fading = activeMotion == PageTransitionMotion.FADE
    val shadowWidthPx = with(LocalDensity.current) { InkTransitionDefaults.CoverShadowWidth.toPx() }
    val travelPx = with(LocalDensity.current) { InkTransitionDefaults.Travel.toPx() }
    val exiting = activeMotion == PageTransitionMotion.EXIT_TO_LEFT ||
        activeMotion == PageTransitionMotion.EXIT_TO_RIGHT
    val coverShadow = remember(shadowWidthPx) {
        Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                Color.Black.copy(alpha = InkTransitionDefaults.CoverShadowAlpha),
            ),
            startX = 0f,
            endX = shadowWidthPx,
        )
    }
    val revealShadow = remember(shadowWidthPx) {
        Brush.horizontalGradient(
            colors = listOf(
                Color.Black.copy(alpha = InkTransitionDefaults.CoverShadowAlpha),
                Color.Transparent,
            ),
            startX = 0f,
            endX = shadowWidthPx,
        )
    }

    Box(
        modifier = modifier.drawWithContent {
            drawContent()
            if (!transitioning || fading) return@drawWithContent

            val edge = transitionEdge(progress.value, size.width, activeMotion)
            val shadowOnLeft = activeMotion == PageTransitionMotion.COVER_FROM_RIGHT ||
                activeMotion == PageTransitionMotion.EXIT_TO_RIGHT
            if (shadowOnLeft) {
                val start = (edge - shadowWidthPx).coerceAtLeast(0f)
                if (edge > start) {
                    translate(left = start) {
                        drawRect(
                            brush = coverShadow,
                            size = Size(edge - start, size.height),
                        )
                    }
                }
            } else {
                val end = (edge + shadowWidthPx).coerceAtMost(size.width)
                if (end > edge) {
                    translate(left = edge) {
                        drawRect(
                            brush = revealShadow,
                            size = Size(end - edge, size.height),
                        )
                    }
                }
            }
        },
    ) {
        outgoing?.let { old ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (exiting) 1f else 0f)
                    .drawWithContent {
                        if (fading) {
                            drawContent()
                            return@drawWithContent
                        }
                        val edge = transitionEdge(progress.value, size.width, activeMotion)
                        val onLeft = activeMotion == PageTransitionMotion.COVER_FROM_RIGHT ||
                            activeMotion == PageTransitionMotion.EXIT_TO_LEFT
                        clipRect(
                            left = if (onLeft) 0f else edge,
                            right = if (onLeft) edge else size.width,
                        ) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    .graphicsLayer {
                        val p = if (motion <= 0f) 1f else progress.value
                        if (fading) {
                            val outProgress = (
                                1f - p / InkTransitionDefaults.OutFraction
                            ).coerceIn(0f, 1f)
                            alpha = outProgress
                            translationY = if (motion <= MotionScale.REDUCED) {
                                0f
                            } else {
                                (1f - outProgress) * travelPx
                            }
                        } else {
                            translationX = when (activeMotion) {
                                PageTransitionMotion.EXIT_TO_LEFT -> -size.width * p
                                PageTransitionMotion.EXIT_TO_RIGHT -> size.width * p
                                else -> 0f
                            }
                        }
                    }
                    .blockPointerInput(),
            ) {
                content(old)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (exiting) 0f else 1f)
                .drawWithContent {
                    if (fading) {
                        drawContent()
                        return@drawWithContent
                    }
                    val edge = transitionEdge(progress.value, size.width, activeMotion)
                    val onLeft = activeMotion == PageTransitionMotion.COVER_FROM_LEFT ||
                        activeMotion == PageTransitionMotion.EXIT_TO_RIGHT
                    clipRect(
                        left = if (onLeft) 0f else edge,
                        right = if (onLeft) edge else size.width,
                    ) {
                        this@drawWithContent.drawContent()
                    }
                }
                .graphicsLayer {
                    val p = if (motion <= 0f) 1f else progress.value
                    if (fading) {
                        val inProgress = (
                            (p - InkTransitionDefaults.InDelayFraction) /
                                (1f - InkTransitionDefaults.InDelayFraction)
                        ).coerceIn(0f, 1f)
                        alpha = inProgress
                        translationY = if (motion <= MotionScale.REDUCED) {
                            0f
                        } else {
                            (1f - inProgress) * travelPx
                        }
                    } else {
                        translationX = when (activeMotion) {
                            PageTransitionMotion.COVER_FROM_LEFT -> -size.width * (1f - p)
                            PageTransitionMotion.COVER_FROM_RIGHT -> size.width * (1f - p)
                            else -> 0f
                        }
                    }
                }
                .then(if (transitioning) Modifier.blockPointerInput() else Modifier),
        ) {
            content(current)
        }
    }
}

private fun transitionEdge(
    progress: Float,
    width: Float,
    motion: PageTransitionMotion,
): Float = when (motion) {
    PageTransitionMotion.COVER_FROM_LEFT, PageTransitionMotion.EXIT_TO_RIGHT -> width * progress
    else -> width * (1f - progress)
}.coerceIn(0f, width)

/**
 * 转场进行中拦住两层页面上的指针事件。
 *
 * 必须用 [PointerEventPass.Initial]（父→子派发）而不是默认的 `Main`（子→父）：Main pass 里
 * 子页面的 clickable 先拿到事件，会在父层消费之前就判定为一次点击，表现为转场期间点一下
 * 就穿进新页面。改成 Initial 后父层先 consume，子页面收到时已是 consumed，点击不再生效。
 */
private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}
