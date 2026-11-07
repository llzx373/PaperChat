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
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

object InkTransitionDefaults {
    const val DurationMillis = 500
    const val OutFraction = 0.55f
    const val InDelayFraction = 0.25f
    const val JitterFraction = 0.16f
    const val OutSeed = 0.37f
    const val InSeed = 0.81f
}

/**
 * 在同一张纸上用墨散效果切换页面。
 *
 * 旧页面先轻微抖动，再被墨滴扩散侵蚀；新页面从零散墨块中聚现。
 * 纸面本身不参与转场，调用方应把本组件放在纸张容器内部。
 *
 * ```
 * var page by rememberSaveable { mutableStateOf(Page.Chat) }
 * InkPageTransition(target = page, modifier = Modifier.fillMaxSize()) { current ->
 *     when (current) {
 *         Page.Chat -> ChatPage(...)
 *         Page.Settings -> SettingsPage(...)
 *     }
 * }
 * ```
 *
 * 单个元素也可以直接用 [inkDissolve] 控制进出。
 */
@Composable
fun <T> InkPageTransition(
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
        if (target == current) return@LaunchedEffect
        outgoing = current
        current = target
        progress.snapTo(0f)
        if (motion <= 0f) {
            progress.snapTo(1f)
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = (durationMillis * motion).toInt(),
                    easing = easing,
                ),
            )
        }
        outgoing = null
    }

    val p = if (motion <= 0f) 1f else progress.value
    val outProgress = (1f - p / InkTransitionDefaults.OutFraction).coerceIn(0f, 1f)
    val inProgress = (
        (p - InkTransitionDefaults.InDelayFraction) /
            (1f - InkTransitionDefaults.InDelayFraction)
        ).coerceIn(0f, 1f)
    val jitter = (1f - p / InkTransitionDefaults.JitterFraction).coerceIn(0f, 1f)

    Box(modifier) {
        outgoing?.let { old ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .inkDissolve(
                        progress = outProgress,
                        seed = InkTransitionDefaults.OutSeed,
                        jitter = jitter,
                    )
                    .blockPointerInput(),
            ) {
                content(old)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .inkDissolve(
                    progress = inProgress,
                    seed = InkTransitionDefaults.InSeed,
                ),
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
