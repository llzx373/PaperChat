package com.paperchat.data.attachments.office

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** FR-R10-03 验收：共享 / 内联字符串、多表顺序、布尔、公式缓存、日期原值、隐藏表、合并单元格。 */
class XlsxParserTest {

    @Test
    fun sharedStringsSupportRichTextAndInlineStrings() {
        val file = xlsx(
            sharedStrings = OfficeFixtures.sharedStrings(
                "<si><t>项目</t></si>",
                "<si><r><t>金</t></r><r><t>额</t></r></si>",
                "<si><r><rPr><b/></rPr><t>备注</t></r></si>",
            ),
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to OfficeFixtures.worksheet(
                    OfficeFixtures.sheetData(
                        OfficeFixtures.row(
                            1,
                            """<c r="A1" t="s"><v>0</v></c>""" +
                                """<c r="B1" t="s"><v>1</v></c>""" +
                                """<c r="C1" t="s"><v>2</v></c>""",
                        ),
                        OfficeFixtures.row(2, """<c r="A2" t="inlineStr"><is><t>房租</t></is></c>"""),
                    ),
                ),
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("### 工作表：预算")
        assertThat(document.text).contains("| 项目 | 金额 | 备注 |")
        assertThat(document.text).contains("| 房租 |  |  |")
        assertThat(document.truncated).isFalse()
    }

    @Test
    fun booleanFormulaCacheAndErrorsAreRenderedAsDocumented() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to OfficeFixtures.worksheet(
                    OfficeFixtures.sheetData(
                        OfficeFixtures.row(
                            1,
                            """<c r="A1" t="b"><v>1</v></c>""" +
                                """<c r="B1" t="b"><v>0</v></c>""" +
                                """<c r="C1"><f>SUM(A2:A3)</f><v>42</v></c>""" +
                                """<c r="D1"><f>1+1</f></c>""" +
                                """<c r="E1" t="e"><v>#DIV/0!</v></c>""",
                        ),
                    ),
                ),
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("| TRUE | FALSE | 42 | =1+1 | #ERROR |")
    }

