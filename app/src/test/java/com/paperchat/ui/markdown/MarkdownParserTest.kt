package com.paperchat.ui.markdown

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parsesHeadingsParagraphsListsAndQuotes() {
        val blocks = MarkdownParser.parse(
            """
            # 标题

            第一段**粗体**与 `code`。

            - 一
            - 二

            > 引用内容
            """.trimIndent(),
        )

        assertThat(blocks[0]).isInstanceOf(MdBlock.Heading::class.java)
        assertThat((blocks[0] as MdBlock.Heading).level).isEqualTo(1)
        assertThat(blocks[1]).isInstanceOf(MdBlock.Paragraph::class.java)
        assertThat(blocks[2]).isInstanceOf(MdBlock.BulletList::class.java)
        assertThat((blocks[2] as MdBlock.BulletList).items).hasSize(2)
        assertThat(blocks[3]).isInstanceOf(MdBlock.Quote::class.java)

        val inlines = (blocks[1] as MdBlock.Paragraph).inlines
        assertThat(inlines.filterIsInstance<MdInline.Styled>().single().bold).isTrue()
        assertThat(inlines.filterIsInstance<MdInline.Code>().single().text).isEqualTo("code")
    }

    @Test
    fun parsesTablesAndCodeFences() {
        val blocks = MarkdownParser.parse(
            """
            ```kotlin
            val x = 1
            ```

            | A | B |
            | --- | --- |
            | 1 | 2 |
            """.trimIndent(),
        )

        val code = blocks[0] as MdBlock.Code
        assertThat(code.language).isEqualTo("kotlin")
        assertThat(code.code).contains("val x = 1")

        val table = blocks[1] as MdBlock.Table
        assertThat(table.header).hasSize(2)
        assertThat(table.rows).hasSize(1)
        assertThat(table.alignments).isEqualTo(listOf(MdAlignment.START, MdAlignment.START))
    }

    @Test
    fun parsesTableColumnAlignments() {
        val table = MarkdownParser.parse(
            """
            | 左 | 中 | 右 |
            | :-- | :-: | --: |
            | 1 | 2 | 3 |
            """.trimIndent(),
        ).single() as MdBlock.Table

        assertThat(table.alignments)
            .isEqualTo(listOf(MdAlignment.START, MdAlignment.CENTER, MdAlignment.END))
    }

    @Test
    fun parsesTaskListItemsAsReadOnlyCheckboxes() {
        val list = MarkdownParser.parse(
            """
            - [ ] 未完成
            - [x] 已完成
            - 普通条目
            """.trimIndent(),
        ).single() as MdBlock.BulletList

        assertThat(list.items.map { it.checked }).isEqualTo(listOf(false, true, null))
        assertThat(list.items.first().blocks).hasSize(1)
    }

    @Test
    fun autolinksBareUrls() {
        val inlines = (MarkdownParser.parse("参考 https://example.com 的说明")
            .single() as MdBlock.Paragraph).inlines
        val link = inlines.filterIsInstance<MdInline.Link>().single()

        assertThat(link.url).isEqualTo("https://example.com")
        assertThat((link.children.single() as MdInline.Text).text)
            .isEqualTo("https://example.com")
    }

    @Test
    fun parsesCommonInlineHtml() {
        val inlines = (MarkdownParser.parse("第一行<br>第二行 <b>粗体</b> <sup>2</sup>")
            .single() as MdBlock.Paragraph).inlines

        assertThat(inlines.filterIsInstance<MdInline.Break>().single().hard).isTrue()
        assertThat(
            inlines.filterIsInstance<MdInline.Styled>().single { it.bold }.children,
        ).containsExactly(MdInline.Text("粗体"))
        assertThat(
            inlines.filterIsInstance<MdInline.Styled>().single { it.superscript }.children,
        ).containsExactly(MdInline.Text("2"))
    }

    @Test
    fun parsesOnlyImageParagraphAsImageBlock() {
        val blocks = MarkdownParser.parse("![封面](https://example.com/cover.png)")

        assertThat(blocks).hasSize(1)
        assertThat(blocks[0]).isEqualTo(
            MdBlock.Image(
                url = "https://example.com/cover.png",
                alt = "封面",
            ),
        )
    }

    @Test
    fun parsesCitationsButNotMarkdownLinks() {
        val blocks = MarkdownParser.parse("结论[1]，参考 [链接](https://example.com)。")
        val inlines = (blocks.single() as MdBlock.Paragraph).inlines

        assertThat(inlines.filterIsInstance<MdInline.Citation>().map { it.index })
            .containsExactly(1)
        val link = inlines.filterIsInstance<MdInline.Link>().single()
        assertThat(link.url).isEqualTo("https://example.com")
        assertThat((link.children.single() as MdInline.Text).text).isEqualTo("链接")
    }

    @Test
    fun keepsUnclosedFenceAsCodeBlockForStreaming() {
        val blocks = MarkdownParser.parse(
            """
            ```kotlin
            val partial = "stream"
            """.trimIndent(),
        )

        val code = blocks.single() as MdBlock.Code
        assertThat(code.language).isEqualTo("kotlin")
        assertThat(code.code).contains("val partial = \"stream\"")
    }

    @Test
    fun parsesGfmStrikethrough() {
        val blocks = MarkdownParser.parse("保留 ~~删除~~ 内容")
        val inlines = (blocks.single() as MdBlock.Paragraph).inlines
        val strike = inlines.filterIsInstance<MdInline.Styled>().single { it.strike }

        assertThat(strike.children).containsExactly(MdInline.Text("删除"))
    }

    @Test
    fun onlyHttpAndHttpsUrlsAreAllowed() {
        assertThat(isSafeWebUrl("https://example.com")).isTrue()
        assertThat(isSafeWebUrl("HTTP://example.com")).isTrue()
        assertThat(isSafeWebUrl("intent://example.com")).isFalse()
        assertThat(isSafeWebUrl("file:///data/local/tmp/a")).isFalse()
        assertThat(isSafeWebUrl("content://provider/a")).isFalse()
        assertThat(isSafeWebUrl("/relative")).isFalse()
    }
}
