package com.paperchat.data.reader

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.nio.charset.Charset

/** R-07：HTML 提取（脚本 / 样式移除、实体、li、空行折叠、标题、charset、100k 截断）。 */
class HtmlReaderTest {

    @Test
    fun removesScriptStyleNoscriptAndComments() {
        val html = """
            <html>
              <head>
                <title>标题 &amp; 副标题</title>
                <style>p { color: red }</style>
                <script>var a = 1 < 2; if (a) { document.write("</b>") }</script>
              </head>
              <body>
                <!-- 注释里的文字不该出现 -->
                <p>第一段</p>
                <noscript>无脚本时可见</noscript>
                <template><p>模板内容</p></template>
                <svg><text>矢量文字</text></svg>
                <p>第二段</p>
              </body>
            </html>
        """.trimIndent()

        val document = HtmlReader.extract(html)!!

        assertThat(document.title).isEqualTo("标题 & 副标题")
        assertThat(document.text).contains("第一段")
        assertThat(document.text).contains("第二段")
        assertThat(document.text).doesNotContain("var a")
        assertThat(document.text).doesNotContain("color: red")
        assertThat(document.text).doesNotContain("注释里的文字")
        assertThat(document.text).doesNotContain("无脚本时可见")
        assertThat(document.text).doesNotContain("模板内容")
        assertThat(document.text).doesNotContain("矢量文字")
    }

    @Test
    fun decodesNamedAndNumericEntities() {
        val html = "<p>&nbsp;A&amp;B &lt;C&gt; &quot;D&quot; &#39;E&#39; &#x4E2D;&#25991;</p>"

        val document = HtmlReader.extract(html)!!

        assertThat(document.text).isEqualTo("A&B <C> \"D\" 'E' 中文")
        assertThat(HtmlReader.decodeEntities("&unknown; &amp;")).isEqualTo("&unknown; &")
    }

    @Test
    fun listItemsGetPrefixAndBreaks() {
        val html = "<ul><li>甲</li><li>乙</li></ul>"

        val document = HtmlReader.extract(html)!!

        assertThat(document.text).isEqualTo("· 甲\n· 乙")
    }

    @Test
    fun collapsesWhitespaceAndExtraBlankLines() {
        val html = "<p>  第一段   有   空白  </p><br><br><br><br><br><p>第二段</p>"

        val document = HtmlReader.extract(html)!!

        assertThat(document.text).contains("第一段 有 空白")
        assertThat(document.text).doesNotContain("\n\n\n\n")
        assertThat(document.text.split('\n').count { it.isBlank() }).isAtMost(2)
    }

    @Test
    fun brAndBlockEndsBecomeNewlines() {
        val html = "<div>第一行<br>第二行</div><div>第三行</div>"

        val document = HtmlReader.extract(html)!!

        assertThat(document.text).isEqualTo("第一行\n第二行\n第三行")
    }

    @Test
    fun fallsBackToSuppliedTitleWhenTitleMissing() {
        val withTitle = HtmlReader.extract("<title>页面标题</title><p>正文</p>")!!
        assertThat(withTitle.title).isEqualTo("页面标题")

        val withoutTitle = HtmlReader.extract("<p>正文</p>", fallbackTitle = "来源标题")!!
        assertThat(withoutTitle.title).isEqualTo("来源标题")

        val noTitleAtAll = HtmlReader.extract("<p>正文</p>")!!
        assertThat(noTitleAtAll.title).isNull()
    }

    @Test
    fun httpCharsetWinsOverMeta() {
        val html = "<meta charset=\"utf-8\"><p>中文正文</p>"
        val bytes = html.toByteArray(Charset.forName("GB18030"))

        val document = HtmlReader.read(bytes, "gb18030")!!

        assertThat(document.text).isEqualTo("中文正文")
    }

    @Test
    fun metaCharsetIsUsedWhenHttpHeaderMissing() {
        val html = "<html><head><meta charset=\"gb18030\"></head><body><p>中文正文</p></body></html>"
        val bytes = html.toByteArray(Charset.forName("GB18030"))

        val document = HtmlReader.read(bytes, contentTypeCharset = null)!!

        assertThat(document.text).isEqualTo("中文正文")
    }

    @Test
    fun fallsBackToGb18030WhenUtf8DecodingFails() {
        val html = "<html><body><p>中文正文</p></body></html>"
        val bytes = html.toByteArray(Charset.forName("GB18030"))

        // 没有 HTTP charset、也没有 meta：默认按 UTF-8 严格解码失败，回退 GB18030。
        val document = HtmlReader.read(bytes, contentTypeCharset = null)!!

        assertThat(document.text).isEqualTo("中文正文")
    }

    @Test
    fun truncatesAtHundredThousandCharacters() {
        val html = "<p>" + "字".repeat(120_000) + "</p>"

        val document = HtmlReader.extract(html)!!

        assertThat(document.truncated).isTrue()
        assertThat(document.text.length).isEqualTo(HtmlReader.MAX_TEXT_LENGTH)
        assertThat(document.charCount).isEqualTo(HtmlReader.MAX_TEXT_LENGTH)
    }

    @Test
    fun returnsNullWhenNoReadableText() {
        assertThat(HtmlReader.extract("")).isNull()
        assertThat(HtmlReader.extract("<script>var a = 1;</script><style>x{}</style>")).isNull()
        assertThat(HtmlReader.extract("<html><body>   </body></html>")).isNull()
    }

    @Test
    fun twoMegabytePageExtractsQuickly() {
        val body = buildString {
            repeat(4_000) { append("<p>第 $it 段：这是一个用于压测提取器的段落，包含一点中文与 English。</p>") }
        }
        val start = System.nanoTime()

        val document = HtmlReader.extract("<html><body>$body</body></html>")!!

        val elapsedMillis = (System.nanoTime() - start) / 1_000_000
        assertThat(document.text).isNotEmpty()
        assertThat(elapsedMillis).isLessThan(300L)
    }
}
