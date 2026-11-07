package com.paperchat.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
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

