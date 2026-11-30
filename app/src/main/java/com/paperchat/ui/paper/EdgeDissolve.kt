package com.paperchat.ui.paper

import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.MotionScale
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.theme.PaperTheme

private fun smoothstep(start: Float, end: Float, value: Float): Float {
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
fun Modifier.edgeDissolve(
    top: Dp = 32.dp,
    intensity: Float = 1f,
    blurRadius: Dp = 18.dp,
): Modifier {
    val strength = intensity.coerceIn(0f, 1f)
    val density = LocalDensity.current
    val motionScale = LocalMotionScale.current
    val paperColor = PaperTheme.colors.paperTop
    val edgePx = with(density) { top.toPx() }
    val blurPx = with(density) { blurRadius.toPx() }

    // 把绘制块 hoist 到 remember：ChatPage 每 50ms 重组一次时不再重建 RenderNode、
    // RenderEffect 与 Brush；默认降档下只做一次普通绘制 + 纸色渐变，不再全屏录两遍。
    val dissolve = remember(edgePx, strength, blurPx, motionScale, paperColor) {
        if (strength <= 0.001f) {
            Modifier
        } else if (motionScale <= MotionScale.REDUCED) {
            Modifier.drawWithContent {
                drawContent()
                val edge = edgePx.coerceIn(0f, size.height)
                if (edge > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                paperColor,
                                paperColor.copy(alpha = 0.86f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = edge,
                        ),
                        size = Size(size.width, edge),
                    )
                }
            }
        } else {
            Modifier.drawWithCache {
                val edge = edgePx.coerceIn(0f, size.height)
                val sharpStops = Array(9) { index ->
                    val t = index / 8f
                    val sharpMix = smoothstep(0.80f, 1f, t)
                    val alpha = 1f - strength * (1f - sharpMix)
                    t to Color.Black.copy(alpha = alpha)
                }
                val blurredStops = Array(9) { index ->
                    val t = index / 8f
                    val sharpMix = smoothstep(0.80f, 1f, t)
                    val blurEntrance = smoothstep(0f, 0.12f, t)
                    t to Color.Black.copy(alpha = strength * blurEntrance * (1f - sharpMix))
                }
                val sharpMask = Brush.verticalGradient(*sharpStops, startY = 0f, endY = edge)
                val blurredMask = Brush.verticalGradient(*blurredStops, startY = 0f, endY = edge)
                val layerPaint = Paint()
                val blurEffect = RenderEffect.createBlurEffect(
                    blurPx,
                    blurPx,
                    Shader.TileMode.CLAMP,
                )
                val contentNode = RenderNode("edgeDissolve")

                onDrawWithContent {
                    if (edge <= 0f || blurPx <= 0f) {
                        drawContent()
                        return@onDrawWithContent
                    }

                    contentNode.setPosition(0, 0, size.width.toInt(), size.height.toInt())
                    val recordingCanvas = contentNode.beginRecording()
                    val previousCanvas = drawContext.canvas
                    drawContext.canvas = Canvas(recordingCanvas)
                    try {
                        drawContent()
                    } finally {
                        drawContext.canvas = previousCanvas
                        contentNode.endRecording()
                    }

                    val canvas = drawContext.canvas
                    contentNode.setRenderEffect(null)
                    canvas.saveLayer(Rect(0f, 0f, size.width, size.height), layerPaint)
                    canvas.nativeCanvas.drawRenderNode(contentNode)
                    drawRect(
                        brush = sharpMask,
                        size = size,
                        blendMode = BlendMode.DstIn,
                    )
                    canvas.restore()

                    contentNode.setRenderEffect(blurEffect)
                    canvas.saveLayer(Rect(0f, 0f, size.width, edge), layerPaint)
                    clipRect(right = size.width, bottom = edge) {
                        canvas.nativeCanvas.drawRenderNode(contentNode)
                    }
                    drawRect(
                        brush = blurredMask,
                        size = Size(size.width, edge),
                        blendMode = BlendMode.DstIn,
                    )
                    canvas.restore()
                    contentNode.setRenderEffect(null)
                }
            }
        }
    }
    return this.then(dissolve)
}
