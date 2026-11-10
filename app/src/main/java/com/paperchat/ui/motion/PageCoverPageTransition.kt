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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex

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
    var activeMotion by remember { mutableStateOf(PageTransitionMotion.COVER_FROM_RIGHT) }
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
    val shadowWidthPx = with(LocalDensity.current) { InkTransitionDefaults.CoverShadowWidth.toPx() }
    val exiting = activeMotion == PageTransitionMotion.EXIT_TO_LEFT ||
        activeMotion == PageTransitionMotion.EXIT_TO_RIGHT

    Box(
        modifier = modifier.drawWithContent {
            drawContent()
            if (!transitioning) return@drawWithContent

            val edge = transitionEdge(progress.value, size.width, activeMotion)
            val shadowOnLeft = activeMotion == PageTransitionMotion.COVER_FROM_RIGHT ||
                activeMotion == PageTransitionMotion.EXIT_TO_RIGHT
            if (shadowOnLeft) {
                val start = (edge - shadowWidthPx).coerceAtLeast(0f)
                if (edge > start) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = InkTransitionDefaults.CoverShadowAlpha),
                            ),
                            startX = start,
                            endX = edge,
                        ),
                        topLeft = Offset(start, 0f),
                        size = Size(edge - start, size.height),
                    )
                }
            } else {
                val end = (edge + shadowWidthPx).coerceAtMost(size.width)
                if (end > edge) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = InkTransitionDefaults.CoverShadowAlpha),
                                Color.Transparent,
                            ),
                            startX = edge,
                            endX = end,
                        ),
                        topLeft = Offset(edge, 0f),
                        size = Size(end - edge, size.height),
                    )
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
                        translationX = when (activeMotion) {
                            PageTransitionMotion.EXIT_TO_LEFT -> -size.width * p
                            PageTransitionMotion.EXIT_TO_RIGHT -> size.width * p
                            else -> 0f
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
                    translationX = when (activeMotion) {
                        PageTransitionMotion.COVER_FROM_LEFT -> -size.width * (1f - p)
                        PageTransitionMotion.COVER_FROM_RIGHT -> size.width * (1f - p)
                        else -> 0f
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

private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
}
