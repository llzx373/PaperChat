package com.paperchat.data.attachments

/**
 * 文档文本密度的纯判定（R-06 从 [AttachmentProcessor] 抽出）。
 *
 * 拆成无 Android 依赖的对象，JVM 单测才能直接覆盖「扫描版 PDF 判定」与「40,000 字截断」——
 * 这两条决定资料架是否接收一份 PDF，写错就会把扫描件当成可检索文本入库。
 */
object DocumentTextDensity {
    /** 单页最少字符数；低于该密度视为没有文本层（扫描版）。 */
    const val PDF_TEXT_CHARS_PER_PAGE = 30

    /** 一次最多读取的 PDF 页数。 */
    const val MAX_PDF_PAGES = 10

    /** 单份文档最多保留的字符数。 */
    const val MAX_TEXT_CHARS = 40_000

    fun readablePages(pageCount: Int): Int =
        if (pageCount <= 0) 0 else minOf(pageCount, MAX_PDF_PAGES)

    /**
     * 文本层判定：可读页数 × 每页最少字符数。页数为 0 或文本为空都算没有文本层。
     */
    fun hasTextLayer(pageCount: Int, text: String): Boolean {
        val pages = readablePages(pageCount)
        if (pages <= 0) return false
        return text.trim().length >= pages * PDF_TEXT_CHARS_PER_PAGE
    }

    /** 统一换行并截断到 [maxChars]；第二个返回值表示是否截断。 */
    fun limitText(text: String, maxChars: Int = MAX_TEXT_CHARS): Pair<String, Boolean> {
        val cleaned = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        return if (cleaned.length <= maxChars) {
            cleaned to false
        } else {
            cleaned.take(maxChars) to true
        }
    }
}
