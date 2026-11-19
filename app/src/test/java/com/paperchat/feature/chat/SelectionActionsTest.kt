package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * R-01 划词动作层的纯逻辑单测：引用块、600 字 / 12 行截断、追加、指令拼接、连续动作顺序与门控。
 */
class SelectionActionsTest {

    @Test
    fun quoteBlockPrefixesEveryLineAndKeepsSingleBreaks() {
        val quote = quoteBlock("第一行\n第二行\n\n第四行")

        assertThat(quote).isEqualTo("> 第一行\n> 第二行\n> \n> 第四行")
        assertThat(quote.lines()).hasSize(4)
    }

    @Test
    fun quoteBlockTrimsSurroundingWhitespace() {
        assertThat(quoteBlock("\n  注意力是稀缺资源  \n")).isEqualTo("> 注意力是稀缺资源")
    }

    @Test
    fun quoteBlockOfBlankSelectionIsEmpty() {
        val block = buildQuoteBlock("   \n\t ")

        assertThat(block.text).isEmpty()
        assertThat(block.truncated).isFalse()
        assertThat(selectionTruncationNotice("   ")).isNull()
    }

    @Test
    fun quoteBlockTruncatesAtSixHundredCharsAndAppendsEllipsis() {
        val text = "字".repeat(700)

        val block = buildQuoteBlock(text)

        assertThat(block.truncated).isTrue()
        assertThat(block.text).isEqualTo("> " + "字".repeat(600) + "…")
        assertThat(block.text.count { it == '字' }).isEqualTo(600)
    }

    @Test
    fun quoteBlockKeepsSixHundredCharsIntactWhenExactlyAtTheLimit() {
        val text = "字".repeat(600)

        val block = buildQuoteBlock(text)

        assertThat(block.truncated).isFalse()
        assertThat(block.text).isEqualTo("> $text")
    }

    @Test
    fun quoteBlockTruncatesAtTwelveLinesAndAppendsEllipsisLine() {
        val text = (1..20).joinToString("\n") { "第${it}行" }

        val block = buildQuoteBlock(text)

        assertThat(block.truncated).isTrue()
        val lines = block.text.lines()
        assertThat(lines).hasSize(SELECTION_QUOTE_MAX_LINES + 1)
        assertThat(lines.first()).isEqualTo("> 第1行")
        assertThat(lines[SELECTION_QUOTE_MAX_LINES - 1]).isEqualTo("> 第12行")
        assertThat(lines.last()).isEqualTo("> …")
    }

    @Test
    fun quoteBlockKeepsTwelveLinesIntactWhenExactlyAtTheLimit() {
        val text = (1..12).joinToString("\n") { "第${it}行" }

        val block = buildQuoteBlock(text)

        assertThat(block.truncated).isFalse()
        assertThat(block.text.lines()).hasSize(12)
    }

    @Test
    fun appendWithSpacingLeavesBlankLineUnderQuoteWhenInputIsEmpty() {
        assertThat(appendWithSpacing("", "> 引用")).isEqualTo("> 引用\n\n")
        assertThat(appendWithSpacing("   ", "> 引用")).isEqualTo("> 引用\n\n")
    }

    @Test
    fun appendWithSpacingKeepsExistingDraftAndSeparatesWithBlankLine() {
        val existing = "我正在写的问题"

        val next = appendWithSpacing(existing, "> 选中的结论")

        assertThat(next).isEqualTo("我正在写的问题\n\n> 选中的结论")
        assertThat(next).startsWith(existing)
    }

    @Test
    fun appendWithSpacingIgnoresEmptyAddition() {
        assertThat(appendWithSpacing("已有内容", "   ")).isEqualTo("已有内容")
        assertThat(appendWithSpacing("已有内容", "")).isEqualTo("已有内容")
    }

    @Test
    fun appendWithSpacingNormalisesTrailingNewlines() {
        assertThat(appendWithSpacing("已有内容\n\n", "> 引用\n")).isEqualTo("已有内容\n\n> 引用")
    }

