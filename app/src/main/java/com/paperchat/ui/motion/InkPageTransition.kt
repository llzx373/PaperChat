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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.MotionScale

object InkTransitionDefaults {
    const val DurationMillis = 500
    const val OutFraction = 0.48f
    const val InDelayFraction = 0.52f
    const val StaggerFraction = 0.22f
    const val OutSeed = 0.37f
    const val InSeed = 0.81f
    val MaxBlur = 4.dp
    val Travel = 5.dp
}

/**
 * 在同一张纸上用原位渐隐、渐现切换页面。
 *
 * 旧页面的文字墨点在原位分批模糊淡去；短暂留白后，新页面的墨点按字团浮现。
 * 动画结束后恢复实时、清晰的页面。纸面本身不参与转场。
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
    var glyphReady by remember { mutableStateOf(false) }
    val progress = remember { Animatable(1f) }
    val motion = LocalMotionScale.current.coerceIn(0f, 1f)

    LaunchedEffect(target, motion) {
        if (target == current) {
            if (outgoing != null) {
                progress.snapTo(1f)
                outgoing = null
                glyphReady = false
            }
            return@LaunchedEffect
        }
        outgoing = current
        current = target
        glyphReady = false
        progress.snapTo(0f)
        if (motion <= 0f) {
            progress.snapTo(1f)
            outgoing = null
        }
    }

    LaunchedEffect(glyphReady, motion, current, outgoing) {
        val ready = motion <= MotionScale.REDUCED || glyphReady
        if (!ready || outgoing == null) return@LaunchedEffect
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
        glyphReady = false
    }

    val p = if (motion <= 0f) 1f else progress.value
    val outProgress = (1f - p / InkTransitionDefaults.OutFraction).coerceIn(0f, 1f)
    val inProgress = (
        (p - InkTransitionDefaults.InDelayFraction) /
            (1f - InkTransitionDefaults.InDelayFraction)
        ).coerceIn(0f, 1f)

    Box(modifier) {
        val old = outgoing
        if (old != null) {
            if (motion <= MotionScale.REDUCED) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = outProgress }) {
                    content(old)
                }
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = inProgress }) {
                    content(current)
                }
            } else {
                InkGlyphTransition(
                    outgoing = old,
                    current = current,
                    progress = p,
                    onReady = { glyphReady = it },
                    content = content,
                )
            }
            Box(Modifier.fillMaxSize().blockPointerInput())
        } else {
            Box(Modifier.fillMaxSize()) { content(current) }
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
