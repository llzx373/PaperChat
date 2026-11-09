package com.paperchat.ui.motion

import android.graphics.BlurMaskFilter
import androidx.core.view.drawToBitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.min
import kotlin.random.Random

private data class GlyphPoint(
    val position: Offset,
    val color: Color,
    val delay: Float,
)

private data class GlyphPage(
    val image: ImageBitmap,
    val points: List<GlyphPoint>,
)

@Composable
internal fun <T> InkGlyphTransition(
    outgoing: T,
    current: T,
    progress: Float,
    onReady: (Boolean) -> Unit,
    content: @Composable (T) -> Unit,
) {
    var oldImage by remember(outgoing) { mutableStateOf<ImageBitmap?>(null) }
    var newImage by remember(current) { mutableStateOf<ImageBitmap?>(null) }
    var oldPage by remember(outgoing) { mutableStateOf<GlyphPage?>(null) }
    var newPage by remember(current) { mutableStateOf<GlyphPage?>(null) }
    val ready = oldPage != null && newPage != null

    LaunchedEffect(oldImage, newImage) {
        val old = oldImage
        val new = newImage
        if (old != null && new != null) {
            val built = withContext(Dispatchers.Default) {
                buildGlyphPage(old, InkTransitionDefaults.OutSeed) to
                    buildGlyphPage(new, InkTransitionDefaults.InSeed)
            }
            oldPage = built.first
            newPage = built.second
        }
    }
    LaunchedEffect(ready) { onReady(ready) }

    var captureStage by remember(outgoing, current) { mutableStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        if (!ready) {
            if (captureStage == 0) {
                CapturedWindowPage(
                    captureKey = outgoing,
                    onCaptured = {
                        oldImage = it
                        captureStage = 1
                    },
                ) {
                    content(outgoing)
                }
            } else {
                CapturedWindowPage(captureKey = current, onCaptured = { newImage = it }) {
                    content(current)
                }
            }
        } else {
            InkGlyphCanvas(
                oldPage = oldPage!!,
                newPage = newPage!!,
                progress = progress,
            )
        }
    }
}

@Composable
private fun CapturedWindowPage(
    captureKey: Any?,
    onCaptured: (ImageBitmap) -> Unit,
    content: @Composable () -> Unit,
) {
    val view = androidx.compose.ui.platform.LocalView.current
    Box(Modifier.fillMaxSize()) { content() }
    LaunchedEffect(captureKey) {
        androidx.compose.runtime.withFrameNanos {}
        onCaptured(view.drawToBitmap().asImageBitmap())
    }
}

@Composable
private fun InkGlyphCanvas(
    oldPage: GlyphPage,
    newPage: GlyphPage,
    progress: Float,
) {
    val bitmapPaint = remember { Paint() }
    val travelPx = with(LocalDensity.current) { InkTransitionDefaults.Travel.toPx() }
    val blurPx = with(LocalDensity.current) { InkTransitionDefaults.MaxBlur.toPx() }
    val pointSize = with(LocalDensity.current) { 2.2.dp.toPx() }
    Canvas(Modifier.fillMaxSize()) {
        val oldAlpha = 1f - (progress / 0.12f).coerceIn(0f, 1f)
        val newAlpha = ((progress - 0.9f) / 0.1f).coerceIn(0f, 1f)
        if (oldAlpha > 0f) {
            drawGlyphImage(oldPage.image, oldAlpha, progress / 0.12f * blurPx, bitmapPaint)
        }
        if (newAlpha > 0f) {
            drawGlyphImage(newPage.image, newAlpha, (1f - newAlpha) * blurPx, bitmapPaint)
        }
        drawGlyphPoints(
            points = oldPage.points,
            progress = progress,
            outgoing = true,
            travelPx = travelPx,
            pointSize = pointSize,
        )
        drawGlyphPoints(
            points = newPage.points,
            progress = progress,
            outgoing = false,
            travelPx = travelPx,
            pointSize = pointSize,
        )
    }
}

