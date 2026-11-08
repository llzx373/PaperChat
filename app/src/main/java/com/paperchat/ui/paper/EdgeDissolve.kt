package com.paperchat.ui.paper

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.edgeDissolve(
    top: Dp = 32.dp,
    intensity: Float = 1f,
): Modifier {
    val strength = intensity.coerceIn(0f, 1f)
    if (strength <= 0.001f) return this

    val stops = Array(9) { index ->
        val t = index / 8f
        val ramp = ((t - 0.62f) / 0.38f).coerceIn(0f, 1f)
        t to Color.Black.copy(alpha = 1f - strength * (1f - ramp * ramp))
    }

    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val edge = top.toPx().coerceAtMost(size.height)
            if (edge <= 0f) return@drawWithContent
            drawRect(
                brush = Brush.verticalGradient(
                    *stops,
                    startY = 0f,
                    endY = edge,
                ),
                size = Size(size.width, edge),
                blendMode = BlendMode.DstIn,
            )
        }
}
