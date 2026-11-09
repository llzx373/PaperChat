package com.paperchat.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.feature.chat.ImageAttachmentDialog
import com.paperchat.ui.motion.inkBloom
import com.paperchat.ui.motion.paperEmerge
import com.paperchat.ui.theme.PaperColors
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text as CmText
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

sealed interface MdBlock {
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class BulletList(val items: List<List<MdBlock>>) : MdBlock
    data class OrderedList(val start: Int, val items: List<List<MdBlock>>) : MdBlock
    data class Quote(val children: List<MdBlock>) : MdBlock
    data class Code(val language: String?, val code: String) : MdBlock
    data class Image(val url: String, val alt: String) : MdBlock
    data class Table(
        val header: List<List<MdInline>>,
        val rows: List<List<List<MdInline>>>,
    ) : MdBlock
    data object Rule : MdBlock
}

sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Styled(
        val children: List<MdInline>,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val strike: Boolean = false,
    ) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val url: String, val children: List<MdInline>) : MdInline
    data class Break(val hard: Boolean) : MdInline
    data class ImageRef(val url: String, val alt: String) : MdInline
    data class Citation(val index: Int) : MdInline
}

object MarkdownParser {
    private val parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
        .build()

    fun parse(markdown: String): List<MdBlock> {
        if (markdown.isBlank()) return emptyList()
        val document = parser.parse(markdown) as Document
        return toBlocks(document)
    }

    private fun toBlocks(parent: Node): List<MdBlock> = buildList {
        var child = parent.firstChild
        while (child != null) {
            toBlock(child)?.let(::add)
            child = child.next
        }
    }

    private fun toBlock(node: Node): MdBlock? = when (node) {
        is Paragraph -> paragraphBlock(node)
        is Heading -> MdBlock.Heading(node.level, toInlines(node))
        is BulletList -> MdBlock.BulletList(listItems(node))
        is OrderedList -> MdBlock.OrderedList(node.startNumber, listItems(node))
        is BlockQuote -> MdBlock.Quote(toBlocks(node))
        is FencedCodeBlock -> MdBlock.Code(
            language = node.info?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() },
            code = node.literal.orEmpty(),
        )
        is IndentedCodeBlock -> MdBlock.Code(null, node.literal.orEmpty())
        is ThematicBreak -> MdBlock.Rule
        is TableBlock -> tableBlock(node)
        is HtmlBlock -> node.literal?.takeIf { it.isNotBlank() }?.let {
            MdBlock.Paragraph(listOf(MdInline.Text(it)))
        }
        else -> {
            val inlines = toInlines(node)
            if (inlines.isEmpty()) null else MdBlock.Paragraph(inlines)
        }
    }

    private fun paragraphBlock(node: Paragraph): MdBlock? {
        val meaningful = children(node).filterNot { it is SoftLineBreak || it is HardLineBreak }
        val onlyImage = meaningful.singleOrNull() as? Image
        if (onlyImage != null) {
            return MdBlock.Image(
                url = onlyImage.destination,
                alt = plainText(onlyImage),
            )
        }
        val inlines = toInlines(node)
        return if (inlines.isEmpty()) null else MdBlock.Paragraph(inlines)
    }

    private fun listItems(list: Node): List<List<MdBlock>> = buildList {
        var child = list.firstChild
        while (child != null) {
            if (child is ListItem) add(toBlocks(child))
            child = child.next
        }
    }

    private fun tableBlock(node: TableBlock): MdBlock.Table? {
        val head = children(node).filterIsInstance<TableHead>().firstOrNull()
        val body = children(node).filterIsInstance<TableBody>().firstOrNull()
        val headerRow = head?.let { rowsOf(it).firstOrNull() }
        val header = headerRow?.let { row -> cellsOf(row).map(::toInlines) }.orEmpty()
        if (header.isEmpty()) return null
        val rows = body?.let { bodyNode ->
            rowsOf(bodyNode).map { row -> cellsOf(row).map(::toInlines) }
        }.orEmpty()
        return MdBlock.Table(header, rows)
    }

    private fun rowsOf(parent: Node): List<TableRow> =
        children(parent).filterIsInstance<TableRow>()

    private fun cellsOf(row: TableRow): List<TableCell> =
        children(row).filterIsInstance<TableCell>()

    private fun toInlines(parent: Node): List<MdInline> = buildList {
        var child = parent.firstChild
        while (child != null) {
            if (child is CmText) {
                addAll(textInlines(child.literal))
            } else {
                toInline(child)?.let(::add)
            }
            child = child.next
        }
    }

    private fun textInlines(text: String): List<MdInline> {
        if (text.isEmpty()) return emptyList()
        val parts = mutableListOf<MdInline>()
        var cursor = 0
        citationPattern.findAll(text).forEach { match ->
            if (match.range.first > cursor) {
                parts += MdInline.Text(text.substring(cursor, match.range.first))
            }
            val index = match.groupValues[1].toIntOrNull()
            if (index != null && index > 0) {
                parts += MdInline.Citation(index)
            } else {
                parts += MdInline.Text(match.value)
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            parts += MdInline.Text(text.substring(cursor))
        }
        return parts
    }

    private val citationPattern = Regex("\\[(\\d{1,3})](?!\\()")

    private fun toInline(node: Node): MdInline? = when (node) {
        is CmText -> MdInline.Text(node.literal)
        is Emphasis -> MdInline.Styled(toInlines(node), italic = true)
        is StrongEmphasis -> MdInline.Styled(toInlines(node), bold = true)
        is Strikethrough -> MdInline.Styled(toInlines(node), strike = true)
        is Code -> MdInline.Code(node.literal)
        is Link -> MdInline.Link(node.destination, toInlines(node))
        is SoftLineBreak -> MdInline.Break(hard = false)
        is HardLineBreak -> MdInline.Break(hard = true)
        is Image -> MdInline.ImageRef(node.destination, plainText(node))
        is HtmlInline -> MdInline.Text(node.literal)
        else -> {
            val nested = toInlines(node)
            if (nested.isEmpty()) null else MdInline.Styled(nested)
        }
    }

    private fun plainText(node: Node): String = buildString {
        fun walk(current: Node?) {
            var child = current
            while (child != null) {
                when (child) {
                    is CmText -> append(child.literal)
                    is Code -> append(child.literal)
                    is SoftLineBreak, is HardLineBreak -> append(' ')
                    else -> walk(child.firstChild)
                }
                child = child.next
            }
        }
        walk(node.firstChild)
    }

    private fun children(node: Node): List<Node> = buildList {
        var child = node.firstChild
        while (child != null) {
            add(child)
            child = child.next
        }
    }
}

