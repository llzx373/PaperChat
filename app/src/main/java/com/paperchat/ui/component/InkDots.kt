package com.paperchat.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.theme.PaperTheme
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun ThinkingDots(modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    if (LocalMotionScale.current <= 0f) {
        Canvas(modifier) {
            val dotRadius = 3.dp.toPx()
            val gap = 11.dp.toPx()
            val startX = size.width / 2f - gap
            val centerY = size.height / 2f
            repeat(3) { index ->
                drawCircle(
                    color = colors.ink.copy(alpha = 0.38f),
                    radius = dotRadius * 0.9f,
                    center = Offset(startX + index * gap, centerY),
                )
            }
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "thinking")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "thinkingProgress",
    )

    Canvas(modifier) {
        val dotRadius = 3.dp.toPx()
        val gap = 11.dp.toPx()
        val startX = size.width / 2f - gap
        val centerY = size.height / 2f
        repeat(3) { index ->
            val phase = ((progress - index * 0.17f) % 1f + 1f) % 1f
            val wave = if (phase < 0.55f) sin(phase / 0.55f * PI).toFloat() else 0f
            val alpha = 0.12f + 0.62f * wave
            drawCircle(
                color = colors.ink.copy(alpha = alpha),
                radius = dotRadius * (0.75f + 0.35f * wave),
                center = Offset(startX + index * gap, centerY),
            )
        }
    }
}

@Composable
fun InkTextCursor(modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    if (LocalMotionScale.current <= 0f) {
        Canvas(modifier) {
            drawRoundRect(
                color = colors.ink.copy(alpha = 0.75f),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "textCursor")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(680, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "textCursorAlpha",
    )

    Canvas(modifier) {
        drawRoundRect(
            color = colors.ink.copy(alpha = alpha),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
    }
}
