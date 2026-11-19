package com.paperchat.ui.markdown

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * R-05：表格转 Markdown / CSV 的 JVM 单测。
 *
 * 覆盖管道与换行转义、反引号定界符、链接 / 代码 / 公式 / 引用 / 图片展平、
 * CSV 的逗号 / 引号 / CRLF / BOM / 空单元格，以及 256KB 上限。
 */
class TableExportTest {

    private fun text(value: String): List<MdInline> = listOf(MdInline.Text(value))

    private fun cell(value: String): List<List<MdInline>> = listOf(text(value))

    private fun table(
        header: List<List<MdInline>>,
        rows: List<List<List<MdInline>>>,
        alignments: List<MdAlignment> = header.indices.map { MdAlignment.START },
    ): MdBlock.Table = MdBlock.Table(header = header, rows = rows, alignments = alignments)

    private fun simpleTable(
        header: List<String> = listOf("A", "B"),
        rows: List<List<String>> = listOf(listOf("1", "2")),
        alignments: List<MdAlignment> = listOf(MdAlignment.START, MdAlignment.START),
    ): MdBlock.Table = table(header.map(::text), rows.map { row -> row.map(::text) }, alignments)

    // ---------------------------------------------------------------- Markdown

    @Test
    fun markdownWritesGfmHeaderSeparatorAndRows() {
        val markdown = TableExport.toMarkdown(simpleTable())

        assertThat(markdown).isEqualTo("| A | B |\n| :--- | :--- |\n| 1 | 2 |")
    }

    @Test
    fun markdownEndsWithoutTrailingBlankLine() {
        val markdown = TableExport.toMarkdown(simpleTable())!!

        assertThat(markdown.endsWith("\n")).isFalse()
        assertThat(markdown.endsWith("|")).isTrue()
    }

    @Test
    fun markdownMapsAlignments() {
        val markdown = TableExport.toMarkdown(
            simpleTable(
                header = listOf("左", "中", "右"),
                rows = listOf(listOf("1", "2", "3")),
                alignments = listOf(MdAlignment.START, MdAlignment.CENTER, MdAlignment.END),
            ),
        )!!

        assertThat(markdown.split("\n")[1]).isEqualTo("| :--- | :---: | ---: |")
    }

    @Test
    fun markdownEscapesPipesInsideCells() {
        val markdown = TableExport.toMarkdown(
            simpleTable(header = listOf("a|b"), rows = listOf(listOf("c|d"))),
        )!!

        assertThat(markdown).contains("a\\|b")
        assertThat(markdown).contains("c\\|d")
        assertThat(markdown.contains("a|b")).isFalse()
        assertThat(markdown.split("\n").first()).isEqualTo("| a\\|b |")
    }

    @Test
    fun markdownTurnsBreaksIntoHtmlBreak() {
        val content = listOf(
            MdInline.Text("第一行"),
            MdInline.Break(hard = true),
            MdInline.Text("第二行"),
        )
        val markdown = TableExport.toMarkdown(
            table(header = cell("行"), rows = listOf(listOf(content))),
        )!!

        assertThat(markdown).contains("| 第一行<br>第二行 |")
    }

    @Test
    fun markdownTrimsCellWhitespace() {
        val markdown = TableExport.toMarkdown(
            simpleTable(header = listOf("  名称  "), rows = listOf(listOf("  值  "))),
        )!!

        assertThat(markdown.split("\n").first()).isEqualTo("| 名称 |")
        assertThat(markdown.split("\n").last()).isEqualTo("| 值 |")
    }

