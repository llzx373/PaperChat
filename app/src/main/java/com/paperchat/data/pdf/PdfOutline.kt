package com.paperchat.data.pdf

/**
 * R-15C：PDF 自带大纲的中间结构。
 *
 * [pageIndex] 为 null 表示 PDFBox 无法把该条目的目标解析成页码；条目本身不显示，
 * 但其子条目会提升到该条目的层级继续显示。
 */
data class RawOutlineItem(
    val title: String,
    val pageIndex: Int?,
    val children: List<RawOutlineItem> = emptyList(),
)

/** R-15C：可直接给目录弹层使用的扁平条目。 */
data class PdfOutlineEntry(
    val title: String,
    val pageIndex: Int,
    val depth: Int,
)

object PdfOutlineRules {
    const val MAX_ITEMS = 500
    const val MAX_DEPTH = 4
    const val MAX_TITLE_CHARS = 100
    const val FALLBACK_TITLE = "未命名章节"

    private val WHITESPACE = Regex("\\s+")

    fun normalizeTitle(raw: String): String =
        WHITESPACE.replace(raw.trim(), " ")
            .take(MAX_TITLE_CHARS)
            .ifBlank { FALLBACK_TITLE }

    /**
     * 扁平化目录：跳过无页码条目，其子项保持该条目的层级；深度与数量都有上限。
     */
    fun flatten(roots: List<RawOutlineItem>): List<PdfOutlineEntry> {
        val result = mutableListOf<PdfOutlineEntry>()
        fun visit(items: List<RawOutlineItem>, depth: Int) {
            if (depth >= MAX_DEPTH) return
            for (item in items) {
                if (result.size >= MAX_ITEMS) return
                val page = item.pageIndex
                if (page != null && page >= 0) {
                    result += PdfOutlineEntry(
                        title = normalizeTitle(item.title),
                        pageIndex = page,
                        depth = depth,
                    )
                }
                visit(
                    items = item.children,
                    depth = if (page != null) depth + 1 else depth,
                )
            }
        }
        visit(roots, 0)
        return result
    }
}
