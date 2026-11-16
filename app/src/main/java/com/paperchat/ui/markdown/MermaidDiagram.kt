package com.paperchat.ui.markdown

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.caverock.androidsvg.SVG
import com.paperchat.ui.theme.PaperTheme
import io.merman.Merman
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "MermaidDiagram"
private const val MAX_DIAGRAM_CACHE_BYTES = 20 * 1024 * 1024
private const val MAX_BITMAP_SIDE_PX = 4_096f
private const val MAX_BITMAP_PIXELS = 8_000_000f

private sealed interface DiagramState {
    data object Loading : DiagramState
    data class Ready(val bitmap: Bitmap) : DiagramState
    data class Failed(val error: Throwable) : DiagramState
}

private val diagramCache = object : LruCache<String, DiagramState.Ready>(MAX_DIAGRAM_CACHE_BYTES) {
    override fun sizeOf(key: String, value: DiagramState.Ready): Int = value.bitmap.byteCount
}

private val renderMutex = Mutex()

private fun renderOptions(darkTheme: Boolean): String = buildString {
    append("""{"version":3,"svg":{"pipeline":"resvg-safe","root_background_color":"transparent"}""")
    append(""","site_config":{"theme":""")
    append(if (darkTheme) "\"dark\"" else "\"default\"")
    append("}}")
}

internal fun sanitizeMermaidSvg(svg: String): String =
    svg.replace("orient=\"auto-start-reverse\"", "orient=\"auto\"")

private val viewBoxPattern = Regex("""viewBox\s*=\s*["']([^"']+)["']""")

internal fun mermaidSvgIntrinsicSize(svgText: String, svg: SVG): Pair<Float, Float> {
    val documentWidth = svg.documentWidth.takeIf { it > 0f }
    val documentHeight = svg.documentHeight.takeIf { it > 0f }
    if (documentWidth != null && documentHeight != null) return documentWidth to documentHeight

    val viewBox = viewBoxPattern.find(svgText)?.groupValues?.getOrNull(1)
        ?.trim()
        ?.split(Regex("[\\s,]+"))
        .orEmpty()
    val viewBoxWidth = viewBox.getOrNull(2)?.toFloatOrNull()?.takeIf { it > 0f }
    val viewBoxHeight = viewBox.getOrNull(3)?.toFloatOrNull()?.takeIf { it > 0f }
    return (documentWidth ?: viewBoxWidth ?: 800f) to (documentHeight ?: viewBoxHeight ?: 600f)
}

private suspend fun renderDiagram(
    source: String,
    darkTheme: Boolean,
    scale: Float,
): DiagramState = withContext(Dispatchers.Default) {
    val cacheKey = "$source\u0000$darkTheme\u0000$scale"
    synchronized(diagramCache) { diagramCache.get(cacheKey) }?.let { return@withContext it }
    renderMutex.withLock {
        synchronized(diagramCache) { diagramCache.get(cacheKey) }?.let { return@withLock it }
        try {
            val svgText = Merman.renderSvg(source, renderOptions(darkTheme))
            val svg = SVG.getFromString(sanitizeMermaidSvg(svgText))
            val (intrinsicWidth, intrinsicHeight) = mermaidSvgIntrinsicSize(svgText, svg)

            var renderScale = scale.coerceAtLeast(0.5f)
            renderScale = min(renderScale, MAX_BITMAP_SIDE_PX / intrinsicWidth)
            renderScale = min(renderScale, MAX_BITMAP_SIDE_PX / intrinsicHeight)
            val pixels = intrinsicWidth * intrinsicHeight * renderScale * renderScale
            if (pixels > MAX_BITMAP_PIXELS) {
                renderScale *= sqrt(MAX_BITMAP_PIXELS / pixels)
            }
            renderScale = renderScale.coerceAtLeast(0.05f)

            val widthPx = ceil(intrinsicWidth * renderScale).toInt().coerceAtLeast(1)
            val heightPx = ceil(intrinsicHeight * renderScale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawPicture(svg.renderToPicture(widthPx, heightPx))
            DiagramState.Ready(bitmap).also { rendered ->
                synchronized(diagramCache) { diagramCache.put(cacheKey, rendered) }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Mermaid render failed", error)
            DiagramState.Failed(error)
        } catch (error: LinkageError) {
            Log.w(TAG, "Merman native library unavailable", error)
            DiagramState.Failed(error)
        }
    }
}

@Composable
internal fun MermaidBlockView(block: MdBlock.Mermaid, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1200)
            copied = false
        }
    }

    val scale = density.density.coerceIn(1f, 2.5f)
    val rendered by produceState<DiagramState>(
        initialValue = DiagramState.Loading,
        block.source,
        colors.isDark,
        scale,
    ) {
        value = renderDiagram(block.source, colors.isDark, scale)
    }

    val state = rendered
    if (state is DiagramState.Failed) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "图表渲染失败，已显示源码",
                style = MaterialTheme.typography.labelMedium,
                color = colors.danger,
            )
            CodeBlockView(MdBlock.Code("mermaid", block.source))
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.washContent)
            .border(1.dp, colors.rule.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 13.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "mermaid",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier.weight(1f),
            )
            if (copied) {
                Text(
                    text = "已复制",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(block.source))
                    copied = true
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "复制 Mermaid 源码",
                    tint = colors.inkTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        when (state) {
            DiagramState.Loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "图表渲染中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }

            is DiagramState.Ready -> Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Image(
                    bitmap = state.bitmap.asImageBitmap(),
                    contentDescription = "Mermaid 图表",
                    modifier = Modifier
                        .width(with(density) { state.bitmap.width.toDp() })
                        .semantics { contentDescription = "Mermaid 图表" },
                )
            }

            is DiagramState.Failed -> Unit
        }
    }
}