    @Test
    fun dateSerialValuesStayRaw() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to OfficeFixtures.worksheet(
                    OfficeFixtures.sheetData(
                        OfficeFixtures.row(
                            1,
                            """<c r="A1" t="s"><v>0</v></c>""" +
                                """<c r="B1" t="d"><v>2026-11-19</v></c>""",
                        ),
                        OfficeFixtures.row(2, """<c r="A2"><v>46000</v></c><c r="B2"><v>3.5</v></c>"""),
                    ),
                ),
            ),
            sharedStrings = OfficeFixtures.sharedStrings("<si><t>日期</t></si>"),
        )

        val document = XlsxParser.parse(file)

        // 不读 styles.xml，日期序列值原样输出；小数也不格式化。
        assertThat(document.text).contains("| 46000 | 3.5 |")
        assertThat(document.text).contains("2026-11-19")
    }

    @Test
    fun worksheetsFollowWorkbookOrderNotFileNumbers() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to OfficeFixtures.worksheet(
                    OfficeFixtures.sheetData(
                        OfficeFixtures.row(1, """<c r="A1" t="inlineStr"><is><t>成本</t></is></c>"""),
                    ),
                ),
                "xl/worksheets/sheet2.xml" to OfficeFixtures.worksheet(
                    OfficeFixtures.sheetData(
                        OfficeFixtures.row(1, """<c r="A1" t="inlineStr"><is><t>销售</t></is></c>"""),
                    ),
                ),
            ),
            workbookSheets = listOf(
                OfficeFixtures.sheetTag("销售", "rId2", sheetId = 2),
                OfficeFixtures.sheetTag("成本", "rId1", sheetId = 1),
            ),
            relationships = listOf(
                "rId1" to "worksheets/sheet1.xml",
                "rId2" to "worksheets/sheet2.xml",
            ),
        )

        val text = XlsxParser.parse(file).text

        assertThat(text.indexOf("### 工作表：销售")).isLessThan(text.indexOf("### 工作表：成本"))
    }

    @Test
    fun hiddenWorksheetsAreSkipped() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to sheetWithText("销售"),
                "xl/worksheets/sheet2.xml" to sheetWithText("成本"),
            ),
            workbookSheets = listOf(
                OfficeFixtures.sheetTag("销售", "rId1", sheetId = 1),
                OfficeFixtures.sheetTag("成本", "rId2", sheetId = 2, state = "hidden"),
            ),
            relationships = listOf(
                "rId1" to "worksheets/sheet1.xml",
                "rId2" to "worksheets/sheet2.xml",
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("### 工作表：销售")
        assertThat(document.text).doesNotContain("### 工作表：成本")
    }

    @Test
    fun allHiddenWorksheetsFallBackToFirstWithNotice() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to sheetWithText("销售"),
                "xl/worksheets/sheet2.xml" to sheetWithText("成本"),
            ),
            workbookSheets = listOf(
                OfficeFixtures.sheetTag("销售", "rId1", sheetId = 1, state = "veryHidden"),
                OfficeFixtures.sheetTag("成本", "rId2", sheetId = 2, state = "hidden"),
            ),
            relationships = listOf(
                "rId1" to "worksheets/sheet1.xml",
                "rId2" to "worksheets/sheet2.xml",
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("### 工作表：销售")
        assertThat(document.text).contains("所有工作表均被隐藏，已读取第一张工作表")
        assertThat(document.notices).contains("所有工作表均被隐藏，已读取第一张工作表")
    }

    @Test
    fun mergedCellsKeepOnlyTopLeftValue() {
        val sheet = OfficeFixtures.worksheet(
            OfficeFixtures.sheetData(
                OfficeFixtures.row(
                    1,
                    """<c r="A1" t="inlineStr"><is><t>合计</t></is></c>""" +
                        """<c r="B1" t="inlineStr"><is><t>应被清空</t></is></c>""",
                ),
                OfficeFixtures.row(2, """<c r="A2"><v>1</v></c><c r="B2"><v>2</v></c>"""),
            ) + """<mergeCells count="1"><mergeCell ref="A1:B1"/></mergeCells>""",
        )
        val file = xlsx(sheets = mapOf("xl/worksheets/sheet1.xml" to sheet))

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("| 合计 | 列 2 |")
        assertThat(document.text).doesNotContain("应被清空")
    }

    @Test
    fun fallsBackToFileNumberOrderWhenWorkbookIsMissing() {
        val file = OfficeFixtures.zip(
            "no-workbook.xlsx",
            linkedMapOf(
                "xl/worksheets/sheet2.xml" to sheetWithText("第二张"),
                "xl/worksheets/sheet1.xml" to sheetWithText("第一张"),
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text.indexOf("### 工作表：工作表 1"))
            .isLessThan(document.text.indexOf("### 工作表：工作表 2"))
        assertThat(document.text.indexOf("第一张")).isLessThan(document.text.indexOf("第二张"))
    }

    @Test
    fun brokenRelationsFallBackToFileNumberOrder() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet2.xml" to sheetWithText("第二张"),
                "xl/worksheets/sheet1.xml" to sheetWithText("第一张"),
            ),
            workbookSheets = listOf(
                // sheetId 与真实文件名对不上，关系也全部失效：按文件名数字顺序回退。
                OfficeFixtures.sheetTag("甲表", "rId1", sheetId = 8),
                OfficeFixtures.sheetTag("乙表", "rId2", sheetId = 9),
            ),
            relationships = listOf(
                "rId1" to "worksheets/missing1.xml",
                "rId2" to "worksheets/missing2.xml",
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("### 工作表：工作表 1")
        assertThat(document.text).contains("### 工作表：工作表 2")
        assertThat(document.text.indexOf("第一张")).isLessThan(document.text.indexOf("第二张"))
        assertThat(document.text).doesNotContain("甲表")
    }

    @Test
    fun partOfWorksheetsCannotBeReadReportsNotice() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to sheetWithText("销售"),
            ),
            workbookSheets = listOf(
                OfficeFixtures.sheetTag("销售", "rId1", sheetId = 1),
                OfficeFixtures.sheetTag("成本", "rId2", sheetId = 2),
            ),
            relationships = listOf(
                "rId1" to "worksheets/sheet1.xml",
                // 关系指向不存在的 part：这张表读不出来，其余照常。
                "rId2" to "worksheets/missing.xml",
            ),
        )

        val document = XlsxParser.parse(file)

        assertThat(document.text).contains("### 工作表：销售")
        assertThat(document.notices).contains("1 个工作表无法读取")
    }

    @Test
    fun moreThanFiveWorksheetsTruncates() {
        val sheets = (1..7).associate { index ->
            "xl/worksheets/sheet$index.xml" to sheetWithText("第 $index 表")
        }
        val tags = (1..7).map { index ->
            OfficeFixtures.sheetTag("第 $index 表", "rId$index", sheetId = index)
        }
        val relationships = (1..7).map { index -> "rId$index" to "worksheets/sheet$index.xml" }
        val file = xlsx(
            sheets = sheets,
            workbookSheets = tags,
            relationships = relationships,
        )

        val document = XlsxParser.parse(file)

        assertThat(document.truncated).isTrue()
        assertThat(document.text).contains("### 工作表：第 5 表")
        assertThat(document.text).doesNotContain("### 工作表：第 6 表")
        assertThat(document.text).contains("仅保留前 5 张工作表")
    }

    @Test
    fun encryptedCompoundFileIsReportedAsEncrypted() {
        val encrypted = OfficeFixtures.raw(
            "encrypted.xlsx",
            byteArrayOf(
                0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
                0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
                0x00, 0x00, 0x00, 0x00,
            ),
        )

        try {
            XlsxParser.parse(encrypted)
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.ENCRYPTED)
        }
    }

    @Test
    fun corruptArchiveIsReportedAsUnreadable() {
        val corrupt = OfficeFixtures.raw(
            "corrupt.xlsx",
            "这其实不是 ZIP".toByteArray(Charsets.UTF_8),
        )

        try {
            XlsxParser.parse(corrupt)
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.UNREADABLE)
        }
    }

    @Test
    fun emptyWorkbookIsReportedAsNoText() {
        val file = xlsx(
            sheets = mapOf(
                "xl/worksheets/sheet1.xml" to OfficeFixtures.worksheet(OfficeFixtures.sheetData()),
            ),
        )

        try {
            XlsxParser.parse(file)
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.EMPTY)
        }
    }

    private fun sheetWithText(text: String): String = OfficeFixtures.worksheet(
        OfficeFixtures.sheetData(
            OfficeFixtures.row(
                1,
                """<c r="A1" t="inlineStr"><is><t>$text</t></is></c>""",
            ),
        ),
    )

    private fun xlsx(
        sheets: Map<String, String>,
        workbookSheets: List<String> = listOf(
            OfficeFixtures.sheetTag("预算", "rId1", sheetId = 1),
        ),
        relationships: List<Pair<String, String>> = listOf("rId1" to "worksheets/sheet1.xml"),
        sharedStrings: String? = null,
    ): File {
        val entries = linkedMapOf<String, String>()
        entries["xl/workbook.xml"] = OfficeFixtures.workbook(*workbookSheets.toTypedArray())
        entries["xl/_rels/workbook.xml.rels"] =
            OfficeFixtures.relationships(*relationships.toTypedArray())
        sharedStrings?.let { entries["xl/sharedStrings.xml"] = it }
        entries.putAll(sheets)
        return OfficeFixtures.zip("sample.xlsx", entries)
    }
}