    @Test
    fun markdownKeepsBoldItalicStrikeUnderlineSupAndSub() {
        fun styled(
            value: String,
            bold: Boolean = false,
            italic: Boolean = false,
            strike: Boolean = false,
            underline: Boolean = false,
            superscript: Boolean = false,
            subscript: Boolean = false,
        ) = MdInline.Styled(
            children = text(value),
            bold = bold,
            italic = italic,
            strike = strike,
            underline = underline,
            superscript = superscript,
            subscript = subscript,
        )

        assertThat(TableExport.inlineMarkdown(listOf(styled("粗", bold = true)))).isEqualTo("**粗**")
        assertThat(TableExport.inlineMarkdown(listOf(styled("斜", italic = true)))).isEqualTo("*斜*")
        assertThat(
            TableExport.inlineMarkdown(listOf(styled("粗斜", bold = true, italic = true))),
        ).isEqualTo("***粗斜***")
        assertThat(TableExport.inlineMarkdown(listOf(styled("删", strike = true)))).isEqualTo("~~删~~")
        assertThat(TableExport.inlineMarkdown(listOf(styled("下", underline = true)))).isEqualTo("<u>下</u>")
        assertThat(
            TableExport.inlineMarkdown(listOf(styled("2", superscript = true))),
        ).isEqualTo("<sup>2</sup>")
        assertThat(TableExport.inlineMarkdown(listOf(styled("2", subscript = true)))).isEqualTo("<sub>2</sub>")
    }

    @Test
    fun markdownCodeSpanPicksDelimiterByBacktickRun() {
        assertThat(TableExport.inlineMarkdown(listOf(MdInline.Code("plain")))).isEqualTo("`plain`")
        assertThat(TableExport.inlineMarkdown(listOf(MdInline.Code("a`b")))).isEqualTo("``a`b``")
        assertThat(TableExport.inlineMarkdown(listOf(MdInline.Code("a``b")))).isEqualTo("```a``b```")
        assertThat(TableExport.inlineMarkdown(listOf(MdInline.Code("`x")))).isEqualTo("`` `x ``")
    }

    @Test
    fun markdownFormatsLinksMathCitationsAndImages() {
        assertThat(
            TableExport.inlineMarkdown(
                listOf(MdInline.Link("https://example.com", text("示例"))),
            ),
        ).isEqualTo("[示例](https://example.com)")

        assertThat(TableExport.inlineMarkdown(listOf(MdInline.Math("\\pi")))).isEqualTo("\$\\pi\$")
        assertThat(TableExport.inlineMarkdown(listOf(MdInline.Citation(7)))).isEqualTo("[7]")
        assertThat(
            TableExport.inlineMarkdown(listOf(MdInline.ImageRef("https://example.com/a.png", "图"))),
        ).isEqualTo("![图](https://example.com/a.png)")
    }

    @Test
    fun markdownReturnsNullForEmptyTable() {
        assertThat(TableExport.toMarkdown(table(header = cell("A"), rows = emptyList()))).isNull()
        assertThat(
            TableExport.toMarkdown(table(header = emptyList(), rows = listOf(cell("1")))),
        ).isNull()
    }

    @Test
    fun markdownRejectsTablesOver256Kb() {
        val header = listOf("列一", "列二", "列三")
        val row = listOf("内容".repeat(20), "内容".repeat(20), "内容".repeat(20))
        val rows = List(1_000) { row }

        assertThat(TableExport.toMarkdown(simpleTable(header = header, rows = rows))).isNull()
    }

    @Test
    fun markdownKeepsTablesUnder256Kb() {
        val header = listOf("列一", "列二")
        val row = listOf("内容", "内容")
        val rows = List(200) { row }
        val markdown = TableExport.toMarkdown(simpleTable(header = header, rows = rows))

        assertThat(markdown).isNotNull()
        assertThat(markdown!!.split("\n")).hasSize(202)
    }

    // --------------------------------------------------------------------- CSV

    @Test
    fun csvStartsWithUtf8Bom() {
        val csv = TableExport.toCsv(simpleTable())!!

        assertThat(csv.startsWith("\uFEFF")).isTrue()
        assertThat(csv.removePrefix("\uFEFF")).startsWith("A,B")
    }

    @Test
    fun csvUsesCrLfLineBreaks() {
        val csv = TableExport.toCsv(
            simpleTable(header = listOf("A", "B"), rows = listOf(listOf("1", "2"), listOf("3", "4"))),
        )!!

        val lines = csv.removePrefix("\uFEFF").split("\r\n")
        assertThat(lines).hasSize(3)
        assertThat(lines[0]).isEqualTo("A,B")
        assertThat(lines[1]).isEqualTo("1,2")
        assertThat(lines[2]).isEqualTo("3,4")
        assertThat(csv.removePrefix("\uFEFF").contains(Regex("(?<!\r)\n"))).isFalse()
    }