    @Test
    fun instructionDraftUsesTheFixedPrompts() {
        assertThat(instructionDraft("选段", SelectionAction.EXPLAIN.instruction!!))
            .isEqualTo("> 选段\n\n请解释这段内容。")
        assertThat(instructionDraft("选段", SelectionAction.TRANSLATE.instruction!!))
            .isEqualTo("> 选段\n\n请翻译这段内容。")
        assertThat(instructionDraft("选段", SelectionAction.CONTINUE.instruction!!))
            .isEqualTo("> 选段\n\n请顺着这段内容继续写。")
    }

    @Test
    fun selectionDraftMatchesEachAction() {
        assertThat(selectionDraft(SelectionAction.EXCERPT, "选段")).isNull()
        assertThat(selectionDraft(SelectionAction.QUOTE, "选段")).isEqualTo("> 选段")
        assertThat(selectionDraft(SelectionAction.EXPLAIN, "选段"))
            .isEqualTo("> 选段\n\n请解释这段内容。")
        assertThat(selectionDraft(SelectionAction.TRANSLATE, "选段"))
            .isEqualTo("> 选段\n\n请翻译这段内容。")
        assertThat(selectionDraft(SelectionAction.CONTINUE, "选段"))
            .isEqualTo("> 选段\n\n请顺着这段内容继续写。")
    }

    @Test
    fun menuOrderIsExcerptQuoteExplainTranslateContinue() {
        assertThat(SelectionAction.entries.map { it.label })
            .containsExactly("摘抄", "引用", "解释", "翻译", "接着写")
            .inOrder()
        assertThat(SelectionAction.entries.map { it.key }).containsNoDuplicates()
    }

    @Test
    fun consecutiveActionsAppendInClickOrder() {
        var input = ""

        input = appendWithSpacing(input, selectionDraft(SelectionAction.QUOTE, "结论")!!)
        input = appendWithSpacing(input, selectionDraft(SelectionAction.EXPLAIN, "定义")!!)
        input = appendWithSpacing(input, selectionDraft(SelectionAction.CONTINUE, "半段")!!)

        assertThat(input).isEqualTo(
            "> 结论\n\n" +
                "> 定义\n\n请解释这段内容。\n\n" +
                "> 半段\n\n请顺着这段内容继续写。",
        )
    }

    @Test
    fun consecutiveActionsKeepExistingUserDraft() {
        val existing = "先写下我的问题"

        val once = appendWithSpacing(existing, quoteBlock("甲"))
        val twice = appendWithSpacing(once, quoteBlock("乙"))

        assertThat(twice).startsWith(existing)
        assertThat(twice.indexOf("> 甲")).isLessThan(twice.indexOf("> 乙"))
        assertThat(twice).contains("先写下我的问题\n\n> 甲")
    }

    @Test
    fun actionsAreGatedByStreamingClarifyAndEditStates() {
        assertThat(selectionActionsEnabled(streaming = false, clarifyActive = false, editing = false))
            .isTrue()
        assertThat(selectionActionsEnabled(streaming = true, clarifyActive = false, editing = false))
            .isFalse()
        assertThat(selectionActionsEnabled(streaming = false, clarifyActive = true, editing = false))
            .isFalse()
        assertThat(selectionActionsEnabled(streaming = false, clarifyActive = false, editing = true))
            .isFalse()
    }

    @Test
    fun truncationNoticeNamesTheLimitThatWasHit() {
        assertThat(selectionTruncationNotice("字".repeat(601))).isEqualTo("选段较长，已截取前 600 字")
        assertThat(selectionTruncationNotice((1..13).joinToString("\n") { "行$it" }))
            .isEqualTo("选段较长，已截取前 12 行")
        assertThat(selectionTruncationNotice((1..12).joinToString("\n") { "行$it" })).isNull()
        assertThat(selectionTruncationNotice("字".repeat(600))).isNull()
    }
}
