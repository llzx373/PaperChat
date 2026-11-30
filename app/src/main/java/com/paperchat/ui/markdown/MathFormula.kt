package com.paperchat.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.RelativeSizeSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import android.util.LruCache
import android.view.View
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.paperchat.ui.component.composeFramedBitmap
import com.paperchat.ui.component.galleryExportFileName
import com.paperchat.ui.component.saveBitmapToGallery
import com.paperchat.ui.theme.PaperTheme
import io.ratex.RaTeXEngine
import io.ratex.RaTeXFontLoader
import io.ratex.RaTeXRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class RenderedMath(
    val bitmap: Bitmap,
    val baselinePx: Float,
)

private const val MAX_MATH_CACHE_BYTES = 16 * 1024 * 1024

private val renderedMathCache = object : LruCache<String, RenderedMath>(MAX_MATH_CACHE_BYTES) {
    override fun sizeOf(key: String, value: RenderedMath): Int = value.bitmap.byteCount
}

/**
 * 进程级公式位图缓存的内存压力回收，由 `PaperChatApp.onTrimMemory` / `onLowMemory` 调用：
 * RUNNING_LOW 至少清一半，UI_HIDDEN / COMPLETE / onLowMemory 全部清空。
 * 只移除缓存引用、不 `recycle()` 位图，正在显示的公式不受影响。
 */
internal fun trimMathCache(level: Int) = trimBitmapCacheOnMemoryPressure(renderedMathCache, level)

internal suspend fun renderMath(
    context: Context,
    latex: String,
    fontSizePx: Float,
    color: Int,
    displayMode: Boolean,
): RenderedMath = withContext(Dispatchers.Default) {
    val key = "$latex\u0000$fontSizePx\u0000$color\u0000$displayMode"
    synchronized(renderedMathCache) { renderedMathCache.get(key) }?.let { return@withContext it }
    RaTeXFontLoader.ensureLoaded(context.applicationContext)
    val displayList = RaTeXEngine.parse(latex, displayMode, color)
    val renderer = RaTeXRenderer(displayList, fontSizePx) { RaTeXFontLoader.getTypeface(it) }
    val bitmap = Bitmap.createBitmap(
        kotlin.math.ceil(renderer.widthPx).toInt().coerceAtLeast(1),
        kotlin.math.ceil(renderer.totalHeightPx).toInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    renderer.draw(Canvas(bitmap))
    RenderedMath(bitmap, renderer.heightPx).also { rendered ->
        synchronized(renderedMathCache) { renderedMathCache.put(key, rendered) }
    }
}

private class CachedMathSpan(private val math: RenderedMath) : ReplacementSpan() {
    override fun getSize(
        paint: Paint,
        text: CharSequence?,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?,
    ): Int {
        fm?.let {
            it.ascent = -kotlin.math.ceil(math.baselinePx).toInt()
            it.descent = kotlin.math.ceil(math.bitmap.height - math.baselinePx).toInt()
            it.top = it.ascent
            it.bottom = it.descent
        }
        return math.bitmap.width
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence?,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        canvas.drawBitmap(math.bitmap, x, y - math.baselinePx, null)
    }
}

@Composable
internal fun MathBlockView(block: MdBlock.MathBlock, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val clipboard = remember(context) {
        context.getSystemService(android.content.ClipboardManager::class.java)
    }
    val colors = PaperTheme.colors
    val color = colors.ink
    val fontSizePx = with(density) { MaterialTheme.typography.bodyLarge.fontSize.toPx() }
    var copied by remember(block.latex) { mutableStateOf(false) }
    var menuOpen by remember(block.latex) { mutableStateOf(false) }
    var saving by remember(block.latex) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1200)
            copied = false
        }
    }
    val rendered by produceState<Result<RenderedMath>?>(initialValue = null, block.latex, fontSizePx, color) {
        value = runCatching {
            renderMath(context, block.latex, fontSizePx, color.toArgb(), displayMode = true)
        }
    }

    val math = rendered?.getOrNull()
    val paddingPx = with(density) { 24.dp.roundToPx() }

    fun saveFormulaImage(bitmap: Bitmap) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                val framed = withContext(Dispatchers.Default) {
                    composeFramedBitmap(
                        source = bitmap,
                        backgroundColor = colors.paper.toArgb(),
                        paddingPx = paddingPx,
                    )
                }
                val result = saveBitmapToGallery(
                    context = context,
                    bitmap = framed,
                    displayName = galleryExportFileName("Formula"),
                )
                menuOpen = false
                android.widget.Toast.makeText(
                    context,
                    if (result.isSuccess) "已保存到相册" else "保存失败",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                menuOpen = false
                android.widget.Toast.makeText(
                    context,
                    "保存失败",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            } finally {
                saving = false
            }
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        val result = rendered
        if (result?.isSuccess == true) {
            val renderedMath = result.getOrThrow()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
                    .semantics { contentDescription = "数学公式：${block.latex}" },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = renderedMath.bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .width(with(density) { renderedMath.bitmap.width.toDp() })
                        .height(with(density) { renderedMath.bitmap.height.toDp() }),
                )
            }
        } else {
            Text(
                text = if (result == null) "公式渲染中…" else block.latex,
                color = if (result == null) colors.inkTertiary else colors.danger,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .semantics { contentDescription = "数学公式：${block.latex}" },
            )
        }
        if (copied) {
            Text(
                text = "已复制",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 40.dp),
            )
        }
        // R-05：复制按钮改为「更多」菜单；渲染成功时才提供存图入口。
        Box(modifier = Modifier.align(Alignment.TopEnd)) {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "公式操作",
                    tint = colors.inkTertiary,
                    modifier = Modifier.size(17.dp),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = colors.paperElevated,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "复制公式源码",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("LaTeX 公式", block.latex),
                        )
                        copied = true
                    },
                )
                if (math != null) {
                    DropdownMenuItem(
                        enabled = !saving,
                        text = {
                            Text(
                                text = if (saving) "正在保存…" else "存为图片",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                            )
                        },
                        onClick = { saveFormulaImage(math.bitmap) },
                    )
                }
            }
        }
    }
}

