package com.paperchat.data.reader

/**
 * R-07：供应商 `content` 的归一化。
 *
 * DeepSeek `/v1/tools/fetch` 返回的 `content` 可能是 HTML，也可能已经是提取好的纯文本 /
 * Markdown。是 HTML 就走 [HtmlReader]，否则只做换行归一、连续空行折叠与长度截断，
 * 不把 Markdown 符号当标签吃掉。
 */
object ReaderText {
    private val htmlHint = Regex(
        """<(html|body|head|div|p|br|h[1-6]|meta|title|a\s|span|li|ul|table)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun fromRemoteContent(
        content: String?,
        fallbackTitle: String? = null,
    ): ReaderDocument? {
        val raw = content?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (looksLikeHtml(raw)) {
            HtmlReader.extract(raw, fallbackTitle)?.let { return it }
        }
        return plainText(raw, fallbackTitle)
    }

    fun plainText(raw: String, fallbackTitle: String? = null): ReaderDocument? {
        val normalized = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .joinToString("\n") { it.trim() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        if (normalized.isBlank()) return null

        val truncated = normalized.length > HtmlReader.MAX_TEXT_LENGTH
        val text = if (truncated) normalized.take(HtmlReader.MAX_TEXT_LENGTH) else normalized
        return ReaderDocument(
            title = fallbackTitle?.trim()?.take(HtmlReader.MAX_TITLE_LENGTH)?.ifBlank { null },
            text = text,
            truncated = truncated,
            charCount = text.length,
        )
    }

    fun looksLikeHtml(content: String): Boolean {
        val head = content.take(8 * 1024)
        if ("<" !in head) return false
        return htmlHint.containsMatchIn(head)
    }
}
