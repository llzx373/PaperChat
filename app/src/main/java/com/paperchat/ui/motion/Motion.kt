package com.paperchat.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

val PaperEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

@Composable
fun Modifier.emerge(
    delayMillis: Int = 0,
    offsetY: Dp = 8.dp,
    blurRadius: Dp = 3.dp,
    durationMillis: Int = 320,
): Modifier {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMillis.toLong())
        started = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis, easing = PaperEase),
        label = "emergeAlpha",
    )
    val translationY by animateDpAsState(
        targetValue = if (started) 0.dp else offsetY,
        animationSpec = tween(durationMillis, easing = PaperEase),
        label = "emergeTranslation",
    )
    val blur by animateDpAsState(
        targetValue = if (started) 0.dp else blurRadius,
        animationSpec = tween(durationMillis, easing = PaperEase),
        label = "emergeBlur",
    )

    return this
        .graphicsLayer {
            this.alpha = alpha
            this.translationY = translationY.toPx()
        }
        .blur(blur)
}
