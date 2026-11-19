package com.paperchat.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExcerptRulesTest {
    @Test
    fun dedupeKeyIsMessageScopedAndStable() {
        val text = "注意力是稀缺资源"
        val key = ExcerptRules.dedupeKey("message-1", text)

        assertThat(key).hasLength(64)
        assertThat(key).isEqualTo(ExcerptRules.dedupeKey("message-1", text))
        assertThat(key).isNotEqualTo(ExcerptRules.dedupeKey("message-2", text))
        assertThat(key).isNotEqualTo(ExcerptRules.dedupeKey("message-1", "$text。"))
        // 没有来源消息时按空消息 ID 计算，同一段文字仍然得到同一个键。
        assertThat(ExcerptRules.dedupeKey(null, text))
            .isEqualTo(ExcerptRules.dedupeKey("", text))
        assertThat(ExcerptRules.dedupeKey(null, text)).isNotEqualTo(key)
    }

    @Test
    fun dedupeKeyMatchesSha256OfMessageIdAndText() {
        val payload = "message-1\u0000注意力是稀缺资源"
        val expected = java.util.HexFormat.of().formatHex(
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(payload.toByteArray(Charsets.UTF_8)),
        )

        assertThat(ExcerptRules.dedupeKey("message-1", "注意力是稀缺资源"))
            .isEqualTo(expected)
    }

    @Test
    fun normalizeTextTrimsAndKeepsShortText() {
        assertThat(ExcerptRules.normalizeText("  一句话  ")).isEqualTo("一句话")
        assertThat(ExcerptRules.normalizeText("   ")).isEmpty()
        assertThat(ExcerptRules.normalizeText("多行\n文本")).isEqualTo("多行\n文本")

        val exactlyLimit = "字".repeat(ExcerptRules.MAX_TEXT_LENGTH)
        assertThat(ExcerptRules.normalizeText(exactlyLimit)).isEqualTo(exactlyLimit)
    }

    @Test
    fun normalizeTextTruncatesWithEllipsisWithinLimit() {
        val truncated = ExcerptRules.normalizeText("字".repeat(ExcerptRules.MAX_TEXT_LENGTH + 500))

        assertThat(truncated).hasLength(ExcerptRules.MAX_TEXT_LENGTH)
        assertThat(truncated.endsWith("…")).isTrue()
        assertThat(truncated.take(ExcerptRules.MAX_TEXT_LENGTH - 1))
            .isEqualTo("字".repeat(ExcerptRules.MAX_TEXT_LENGTH - 1))
    }

    @Test
    fun normalizeNoteDropsBlankAndCapsLength() {
        assertThat(ExcerptRules.normalizeNote(null)).isNull()
        assertThat(ExcerptRules.normalizeNote("   ")).isNull()
        assertThat(ExcerptRules.normalizeNote("  关于写作  ")).isEqualTo("关于写作")
        assertThat(ExcerptRules.normalizeNote("字".repeat(600)))
            .hasLength(ExcerptRules.MAX_NOTE_LENGTH)
    }

    @Test
    fun sourceTitleFallsBackToUntitledConversation() {
        assertThat(ExcerptRules.normalizeSourceTitle(null))
            .isEqualTo(ExcerptRules.UNTITLED_TITLE)
        assertThat(ExcerptRules.normalizeSourceTitle("  "))
            .isEqualTo(ExcerptRules.UNTITLED_TITLE)
        assertThat(ExcerptRules.normalizeSourceTitle("  论文甲 "))
            .isEqualTo("论文甲")
        assertThat(ExcerptRules.normalizeSourceTitle("题".repeat(260)))
            .hasLength(ExcerptRules.MAX_SOURCE_TITLE_LENGTH)
    }

    @Test
    fun sourceRoleKeepsOnlyKnownRoles() {
        assertThat(ExcerptRules.normalizeSourceRole(MessageRole.ASSISTANT)).isEqualTo(MessageRole.ASSISTANT)
        assertThat(ExcerptRules.normalizeSourceRole(MessageRole.USER)).isEqualTo(MessageRole.USER)
        assertThat(ExcerptRules.normalizeSourceRole("system")).isNull()
        assertThat(ExcerptRules.normalizeSourceRole(null)).isNull()
    }

    @Test
    fun likeQueryEscapesWildcardsAndTrims() {
        assertThat(ExcerptRules.likeQuery("  写作  ")).isEqualTo("写作")
        assertThat(ExcerptRules.likeQuery("50%")).isEqualTo("50\\%")
        assertThat(ExcerptRules.likeQuery("a_b")).isEqualTo("a\\_b")
        assertThat(ExcerptRules.likeQuery("c:\\temp")).isEqualTo("c:\\\\temp")
        assertThat(ExcerptRules.likeQuery("100%_\\\\")).isEqualTo("100\\%\\_\\\\\\\\")
        assertThat(ExcerptRules.likeQuery("   ")).isEmpty()
    }

    @Test
    fun matchRangesFindsEveryOccurrenceIgnoringCase() {
        assertThat(ExcerptRules.matchRanges("Abc abc ABC", "abc"))
            .containsExactly(0..2, 4..6, 8..10)
            .inOrder()
        assertThat(ExcerptRules.matchRanges("写作与写作", "写作"))
            .containsExactly(0..1, 3..4)
            .inOrder()
        assertThat(ExcerptRules.matchRanges("没有命中", "写作")).isEmpty()
        assertThat(ExcerptRules.matchRanges("任意文本", "  ")).isEmpty()
        assertThat(ExcerptRules.matchRanges("", "写作")).isEmpty()
    }

    @Test
    fun draftRejectsBlankText() {
        assertThat(ExcerptRules.draft("   \n ", "m1", "论文", MessageRole.ASSISTANT)).isNull()
    }

    @Test
    fun draftBuildsSnapshotWithFallbacks() {
        val draft = ExcerptRules.draft(
            selectedText = "  注意力是稀缺资源  ",
            messageId = "m1",
            conversationTitle = "  ",
            messageRole = MessageRole.ASSISTANT,
        )

        assertThat(draft).isNotNull()
        assertThat(draft!!.text).isEqualTo("注意力是稀缺资源")
        assertThat(draft.sourceTitle).isEqualTo(ExcerptRules.UNTITLED_TITLE)
        assertThat(draft.sourceRole).isEqualTo(MessageRole.ASSISTANT)
        assertThat(draft.dedupeKey)
            .isEqualTo(ExcerptRules.dedupeKey("m1", "注意力是稀缺资源"))
    }

    @Test
    fun sourceTitleFromReaderWinsOverConversationTitle() {
        // R-07：从来源阅读页摘抄时，来源快照用来源标题，而不是会话标题。
        val draft = ExcerptRules.draft(
            selectedText = "正文里的一个句子",
            messageId = "m1",
            conversationTitle = "会话标题",
            messageRole = MessageRole.ASSISTANT,
            sourceTitle = "来源标题",
        )

        assertThat(draft!!.sourceTitle).isEqualTo("来源标题")

        val fallback = ExcerptRules.draft(
            selectedText = "正文里的一个句子",
            messageId = "m1",
            conversationTitle = "会话标题",
            messageRole = MessageRole.ASSISTANT,
            sourceTitle = "   ",
        )
        assertThat(fallback!!.sourceTitle).isEqualTo("会话标题")
    }
}
