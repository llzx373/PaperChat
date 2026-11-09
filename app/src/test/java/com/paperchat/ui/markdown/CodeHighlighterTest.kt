package com.paperchat.ui.markdown

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CodeHighlighterTest {

    private fun CodeToken.text(code: String): String = code.substring(start, end)

    @Test
    fun highlightsKotlinKeywordsStringsNumbersAndComments() {
        val code = """
            @Composable
            fun greet(name: String): String {
                val count = 42
                // greet the reader
                return "hi " + name
            }
        """.trimIndent()
        val tokens = CodeHighlighter.highlight(code, "kotlin")

        assertThat(tokens.filter { it.kind == CodeTokenKind.KEYWORD }.map { it.text(code) })
            .containsAtLeast("fun", "val", "return")
        assertThat(tokens.filter { it.kind == CodeTokenKind.ANNOTATION }.map { it.text(code) })
            .contains("@Composable")
        assertThat(tokens.filter { it.kind == CodeTokenKind.NUMBER }.map { it.text(code) })
            .contains("42")
        assertThat(tokens.filter { it.kind == CodeTokenKind.STRING }.map { it.text(code) })
            .contains("\"hi \"")
        assertThat(tokens.filter { it.kind == CodeTokenKind.COMMENT }.map { it.text(code) })
            .contains("// greet the reader")
    }

    @Test
    fun highlightsPythonTripleQuotedStrings() {
        val code = "def load():\n    \"\"\"doc\n    string\"\"\"\n    return None"
        val tokens = CodeHighlighter.highlight(code, "python")
        val string = tokens.single { it.kind == CodeTokenKind.STRING }

        assertThat(string.text(code)).isEqualTo("\"\"\"doc\n    string\"\"\"")
        assertThat(tokens.filter { it.kind == CodeTokenKind.KEYWORD }.map { it.text(code) })
            .containsAtLeast("def", "return", "None")
    }

    @Test
    fun highlightsSqlKeywordsCaseInsensitively() {
        val code = "SELECT id FROM users WHERE name = 'Ada' -- author"
        val tokens = CodeHighlighter.highlight(code, "sql")

        assertThat(tokens.filter { it.kind == CodeTokenKind.KEYWORD }.map { it.text(code) })
            .containsAtLeast("SELECT", "FROM", "WHERE")
        assertThat(tokens.filter { it.kind == CodeTokenKind.STRING }.map { it.text(code) })
            .contains("'Ada'")
        assertThat(tokens.filter { it.kind == CodeTokenKind.COMMENT }.map { it.text(code) })
            .contains("-- author")
    }

    @Test
    fun unclosedStringStopsAtLineEndWhileStreaming() {
        val code = "val first = \"unterminated\nval second = 2"
        val tokens = CodeHighlighter.highlight(code, "kotlin")
        val string = tokens.single { it.kind == CodeTokenKind.STRING }

        assertThat(string.end).isEqualTo(code.indexOf('\n'))
        assertThat(tokens.filter { it.kind == CodeTokenKind.KEYWORD }.map { it.text(code) })
            .containsExactly("val", "val")
        assertThat(tokens.filter { it.kind == CodeTokenKind.NUMBER }.map { it.text(code) })
            .containsExactly("2")
    }

    @Test
    fun highlightsJsonLiteralsAndStrings() {
        val code = """{"ok": true, "count": 12, "note": null}"""
        val tokens = CodeHighlighter.highlight(code, "json")

        assertThat(tokens.filter { it.kind == CodeTokenKind.KEYWORD }.map { it.text(code) })
            .containsAtLeast("true", "null")
        assertThat(tokens.filter { it.kind == CodeTokenKind.NUMBER }.map { it.text(code) })
            .contains("12")
        assertThat(tokens.count { it.kind == CodeTokenKind.STRING }).isEqualTo(3)
    }

    @Test
    fun highlightsMarkupTagsAndComments() {
        val code = "<!-- note -->\n<div class=\"card\">hi</div>"
        val tokens = CodeHighlighter.highlight(code, "html")

        assertThat(tokens.filter { it.kind == CodeTokenKind.COMMENT }.map { it.text(code) })
            .contains("<!-- note -->")
        assertThat(tokens.filter { it.kind == CodeTokenKind.TAG }.map { it.text(code) })
            .contains("<div class=\"card\">")
    }

    @Test
    fun unknownLanguageStillHighlightsGenericTokens() {
        val code = "value = \"text\" // note\ncount = 7"
        val tokens = CodeHighlighter.highlight(code, "unknown-language")

        assertThat(tokens.filter { it.kind == CodeTokenKind.STRING }).hasSize(1)
        assertThat(tokens.filter { it.kind == CodeTokenKind.COMMENT }).hasSize(1)
        assertThat(tokens.filter { it.kind == CodeTokenKind.NUMBER }).hasSize(1)
        assertThat(tokens.filter { it.kind == CodeTokenKind.KEYWORD }).isEmpty()
    }

    @Test
    fun emptyCodeProducesNoTokens() {
        assertThat(CodeHighlighter.highlight("", "kotlin")).isEmpty()
        assertThat(CodeHighlighter.highlight("   \n", "kotlin")).isEmpty()
    }
}
