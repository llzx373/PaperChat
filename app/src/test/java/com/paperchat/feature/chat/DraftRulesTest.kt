package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * R-04：草稿的纯规则单测——文本截断（含代理对）、空草稿判定与恢复竞争判定。
 */
class DraftRulesTest {

    @Test
    fun shortTextIsPersistedUnchanged() {
        val text = "写了一半的问题"
        assertThat(DraftRules.persistedText(text)).isEqualTo(text)
        assertThat(DraftRules.isOversize(text)).isFalse()
    }

    @Test
    fun textAtLimitIsPersistedUnchanged() {
        val text = "a".repeat(DraftRules.MAX_TEXT_CHARS)
        assertThat(DraftRules.persistedText(text)).isEqualTo(text)
        assertThat(DraftRules.isOversize(text)).isFalse()
    }

    @Test
    fun textOverLimitKeepsExactlyLimitChars() {
        val text = "a".repeat(DraftRules.MAX_TEXT_CHARS + 1)
        assertThat(DraftRules.isOversize(text)).isTrue()
        assertThat(DraftRules.persistedText(text).length).isEqualTo(DraftRules.MAX_TEXT_CHARS)
    }

    @Test
    fun textOverLimitKeepsPrefixOnly() {
        val prefix = "b".repeat(DraftRules.MAX_TEXT_CHARS)
        val text = prefix + "尾巴"
        assertThat(DraftRules.persistedText(text)).isEqualTo(prefix)
    }

    @Test
    fun persistedTextDoesNotSplitSurrogatePairAtBoundary() {
        // 上限处正好是高代理项 + 低代理项：整个代理对都不落库。
        val prefix = "a".repeat(DraftRules.MAX_TEXT_CHARS - 1)
        val text = prefix + "\uD83D\uDE00" + "b"
        val persisted = DraftRules.persistedText(text)
        assertThat(persisted).isEqualTo(prefix)
        assertThat(persisted.length).isEqualTo(DraftRules.MAX_TEXT_CHARS - 1)
        assertThat(persisted.last().isHighSurrogate()).isFalse()
    }

    @Test
    fun persistedTextKeepsWholeEmojiInsideLimit() {
        // 代理对完整落在上限内时不能被截断。
        val prefix = "a".repeat(DraftRules.MAX_TEXT_CHARS - 2)
        val text = prefix + "\uD83D\uDE00" + "tail"
        val persisted = DraftRules.persistedText(text)
        assertThat(persisted).isEqualTo(prefix + "\uD83D\uDE00")
        assertThat(persisted.length).isEqualTo(DraftRules.MAX_TEXT_CHARS)
        assertThat(persisted.codePointCount(0, persisted.length))
            .isEqualTo(DraftRules.MAX_TEXT_CHARS - 1)
    }

    @Test
    fun persistedTextDropsLoneHighSurrogateAtBoundary() {
        val prefix = "a".repeat(DraftRules.MAX_TEXT_CHARS - 1)
        val text = prefix + "\uD83D" + "b"
        val persisted = DraftRules.persistedText(text)
        assertThat(persisted).isEqualTo(prefix)
        assertThat(persisted.last().isHighSurrogate()).isFalse()
    }

    @Test
    fun emptyDraftRequiresBlankTextAndNoAttachments() {
        assertThat(DraftRules.isEmptyDraft("", 0)).isTrue()
        assertThat(DraftRules.isEmptyDraft("   \n\t", 0)).isTrue()
        assertThat(DraftRules.isEmptyDraft("字", 0)).isFalse()
        assertThat(DraftRules.isEmptyDraft("", 1)).isFalse()
    }

    @Test
    fun missingAttachmentNoticeCountsMissingFiles() {
        assertThat(DraftRules.missingAttachmentNotice(0)).isNull()
        assertThat(DraftRules.missingAttachmentNotice(-1)).isNull()
        assertThat(DraftRules.missingAttachmentNotice(1)).isEqualTo("1 个草稿附件已丢失")
        assertThat(DraftRules.missingAttachmentNotice(3)).isEqualTo("3 个草稿附件已丢失")
    }

    @Test
    fun restoredDraftAppliesOnlyWhenConversationAndInputAreUntouched() {
        assertThat(
            DraftRules.shouldApplyRestoredDraft(
                currentConversationId = "c1",
                targetConversationId = "c1",
                currentInput = "",
                currentAttachmentCount = 0,
            ),
        ).isTrue()
    }

    @Test
    fun restoredDraftIsDroppedWhenUserSwitchedAway() {
        assertThat(
            DraftRules.shouldApplyRestoredDraft(
                currentConversationId = "c2",
                targetConversationId = "c1",
                currentInput = "",
                currentAttachmentCount = 0,
            ),
        ).isFalse()
        assertThat(
            DraftRules.shouldApplyRestoredDraft(
                currentConversationId = null,
                targetConversationId = "c1",
                currentInput = "",
                currentAttachmentCount = 0,
            ),
        ).isFalse()
    }

    @Test
    fun userInputWinsOverRestoredDraft() {
        assertThat(
            DraftRules.shouldApplyRestoredDraft(
                currentConversationId = "c1",
                targetConversationId = "c1",
                currentInput = "用户先开始输入了",
                currentAttachmentCount = 0,
            ),
        ).isFalse()
        assertThat(
            DraftRules.shouldApplyRestoredDraft(
                currentConversationId = "c1",
                targetConversationId = "c1",
                currentInput = "",
                currentAttachmentCount = 1,
            ),
        ).isFalse()
    }

    @Test
    fun oversizeNoticeHasNoExclamationMarkAndStatesFact() {
        assertThat(DraftRules.OVERSIZE_NOTICE).isEqualTo("草稿过长，超出部分不会保存")
        assertThat(DraftRules.OVERSIZE_NOTICE).doesNotContain("！")
    }
}