private fun DrawScope.drawGlyphImage(
    image: ImageBitmap,
    alpha: Float,
    blur: Float,
    paint: Paint,
) {
    paint.alpha = alpha
    paint.nativePaint.maskFilter = if (blur > 0.2f) {
        BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
    } else {
        null
    }
    drawIntoCanvas { canvas ->
        canvas.drawImageRect(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            paint = paint,
        )
    }
    paint.nativePaint.maskFilter = null
}

private fun DrawScope.drawGlyphPoints(
    points: List<GlyphPoint>,
    progress: Float,
    outgoing: Boolean,
    travelPx: Float,
    pointSize: Float,
) {
    val batches = HashMap<Long, MutableList<Offset>>()
    val colors = HashMap<Long, Color>()
    points.forEach { point ->
        val local: Float
        val alpha: Float
        val y: Float
        if (outgoing) {
            val start = point.delay * 0.1f
            val end = 0.42f + point.delay * 0.08f
            local = ((progress - start) / (end - start)).coerceIn(0f, 1f)
            alpha = (progress / 0.04f).coerceIn(0f, 1f) * (1f - local)
            y = point.position.y + local * travelPx
        } else {
            val start = 0.52f + point.delay * 0.12f
            local = ((progress - start) / 0.26f).coerceIn(0f, 1f)
            val handoff = 1f - ((progress - 0.9f) / 0.1f).coerceIn(0f, 1f)
            alpha = local * handoff
            y = point.position.y + (1f - local) * travelPx
        }
        if (alpha <= 0.01f) return@forEach
        val bucket = (alpha * 15f).toInt().coerceIn(1, 15)
        val colorKey = quantizedColor(point.color)
        val key = colorKey shl 4 or bucket.toLong()
        batches.getOrPut(key) { mutableListOf() }.add(Offset(point.position.x, y))
        colors.getOrPut(key) {
            point.color.copy(alpha = bucket / 15f)
        }
    }
    batches.forEach { (key, offsets) ->
        drawPoints(
            points = offsets,
            pointMode = PointMode.Points,
            color = colors.getValue(key),
            strokeWidth = pointSize,
            cap = StrokeCap.Round,
        )
    }
}

private fun quantizedColor(color: Color): Long {
    val argb = color.toArgb()
    val r = (argb shr 16 and 0xff) shr 4
    val g = (argb shr 8 and 0xff) shr 4
    val b = (argb and 0xff) shr 4
    return (r.toLong() shl 8) or (g.toLong() shl 4) or b.toLong()
}

private fun buildGlyphPage(image: ImageBitmap, seed: Float): GlyphPage {
    val scale = min(1f, 300f / image.width)
    val scaledWidth = (image.width * scale).toInt().coerceAtLeast(1)
    val scaledHeight = (image.height * scale).toInt().coerceAtLeast(1)
    val pixels = image.asAndroidBitmap()
        .copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        .asImageBitmap()
        .toPixelMap()
    val background = pixels[0, 0]
    val candidates = ArrayList<GlyphPoint>()
    val random = Random((seed * 10_000).toInt())
    for (y in 1 until scaledHeight - 1 step 3) {
        for (x in 1 until scaledWidth - 1 step 3) {
            val color = pixels[(x / scale).toInt(), (y / scale).toInt()]
            if (color.alpha < 0.45f) continue
            if (background.alpha > 0.5f && colorDistance(color, background) < 0.12f) continue
            val delay = groupHash(floor(x / 4f).toInt(), floor(y / 6f).toInt(), seed)
            candidates += GlyphPoint(
                position = Offset(x / scale, y / scale),
                color = color,
                delay = delay,
            )
        }
    }
    val points = if (candidates.size <= 1_400) {
        candidates
    } else {
        candidates.shuffled(random).take(1_400)
    }
    return GlyphPage(image = image, points = points)
}

private fun colorDistance(first: Color, second: Color): Float =
    (kotlin.math.abs(first.red - second.red) +
        kotlin.math.abs(first.green - second.green) +
        kotlin.math.abs(first.blue - second.blue)) / 3f

private fun groupHash(x: Int, y: Int, seed: Float): Float {
    val value = kotlin.math.sin(x * 127.1f + y * 311.7f + seed * 17f) * 43_758.5453f
    return value - floor(value)
}