internal fun isSafeWebUrl(url: String): Boolean {
    val scheme = runCatching { java.net.URI(url).scheme }.getOrNull()
    return scheme?.equals("http", ignoreCase = true) == true ||
        scheme?.equals("https", ignoreCase = true) == true
}

private val LocalMarkdownImageOpener = staticCompositionLocalOf<(MdBlock.Image) -> Unit> { {} }

@Composable
fun MarkdownView(
    content: String,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    onCitationClick: (Int) -> Unit = {},
) {
    val blocks = remember(content) { MarkdownParser.parse(content) }
    var viewerImage by remember { mutableStateOf<MdBlock.Image?>(null) }
    CompositionLocalProvider(
        LocalMarkdownImageOpener provides { image -> viewerImage = image },
    ) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            blocks.forEachIndexed { index, block ->
                key(index) {
                    val isStreamingTail = streaming && index == blocks.lastIndex
                    MarkdownBlockView(
                        block = block,
                        onCitationClick = onCitationClick,
                        modifier = Modifier
                            .paperEmerge(
                                delayMillis = (index.coerceAtMost(6)) * 30,
                            )
                            .then(
                                if (isStreamingTail) {
                                    Modifier.inkBloom(content)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            }
        }
    }
    viewerImage?.let { image ->
        ImageAttachmentDialog(
            attachment = AttachmentEntity(
                id = image.url,
                messageId = "",
                kind = AttachmentKind.IMAGE,
                fileName = image.alt.ifBlank { "Markdown 图片" },
                mimeType = "image/jpeg",
                sizeBytes = 0,
                localPath = image.url,
                sendPath = image.url,
                createdAt = 0,
            ),
            onDismiss = { viewerImage = null },
        )
    }
}

@Composable
private fun MarkdownBlockView(
    block: MdBlock,
    onCitationClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    when (block) {
        is MdBlock.Paragraph -> Text(
            text = inlinesToAnnotatedString(block.inlines, onCitationClick),
            color = colors.ink,
            style = MaterialTheme.typography.bodyLarge,
            modifier = modifier.fillMaxWidth(),
        )

        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineLarge
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = inlinesToAnnotatedString(block.inlines, onCitationClick),
                color = colors.ink,
                style = style,
                modifier = modifier.fillMaxWidth(),
            )
        }

        is MdBlock.BulletList -> Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            block.items.forEach { item ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        text = "•",
                        color = colors.inkSecondary,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.width(18.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        item.forEach { child ->
                            MarkdownBlockView(child, onCitationClick)
                        }
                    }
                }
            }
        }

        is MdBlock.OrderedList -> Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            block.items.forEachIndexed { index, item ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        text = "${block.start + index}.",
                        color = colors.inkSecondary,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.width(28.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        item.forEach { child ->
                            MarkdownBlockView(child, onCitationClick)
                        }
                    }
                }
            }
        }

        is MdBlock.Quote -> Row(
            modifier = modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(colors.accent.copy(alpha = 0.35f)),
            )
            Column(
                modifier = Modifier
                    .padding(start = 13.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                block.children.forEach { child ->
                    MarkdownBlockView(child, onCitationClick)
                }
            }
        }

        is MdBlock.Code -> CodeBlockView(block, modifier)

        is MdBlock.Image -> MarkdownImageView(block, modifier)

        is MdBlock.Table -> TableView(block, onCitationClick, modifier)

        MdBlock.Rule -> HorizontalDivider(
            color = colors.rule,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MarkdownImageView(block: MdBlock.Image, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    val opener = LocalMarkdownImageOpener.current
    val uriHandler = LocalUriHandler.current
    val supported = isSafeWebUrl(block.url) || block.url.startsWith("data:image/")
    var loading by remember(block.url) { mutableStateOf(true) }
    var failed by remember(block.url) { mutableStateOf(false) }

    if (!supported) {
        Text(
            text = block.alt.ifBlank { "不支持的图片地址" },
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            modifier = modifier,
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.wash.copy(alpha = 0.55f))
            .clickable(enabled = !loading && !failed) { opener(block) },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = block.url,
            contentDescription = block.alt.ifBlank { "图片" },
            contentScale = ContentScale.FillWidth,
            onLoading = { loading = true },
            onSuccess = {
                loading = false
                failed = false
            },
            onError = {
                loading = false
                failed = true
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (loading) {
            Text(
                text = "图片加载中…",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
        if (failed) {
            Text(
                text = if (isSafeWebUrl(block.url)) "图片加载失败 · 打开链接" else "图片加载失败",
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier
                    .clickable(enabled = isSafeWebUrl(block.url)) {
                        uriHandler.openUri(block.url)
                    }
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun CodeBlockView(block: MdBlock.Code, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1200)
            copied = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.wash.copy(alpha = 0.68f))
            .border(1.dp, colors.rule.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 13.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = block.language ?: "code",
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
                    clipboard.setText(AnnotatedString(block.code))
                    copied = true
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "复制代码",
                    tint = colors.inkTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Text(
            text = block.code.trimEnd(),
            color = colors.ink,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            ),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 13.dp, end = 13.dp, top = 2.dp, bottom = 13.dp),
        )
    }
}

private val TableCellHorizontalPadding = 11.dp
private val TableColumnMinWidth = 56.dp

@Composable
private fun TableView(
    table: MdBlock.Table,
    onCitationClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val headerStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    val bodyStyle = MaterialTheme.typography.bodyMedium

    val header = table.header.map { inlinesToAnnotatedString(it, onCitationClick) }
    val rows = table.rows.map { row -> row.map { inlinesToAnnotatedString(it, onCitationClick) } }
    val columnCount = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)

    val naturalWidths = remember(table, headerStyle, bodyStyle, density) {
        List(columnCount) { index ->
            val headerWidth = header.getOrNull(index)
                ?.let { measurer.measure(it, headerStyle, maxLines = 1, softWrap = false).size.width }
                ?: 0
            val bodyWidth = rows.maxOfOrNull { row ->
                row.getOrNull(index)
                    ?.let { measurer.measure(it, bodyStyle, maxLines = 1, softWrap = false).size.width }
                    ?: 0
            } ?: 0
            with(density) {
                (maxOf(headerWidth, bodyWidth).toDp() + TableCellHorizontalPadding * 2)
                    .coerceAtLeast(TableColumnMinWidth)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columnWidths = remember(naturalWidths, maxWidth) {
            resolveTableColumnWidths(naturalWidths, maxWidth)
        }
        Column(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .clip(shape)
                .border(1.dp, colors.rule, shape),
        ) {
            TableRowView(
                cells = header,
                columnWidths = columnWidths,
                style = headerStyle,
                color = colors.ink,
            )
            rows.forEach { row ->
                HorizontalDivider(color = colors.rule.copy(alpha = 0.8f))
                TableRowView(
                    cells = row,
                    columnWidths = columnWidths,
                    style = bodyStyle,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

private fun resolveTableColumnWidths(
    naturalWidths: List<Dp>,
    availableWidth: Dp,
): List<Dp> {
    if (naturalWidths.isEmpty() || !availableWidth.value.isFinite()) return naturalWidths

    val totalWidth = naturalWidths.fold(0.dp) { total, width -> total + width }
    if (totalWidth < availableWidth) {
        val extra = availableWidth - totalWidth
        return naturalWidths.map { width -> width + extra * (width / totalWidth) }
    }
    if (totalWidth == availableWidth) return naturalWidths

    val minTotalWidth = TableColumnMinWidth * naturalWidths.size
    if (availableWidth <= minTotalWidth) {
        return naturalWidths.map { TableColumnMinWidth }
    }

    var low = TableColumnMinWidth
    var high = naturalWidths.max()
    repeat(24) {
        val mid = (low + high) / 2f
        val usedWidth = naturalWidths.fold(0.dp) { total, natural ->
            total + natural.coerceIn(TableColumnMinWidth, mid)
        }
        if (usedWidth <= availableWidth) low = mid else high = mid
    }
    return naturalWidths.map { it.coerceIn(TableColumnMinWidth, low) }
}

@Composable
private fun TableRowView(
    cells: List<AnnotatedString>,
    columnWidths: List<Dp>,
    style: TextStyle,
    color: Color,
) {
    Row(Modifier.fillMaxWidth()) {
        cells.forEachIndexed { index, cell ->
            Text(
                text = cell,
                color = color,
                style = style,
                modifier = Modifier
                    .width(columnWidths.getOrElse(index) { TableColumnMinWidth })
                    .padding(horizontal = TableCellHorizontalPadding, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun inlinesToAnnotatedString(
    inlines: List<MdInline>,
    onCitationClick: (Int) -> Unit,
): AnnotatedString {
    val colors = PaperTheme.colors
    return remember(inlines, colors.accent, onCitationClick) {
        buildAnnotatedString {
            appendInlines(inlines, SpanStyle(), colors, onCitationClick)
        }
    }
}

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<MdInline>,
    style: SpanStyle,
    colors: PaperColors,
    onCitationClick: (Int) -> Unit,
) {
    inlines.forEach { inline ->
        when (inline) {
            is MdInline.Text -> withStyle(style) { append(inline.text) }

            is MdInline.Styled -> appendInlines(
                inline.children,
                style.merge(
                    SpanStyle(
                        fontWeight = if (inline.bold) FontWeight.SemiBold else null,
                        fontStyle = if (inline.italic) FontStyle.Italic else null,
                        textDecoration = if (inline.strike) TextDecoration.LineThrough else null,
                    ),
                ),
                colors,
                onCitationClick,
            )

            is MdInline.Code -> withStyle(
                style.merge(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = colors.wash,
                        color = colors.ink,
                    ),
                ),
            ) {
                append(inline.text)
            }

            is MdInline.Link -> if (isSafeWebUrl(inline.url)) {
                withLink(
                    LinkAnnotation.Url(
                        url = inline.url,
                        styles = TextLinkStyles(
                            style = style.merge(
                                SpanStyle(
                                    color = colors.accent,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            ),
                        ),
                    ),
                ) {
                    appendInlines(inline.children, style, colors, onCitationClick)
                }
            } else {
                appendInlines(inline.children, style, colors, onCitationClick)
            }

            is MdInline.Break -> append(if (inline.hard) "\n" else " ")

            is MdInline.ImageRef -> withStyle(style) {
                append(inline.alt.ifBlank { "[图片]" })
            }

            is MdInline.Citation -> withLink(
                LinkAnnotation.Clickable(
                    tag = "citation-${inline.index}",
                    styles = TextLinkStyles(
                        style = style.merge(
                            SpanStyle(
                                color = colors.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                baselineShift = BaselineShift.Superscript,
                            ),
                        ),
                    ),
                    linkInteractionListener = { onCitationClick(inline.index) },
                ),
            ) {
                append("[${inline.index}]")
            }
        }
    }
}