internal fun hasMath(inlines: List<MdInline>): Boolean = inlines.any {
    it is MdInline.Math || (it is MdInline.Styled && hasMath(it.children)) ||
        (it is MdInline.Link && hasMath(it.children))
}

@Composable
internal fun MathParagraphView(
    inlines: List<MdInline>,
    onCitationClick: (Int) -> Unit,
    color: ComposeColor,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val textSizePx = with(density) {
        (if (style.fontSize == TextUnit.Unspecified) MaterialTheme.typography.bodyLarge.fontSize else style.fontSize).toPx()
    }
    val fontSizeDp = textSizePx / density.density
    val codeBackground = PaperTheme.colors.washSubtle.toArgb()
    val plain = remember(inlines) { mathAwarePlainText(inlines) }
    // R-14：`[hN]` 与 `[n]` 一样可点；回调由 MarkdownView 通过 CompositionLocal 提供。
    val onHistoryClick = LocalHistoryCitationClick.current
    val fallback = remember(inlines, color, onCitationClick, onHistoryClick) {
        mathFallbackSpanned(inlines, color.toArgb(), onCitationClick, onHistoryClick)
    }
    var rendered by remember(inlines, textSizePx, color) { mutableStateOf<Spanned?>(null) }

    LaunchedEffect(inlines, textSizePx, color, codeBackground) {
        rendered = runCatching {
            val builder = SpannableStringBuilder()
            appendMathInlines(
                context = context,
                builder = builder,
                inlines = inlines,
                fontSizeDp = fontSizeDp,
                color = color.toArgb(),
                codeBackground = codeBackground,
                onCitationClick = onCitationClick,
                onHistoryClick = onHistoryClick,
            )
            builder as Spanned
        }.getOrNull()
    }

    AndroidView(
        factory = { viewContext ->
            TextView(viewContext).apply {
                setTextIsSelectable(true)
                movementMethod = LinkMovementMethod.getInstance()
                setLineSpacing(0f, 1.25f)
                setPadding(0, 0, 0, 0)
            }
        },
        update = { textView ->
            textView.setTextColor(color.toArgb())
            textView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, textSizePx)
            textView.contentDescription = plain
            textView.text = rendered ?: fallback
        },
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = plain },
    )
}

