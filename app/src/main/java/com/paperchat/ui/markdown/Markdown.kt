package com.paperchat.ui.markdown

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.feature.chat.ImageAttachmentDialog
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.paperEmerge
import com.paperchat.ui.theme.PaperColors
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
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

enum class MdAlignment { START, CENTER, END }

data class MdListItem(
    val checked: Boolean?,
    val blocks: List<MdBlock>,
)

/**
 * ```map 围栏里的一个地点（FR-MAP-08）。
 *
 * 只声明模型能可靠给出的字段：`name` 必填，`address` / 坐标 / 距离都可缺省。
 * 没有坐标时正文地点卡只显示文字，缩略图退到纸色占位。
 */
data class MdPlace(
    val name: String,
    val address: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val distanceMeters: Int? = null,
)

sealed interface MdBlock {
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class BulletList(val items: List<MdListItem>) : MdBlock
    data class OrderedList(val start: Int, val items: List<MdListItem>) : MdBlock
    data class Quote(val children: List<MdBlock>) : MdBlock
    data class Code(val language: String?, val code: String) : MdBlock
    data class Mermaid(val source: String) : MdBlock
    data class MapPlaces(val places: List<MdPlace>) : MdBlock
    data class MathBlock(val latex: String) : MdBlock
    data class Image(val url: String, val alt: String) : MdBlock
    data class Table(
        val header: List<List<MdInline>>,
        val rows: List<List<List<MdInline>>>,
        val alignments: List<MdAlignment>,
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
        val underline: Boolean = false,
        val superscript: Boolean = false,
        val subscript: Boolean = false,
    ) : MdInline
    data class Code(val text: String) : MdInline
    data class Math(val latex: String) : MdInline
    data class Link(val url: String, val children: List<MdInline>) : MdInline
    data class Break(val hard: Boolean) : MdInline
    data class ImageRef(val url: String, val alt: String) : MdInline
    data class Citation(val index: Int) : MdInline
    /** R-14：历史会话来源，编号独立于网页 / 地点的 [Citation]。 */
    data class HistoryCitation(val index: Int) : MdInline
}

private data class HtmlTagInline(
    val name: String,
    val closing: Boolean,
) : MdInline

internal data class ParsedMarkdown(
    val source: String,
    val blocks: List<MdBlock>,
    val blockEnds: List<Int>,
)

object MarkdownParser {
    private val parser = Parser.builder()
        .extensions(
            listOf(
                TablesExtension.create(),
                StrikethroughExtension.create(),
                AutolinkExtension.create(),
                TaskListItemsExtension.create(),
            ),
        )
        .includeSourceSpans(org.commonmark.parser.IncludeSourceSpans.BLOCKS)
        .build()

    private val protectedMath = ThreadLocal<Map<String, ProtectedMath>>()
    private val currentSource = ThreadLocal<String>()
    private val currentSourceOffset = ThreadLocal<Int>()

    fun parse(markdown: String): List<MdBlock> = parseStreaming(null, markdown).blocks

    internal fun parseStreaming(previous: ParsedMarkdown?, markdown: String): ParsedMarkdown {
        if (markdown.isBlank()) return ParsedMarkdown("", emptyList(), emptyList())
        val protectedMarkdown = protectMath(markdown)
        val source = protectedMarkdown.markdown
        protectedMath.set(protectedMarkdown.formulas)
        currentSource.set(source)
        return try {
            val reusableCount = reusableBlockCount(previous, source)
            val tailStart = previous?.blockEnds?.getOrNull(reusableCount - 1) ?: 0
            currentSourceOffset.set(tailStart)
            val document = parser.parse(source.substring(tailStart)) as Document
            val tail = readBlocks(document, tailStart)
            ParsedMarkdown(
                source = source,
                blocks = previous?.blocks?.take(reusableCount).orEmpty() + tail.blocks,
                blockEnds = previous?.blockEnds?.take(reusableCount).orEmpty() + tail.blockEnds,
            )
        } finally {
            protectedMath.remove()
            currentSource.remove()
            currentSourceOffset.remove()
        }
    }

    private fun reusableBlockCount(previous: ParsedMarkdown?, source: String): Int {
        previous ?: return 0
        val count = (previous.blocks.size - 2).coerceAtLeast(0)
        if (count == 0 || previous.blockEnds.size != previous.blocks.size) return 0
        val tailStart = previous.blockEnds[count - 1]
        if (tailStart <= 0 || tailStart > source.length || tailStart > previous.source.length) return 0
        // regionMatches 直接比较，避免每次流式更新都复制一份旧前缀。
        return if (source.regionMatches(0, previous.source, 0, tailStart)) count else 0
    }

    private fun readBlocks(document: Document, sourceOffset: Int): ParsedMarkdown {
        val blocks = mutableListOf<MdBlock>()
        val ends = mutableListOf<Int>()
        var child = document.firstChild
        while (child != null) {
            toBlock(child)?.let { block ->
                blocks += block
                ends += sourceOffset + child.sourceSpans.maxOf { it.inputIndex + it.length }
            }
            child = child.next
        }
        return ParsedMarkdown("", blocks, ends)
    }

    private fun math(id: String): ProtectedMath? = protectedMath.get()?.get(id)

