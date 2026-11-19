package com.paperchat.data

import java.security.MessageDigest
import java.util.HexFormat

/**
 * 摘抄的纯逻辑：长度截断、去重键、来源快照回退、LIKE 转义与搜索命中区间。
 *
 * 这里不碰 Android 与 Room，仓库层、页面和 R-01 的「摘抄」动作共用同一套规则。
 */
object ExcerptRules {
    /** 原文上限；截断时把 `…` 计入长度，保证写入的值本身不超过上限。 */
    const val MAX_TEXT_LENGTH = 2_000
    const val MAX_NOTE_LENGTH = 500
    const val MAX_SOURCE_TITLE_LENGTH = 200
    const val MAX_EXCERPTS = 10_000
    const val UNTITLED_TITLE = "未命名会话"

    private const val TRUNCATION_MARK = "…"
    private const val DEDUPE_SEPARATOR = "\u0000"

    fun normalizeText(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length <= MAX_TEXT_LENGTH) return trimmed
        return trimmed.take(MAX_TEXT_LENGTH - 1) + TRUNCATION_MARK
    }

    fun normalizeNote(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return trimmed.take(MAX_NOTE_LENGTH)
    }

    /** 会话标题快照；标题为空或会话已不存在时回退为「未命名会话」。 */
    fun normalizeSourceTitle(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return UNTITLED_TITLE
        return trimmed.take(MAX_SOURCE_TITLE_LENGTH)
    }

    fun normalizeSourceRole(raw: String?): String? = when (raw?.trim()) {
        MessageRole.USER -> MessageRole.USER
        MessageRole.ASSISTANT -> MessageRole.ASSISTANT
        else -> null
    }

    /** `sha256(messageId + "\u0000" + text)`；没有来源消息时按空消息 ID 计算。 */
    fun dedupeKey(messageId: String?, text: String): String {
        val payload = messageId.orEmpty() + DEDUPE_SEPARATOR + text
        return HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8)),
        )
    }

    /** 把用户输入转成 `LIKE ... ESCAPE '\'` 的匹配串，`\`、`%`、`_` 都按字面量处理。 */
    fun likeQuery(query: String): String = query.trim()
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

    /** 搜索命中区间，忽略大小写；用于给原文、批注与标题加淡墨底。 */
    fun matchRanges(text: String, query: String): List<IntRange> {
        val needle = query.trim()
        if (needle.isEmpty() || text.isEmpty()) return emptyList()
        val ranges = mutableListOf<IntRange>()
        var index = text.indexOf(needle, ignoreCase = true)
        while (index >= 0) {
            ranges += index until index + needle.length
            index = text.indexOf(needle, index + needle.length, ignoreCase = true)
        }
        return ranges
    }

    data class ExcerptDraft(
        val text: String,
        val dedupeKey: String,
        val sourceTitle: String,
        val sourceRole: String?,
    )

    /**
     * 创建摘抄前的归一化结果；文本 trim 后为空返回 null（不创建）。
     *
     * [conversationTitle] / [messageRole] 是写入时的快照：会话或消息已经查不到时分别回退为
     * 「未命名会话」与 `null`，不阻止写入。
     *
     * R-07：来源阅读页传入 [sourceTitle] 时用它作为来源快照（例如来源标题），
     * 为空才回退会话标题，保证摘抄本里看到的是「从哪篇文章摘的」。
     */
    fun draft(
        selectedText: String,
        messageId: String?,
        conversationTitle: String?,
        messageRole: String?,
        sourceTitle: String? = null,
    ): ExcerptDraft? {
        val text = normalizeText(selectedText)
        if (text.isEmpty()) return null
        val title = sourceTitle?.trim().orEmpty().ifEmpty { conversationTitle }
        return ExcerptDraft(
            text = text,
            dedupeKey = dedupeKey(messageId, text),
            sourceTitle = normalizeSourceTitle(title),
            sourceRole = normalizeSourceRole(messageRole),
        )
    }
}