    @Test
    fun csvQuotesFieldsWithCommasAndQuotes() {
        val csv = TableExport.toCsv(
            simpleTable(
                header = listOf("名称", "备注"),
                rows = listOf(listOf("甲,乙", "他说\"好\"")),
            ),
        )!!

        val dataLine = csv.removePrefix("\uFEFF").split("\r\n")[1]
        assertThat(dataLine).isEqualTo("\"甲,乙\",\"他说\"\"好\"\"\"")
    }

    @Test
    fun csvQuotesFieldsWithCarriageReturnAndLineFeed() {
        val content = listOf(MdInline.Text("第一行\n第二行"), MdInline.Text("回车\r结尾"))
        val csv = TableExport.toCsv(
            table(header = cell("内容"), rows = listOf(listOf(content))),
        )!!

        assertThat(csv).contains("\"第一行\n第二行回车\r结尾\"")
    }

    @Test
    fun csvWritesEmptyCellsAsEmptyFields() {
        val csv = TableExport.toCsv(
            simpleTable(header = listOf("A", "B", "C"), rows = listOf(listOf("1", "", "3"))),
        )!!

        assertThat(csv.removePrefix("\uFEFF").split("\r\n")).hasSize(2)
        assertThat(csv.removePrefix("\uFEFF").split("\r\n")[1]).isEqualTo("1,,3")
    }

    @Test
    fun csvFlattensInlinesToPlainText() {
        val content = listOf(
            MdInline.Text("前"),
            MdInline.Styled(listOf(MdInline.Text("粗")), bold = true),
            MdInline.Code("code()"),
            MdInline.Math("x^2"),
            MdInline.Link("https://example.com", listOf(MdInline.Text("链接"))),
            MdInline.Citation(3),
            MdInline.ImageRef("https://example.com/a.png", "图"),
            MdInline.Break(hard = true),
            MdInline.Text("后"),
        )

        val plain = TableExport.inlinePlainText(content)
        assertThat(plain).isEqualTo("前粗code()x^2链接[3]图 后")
    }

    @Test
    fun csvKeepsAlignmentOutOfOutput() {
        val csv = TableExport.toCsv(
            simpleTable(
                header = listOf("左", "中", "右"),
                rows = listOf(listOf("1", "2", "3")),
                alignments = listOf(MdAlignment.START, MdAlignment.CENTER, MdAlignment.END),
            ),
        )!!

        assertThat(csv).doesNotContain(":---")
        assertThat(csv).doesNotContain("---:")
    }

    @Test
    fun csvReturnsNullForEmptyTable() {
        assertThat(TableExport.toCsv(table(header = cell("A"), rows = emptyList()))).isNull()
    }

    @Test
    fun csvRejectsTablesOver256Kb() {
        val rows = List(1_000) { listOf("内容".repeat(20), "内容".repeat(20), "内容".repeat(20)) }

        assertThat(
            TableExport.toCsv(simpleTable(header = listOf("一", "二", "三"), rows = rows)),
        ).isNull()
    }

    // ----------------------------------------------------------------- 其它约定

    @Test
    fun isExportableNeedsHeaderAndRows() {
        assertThat(TableExport.isExportable(simpleTable())).isTrue()
        assertThat(TableExport.isExportable(table(header = cell("A"), rows = emptyList()))).isFalse()
        assertThat(
            TableExport.isExportable(table(header = emptyList(), rows = emptyList())),
        ).isFalse()
    }

    @Test
    fun largeTablesAreBuiltOffTheMainThread() {
        assertThat(TableExport.shouldBuildOffMainThread(simpleTable())).isFalse()
        assertThat(
            TableExport.shouldBuildOffMainThread(
                simpleTable(rows = List(1_000) { listOf("内容".repeat(60), "内容".repeat(60)) }),
            ),
        ).isTrue()
    }

    @Test
    fun utf8ByteCountCountsChineseAndAscii() {
        assertThat(utf8ByteCount("abc")).isEqualTo(3)
        assertThat(utf8ByteCount("中文")).isEqualTo(6)
        assertThat(utf8ByteCount("\uD83D\uDE00")).isEqualTo(4)
    }
}
