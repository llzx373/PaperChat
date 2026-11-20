package com.paperchat.data.reader

import java.security.MessageDigest
import java.util.HexFormat

/**
 * R-15A：来源阅读页的一篇文章，作为「整篇提问」与「存入资料架」的共同输入。
 *
 * [text] 是 R-07 已提取的正文（最多 100,000 字）；附件 / 资料只取前
 * [ReaderArticleRules.MAX_EXTRACTED_CHARS] 字作为模型可见文本。
 */
data class ReaderArticle(
    val url: String,
    val title: String,
    val domain: String,
    val text: String,
    val truncated: Boolean = false,
)

/** R-15A：整篇文章加入草稿的结果；失败原因直接用于阅读页行内提示。 */
sealed interface ReaderArticleAttachResult {
    data object Added : ReaderArticleAttachResult

    data class Unavailable(val message: String) : ReaderArticleAttachResult

    data class Failed(val message: String) : ReaderArticleAttachResult
}

object ReaderArticleRules {
    const val MAX_EXTRACTED_CHARS = 40_000
    const val MAX_DISPLAY_NAME_CHARS = 120
    const val MAX_FILE_NAME_CHARS = 80
    const val FALLBACK_TITLE = "来源文章"

    private val ILLEGAL_FILE_CHARS = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val WHITESPACE = Regex("\\s+")

    fun displayName(title: String): String {
        val normalized = WHITESPACE.replace(title.trim(), " ").trim()
        return normalized.take(MAX_DISPLAY_NAME_CHARS).ifBlank { FALLBACK_TITLE }
    }

    /** 附件 / 资料文件名：清洗非法字符，去掉首尾点与空格，最多 80 字后补 `.md`。 */
    fun fileName(title: String): String {
        val cleaned = WHITESPACE.replace(title.trim(), " ")
            .replace(ILLEGAL_FILE_CHARS, "_")
            .trim(' ', '.')
            .take(MAX_FILE_NAME_CHARS)
            .ifBlank { FALLBACK_TITLE }
        return if (cleaned.endsWith(".md", ignoreCase = true)) cleaned else "$cleaned.md"
    }

    /** 模型可见文本：前 40,000 字，不切断代理对。 */
    fun extractedText(text: String): String {
        if (text.length <= MAX_EXTRACTED_CHARS) return text
        var end = MAX_EXTRACTED_CHARS
        if (end > 0 && text[end - 1].isHighSurrogate()) end--
        return text.substring(0, end)
    }

    fun isTruncated(text: String, sourceTruncated: Boolean): Boolean =
        sourceTruncated || text.length > MAX_EXTRACTED_CHARS

    fun contentHash(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return HexFormat.of().formatHex(digest)
    }

    /**
     * 「问整篇」的统一门控；返回 null 表示可以加入草稿。
     *
     * 顺序与 `ChatViewModel.attachLibraryDocument` / `attachPdfPageImage` 一致，
     * 文案由这里集中，阅读页与 ViewModel 不再各写一套。
     */
    fun attachBlockReason(
        hasConversation: Boolean,
        editing: Boolean,
        attachmentsAllowed: Boolean,
        streaming: Boolean,
        busy: Boolean,
        text: String,
    ): String? = when {
        !hasConversation -> "请先打开一个会话"
        editing -> "编辑消息时不能添加附件"
        !attachmentsAllowed -> "当前专家未启用附件"
        streaming -> "正在生成回复，暂时无法添加附件"
        busy -> "正在处理附件，请稍候"
        text.isBlank() -> "正文为空，无法加入"
        else -> null
    }
}
