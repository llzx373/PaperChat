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
    fun parsesClosedMermaidFenceAsMermaidBlock() {
        val blocks = MarkdownParser.parse(
            """
            ```mermaid
            flowchart LR
              A --> B
            ```
            """.trimIndent(),
        )

        val mermaid = blocks.single() as MdBlock.Mermaid
        assertThat(mermaid.source).isEqualTo("flowchart LR\n  A --> B")
    }

    @Test
    fun keepsUnclosedMermaidFenceAsCodeWhileStreaming() {
        val blocks = MarkdownParser.parse(
            """
            ```mermaid
            flowchart LR
              A --> B
            """.trimIndent(),
        )

        val code = blocks.single() as MdBlock.Code
        assertThat(code.language).isEqualTo("mermaid")
        assertThat(code.code).contains("flowchart LR")
    }

    @Test
    fun detectsMermaidFenceClosureAfterIncrementalStreaming() {
        val preamble = buildString {
            repeat(12) { append("第 $it 段内容。\n\n") }
        }
        val partial = preamble + "```mermaid\nflowchart LR\n  A --> B\n"
        val first = MarkdownParser.parseStreaming(null, partial)
        assertThat(first.blocks.last()).isInstanceOf(MdBlock.Code::class.java)

        val second = MarkdownParser.parseStreaming(first, "$partial```\n")
        assertThat(second.blocks.last()).isInstanceOf(MdBlock.Mermaid::class.java)
    }

    @Test
    fun parsesClosedMapFenceIntoInlinePlaces() {
        val blocks = MarkdownParser.parse(
            """
            ```map
            [
              {"name": "西湖", "address": "杭州西湖区", "latitude": 30.2509, "longitude": 120.1446, "distanceMeters": 620},
              {"name": "灵隐寺"}
            ]
            ```
            """.trimIndent(),
        )

        val map = blocks.single() as MdBlock.MapPlaces
        assertThat(map.places).hasSize(2)
        assertThat(map.places[0]).isEqualTo(
            MdPlace(
                name = "西湖",
                address = "杭州西湖区",
                latitude = 30.2509,
                longitude = 120.1446,
                distanceMeters = 620,
            ),
        )
        assertThat(map.places[1]).isEqualTo(MdPlace(name = "灵隐寺"))
        assertThat(map.places[1].latitude).isNull()
        assertThat(map.places[1].longitude).isNull()
    }

    @Test
    fun parsesSingleMapObjectAsOnePlace() {
        val map = MarkdownParser.parse(
            """
            ```map
            {"name": "西湖", "latitude": 30.2509, "longitude": 120.1446}
            ```
            """.trimIndent(),
        ).single() as MdBlock.MapPlaces

        assertThat(map.places).containsExactly(
            MdPlace(name = "西湖", latitude = 30.2509, longitude = 120.1446),
        )
    }

    @Test
    fun invalidMapFenceFallsBackToCodeBlock() {
        val bodies = listOf(
            """[{"address": "杭州"}]""",
            """[{"name": "   "}]""",
            """[{"name": "西湖", "latitude": 91.0, "longitude": 120.0}]""",
            """[{"name": "西湖", "latitude": -90.5, "longitude": 120.0}]""",
            """[{"name": "西湖", "latitude": 30.0, "longitude": 181.0}]""",
            """[{"name": "西湖", "latitude": 30.0}]""",
            """[{"name": "西湖", "longitude": 120.0}]""",
            """[{"name": "西湖", "latitude": "北纬30度", "longitude": 120.0}]""",
            """not json""",
            """[]""",
            """{"address": "杭州"}""",
            """["西湖"]""",
        )

        bodies.forEach { body ->
            val code = MarkdownParser.parse("```map\n$body\n```").single() as MdBlock.Code
            assertThat(code.language).isEqualTo("map")
            assertThat(code.code).contains(body)
        }
    }

    @Test
    fun truncatesMapFenceToFivePlaces() {
        val body = (1..7).joinToString(",", prefix = "[", postfix = "]") { """{"name": "P$it"}""" }

        val map = MarkdownParser.parse("```map\n$body\n```").single() as MdBlock.MapPlaces

        assertThat(map.places.map { it.name }).containsExactly("P1", "P2", "P3", "P4", "P5").inOrder()
    }

    @Test
    fun keepsUnclosedMapFenceAsCodeWhileStreaming() {
        val code = MarkdownParser.parse(
            """
            ```map
            [{"name": "西湖", "latitude": 30.2509, "longitude": 120.1446}]
            """.trimIndent(),
        ).single() as MdBlock.Code

        assertThat(code.language).isEqualTo("map")
        assertThat(code.code).contains("西湖")
    }

    @Test
    fun streamingMapFenceDoesNotThrowBeforeClosure() {
        val document = "前言。\n\n" +
            "```map\n" +
            "[{\"name\": \"西湖\", \"latitude\": 30.2509, \"longitude\": 120.1446}]\n" +
            "```\n\n尾声。"
        val closingIndex = document.lastIndexOf("```")
        var parsed: ParsedMarkdown? = null
        var end = 0
        while (end < document.length) {
            end = (end + 1).coerceAtMost(document.length)
            parsed = MarkdownParser.parseStreaming(parsed, document.substring(0, end))
            if (end < closingIndex + 3) {
                assertThat(parsed.blocks.filterIsInstance<MdBlock.MapPlaces>()).isEmpty()
            }
        }

        assertThat(parsed!!.blocks.filterIsInstance<MdBlock.MapPlaces>().single().places)
            .containsExactly(MdPlace(name = "西湖", latitude = 30.2509, longitude = 120.1446))
        assertThat(parsed!!.blocks).isEqualTo(MarkdownParser.parse(document))
    }

    @Test
    fun inlinePlaceCardUsesHttpsAmapUriOnlyWithCoordinates() {
        val place = MdPlace(
            name = "西湖 景区",
            address = "杭州西湖区",
            latitude = 30.2509,
            longitude = 120.1446,
        )

        val uri = inlinePlaceUri(place)
        assertThat(uri).isNotNull()
        assertThat(uri!!.startsWith("https://uri.amap.com/marker?position=120.1446,30.2509")).isTrue()
        assertThat(isSafeWebUrl(uri)).isTrue()
        assertThat(inlinePlaceUri(MdPlace(name = "西湖"))).isNull()
        assertThat(inlinePlaceUri(MdPlace(name = "西湖", latitude = 30.2509))).isNull()
        assertThat(inlinePlaceFootnote(MdPlace(name = "西湖", distanceMeters = 620))).isEqualTo("距离 620 m")
        assertThat(inlinePlaceFootnote(MdPlace(name = "西湖"))).isNull()
    }

    /**
     * 正文地点卡的点击优先级：坐标 + 地图入口 → 全屏地图；有坐标但无入口 → 高德网页；
     * 没有坐标（或只给一半）→ 不可点。
     */
    @Test
    fun inlinePlaceTargetPrefersMapThenWebThenNothing() {
        val located = MdPlace(name = "西湖", latitude = 30.2509, longitude = 120.1446)

        assertThat(inlinePlaceTarget(located, mapAvailable = true)).isEqualTo(InlinePlaceTarget.Map)

        val web = inlinePlaceTarget(located, mapAvailable = false)
        assertThat(web).isInstanceOf(InlinePlaceTarget.Web::class.java)
        assertThat((web as InlinePlaceTarget.Web).url.startsWith("https://uri.amap.com/marker?"))
            .isTrue()

        assertThat(inlinePlaceTarget(MdPlace(name = "西湖"), mapAvailable = true))
            .isEqualTo(InlinePlaceTarget.None)
        assertThat(inlinePlaceTarget(MdPlace(name = "西湖"), mapAvailable = false))
            .isEqualTo(InlinePlaceTarget.None)
        assertThat(inlinePlaceTarget(MdPlace(name = "西湖", latitude = 30.2509), mapAvailable = true))
            .isEqualTo(InlinePlaceTarget.None)
    }

    @Test
    fun mapFenceExportTextUsesNameAndAddressAndKeepsBrokenPayload() {
        val content = """
            ```map
            [{"name": "西湖", "address": "杭州西湖区"}, {"name": "灵隐寺"}]
            ```

            ```map
            not json
            ```
        """.trimIndent()

        val text = mapFencesToReadableText(content)

        assertThat(text).contains("西湖 · 杭州西湖区")
        assertThat(text).contains("灵隐寺")
        assertThat(text).contains("```map\nnot json\n```")
        assertThat(text).doesNotContain("\"address\"")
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
    fun parsesStrongBeforeCjkTextAfterFullWidthPunctuation() {
        val inlines = (MarkdownParser.parse("**检索增强生成（RAG）**把资料放入上下文")
            .single() as MdBlock.Paragraph).inlines
        val strong = inlines.filterIsInstance<MdInline.Styled>().single { it.bold }

        assertThat(strong.children).containsExactly(MdInline.Text("检索增强生成（RAG）"))
        assertThat(inlines.filterIsInstance<MdInline.Text>().joinToString("") { it.text })
            .isEqualTo("把资料放入上下文")
    }

    @Test
    fun cjkStrongFallbackKeepsCitationsCodeAndLiteralAsterisks() {
        val inlines = (MarkdownParser.parse("**结论[1]**继续 `**代码**` 2 ** 3 ** 4")
            .single() as MdBlock.Paragraph).inlines
        val strong = inlines.filterIsInstance<MdInline.Styled>().single { it.bold }

        assertThat(strong.children.filterIsInstance<MdInline.Citation>().single().index).isEqualTo(1)
        assertThat(inlines.filterIsInstance<MdInline.Code>().single().text).isEqualTo("**代码**")
        assertThat(inlines.filterIsInstance<MdInline.Text>().joinToString("") { it.text })
            .contains("2 ** 3 ** 4")
    }

    @Test
    fun parsesFourMathDelimitersAndMultipleFormulas() {
        val blocks = MarkdownParser.parse(
            """
            行内 ${'$'}a_b^2 + \frac{1}{2}${'$'} 与 \(x_i + y_i\)。

            ${'$'}${'$'}
            \int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}
            ${'$'}${'$'}

            \[
            \begin{matrix} a & b \\ c & d \end{matrix}
            \]
            """.trimIndent(),
        )

        val inline = (blocks[0] as MdBlock.Paragraph).inlines.filterIsInstance<MdInline.Math>()
        assertThat(inline.map { it.latex }).containsExactly(
            "a_b^2 + \\frac{1}{2}",
            "x_i + y_i",
        ).inOrder()
        assertThat(blocks[1]).isEqualTo(
            MdBlock.MathBlock("\\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}"),
        )
        assertThat(blocks[2]).isEqualTo(
            MdBlock.MathBlock("\\begin{matrix} a & b \\\\ c & d \\end{matrix}"),
        )
    }

    @Test
    fun mathDoesNotChangeMarkdownInsideFormula() {
        val inlines = (MarkdownParser.parse("公式 ${'$'}a_b * c_i${'$'} **粗体**")
            .single() as MdBlock.Paragraph).inlines

        assertThat(inlines.filterIsInstance<MdInline.Math>().single().latex)
            .isEqualTo("a_b * c_i")
        assertThat(inlines.filterIsInstance<MdInline.Styled>().single().bold).isTrue()
    }

    @Test
    fun escapedDollarsCurrencyAndOrdinaryDollarsStayText() {
        val content = "美元 \\${'$'}5、价格 ${'$'}5 与 ${'$'}6，普通 ${'$'} 符号，公式 ${'$'}x + 1${'$'}"
        val inlines = (MarkdownParser.parse(content).single() as MdBlock.Paragraph).inlines

        assertThat(inlines.filterIsInstance<MdInline.Math>().single().latex).isEqualTo("x + 1")
        assertThat(inlines.filterIsInstance<MdInline.Text>().joinToString("") { it.text })
            .contains("价格 ${'$'}5 与 ${'$'}6")
    }

    @Test
    fun codeLinksAndImageDestinationsExcludeMath() {
        val content = """
            行内代码 `${'$'}x${'$'}` 与 [链接](https://example.com/${'$'}a_b${'$'}?x=${'$'}y${'$'})。

            ![图片](https://example.com/${'$'}formula${'$'}.png)

            ```latex
            ${'$'}${'$'}a_b${'$'}${'$'}
            ${'$'}x_i${'$'}
            ```
        """.trimIndent()
        val blocks = MarkdownParser.parse(content)
        val inlines = (blocks[0] as MdBlock.Paragraph).inlines

        assertThat(inlines.filterIsInstance<MdInline.Code>().single().text).isEqualTo("${'$'}x${'$'}")
        assertThat(inlines.filterIsInstance<MdInline.Link>().single().url)
            .isEqualTo("https://example.com/${'$'}a_b${'$'}?x=${'$'}y${'$'}")
        assertThat((blocks[1] as MdBlock.Image).url).isEqualTo("https://example.com/${'$'}formula${'$'}.png")
        assertThat((blocks[2] as MdBlock.Code).code).contains("${'$'}${'$'}a_b${'$'}${'$'}")
        assertThat(blocks.filterIsInstance<MdBlock.MathBlock>()).isEmpty()
        assertThat(inlines.filterIsInstance<MdInline.Math>()).isEmpty()
    }

    @Test
    fun indentedCodeAndAutolinksKeepDollarSigns() {
        val blocks = MarkdownParser.parse(
            """
                ${'$'}x_i${'$'}

            https://example.com/${'$'}a_b${'$'} 与 <https://example.com/${'$'}c_d${'$'}>
            """.trimIndent(),
        )

        assertThat((blocks[0] as MdBlock.Code).code).contains("${'$'}x_i${'$'}")
        val inlines = (blocks[1] as MdBlock.Paragraph).inlines
        assertThat(inlines.filterIsInstance<MdInline.Link>().map { it.url })
            .containsExactly(
                "https://example.com/${'$'}a_b${'$'}",
                "https://example.com/${'$'}c_d${'$'}",
            )
        assertThat(inlines.filterIsInstance<MdInline.Math>()).isEmpty()
    }

    @Test
    fun unclosedStreamingMathRemainsSourceText() {
        listOf("前文 ${'$'}x_i +", "${'$'}${'$'}\\frac{1}{2", "\\(x_i", "\\[\\frac{1}{2}").forEach { content ->
            val blocks = MarkdownParser.parse(content)
            assertThat(blocks.filterIsInstance<MdBlock.MathBlock>()).isEmpty()
            assertThat(
                blocks.filterIsInstance<MdBlock.Paragraph>()
                    .flatMap { it.inlines }
                    .filterIsInstance<MdInline.Math>(),
            ).isEmpty()
        }
    }

    @Test
    fun adjacentAndStandaloneMathBecomeSeparateBlocks() {
        val blocks = MarkdownParser.parse("${'$'}${'$'}x${'$'}${'$'}\n\n${'$'}${'$'}y${'$'}${'$'}\n\n正文 ${'$'}z${'$'}")

        assertThat(blocks[0]).isEqualTo(MdBlock.MathBlock("x"))
        assertThat(blocks[1]).isEqualTo(MdBlock.MathBlock("y"))
        assertThat(
            (blocks[2] as MdBlock.Paragraph).inlines.filterIsInstance<MdInline.Math>().single().latex,
        ).isEqualTo("z")
    }

    @Test
    fun parsesFiftyInlineFormulasAndOneBlockFormula() {
        val content = buildString {
            repeat(50) { index ->
                append("第 $index 项 ${'$'}x_{$index} = \\frac{$index}{2}${'$'}。\n\n")
            }
            append("${'$'}${'$'}\\begin{cases} x + 1, & x \\geq 0 \\\\ 0, & x < 0 \\end{cases}${'$'}${'$'}")
        }

        val blocks = MarkdownParser.parse(content)
        assertThat(blocks.filterIsInstance<MdBlock.MathBlock>()).hasSize(1)
        assertThat(
            blocks.filterIsInstance<MdBlock.Paragraph>().sumOf { paragraph ->
                paragraph.inlines.count { it is MdInline.Math }
            },
        ).isEqualTo(50)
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

    @Test
    fun streamingIncrementalParseMatchesFullParseAtEveryChunk() {
        val document = """
            # 标题

            第一段含 ${'$'}x_i + 1${'$'} 与 **粗体**。

            ```kotlin
            fun demo() {
                println("空行")

                println("结束")
            }
            ```

            - 第一项
            - 第二项

              列表延续段落

            | 左 | 右 |
            | --- | ---: |
            | 1 | 2 |

            ${'$'}${'$'}\frac{1}{2} + \sqrt{x}${'$'}${'$'}

            结尾[1]。
        """.trimIndent()
        var parsed: ParsedMarkdown? = null
        var end = 0
        val chunkSizes = listOf(1, 2, 5, 3, 11, 7, 17)
        var chunkIndex = 0
        while (end < document.length) {
            end = (end + chunkSizes[chunkIndex % chunkSizes.size]).coerceAtMost(document.length)
            val content = document.substring(0, end)
            parsed = MarkdownParser.parseStreaming(parsed, content)
            assertThat(parsed.blocks).isEqualTo(MarkdownParser.parse(content))
            chunkIndex++
        }
    }

    @Test
    fun streamingIncrementalParseReusesCompletedBlockInstances() {
        val initial = "# 标题\n\n第一段。\n\n第二段。"
        val first = MarkdownParser.parseStreaming(null, initial)
        val title = first.blocks.first()

        val appended = MarkdownParser.parseStreaming(first, "$initial\n\n第二段。")

        assertThat(appended.blocks.first()).isSameInstanceAs(title)
        assertThat(appended.blocks).isEqualTo(MarkdownParser.parse("$initial\n\n第二段。"))
    }
}
