package com.paperchat.data.attachments.office

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.fail
import org.junit.Test
import java.nio.charset.Charset

/** FR-R10-02 验收：引号、字段内换行、分隔符检测、GB18030、列补齐、200×30 截断。 */
class CsvParserTest {

    @Test
    fun quotedFieldsKeepDelimitersAndEscapedQuotes() {
        val document = CsvParser.parseText("姓名,备注\n张三,\"含,逗号\"\n李四,\"他说\"\"你好\"\"\"")

        assertThat(document.text).isEqualTo(
            """
            | 姓名 | 备注 |
            | --- | --- |
            | 张三 | 含,逗号 |
            | 李四 | 他说"你好" |
            """.trimIndent(),
        )
        assertThat(document.truncated).isFalse()
    }

    @Test
    fun quotedNewlinesBecomeLineBreaks() {
        val document = CsvParser.parseText("标题,正文\n第一行,\"上半句\n下半句\"")

        assertThat(document.text).contains("| 第一行 | 上半句<br>下半句 |")
        // 字段内换行不能被当成新记录。
        assertThat(document.text.lines().count { it.startsWith("|") }).isEqualTo(3)
    }

    @Test
    fun detectsTabDelimiter() {
        val document = CsvParser.parseText("项目\t金额\n房租\t3000\n水费\t120")

        assertThat(document.text.lines().first()).isEqualTo("| 项目 | 金额 |")
        assertThat(document.text).contains("| 房租 | 3000 |")
    }

    @Test
    fun detectsSemicolonDelimiter() {
        val document = CsvParser.parseText("项目;金额\n房租;3000")

        assertThat(document.text.lines().first()).isEqualTo("| 项目 | 金额 |")
        assertThat(document.text).contains("| 房租 | 3000 |")
    }

    @Test
    fun delimiterTieFallsBackToComma() {
        val document = CsvParser.parseText("a,b;c\n1,2;3")

        // 逗号与分号各出现 2 次；平票按逗号，分号留在单元格里。
        assertThat(document.text.lines().first()).isEqualTo("| a | b;c |")
        assertThat(document.text).contains("| 1 | 2;3 |")
    }

    @Test
    fun decodesGb18030WhenUtf8IsInvalid() {
        val bytes = "项目,金额\n房租,3000\n水费,120"
            .toByteArray(Charset.forName("GB18030"))

        val document = CsvParser.parse(bytes)

        assertThat(document.text).contains("| 项目 | 金额 |")
        assertThat(document.text).contains("| 房租 | 3000 |")
    }

    @Test
    fun utf8BomIsStripped() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "项目,金额\n房租,3000".toByteArray(Charsets.UTF_8)

        val document = CsvParser.parse(bytes)

        assertThat(document.text.lines().first()).isEqualTo("| 项目 | 金额 |")
    }

    @Test
    fun raggedRowsArePaddedToWidestColumn() {
        val document = CsvParser.parseText("a,b\n1\n2,3,4")

        assertThat(document.text).isEqualTo(
            """
            | a | b | 列 3 |
            | --- | --- | --- |
            | 1 |  |  |
            | 2 | 3 | 4 |
            """.trimIndent(),
        )
    }

    @Test
    fun blankLinesAndEmptyHeaderGetPlaceholders() {
        val document = CsvParser.parseText(",金额\n\n房租,3000\n\n")

        assertThat(document.text.lines().first()).isEqualTo("| 列 1 | 金额 |")
        assertThat(document.text.lines().count { it.startsWith("|") }).isEqualTo(3)
    }

    @Test
    fun pipeInsideCellIsEscaped() {
        val document = CsvParser.parseText("表达式,说明\na|b,位或")

        assertThat(document.text).contains("a\\|b")
    }

    @Test
    fun truncatesAtTwoHundredRowsAndThirtyColumns() {
        val header = (1..35).joinToString(",") { "c$it" }
        val rows = (1..250).joinToString("\n") { "v" }
        val document = CsvParser.parse(bytes = "$header\n$rows".toByteArray(Charsets.UTF_8))

        assertThat(document.truncated).isTrue()
        assertThat(document.text).contains("[表格较大，仅保留前 200 行、30 列]")
        // 表头 + 分隔行 + 200 数据行。
        assertThat(document.text.lines().count { it.startsWith("| v") }).isEqualTo(200)
        val separator = document.text.lines()[1]
        assertThat(separator.count { it == '|' }).isEqualTo(31)
        assertThat(document.text.length).isAtMost(OfficeLimits.MAX_TEXT_CHARS)
    }

    @Test
    fun wideRowTruncationKeepsColumnNoticeEvenWithFewRows() {
        val header = (1..40).joinToString(",") { "c$it" }
        val document = CsvParser.parseText("$header\n值")

        assertThat(document.truncated).isTrue()
        assertThat(document.text).contains("[表格较大，仅保留前 1 行、30 列]")
    }

    @Test
    fun blankInputFailsWithEmptyMessage() {
        try {
            CsvParser.parse("   \n\n".toByteArray(Charsets.UTF_8))
            fail("expected OfficeFormatException")
        } catch (error: OfficeFormatException) {
            assertThat(error.message).isEqualTo(OfficeMessages.EMPTY)
        }
    }
}
