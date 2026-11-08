package com.paperchat.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

val PaperEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
val InkEase = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

val LocalMotionScale = staticCompositionLocalOf { 1f }

@Composable
fun Modifier.paperFade(
    delayMillis: Int = 0,
    durationMillis: Int = 260,
): Modifier {
    val scale = LocalMotionScale.current.coerceIn(0f, 1f)
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((delayMillis * scale).toLong())
        started = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween((durationMillis * scale).toInt(), easing = PaperEase),
        label = "paperFade",
    )

    return this.graphicsLayer { this.alpha = if (scale <= 0f) 1f else alpha }
}

@Composable
fun Modifier.paperEmerge(
    delayMillis: Int = 0,
    durationMillis: Int = 320,
    rise: Dp = 8.dp,
): Modifier {
    val scale = LocalMotionScale.current.coerceIn(0f, 1f)
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((delayMillis * scale).toLong())
        started = true
    }

    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(
            durationMillis = (durationMillis * scale).toInt().coerceAtLeast(1),
            easing = PaperEase,
        ),
        label = "paperEmerge",
    )
    val risePx = with(LocalDensity.current) { rise.toPx() }

    return this.graphicsLayer {
        if (scale <= 0f) {
            alpha = 1f
            translationY = 0f
        } else {
            alpha = progress
            translationY = (1f - progress) * risePx
        }
    }
}

@Composable
fun Modifier.inkBloom(trigger: Any): Modifier {
    val scale = LocalMotionScale.current.coerceIn(0f, 1f)
    val alpha = remember { Animatable(1f) }

    LaunchedEffect(trigger, scale) {
        if (scale <= 0f) {
            alpha.snapTo(1f)
            return@LaunchedEffect
        }
        alpha.snapTo(0.62f)
        alpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = (180 * scale).toInt().coerceAtLeast(1),
                easing = LinearEasing,
            ),
        )
    }

    return this.graphicsLayer { this.alpha = alpha.value }
}

