package com.paperchat.ui.paper

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.paperchat.ui.theme.PaperTheme
import java.util.Random
import androidx.compose.foundation.Canvas
import kotlin.math.max

@Composable
fun PaperSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(28.dp)
    val noise = remember { createNoiseImage() }

    Box(
        modifier = modifier
            .shadow(elevation = 14.dp, shape = shape, clip = false)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(colors.paperTop, colors.paperBottom),
                ),
            ),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(
                brush = ShaderBrush(
                    ImageShader(noise, TileMode.Repeated, TileMode.Repeated),
                ),
                alpha = if (colors.isDark) 0.02f else 0.035f,
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (colors.isDark) 0.035f else 0.06f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, -size.height * 0.08f),
                    radius = size.width * 0.92f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = if (colors.isDark) 0.16f else 0.055f),
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.48f),
                    radius = max(size.width, size.height) * 0.78f,
                ),
            )
        }

        Box(
            Modifier
                .matchParentSize()
                .border(1.dp, colors.rule.copy(alpha = 0.55f), shape),
        )

        content()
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
