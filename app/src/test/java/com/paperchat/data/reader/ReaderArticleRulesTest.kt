package com.paperchat.data.reader

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** R-15A：来源文章的文件名、截断、哈希与「问整篇」门控。 */
class ReaderArticleRulesTest {

    @Test
    fun displayNameTrimsCollapsesAndFallsBack() {
        assertThat(ReaderArticleRules.displayName("  A   long\ntitle  "))
            .isEqualTo("A long title")
        assertThat(ReaderArticleRules.displayName("   ")).isEqualTo(ReaderArticleRules.FALLBACK_TITLE)
        assertThat(ReaderArticleRules.displayName("a".repeat(200)).length)
            .isEqualTo(ReaderArticleRules.MAX_DISPLAY_NAME_CHARS)
    }

    @Test
    fun fileNameCleansIllegalCharactersAndAddsMarkdownExtension() {
        assertThat(ReaderArticleRules.fileName("a/b:c*d?e\"f<g>h|i")).isEqualTo("a_b_c_d_e_f_g_h_i.md")
        assertThat(ReaderArticleRules.fileName("  .hidden.  ")).isEqualTo("hidden.md")
        assertThat(ReaderArticleRules.fileName("already.md")).isEqualTo("already.md")
        assertThat(ReaderArticleRules.fileName("   ")).isEqualTo("来源文章.md")
    }

    @Test
    fun fileNameIsBounded() {
        val name = ReaderArticleRules.fileName("长".repeat(200))

        assertThat(name.endsWith(".md")).isTrue()
        assertThat(name.removeSuffix(".md").length)
            .isAtMost(ReaderArticleRules.MAX_FILE_NAME_CHARS)
    }

    @Test
    fun extractedTextTruncatesWithoutSplittingSurrogatePair() {
        val plain = "a".repeat(ReaderArticleRules.MAX_EXTRACTED_CHARS + 10)
        assertThat(ReaderArticleRules.extractedText(plain).length)
            .isEqualTo(ReaderArticleRules.MAX_EXTRACTED_CHARS)
        assertThat(ReaderArticleRules.isTruncated(plain, false)).isTrue()

        val emoji = "😀".repeat(ReaderArticleRules.MAX_EXTRACTED_CHARS / 2 + 1)
        val extracted = ReaderArticleRules.extractedText(emoji)
        assertThat(extracted.length).isAtMost(ReaderArticleRules.MAX_EXTRACTED_CHARS)
        assertThat(extracted.last().isHighSurrogate()).isFalse()
        assertThat(ReaderArticleRules.isTruncated(emoji, false)).isTrue()
    }

    @Test
    fun sourceTruncationIsPreserved() {
        assertThat(ReaderArticleRules.isTruncated("short", true)).isTrue()
        assertThat(ReaderArticleRules.isTruncated("short", false)).isFalse()
    }

    @Test
    fun contentHashIsStableSha256() {
        assertThat(ReaderArticleRules.contentHash("abc"))
            .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        assertThat(ReaderArticleRules.contentHash("abc"))
            .isEqualTo(ReaderArticleRules.contentHash("abc"))
    }

    @Test
    fun attachBlockReasonFollowsGateOrder() {
        assertThat(
            ReaderArticleRules.attachBlockReason(
                hasConversation = false,
                editing = true,
                attachmentsAllowed = false,
                streaming = true,
                busy = true,
                text = "text",
            ),
        ).isEqualTo("请先打开一个会话")

        assertThat(
            ReaderArticleRules.attachBlockReason(
                hasConversation = true,
                editing = true,
                attachmentsAllowed = false,
                streaming = true,
                busy = true,
                text = "text",
            ),
        ).isEqualTo("编辑消息时不能添加附件")

        assertThat(
            ReaderArticleRules.attachBlockReason(
                hasConversation = true,
                editing = false,
                attachmentsAllowed = false,
                streaming = true,
                busy = true,
                text = "text",
            ),
        ).isEqualTo("当前专家未启用附件")

        assertThat(
            ReaderArticleRules.attachBlockReason(
                hasConversation = true,
                editing = false,
                attachmentsAllowed = true,
                streaming = true,
                busy = true,
                text = "text",
            ),
        ).isEqualTo("正在生成回复，暂时无法添加附件")

        assertThat(
            ReaderArticleRules.attachBlockReason(
                hasConversation = true,
                editing = false,
                attachmentsAllowed = true,
                streaming = false,
                busy = true,
                text = "text",
            ),
        ).isEqualTo("正在处理附件，请稍候")

        assertThat(
            ReaderArticleRules.attachBlockReason(
                hasConversation = true,
                editing = false,
                attachmentsAllowed = true,
                streaming = false,
                busy = false,
                text = "   ",
            ),
        ).isEqualTo("正文为空，无法加入")

        assertThat(
            ReaderArticleRules.attachBlockReason(
                hasConversation = true,
                editing = false,
                attachmentsAllowed = true,
                streaming = false,
                busy = false,
                text = "text",
            ),
        ).isNull()
    }
}
