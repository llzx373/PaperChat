package com.paperchat.ui.markdown

/**
 * R-05：表格复制为 Markdown / CSV 的纯文本逻辑。
 *
 * 只做字符串拼接与转义，不依赖 Android，单测见 `TableExportTest`。
 * 构建过程带 256KB（UTF-8 字节）硬上限：超出即返回 `null`，由界面提示「表格过大，无法复制」。
 */
internal object TableExport {

    /** 复制上限：256KB。 */
    const val MAX_BYTES: Int = 256 * 1024

    /** CSV 行分隔符（RFC 4180）。 */
    private const val CSV_LINE_BREAK = "\r\n"

    /** Excel 需要 BOM 才能按 UTF-8 打开中文。 */
    private const val UTF8_BOM = "\uFEFF"

    /** 单元格数达到这个量级就挪到后台线程构建，避免主线程长任务。 */
    private const val OFF_MAIN_CELL_THRESHOLD = 2_000

    /** 无表头或无数据行的空表不提供复制动作。 */
    fun isExportable(table: MdBlock.Table): Boolean =
        table.header.isNotEmpty() && table.rows.isNotEmpty()

    /**
     * 是否应该把字符串构建放到主线程外。
     *
     * 表格可能超过 256KB 时（或单元格数量很大时）先到 `Dispatchers.Default` 构建，
     * 完成后回主线程写剪贴板。
     */
    fun shouldBuildOffMainThread(table: MdBlock.Table): Boolean {
        var cells = table.header.size
        var bytes = estimateCellsBytes(table.header).toLong()
        table.rows.forEach { row ->
            cells += row.size
            bytes += estimateCellsBytes(row)
        }
        bytes += cells.toLong() * 6L
        return cells >= OFF_MAIN_CELL_THRESHOLD || bytes >= MAX_BYTES
    }

    /** GFM 表格；空表或超过 256KB 时返回 `null`。 */
    fun toMarkdown(table: MdBlock.Table): String? {
        if (!isExportable(table)) return null
        val out = StringBuilder()
        var overflow = false

        fun appendRow(cells: List<List<MdInline>>) {
            if (overflow) return
            out.append('|')
            cells.forEach { cell ->
                out.append(' ').append(markdownCell(cell)).append(" |")
            }
            out.append('\n')
            if (out.length > MAX_BYTES) overflow = true
        }

        appendRow(table.header)
        if (!overflow) {
            out.append('|')
            table.header.indices.forEach { index ->
                out.append(' ').append(alignmentCell(table.alignments.getOrNull(index))).append(" |")
            }
            out.append('\n')
            if (out.length > MAX_BYTES) overflow = true
        }
        table.rows.forEach { appendRow(it) }
        if (overflow) return null

        // 末尾不留多余空行。
        out.setLength(out.length - 1)
        val text = out.toString()
        return if (utf8ByteCount(text) > MAX_BYTES) null else text
    }

    /** RFC 4180 CSV（含 BOM）；空表或超过 256KB 时返回 `null`。 */
    fun toCsv(table: MdBlock.Table): String? {
        if (!isExportable(table)) return null
        val out = StringBuilder()
        out.append(UTF8_BOM)
        var overflow = false

        fun appendRow(cells: List<List<MdInline>>, first: Boolean) {
            if (overflow) return
            if (!first) out.append(CSV_LINE_BREAK)
            cells.forEachIndexed { index, cell ->
                if (index > 0) out.append(',')
                out.append(csvField(inlinePlainText(cell)))
            }
            if (out.length > MAX_BYTES) overflow = true
        }

        appendRow(table.header, first = true)
        table.rows.forEach { appendRow(it, first = false) }
        if (overflow) return null

        val text = out.toString()
        return if (utf8ByteCount(text) > MAX_BYTES) null else text
    }

    /** 列对齐映射：`START → :---`，`CENTER → :---:`，`END → ---:`。 */
    fun alignmentCell(alignment: MdAlignment?): String = when (alignment) {
        MdAlignment.CENTER -> ":---:"
        MdAlignment.END -> "---:"
        else -> ":---"
    }

    /** 保留格式的内联展平（Markdown 单元格）。 */
    fun inlineMarkdown(inlines: List<MdInline>): String = buildString {
        appendMarkdownInlines(this, inlines)
    }

    /** 丢弃格式的内联展平（CSV 单元格）。 */
    fun inlinePlainText(inlines: List<MdInline>): String = buildString {
        appendPlainInlines(this, inlines)
    }

    /** 单元格：`|` 转义为 `\|`，换行转 `<br>`，首尾 trim。 */
    fun markdownCell(inlines: List<MdInline>): String =
        inlineMarkdown(inlines)
            .trim()
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("\n", "<br>")
            .replace("|", "\\|")