private suspend fun appendMathInlines(
    context: Context,
    builder: SpannableStringBuilder,
    inlines: List<MdInline>,
    fontSizeDp: Float,
    color: Int,
    codeBackground: Int,
    onCitationClick: (Int) -> Unit,
    onHistoryClick: (Int) -> Unit,
    styled: MdInline.Styled? = null,
) {
    inlines.forEach { inline ->
        val start = builder.length
        when (inline) {
            is MdInline.Text -> builder.append(inline.text)
            is MdInline.Styled -> appendMathInlines(
                context,
                builder,
                inline.children,
                fontSizeDp,
                color,
                codeBackground,
                onCitationClick,
                onHistoryClick,
                inline,
            )
            is MdInline.Code -> {
                builder.append(inline.text)
                builder.setSpan(TypefaceSpan("monospace"), start, builder.length)
                builder.setSpan(BackgroundColorSpan(codeBackground), start, builder.length)
            }
            is MdInline.Link -> {
                appendMathInlines(
                    context,
                    builder,
                    inline.children,
                    fontSizeDp,
                    color,
                    codeBackground,
                    onCitationClick,
                    onHistoryClick,
                    styled,
                )
                if (isSafeWebUrl(inline.url)) {
                    builder.setSpan(URLSpan(inline.url), start, builder.length)
                    builder.setSpan(UnderlineSpan(), start, builder.length)
                }
            }
            is MdInline.Break -> builder.append(if (inline.hard) "\n" else " ")
            is MdInline.Math -> {
                builder.append('\u200B')
                builder.setSpan(
                    CachedMathSpan(
                        renderMath(
                            context = context,
                            latex = inline.latex,
                            fontSizePx = fontSizeDp * context.resources.displayMetrics.density,
                            color = color,
                            displayMode = false,
                        ),
                    ),
                    start,
                    builder.length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            is MdInline.ImageRef -> builder.append(inline.alt.ifBlank { "[图片]" })
            is MdInline.Citation -> {
                builder.append("[${inline.index}]")
                builder.setSpan(CitationClickableSpan(color) { onCitationClick(inline.index) }, start, builder.length)
                builder.setSpan(SuperscriptSpan(), start, builder.length)
                builder.setSpan(RelativeSizeSpan(0.65f), start, builder.length)
            }
            is MdInline.HistoryCitation -> {
                builder.append("[h${inline.index}]")
                builder.setSpan(CitationClickableSpan(color) { onHistoryClick(inline.index) }, start, builder.length)
                builder.setSpan(SuperscriptSpan(), start, builder.length)
                builder.setSpan(RelativeSizeSpan(0.65f), start, builder.length)
            }
            else -> Unit
        }
        if (styled != null && inline !is MdInline.Math && builder.length > start) {
            if (styled.bold) builder.setSpan(StyleSpan(android.graphics.Typeface.BOLD), start, builder.length)
            if (styled.italic) builder.setSpan(StyleSpan(android.graphics.Typeface.ITALIC), start, builder.length)
            if (styled.strike) builder.setSpan(StrikethroughSpan(), start, builder.length)
            if (styled.underline) builder.setSpan(UnderlineSpan(), start, builder.length)
            if (styled.superscript) builder.setSpan(SuperscriptSpan(), start, builder.length)
            if (styled.subscript) builder.setSpan(SubscriptSpan(), start, builder.length)
        }
    }
}

private class CitationClickableSpan(
    private val color: Int,
    private val onClick: () -> Unit,
) : ClickableSpan() {
    override fun onClick(widget: View) = onClick()
    override fun updateDrawState(ds: TextPaint) {
        ds.color = color
        ds.isUnderlineText = false
    }
}

private fun SpannableStringBuilder.setSpan(span: Any, start: Int, end: Int) {
    setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
}

private fun mathAwarePlainText(inlines: List<MdInline>): String = buildString {
    fun appendMathText(items: List<MdInline>): Unit = items.forEach { inline ->
        when (inline) {
            is MdInline.Text -> append(inline.text)
            is MdInline.Styled -> appendMathText(inline.children)
            is MdInline.Code -> append(inline.text)
            is MdInline.Link -> appendMathText(inline.children)
            is MdInline.Break -> append(if (inline.hard) '\n' else ' ')
            is MdInline.Math -> append("数学公式：${inline.latex}")
            is MdInline.ImageRef -> append(inline.alt)
            is MdInline.Citation -> append("[${inline.index}]")
            is MdInline.HistoryCitation -> append("[h${inline.index}]")
            else -> Unit
        }
    }
    appendMathText(inlines)
}

private fun mathFallbackSpanned(
    inlines: List<MdInline>,
    color: Int,
    onCitationClick: (Int) -> Unit,
    onHistoryClick: (Int) -> Unit,
): Spanned = SpannableStringBuilder().apply {
    fun appendFallback(items: List<MdInline>): Unit = items.forEach { inline ->
        val start = length
        when (inline) {
            is MdInline.Text -> append(inline.text)
            is MdInline.Styled -> appendFallback(inline.children)
            is MdInline.Code -> append(inline.text)
            is MdInline.Link -> appendFallback(inline.children)
            is MdInline.Break -> append(if (inline.hard) '\n' else ' ')
            is MdInline.Math -> append("${'$'}${inline.latex}${'$'}")
            is MdInline.ImageRef -> append(inline.alt)
            is MdInline.Citation -> {
                append("[${inline.index}]")
                setSpan(CitationClickableSpan(color) { onCitationClick(inline.index) }, start, length)
            }
            is MdInline.HistoryCitation -> {
                append("[h${inline.index}]")
                setSpan(CitationClickableSpan(color) { onHistoryClick(inline.index) }, start, length)
            }
            else -> Unit
        }
    }
    appendFallback(inlines)
}
