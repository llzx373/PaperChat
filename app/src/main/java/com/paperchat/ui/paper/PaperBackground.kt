package com.paperchat.ui.paper

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.PaperTone
import com.paperchat.ui.theme.PaperColors
import com.paperchat.ui.theme.PaperTheme
import com.paperchat.ui.theme.paperColorsFor
import java.util.Random
import kotlin.math.max

@Composable
fun PaperSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = PaperTheme.colors
    val paperTone = PaperTheme.paperTone
    val shape = RectangleShape
    val noise = remember { createNoiseImage() }

    val baseBrush = remember(colors) {
        Brush.verticalGradient(listOf(colors.paperTop, colors.paperBottom))
    }
    // 纸纹与径向光晕依赖尺寸；放进 drawWithCache，只在尺寸/主题变化时重建
    // ImageShader 与 Brush，流式重组时不再每次绘制都分配原生物件。
    val paperEffects = remember(colors, paperTone, noise) {
        Modifier.drawWithCache {
            val noiseBrush = ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated))
            val topGlow = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (colors.isDark) 0.035f else 0.06f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.5f, -size.height * 0.08f),
                radius = size.width * 0.92f,
            )
            val vignette = Brush.radialGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.Black.copy(alpha = if (colors.isDark) 0.16f else 0.055f),
                ),
                center = Offset(size.width * 0.5f, size.height * 0.48f),
                radius = max(size.width, size.height) * 0.78f,
            )
            onDrawBehind {
                drawRect(
                    brush = noiseBrush,
                    alpha = if (colors.isDark) 0.02f else 0.035f,
                )
                drawRect(brush = topGlow)
                drawRect(brush = vignette)
                drawPrintedRules(paperTone, colors)
            }
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(baseBrush),
    ) {
        Box(Modifier.matchParentSize().then(paperEffects))

        Box(
            Modifier
                .matchParentSize()
                .border(1.dp, colors.rule.copy(alpha = 0.55f), shape),
        )

        content()
    }
}

@Composable
fun PaperStockPreview(
    paperTone: String,
    modifier: Modifier = Modifier,
) {
    val normalizedTone = PaperTone.normalize(paperTone)
    val colors = paperColorsFor(normalizedTone, darkTheme = false)
    Canvas(modifier.clip(RectangleShape)) {
        drawRect(Brush.verticalGradient(listOf(colors.paperTop, colors.paperBottom)))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(size.width * 0.25f, 0f),
                radius = size.width,
            ),
        )
        drawPrintedRules(normalizedTone, colors)
        drawRect(colors.rule.copy(alpha = 0.7f), alpha = 0.15f)
    }
}

private fun DrawScope.drawPrintedRules(paperTone: String, colors: PaperColors) {
    when (paperTone) {
        PaperTone.RULED -> {
            val spacing = 28.dp.toPx()
            var y = spacing
            while (y < size.height) {
                drawLine(
                    color = colors.accent.copy(alpha = if (colors.isDark) 0.24f else 0.18f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 0.7.dp.toPx(),
                )
                y += spacing
            }
        }

        PaperTone.GRAPH -> {
            val spacing = 20.dp.toPx()
            val lineColor = colors.graphRule
            val strokeWidth = 0.6.dp.toPx()
            var x = spacing
            while (x < size.width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth)
                x += spacing
            }
            var y = spacing
            while (y < size.height) {
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth)
                y += spacing
            }
        }

        PaperTone.DOT_GRID -> {
            val spacing = 20.dp.toPx()
            val dotColor = colors.inkTertiary.copy(alpha = if (colors.isDark) 0.5f else 0.42f)
            val radius = 0.75.dp.toPx()
            var y = spacing
            while (y < size.height) {
                var x = spacing
                while (x < size.width) {
                    drawCircle(dotColor, radius, Offset(x, y))
                    x += spacing
                }
                y += spacing
            }
        }
    }
}

private fun createNoiseImage(): ImageBitmap {
    val size = 256
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val random = Random(7)
    val pixels = IntArray(size * size)
    for (index in pixels.indices) {
        val luminance = if (random.nextBoolean()) 255 else 0
        val alpha = random.nextInt(26)
        pixels[index] = (alpha shl 24) or
            (luminance shl 16) or
            (luminance shl 8) or
            luminance
    }
    bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
    return bitmap.asImageBitmap()
}