    /** 代码内的反引号按最长连续长度选择定界符。 */
    fun codeSpan(code: String): String {
        val fence = "`".repeat(longestBacktickRun(code) + 1)
        val padded = code.startsWith("`") || code.endsWith("`") ||
            (code.length >= 2 && code.startsWith(" ") && code.endsWith(" "))
        return if (padded) "$fence $code $fence" else "$fence$code$fence"
    }

    /** 字段含逗号、双引号、CR、LF 时用双引号包裹，内部 `"` 写成 `""`。 */
    fun csvField(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }
        return if (needsQuote) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    private fun appendMarkdownInlines(out: StringBuilder, inlines: List<MdInline>) {
        inlines.forEach { inline ->
            when (inline) {
                is MdInline.Text -> out.append(inline.text)
                is MdInline.Styled -> {
                    if (inline.children.isEmpty()) return@forEach
                    val open = buildString {
                        if (inline.bold) append("**")
                        if (inline.italic) append("*")
                        if (inline.strike) append("~~")
                        if (inline.underline) append("<u>")
                        if (inline.superscript) append("<sup>")
                        if (inline.subscript) append("<sub>")
                    }
                    if (open.isEmpty()) {
                        appendMarkdownInlines(out, inline.children)
                    } else {
                        val close = buildString {
                            if (inline.subscript) append("</sub>")
                            if (inline.superscript) append("</sup>")
                            if (inline.underline) append("</u>")
                            if (inline.strike) append("~~")
                            if (inline.italic) append("*")
                            if (inline.bold) append("**")
                        }
                        out.append(open)
                        appendMarkdownInlines(out, inline.children)
                        out.append(close)
                    }
                }

                is MdInline.Code -> out.append(codeSpan(inline.text))
                is MdInline.Math -> out.append('$').append(inline.latex).append('$')
                is MdInline.Link -> {
                    out.append('[')
                    appendMarkdownInlines(out, inline.children)
                    out.append("](").append(inline.url).append(')')
                }

                is MdInline.Citation -> out.append('[').append(inline.index).append(']')
                is MdInline.ImageRef -> out.append("![").append(inline.alt).append("](")
                    .append(inline.url).append(')')

                is MdInline.Break -> out.append("<br>")
                // 解析器内部的 HTML 标签占位不会出现在表格单元格里。
                else -> Unit
            }
        }
    }

    private fun appendPlainInlines(out: StringBuilder, inlines: List<MdInline>) {
        inlines.forEach { inline ->
            when (inline) {
                is MdInline.Text -> out.append(inline.text)
                is MdInline.Styled -> appendPlainInlines(out, inline.children)
                is MdInline.Code -> out.append(inline.text)
                is MdInline.Math -> out.append(inline.latex)
                is MdInline.Link -> appendPlainInlines(out, inline.children)
                is MdInline.Citation -> out.append('[').append(inline.index).append(']')
                is MdInline.ImageRef -> out.append(inline.alt)
                is MdInline.Break -> out.append(' ')
                else -> Unit
            }
        }
    }

    private fun longestBacktickRun(code: String): Int {
        var longest = 0
        var current = 0
        code.forEach { char ->
            if (char == '`') {
                current++
                if (current > longest) longest = current
            } else {
                current = 0
            }
        }
        return longest
    }

    private fun estimateCellsBytes(cells: List<List<MdInline>>): Int =
        cells.fold(0) { total, cell -> total + estimateInlineBytes(cell) }

    private fun estimateInlineBytes(inlines: List<MdInline>): Int =
        inlines.fold(0) { total, inline -> total + estimateInlineBytes(inline) }

    private fun estimateInlineBytes(inline: MdInline): Int = when (inline) {
        is MdInline.Text -> utf8ByteCount(inline.text)
        is MdInline.Styled -> estimateInlineBytes(inline.children)
        is MdInline.Code -> utf8ByteCount(inline.text) + 2
        is MdInline.Math -> utf8ByteCount(inline.latex) + 2
        is MdInline.Link -> estimateInlineBytes(inline.children) + utf8ByteCount(inline.url) + 4
        is MdInline.Citation -> 4
        is MdInline.ImageRef -> utf8ByteCount(inline.alt) + utf8ByteCount(inline.url) + 4
        is MdInline.Break -> 4
        else -> 0
    }
}

/** UTF-8 字节长度，不分配字节数组。 */
internal fun utf8ByteCount(text: CharSequence): Int {
    var bytes = 0
    var index = 0
    while (index < text.length) {
        val code = text[index].code
        bytes += when {
            code < 0x80 -> 1
            code < 0x800 -> 2
            code in 0xD800..0xDBFF && index + 1 < text.length &&
                text[index + 1].code in 0xDC00..0xDFFF -> {
                index++
                4
            }

            else -> 3
        }
        index++
    }
    return bytes
}