    private fun toBlocks(parent: Node): List<MdBlock> = blocksFrom(parent.firstChild)

    private fun blocksFrom(first: Node?): List<MdBlock> = buildList {
        var child = first
        while (child != null) {
            toBlock(child)?.let(::add)
            child = child.next
        }
    }

    private fun toBlock(node: Node): MdBlock? = when (node) {
        is Paragraph -> paragraphBlock(node)
        is Heading -> MdBlock.Heading(node.level, toInlines(node))
        is BulletList -> MdBlock.BulletList(listItems(node))
        is OrderedList -> MdBlock.OrderedList(node.markerStartNumber ?: 1, listItems(node))
        is BlockQuote -> MdBlock.Quote(toBlocks(node))
        is FencedCodeBlock -> fencedBlock(node)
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

    private fun fencedBlock(node: FencedCodeBlock): MdBlock {
        val language = node.info?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }
        val code = node.literal.orEmpty()
        // 未闭合的围栏一律当代码块：流式解析每 50ms 跑一次，半截围栏不能让正文卡闪成空块。
        if (!isFenceClosed(node)) return MdBlock.Code(language, code)
        return when {
            language.equals("mermaid", ignoreCase = true) -> MdBlock.Mermaid(code.trimEnd())
            language.equals("map", ignoreCase = true) ->
                parseInlinePlaces(code)?.let { MdBlock.MapPlaces(it) } ?: MdBlock.Code(language, code)
            else -> MdBlock.Code(language, code)
        }
    }

    /**
     * 解析 ```map 围栏正文：JSON 数组 `[{...}]` 或单个对象 `{...}`，最多取前 [MAX_INLINE_PLACES] 个地点。
     *
     * 每项 `name` 必填且非空；`latitude` / `longitude` 可选，但必须成对且落在 -90..90 / -180..180；
     * `distanceMeters` 可选。非法 JSON、空数组、缺 name、坐标只给一半或越界都返回 null，
     * 由 [fencedBlock] 退回 [MdBlock.Code]，与 Mermaid 未闭合时的降级口径一致。
     */
    internal fun parseInlinePlaces(raw: String): List<MdPlace>? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val root = runCatching { mapFenceJson.parseToJsonElement(text) }.getOrNull() ?: return null
        val entries = when (root) {
            is JsonArray -> root
            is JsonObject -> JsonArray(listOf(root))
            else -> return null
        }
        if (entries.isEmpty()) return null
        // 先截断再校验：第 6 个之后的条目本来就渲染不到，不该因为它的错误丢掉整块地点。
        return runCatching {
            entries.take(MAX_INLINE_PLACES).map { entry -> (entry as JsonObject).toMdPlace() }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private val mapFenceJson = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    private const val MAX_INLINE_PLACES = 5

    private fun JsonObject.toMdPlace(): MdPlace {
        val name = stringField("name") ?: error("name 缺失")
        val latitude = numberField("latitude")
        val longitude = numberField("longitude")
        check((latitude == null) == (longitude == null)) { "经纬度必须成对" }
        check(latitude == null || latitude in -90.0..90.0) { "纬度越界" }
        check(longitude == null || longitude in -180.0..180.0) { "经度越界" }
        return MdPlace(
            name = name,
            address = stringField("address").orEmpty(),
            latitude = latitude,
            longitude = longitude,
            distanceMeters = numberField("distanceMeters")?.toInt(),
        )
    }

    private fun JsonObject.stringField(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        return primitive.content.trim().takeIf { it.isNotEmpty() }
    }

    private fun JsonObject.numberField(key: String): Double? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: error("$key 不是数字")
        return primitive.content.toDoubleOrNull()?.takeIf { it.isFinite() } ?: error("$key 不是数字")
    }

    private fun isFenceClosed(node: FencedCodeBlock): Boolean {
        val source = currentSource.get() ?: return true
        val offset = currentSourceOffset.get() ?: 0
        val start = node.sourceSpans.minOfOrNull { it.inputIndex }?.plus(offset) ?: return true
        val end = node.sourceSpans.maxOfOrNull { it.inputIndex + it.length }?.plus(offset) ?: return true
        if (start < 0 || end > source.length || end <= start) return false
        val closingLine = source.substring(start, end)
            .lineSequence()
            .lastOrNull { it.isNotBlank() }
            ?: return false
        val trimmed = closingLine.trimStart(' ')
        if (closingLine.length - trimmed.length > 3) return false
        if (trimmed.length < node.fenceLength) return false
        val fence = trimmed.take(node.fenceLength)
        return fence.all { it == node.fenceChar } && trimmed.drop(node.fenceLength).isBlank()
    }

