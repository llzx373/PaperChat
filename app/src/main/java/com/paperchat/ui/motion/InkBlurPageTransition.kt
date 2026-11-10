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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.paperchat.data.settings.MotionScale

@Composable
internal fun <T> InkBlurPageTransition(
    target: T,
    modifier: Modifier = Modifier,
    durationMillis: Int = InkTransitionDefaults.DurationMillis,
    easing: Easing = InkEase,
    content: @Composable (T) -> Unit,
) {
    var current by remember { mutableStateOf(target) }
    var outgoing by remember { mutableStateOf<T?>(null) }
    val progress = remember { Animatable(1f) }
    val motion = LocalMotionScale.current.coerceIn(0f, 1f)

    LaunchedEffect(target, motion) {
        if (target == current) {
            if (outgoing != null) {
                progress.snapTo(1f)
                outgoing = null
            }
            return@LaunchedEffect
        }
        outgoing = current
        current = target
        progress.snapTo(0f)
        if (motion <= 0f) {
            progress.snapTo(1f)
        } else {
            withFrameNanos {}
            withFrameNanos {}
            progress.animateTo(
                targetValue = InkTransitionDefaults.HandoffFraction,
                animationSpec = tween(
                    durationMillis = (
                        durationMillis * InkTransitionDefaults.HandoffFraction * motion
                    ).toInt(),
                    easing = easing,
                ),
            )
            withFrameNanos {}
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = (
                        durationMillis * (1f - InkTransitionDefaults.HandoffFraction) * motion
                    ).toInt(),
                    easing = easing,
                ),
            )
        }
        outgoing = null
    }

    val travelPx = with(LocalDensity.current) { InkTransitionDefaults.Travel.toPx() }
    val transitioning = outgoing != null

    Box(modifier) {
        outgoing?.let { old ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = if (motion <= MotionScale.REDUCED) {
                            0f
                        } else {
                            val p = progress.value
                            val outProgress = (
                                1f - p / InkTransitionDefaults.OutFraction
                            ).coerceIn(0f, 1f)
                            (1f - outProgress) * travelPx
                        }
                    }
                    .inkBlurDissolve(
                        progress = {
                            if (motion <= 0f) {
                                1f
                            } else {
                                (
                                    1f - progress.value / InkTransitionDefaults.OutFraction
                                ).coerceIn(0f, 1f)
                            }
                        },
                        seed = InkTransitionDefaults.OutSeed,
                    )
                    .blockPointerInput(),
            ) {
                content(old)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (motion <= MotionScale.REDUCED) {
                        0f
                    } else {
                        val p = progress.value
                        val inProgress = (
                            (p - InkTransitionDefaults.InDelayFraction) /
                                (1f - InkTransitionDefaults.InDelayFraction)
                            ).coerceIn(0f, 1f)
                        (1f - inProgress) * travelPx
                    }
                }
                .inkBlurDissolve(
                    progress = {
                        if (motion <= 0f) {
                            1f
                        } else {
                            (
                                (progress.value - InkTransitionDefaults.InDelayFraction) /
                                    (1f - InkTransitionDefaults.InDelayFraction)
                            ).coerceIn(0f, 1f)
                        }
                    },
                    seed = InkTransitionDefaults.InSeed,
                )
                .then(if (transitioning) Modifier.blockPointerInput() else Modifier),
        ) {
            content(current)
        }
    }
}

private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
}
