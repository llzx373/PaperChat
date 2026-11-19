package com.paperchat.feature.chat

import com.paperchat.data.DRAFT_MAX_TEXT_CHARS

/**
 * 草稿持久化的纯规则（R-04）。
 *
 * 这里只放可以 JVM 单测的判定与截断逻辑：上限、空草稿判定、恢复竞争判定与提示文案。
 * 真正的读写、防抖与串行化在 [DraftSaver] 与 `ChatViewModel` 里。
 */
internal object DraftRules {
    /** 文本落库上限（字符数）。内存中的输入不截断。 */
    const val MAX_TEXT_CHARS = DRAFT_MAX_TEXT_CHARS

    /** 输入防抖时长；切换会话、发送、ON_STOP、离开页面时不等防抖。 */
    const val SAVE_DEBOUNCE_MS = 500L

    /** 草稿提示（超长 / 附件丢失）的自动消失时长。 */
    const val NOTICE_DURATION_MS = 3_000L

    const val OVERSIZE_NOTICE = "草稿过长，超出部分不会保存"

    fun isOversize(text: String): Boolean = text.length > MAX_TEXT_CHARS

    /**
     * 落库文本：超过 [MAX_TEXT_CHARS] 时只保留前 [MAX_TEXT_CHARS] 个字符。
     *
     * 不切断代理对：如果上限正好落在高代理项与低代理项之间（或高代理项就是最后一个
     * 保留字符），就把这个代理项排除掉，避免恢复出半个 emoji 或半个生僻字。
     */
    fun persistedText(text: String): String {
        if (text.length <= MAX_TEXT_CHARS) return text
        var end = MAX_TEXT_CHARS
        if (text[end - 1].isHighSurrogate()) end -= 1
        return text.substring(0, end)
    }

    /** 空草稿：文本是空白且没有草稿附件时不需要保留 `drafts` 行。 */
    fun isEmptyDraft(text: String, attachmentCount: Int): Boolean =
        text.isBlank() && attachmentCount == 0

    fun missingAttachmentNotice(count: Int): String? = when {
        count <= 0 -> null
        else -> "$count 个草稿附件已丢失"
    }

    /**
     * 恢复竞争判定：只有仍然停留在目标会话、用户没有开始输入、也没有新加附件时，
     * 才允许把库里读到的草稿写进 UI；否则以用户输入优先，旧草稿留在库里下次再恢复。
     */
    fun shouldApplyRestoredDraft(
        currentConversationId: String?,
        targetConversationId: String,
        currentInput: String,
        currentAttachmentCount: Int,
    ): Boolean = currentConversationId == targetConversationId &&
        currentInput.isEmpty() &&
        currentAttachmentCount == 0
}