    private fun paragraphBlock(node: Paragraph): MdBlock? {
        val meaningful = children(node).filterNot { it is SoftLineBreak || it is HardLineBreak }
        val onlyMath = (meaningful.singleOrNull() as? CmText)?.literal
            ?.let { mathTokenPattern.matchEntire(it) }
            ?.let { math(it.groupValues[1]) }
            ?.takeIf { it.block }
        if (onlyMath != null) return MdBlock.MathBlock(onlyMath.latex)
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

    private fun listItems(list: Node): List<MdListItem> = buildList {
        var child = list.firstChild
        while (child != null) {
            if (child is ListItem) {
                var first = child.firstChild
                var checked: Boolean? = null
                val marker = first as? TaskListItemMarker
                if (marker != null) {
                    checked = marker.isChecked
                    first = marker.next
                }
                add(MdListItem(checked = checked, blocks = blocksFrom(first)))
            }
            child = child.next
        }
    }

    private fun tableBlock(node: TableBlock): MdBlock.Table? {
        val head = children(node).filterIsInstance<TableHead>().firstOrNull()
        val body = children(node).filterIsInstance<TableBody>().firstOrNull()
        val headerRow = head?.let { rowsOf(it).firstOrNull() } ?: return null
        val headerCells = cellsOf(headerRow)
        val header = headerCells.map(::toInlines)
        if (header.isEmpty()) return null
        val rows = body?.let { bodyNode ->
            rowsOf(bodyNode).map { row -> cellsOf(row).map(::toInlines) }
        }.orEmpty()
        val alignments = headerCells.map { cell ->
            when (cell.alignment) {
                TableCell.Alignment.CENTER -> MdAlignment.CENTER
                TableCell.Alignment.RIGHT -> MdAlignment.END
                else -> MdAlignment.START
            }
        }
        return MdBlock.Table(header, rows, alignments)
    }

    private fun rowsOf(parent: Node): List<TableRow> =
        children(parent).filterIsInstance<TableRow>()

    private fun cellsOf(row: TableRow): List<TableCell> =
        children(row).filterIsInstance<TableCell>()

    private fun toInlines(parent: Node): List<MdInline> {
        val raw = mutableListOf<MdInline>()
        var child = parent.firstChild
        while (child != null) {
            if (child is CmText) {
                raw.addAll(textInlines(child.literal))
            } else {
                toInline(child)?.let(raw::add)
            }
            child = child.next
        }
        return applyHtmlTags(raw)
    }

    private fun textInlines(text: String): List<MdInline> {
        if (text.isEmpty()) return emptyList()
        val parts = mutableListOf<MdInline>()
        var cursor = 0
        mathTokenPattern.findAll(text).forEach { match ->
            if (match.range.first > cursor) {
                parts += cjkStrongInlines(text.substring(cursor, match.range.first))
            }
            val formula = math(match.groupValues[1])
            if (formula != null) parts += MdInline.Math(formula.latex)
            else parts += MdInline.Text(match.value)
            cursor = match.range.last + 1
        }
        if (cursor < text.length) parts += cjkStrongInlines(text.substring(cursor))
        return parts
    }

    private fun cjkStrongInlines(text: String): List<MdInline> {
        val parts = mutableListOf<MdInline>()
        var cursor = 0
        cjkStrongPattern.findAll(text).forEach { match ->
            val content = match.groupValues[1]
            val following = match.groupValues[2].single()
            if (!isCjkStrongBoundary(content, following)) return@forEach
            if (match.range.first > cursor) {
                parts += citationInlines(text.substring(cursor, match.range.first))
            }
            parts += MdInline.Styled(citationInlines(content), bold = true)
            cursor = match.range.last + 1
        }
        if (cursor < text.length) parts += citationInlines(text.substring(cursor))
        return parts
    }

    private fun isCjkStrongBoundary(content: String, following: Char): Boolean {
        if (content.isEmpty() || content.first().isWhitespace() || content.last().isWhitespace()) {
            return false
        }
        val punctuation = when (Character.getType(content.last()).toByte()) {
            Character.CONNECTOR_PUNCTUATION,
            Character.DASH_PUNCTUATION,
            Character.START_PUNCTUATION,
            Character.END_PUNCTUATION,
            Character.INITIAL_QUOTE_PUNCTUATION,
            Character.FINAL_QUOTE_PUNCTUATION,
            Character.OTHER_PUNCTUATION,
            -> true
            else -> false
        }
        val script = Character.UnicodeScript.of(following.code)
        return punctuation && script in setOf(
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL,
        )
    }

    private val cjkStrongPattern = Regex("\\*\\*(?=\\S)([^*\\n]*?\\S)\\*\\*(?=(.))")

    private fun citationInlines(text: String): List<MdInline> {
        if (text.isEmpty()) return emptyList()
        val parts = mutableListOf<MdInline>()
        var cursor = 0
        // `[n]` 与 `[hN]` 是两套编号：前缀不同，互不覆盖，同一段文字里可以相邻出现。
        val matches = citationPattern.findAll(text).map { it to false } +
            historyCitationPattern.findAll(text).map { it to true }
        matches.sortedBy { it.first.range.first }.forEach { (match, history) ->
            if (match.range.first > cursor) {
                parts += MdInline.Text(text.substring(cursor, match.range.first))
            }
            val index = match.groupValues[1].toIntOrNull()
            parts += when {
                index == null || index <= 0 -> MdInline.Text(match.value)
                history -> MdInline.HistoryCitation(index)
                else -> MdInline.Citation(index)
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            parts += MdInline.Text(text.substring(cursor))
        }
        return parts
    }

    private val citationPattern = Regex("\\[(\\d{1,3})](?!\\()")
    private val historyCitationPattern = Regex("\\[h(\\d{1,2})](?!\\()")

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
        is HtmlInline -> htmlInlineTag(node.literal) ?: MdInline.Text(node.literal)
        else -> {
            val nested = toInlines(node)
            if (nested.isEmpty()) null else MdInline.Styled(nested)
        }
    }

    private val htmlTagPattern =
        Regex("""^<\s*(/?)\s*([A-Za-z][A-Za-z0-9-]*)(?:\s[^>]*)?/?\s*>$""")

    private val styledHtmlTags =
        setOf("b", "strong", "i", "em", "del", "s", "strike", "u", "ins", "sup", "sub")

    private fun htmlInlineTag(literal: String): MdInline? {
        val match = htmlTagPattern.matchEntire(literal) ?: return null
        val closing = match.groupValues[1].isNotEmpty()
        val name = match.groupValues[2].lowercase()
        if (!closing && name == "br") return MdInline.Break(hard = true)
        if (name !in styledHtmlTags) return null
        return HtmlTagInline(name, closing)
    }

    private fun applyHtmlTags(inlines: List<MdInline>): List<MdInline> {
        if (inlines.none { it is HtmlTagInline }) return inlines
        return parseHtmlInlines(inlines, intArrayOf(0), null)
    }

    private fun parseHtmlInlines(
        inlines: List<MdInline>,
        cursor: IntArray,
        closingTag: String?,
    ): List<MdInline> {
        val result = mutableListOf<MdInline>()
        while (cursor[0] < inlines.size) {
            val inline = inlines[cursor[0]++]
            if (inline !is HtmlTagInline) {
                result += inline
                continue
            }
            if (inline.closing) {
                if (closingTag != null && inline.name == closingTag) return result
                continue
            }
            val children = parseHtmlInlines(inlines, cursor, inline.name)
            result += MdInline.Styled(
                children = children,
                bold = inline.name == "b" || inline.name == "strong",
                italic = inline.name == "i" || inline.name == "em",
                strike = inline.name == "del" || inline.name == "s" || inline.name == "strike",
                underline = inline.name == "u" || inline.name == "ins",
                superscript = inline.name == "sup",
                subscript = inline.name == "sub",
            )
        }
        return result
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

private val mapFenceOpening = Regex("^ {0,3}(`{3,})[ \\t]*map([ \\t].*)?$", RegexOption.IGNORE_CASE)

private fun mapFenceOpeningLength(line: String): Int? =
    mapFenceOpening.matchEntire(line)?.groupValues?.get(1)?.length

private fun isMapFenceClosing(line: String, fenceLength: Int): Boolean {
    val trimmed = line.trimStart(' ')
    if (line.length - trimmed.length > 3) return false
    val fence = trimmed.takeWhile { it == '`' }
    if (fence.length < fenceLength || fence.length < 3) return false
    return trimmed.drop(fence.length).isBlank()
}

/**
 * 把正文里的 ```map 围栏换成可读文本（每个地点一行「名称 · 地址」），供 Markdown 导出使用。
 *
 * 导出直接写原文时 `map` 围栏会变成代码块，读起来就是一段 JSON；
 * 解析失败或围栏未闭合时原样保留，不吞内容（导出的信息量只增不减）。
 */
internal fun mapFencesToReadableText(content: String): String {
    if (!content.contains("```")) return content
    val lines = content.lines()
    val output = StringBuilder(content.length)
    var replaced = false
    var index = 0
    while (index < lines.size) {
        val fenceLength = mapFenceOpeningLength(lines[index])
        if (fenceLength == null) {
            output.append(lines[index]).append('\n')
            index++
            continue
        }
        var closing = index + 1
        while (closing < lines.size && !isMapFenceClosing(lines[closing], fenceLength)) closing++
        if (closing >= lines.size) {
            lines.subList(index, lines.size).forEach { output.append(it).append('\n') }
            break
        }
        val places = MarkdownParser.parseInlinePlaces(lines.subList(index + 1, closing).joinToString("\n"))
        if (places == null) {
            lines.subList(index, closing + 1).forEach { output.append(it).append('\n') }
        } else {
            places.forEach { place ->
                output.append(place.name)
                if (place.address.isNotBlank()) output.append(" · ").append(place.address)
                output.append('\n')
            }
            replaced = true
        }
        index = closing + 1
    }
    return if (replaced) output.toString().trimEnd('\n') else content
}

private val LocalMarkdownImageOpener = staticCompositionLocalOf<(MdBlock.Image) -> Unit> { {} }

/**
 * R-14：`[hN]` 点击回调。
 *
 * 走 CompositionLocal 而不是再加一层参数：行内渲染链（段落 / 表格 / 列表 / 公式）都在本包内，
 * 只有消息层知道「哪条历史来源对应哪一行」。
 */
internal val LocalHistoryCitationClick = staticCompositionLocalOf<(Int) -> Unit> { {} }

/**
 * 正文 `map` 围栏地点卡的打开入口。
 *
 * 与 [LocalHistoryCitationClick] 同一套理由：行内渲染链全在本包内，
 * 只有消息层知道「这台设备同不同意高德隐私政策」「全屏地图由谁持有」。
 *
 * 缺省 null 表示上游没有提供地图入口，此时卡片沿用旧行为打开高德网页；
 * 不能写成 `{}`，否则有坐标的地点会点不动。
 */
internal val LocalMarkdownPlaceOpener = staticCompositionLocalOf<((MdPlace) -> Unit)?> { null }

/**
 * 一条注入系统文本菜单的自定义选区动作（R-01）。
 *
 * [key] 需在同一次组合内稳定，用作 `TextContextMenuItem` 的 key；[label] 就是菜单文案。
 * [onSelected] 只在选区非空白时回调，参数是当前选区的纯文本。
 */
data class MarkdownSelectionAction(
    val key: String,
    val label: String,
    val onSelected: (String) -> Unit,
)

@Composable
fun MarkdownView(
    content: String,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    animateEntrance: Boolean = true,
    onCitationClick: (Int) -> Unit = {},
    selectionActions: List<MarkdownSelectionAction> = emptyList(),
    selectionState: SelectionState? = null,
    /**
     * 已经解析好的块列表（R-03）。
     *
     * 传入后不再自行解析，保证「渲染 + 目录」共用同一份 [MdBlock]，不会为目录二次解析；
     * 缺省 null 时行为不变，仍由 [rememberParsedBlocks] 解析。
     */
    parsedBlocks: List<MdBlock>? = null,
    /** 顶层标题块下标 → 锚点请求器；目录点击时由消息层通过 `bringIntoView()` 定位（FR-R03-06）。 */
    headingAnchors: Map<Int, BringIntoViewRequester> = emptyMap(),
    /**
     * 顶层标题块下标 → 它在窗口里的位置；用于目录跳转后自检「到底有没有滚到位」，
     * 没到位时上游会退回「滚动到消息顶部 + 未找到标题位置」，不静默失败。
     */
    headingPositions: MutableMap<Int, Rect>? = null,
    /** 目录点击后 1.4 秒内高亮的标题块下标。 */
    highlightedHeadingIndex: Int? = null,
    /** R-14：点击 `[hN]` 只展开来源区并高亮对应历史行，不直接跳会话。 */
    onHistoryCitationClick: (Int) -> Unit = {},
    /**
     * 点击正文 `map` 围栏地点卡时打开全屏地图。
     *
     * 缺省 null 时沿用旧行为打开高德网页；只有持有点击结果落地页（`PlaceViewerDialog`）
     * 且有隐私政策门控的消息层才提供。
     */
    onOpenInlinePlace: ((MdPlace) -> Unit)? = null,
) {
    val blocks = parsedBlocks ?: rememberParsedBlocks(content, streaming)
    var viewerImage by remember { mutableStateOf<MdBlock.Image?>(null) }
    val ownedSelection = remember { SelectionState() }
    val selection = selectionState ?: ownedSelection
    CompositionLocalProvider(
        LocalMarkdownImageOpener provides { image -> viewerImage = image },
        LocalHistoryCitationClick provides onHistoryCitationClick,
        LocalMarkdownPlaceOpener provides onOpenInlinePlace,
    ) {
        SelectionContainer(
            modifier = Modifier.markdownSelectionMenu(selectionActions, selection),
            state = selection,
        ) {
            if (blocks.isEmpty() && content.isNotBlank()) {
                Text(
                    text = content,
                    color = PaperTheme.colors.ink,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = modifier.fillMaxWidth(),
                )
            } else {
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
                                emergeDelayMillis = if (animateEntrance) {
                                    index.coerceAtMost(6) * 30
                                } else {
                                    -1
                                },
                                streaming = isStreamingTail,
                                anchorRequester = headingAnchors[index],
                                highlighted = highlightedHeadingIndex == index,
                                onPositioned = headingPositions?.let { positions ->
                                    { rect -> positions[index] = rect }
                                },
                            )
                        }
                    }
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

private const val SYNC_PARSE_MAX_CHARS = 2_000

/**
 * 把 [actions] 追加到系统文本菜单（复制 / 全选之后），不改动系统项本身。
 *
 * 通过 `Modifier.appendTextContextMenuComponents` 挂到 [SelectionContainer] 的外层：
 * 菜单数据由 `SelectionManager` 所在节点向上遍历祖先收集，因此这里的节点必须在其外层。
 * 选区为空或全为空白时不注入任何项，菜单只剩系统动作。
 *
 * R-07 起改为 `internal`：来源阅读页的 `SelectionContainer` 复用同一套动作层，
 * 不另写一份「引用 / 摘抄 / 解释 / 翻译 / 接着写」。
 */
internal fun Modifier.markdownSelectionMenu(
    actions: List<MarkdownSelectionAction>,
    selectionState: SelectionState,
): Modifier {
    if (actions.isEmpty()) return this
    return appendTextContextMenuComponents {
        if (selectionText(selectionState).isNotBlank()) {
            actions.forEach { action ->
                item(action.key, action.label) {
                    // 先取文本再关闭菜单：关闭动作可能清掉选区，顺序反了就取不到原文。
                    val text = selectionText(selectionState)
                    close()
                    if (text.isNotBlank()) action.onSelected(text)
                }
            }
        }
    }
}

/** 当前选区文本；跨段选择可能有多段，按行拼接。 */
private fun selectionText(state: SelectionState): String =
    state.selectedTexts.joinToString("\n") { it.text }

/**
 * 解析（或流式增量解析）一份 Markdown。
 *
 * R-03 起改为 `internal`：`MessageItem` 在渲染长回答前先拿到同一份块列表，
 * 目录直接基于它计算，`MarkdownView` 通过 `parsedBlocks` 复用它，不二次解析。
 */
@Composable
internal fun rememberParsedBlocks(content: String, streaming: Boolean): List<MdBlock> {
    if (!streaming && content.length <= SYNC_PARSE_MAX_CHARS) {
        return remember(content) { MarkdownParser.parse(content) }
    }
    val latestContent = rememberUpdatedState(content)
    var blocks by remember { mutableStateOf<List<MdBlock>>(emptyList()) }
    LaunchedEffect(streaming) {
        var parsed: ParsedMarkdown? = null
        snapshotFlow { latestContent.value }
            .conflate()
            .collect { text ->
                val result = withContext(Dispatchers.Default) {
                    MarkdownParser.parseStreaming(parsed.takeIf { streaming }, text)
                }
                parsed = result
                blocks = result.blocks
            }
    }
    return blocks
}

@Composable
private fun MarkdownBlockView(
    block: MdBlock,
    onCitationClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    emergeDelayMillis: Int = -1,
    streaming: Boolean = false,
    anchorRequester: BringIntoViewRequester? = null,
    highlighted: Boolean = false,
    onPositioned: ((Rect) -> Unit)? = null,
) {
    val colors = PaperTheme.colors
    val decorated = modifier
        .then(
            if (emergeDelayMillis >= 0) {
                Modifier.paperEmerge(delayMillis = emergeDelayMillis)
            } else {
                Modifier
            },
        )
    // R-03：目录跳转后给标题块铺一层淡墨，1.4 秒后由消息层撤掉；过渡沿用来源高亮的 240ms。
    val headingHighlight by animateColorAsState(
        targetValue = if (highlighted) colors.washHighlight else Color.Transparent,
        animationSpec = tween(240),
        label = "outlineHeadingHighlight",
    )
    when (block) {
        is MdBlock.Paragraph -> MarkdownParagraphText(
            inlines = block.inlines,
            onCitationClick = onCitationClick,
            color = colors.ink,
            style = MaterialTheme.typography.bodyLarge,
            streaming = streaming,
            modifier = decorated,
        )

        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineLarge
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                4 -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                5 -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                else -> MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
            }
            val headingModifier = decorated
                .fillMaxWidth()
                .then(
                    if (anchorRequester != null) {
                        Modifier.bringIntoViewRequester(anchorRequester)
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (onPositioned != null) {
                        Modifier.onGloballyPositioned { onPositioned(it.boundsInRoot()) }
                    } else {
                        Modifier
                    },
                )
                .background(headingHighlight, RoundedCornerShape(6.dp))
            if (hasMath(block.inlines)) {
                MathParagraphView(
                    inlines = block.inlines,
                    onCitationClick = onCitationClick,
                    color = colors.ink,
                    style = style,
                    modifier = headingModifier,
                )
            } else {
                Text(
                    text = inlinesToAnnotatedString(block.inlines, onCitationClick),
                    color = colors.ink,
                    style = style,
                    modifier = headingModifier,
                )
            }
        }

        is MdBlock.BulletList -> Column(
            modifier = decorated.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            block.items.forEach { item ->
                Row(Modifier.fillMaxWidth()) {
                    ListMarker(checked = item.checked, width = 18.dp, bullet = "•")
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        item.blocks.forEach { child ->
                            MarkdownBlockView(child, onCitationClick, streaming = streaming)
                        }
                    }
                }
            }
        }

        is MdBlock.OrderedList -> Column(
            modifier = decorated.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            block.items.forEachIndexed { index, item ->
                Row(Modifier.fillMaxWidth()) {
                    ListMarker(
                        checked = item.checked,
                        width = 28.dp,
                        bullet = "${block.start + index}.",
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        item.blocks.forEach { child ->
                            MarkdownBlockView(child, onCitationClick, streaming = streaming)
                        }
                    }
                }
            }
        }

        is MdBlock.Quote -> Row(
            modifier = decorated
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
                    MarkdownBlockView(child, onCitationClick, streaming = streaming)
                }
            }
        }

        is MdBlock.Code -> CodeBlockView(block, decorated)

        is MdBlock.Mermaid -> MermaidBlockView(block, decorated, streaming = streaming)

        is MdBlock.MapPlaces -> Column(
            modifier = decorated.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            block.places.forEach { place -> InlinePlaceCard(place = place) }
        }

        is MdBlock.MathBlock -> MathBlockView(block, decorated)

        is MdBlock.Image -> MarkdownImageView(block, decorated)

        is MdBlock.Table -> TableView(
            table = block,
            onCitationClick = onCitationClick,
            streaming = streaming,
            modifier = decorated,
        )

        MdBlock.Rule -> HorizontalDivider(
            color = colors.rule,
            modifier = decorated.fillMaxWidth(),
        )
    }
}

@Composable
private fun ListMarker(checked: Boolean?, width: Dp, bullet: String) {
    val colors = PaperTheme.colors
    Box(Modifier.width(width)) {
        if (checked == null) {
            Text(
                text = bullet,
                color = colors.inkSecondary,
                style = MaterialTheme.typography.bodyLarge,
            )
        } else {
            Icon(
                imageVector = if (checked) {
                    Icons.Rounded.CheckBox
                } else {
                    Icons.Rounded.CheckBoxOutlineBlank
                },
                contentDescription = if (checked) "已完成" else "未完成",
                tint = if (checked) colors.accent else colors.inkTertiary,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(16.dp),
            )
        }
    }
}

@Composable
private fun MarkdownImageView(block: MdBlock.Image, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    val opener = LocalMarkdownImageOpener.current
    val uriHandler = LocalUriHandler.current
    val loadable = com.paperchat.network.RemoteImagePolicy.isAllowed(block.url)
    var loading by remember(block.url) { mutableStateOf(true) }
    var failed by remember(block.url) { mutableStateOf(false) }

    if (!loadable) {
        Text(
            text = if (isSafeWebUrl(block.url)) "未自动加载远程图片 · 打开链接" else "不支持的图片地址",
            style = MaterialTheme.typography.bodySmall,
            color = if (isSafeWebUrl(block.url)) colors.accent else colors.inkTertiary,
            modifier = modifier
                .then(
                    if (isSafeWebUrl(block.url)) {
                        Modifier.clickable { uriHandler.openUri(block.url) }
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = 8.dp),
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.washSubtle)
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
internal fun CodeBlockView(block: MdBlock.Code, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1200)
            copied = false
        }
    }

    val code = block.code.trimEnd()
    // 高亮是逐字符词法分析；流式代码块每 50ms 变一次，不能放在组合线程。
    val highlighted by produceState(
        initialValue = AnnotatedString(code),
        code,
        block.language,
        colors,
    ) {
        value = withContext(Dispatchers.Default) {
            buildAnnotatedString {
                append(code)
                CodeHighlighter.highlight(code, block.language).forEach { token ->
                    addStyle(SpanStyle(color = token.kind.color(colors)), token.start, token.end)
                }
            }
        }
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
            text = highlighted,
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
    streaming: Boolean,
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

    // R-05：工具条只在完整表格上出现（流式尾块与空表不显示），但高度始终预留，避免表格跳动。
    val hasColumns = table.header.isNotEmpty()

    var stableWidths by remember { mutableStateOf<List<Dp>?>(null) }
    val naturalWidths = remember(table, headerStyle, bodyStyle, density, streaming) {
        val frozen = stableWidths
        when {
            streaming && frozen != null -> frozen
            // 流式表格内容每 50ms 变一次，测量全部单元格会把主线程打满；
            // 先给统一最小宽度，完整表格落定后再精确测量一次。
            streaming -> List(columnCount) { TableColumnMinWidth }
            else -> List(columnCount) { index ->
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
    }
    LaunchedEffect(streaming, naturalWidths) {
        if (!streaming) {
            stableWidths = naturalWidths
        } else if (stableWidths == null) {
            stableWidths = naturalWidths
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (hasColumns) {
            TableActionsBar(
                table = table,
                visible = !streaming && TableExport.isExportable(table),
            )
        }
        // 工具条是横向滚动容器的兄弟节点，不随表格左右滚动。
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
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
                    alignments = table.alignments,
                    style = headerStyle,
                    color = colors.ink,
                )
                rows.forEach { row ->
                    HorizontalDivider(color = colors.rule.copy(alpha = 0.8f))
                    TableRowView(
                        cells = row,
                        columnWidths = columnWidths,
                        alignments = table.alignments,
                        style = bodyStyle,
                        color = colors.inkSecondary,
                    )
                }
            }
        }
    }
}

internal fun resolveTableColumnWidths(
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

private fun MdAlignment.toTextAlign(): TextAlign = when (this) {
    MdAlignment.START -> TextAlign.Start
    MdAlignment.CENTER -> TextAlign.Center
    MdAlignment.END -> TextAlign.End
}

@Composable
private fun TableRowView(
    cells: List<AnnotatedString>,
    columnWidths: List<Dp>,
    alignments: List<MdAlignment>,
    style: TextStyle,
    color: Color,
) {
    Row(Modifier.fillMaxWidth()) {
        cells.forEachIndexed { index, cell ->
            Text(
                text = cell,
                color = color,
                style = style,
                textAlign = alignments.getOrElse(index) { MdAlignment.START }.toTextAlign(),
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
    val onHistoryClick = LocalHistoryCitationClick.current
    return remember(inlines, colors.accent, onCitationClick, onHistoryClick) {
        buildAnnotatedString {
            appendInlines(inlines, SpanStyle(), colors, onCitationClick, onHistoryClick)
        }
    }
}

private data class InlineImageSpec(
    val id: String,
    val url: String,
    val alt: String,
)

private data class ParagraphInlines(
    val text: AnnotatedString,
    val images: List<InlineImageSpec>,
)

private fun isRenderableImageUrl(url: String): Boolean =
    isSafeWebUrl(url) || url.startsWith("data:image/")

@Composable
private fun MarkdownParagraphText(
    inlines: List<MdInline>,
    onCitationClick: (Int) -> Unit,
    color: Color,
    style: TextStyle,
    streaming: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (hasMath(inlines)) {
        MathParagraphView(inlines, onCitationClick, color, style, modifier)
        return
    }
    val colors = PaperTheme.colors
    val opener = LocalMarkdownImageOpener.current
    val onHistoryClick = LocalHistoryCitationClick.current
    val rendered = remember(inlines, colors.accent, onCitationClick, onHistoryClick) {
        val images = mutableListOf<InlineImageSpec>()
        val text = buildAnnotatedString {
            appendInlines(inlines, SpanStyle(), colors, onCitationClick, onHistoryClick, images)
        }
        ParagraphInlines(text, images)
    }
    val inlineContent = remember(rendered.images, opener) {
        rendered.images.associate { image ->
            image.id to InlineTextContent(
                placeholder = Placeholder(
                    width = 1.2.em,
                    height = 1.2.em,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                ),
                children = { altText ->
                    InlineMarkdownImage(
                        image = image,
                        altText = altText,
                        onOpen = { opener(MdBlock.Image(image.url, image.alt)) },
                    )
                },
            )
        }
    }

    val motion = LocalMotionScale.current
    val arrival = remember { Animatable(1f) }
    var arrivalStart by remember { mutableStateOf(0) }
    var previousText by remember { mutableStateOf<AnnotatedString?>(null) }
    LaunchedEffect(rendered.text, streaming, motion) {
        val previous = previousText
        previousText = rendered.text
        val previousLength = previous?.length ?: 0
        val isAppend = previous != null &&
            rendered.text.text.startsWith(previous.text) &&
            rendered.text.length > previousLength
        if (!streaming || motion <= 0f || !isAppend) {
            arrival.snapTo(1f)
            arrivalStart = rendered.text.length
        } else {
            if (arrival.value >= 0.999f) arrivalStart = previousLength
            arrival.animateTo(
                targetValue = 1f,
                animationSpec = tween((120 * motion).toInt().coerceAtLeast(1), easing = PaperEase),
            )
        }
    }
    val text = if (streaming && arrival.value < 0.999f && arrivalStart < rendered.text.length) {
        buildAnnotatedString {
            append(rendered.text)
            addStyle(
                SpanStyle(color = color.copy(alpha = arrival.value)),
                start = arrivalStart,
                end = rendered.text.length,
            )
        }
    } else {
        rendered.text
    }
    Text(
        text = text,
        color = color,
        style = style,
        inlineContent = inlineContent,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun InlineMarkdownImage(
    image: InlineImageSpec,
    altText: String,
    onOpen: () -> Unit,
) {
    val colors = PaperTheme.colors
    var failed by remember(image.url) { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(4.dp))
            .background(colors.washSubtle)
            .clickable(enabled = !failed) { onOpen() },
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Text(
                text = altText.take(1).ifBlank { "图" },
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                maxLines = 1,
            )
        } else {
            AsyncImage(
                model = image.url,
                contentDescription = altText.ifBlank { "图片" },
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<MdInline>,
    style: SpanStyle,
    colors: PaperColors,
    onCitationClick: (Int) -> Unit,
    onHistoryClick: (Int) -> Unit,
    inlineImages: MutableList<InlineImageSpec>? = null,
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
                        textDecoration = textDecorationFor(inline.strike, inline.underline),
                        baselineShift = when {
                            inline.superscript -> BaselineShift.Superscript
                            inline.subscript -> BaselineShift.Subscript
                            else -> null
                        },
                    ),
                ),
                colors,
                onCitationClick,
                onHistoryClick,
                inlineImages,
            )

            is HtmlTagInline -> Unit

            is MdInline.Math -> withStyle(style.merge(SpanStyle(fontFamily = FontFamily.Monospace))) {
                append("$${inline.latex}$")
            }

            is MdInline.Code -> withStyle(
                style.merge(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = colors.washSubtle,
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
                    appendInlines(inline.children, style, colors, onCitationClick, onHistoryClick, inlineImages)
                }
            } else {
                appendInlines(inline.children, style, colors, onCitationClick, onHistoryClick, inlineImages)
            }

            is MdInline.Break -> append(if (inline.hard) "\n" else " ")

            is MdInline.ImageRef -> if (inlineImages != null && isRenderableImageUrl(inline.url)) {
                val id = "md-inline-image-${inlineImages.size}"
                inlineImages += InlineImageSpec(id, inline.url, inline.alt)
                appendInlineContent(id = id, alternateText = inline.alt.ifBlank { "图片" })
            } else {
                withStyle(style) {
                    append(inline.alt.ifBlank { "[图片]" })
                }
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

            // R-14：历史来源用 h 前缀区分，视觉上与网页 / 地点引用一致（上标、强调色）。
            is MdInline.HistoryCitation -> withLink(
                LinkAnnotation.Clickable(
                    tag = "history-citation-${inline.index}",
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
                    linkInteractionListener = { onHistoryClick(inline.index) },
                ),
            ) {
                append("[h${inline.index}]")
            }
        }
    }
}

private fun textDecorationFor(strike: Boolean, underline: Boolean): TextDecoration? = when {
    strike && underline ->
        TextDecoration.combine(listOf(TextDecoration.LineThrough, TextDecoration.Underline))
    strike -> TextDecoration.LineThrough
    underline -> TextDecoration.Underline
    else -> null
}
