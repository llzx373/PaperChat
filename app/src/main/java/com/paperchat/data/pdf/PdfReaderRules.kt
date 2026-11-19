package com.paperchat.data.pdf

import com.paperchat.data.attachments.DocumentTextDensity

/**
 * R-13：PDF 阅读页的纯规则层。
 *
 * 来源键、页码边界、跳页校验、文字截断、附件文件名与「问这一页」草稿拼接全部放在这里，
 * 不依赖 Android / Compose / 协程，JVM 单测可以直接覆盖；界面与 ViewModel 只做编排。
 */

/** 阅读页的来源：消息附件或资料架文档，页面参数只带 ID。 */
sealed interface PdfReaderSource {
    val sourceKey: String

    data class Attachment(val id: String) : PdfReaderSource {
        override val sourceKey: String get() = keyOf(PREFIX_ATTACHMENT, id)
    }

    data class Library(val id: String) : PdfReaderSource {
        override val sourceKey: String get() = keyOf(PREFIX_LIBRARY, id)
    }

    companion object {
        const val PREFIX_ATTACHMENT = "attachment"
        const val PREFIX_LIBRARY = "library"

        fun keyOf(prefix: String, id: String): String = "$prefix:$id"
    }
}

/** 解析后的本地 PDF：阅读页只认这三样东西，路径丢失直接进错误态。 */
data class PdfDocumentSource(
    val sourceKey: String,
    val file: java.io.File,
    val displayName: String,
)

/** 「问这一页」的三条分支；按「有会话 → 有文本 → 视觉能力」的顺序判定。 */
enum class PdfAskAction {
    QUOTE_TEXT,
    ATTACH_IMAGE,
    NEED_VISION,
    NO_CONVERSATION,
}

/** 单条消息 / 草稿总量的图片配额判定结果。 */
enum class PdfPageImageLimit {
    OK,
    /** 已达单条消息上限（4 张）。 */
    PER_MESSAGE,
    /** 已达草稿总量上限（10 张）；草稿里只有当前消息的附件，通常先命中 PER_MESSAGE。 */
    TOTAL,
}

/** 「问这一页」把扫描页加入草稿的结果；阅读页据此决定退出还是留在原地提示。 */
enum class PdfPageAttachResult {
    ADDED,
    LIMIT_REACHED,
    UNAVAILABLE,
    FAILED,
}

/** 「问这一页」的取数结果：文字优先，其次当前页 JPEG，两样都不行给出原因。 */
sealed interface PdfAskPayload {
    data class Text(val text: String) : PdfAskPayload

    data class Image(val jpeg: ByteArray) : PdfAskPayload

    data class Failed(val reason: String) : PdfAskPayload
}

/** 一段被限制过长度的文本；[truncated] 表示是否真的截断。 */
data class PdfTextSlice(val text: String, val truncated: Boolean)

/** 跳页输入的解析结果：合法给出 1 基页码，非法给出可直接显示的行内提示。 */
sealed interface PdfJumpResult {
    data class Jump(val pageNumber: Int) : PdfJumpResult

    data class Invalid(val message: String) : PdfJumpResult
}

object PdfReaderRules {
    /** 缩放范围与双击目标：一期只允许 1×–4×，不做自由位移。 */
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 4f
    const val DOUBLE_TAP_ZOOM = 2f

    /** 阅读页宽度：屏幕宽度减 32dp，最大 1,000dp（全幅特例，不套 760dp 阅读列）。 */
    const val PAGE_MAX_WIDTH_DP = 1_000
    const val PAGE_HORIZONTAL_INSET_DP = 16
    const val PAGE_IMAGE_INSET_DP = 16

    /** 页面渲染：最长边上限与位图缓存（当前页 ±1，最多 3 张）。 */
    const val MAX_PAGE_LONG_EDGE_PX = 2_048
    const val MAX_RENDER_CACHE_BYTES = 64 * 1024 * 1024
    const val CACHE_NEIGHBOUR_PAGES = 1
    const val MAX_RENDER_CACHE_PAGES = 3

    /** 本页文字：弹层最多 20,000 字，问这一页最多 4,000 字。 */
    const val SHEET_MAX_CHARS = 20_000
    const val ASK_MAX_CHARS = 4_000

    /** 内存文字缓存：50 页或 1MB，先到先淘汰。 */
    const val TEXT_CACHE_MAX_PAGES = 50
    const val TEXT_CACHE_MAX_CHARS = 1_000_000

    /** 「问这一页」图片：长边 ≤ 1,568px、质量 85、单张 ≤ 3MB。 */
    const val ASK_IMAGE_MAX_LONG_EDGE = 1_568
    const val ASK_IMAGE_QUALITY = 85
    const val ASK_IMAGE_MAX_BYTES = 3L * 1024 * 1024

    /** 页码偏好防抖：翻页 500ms 后写入，退出页面立即写入。 */
    const val PAGE_SAVE_DEBOUNCE_MS = 500L

    /** 翻页淡入时长（inkDissolve）。 */
    const val PAGE_FADE_MILLIS = 120

    /** 大文档保护：超过该页数仍可打开，只是跳页输入必须落在 1..M。 */
    const val LARGE_DOCUMENT_PAGES = 5_000

    /** 把偏好的页码（1 基）收敛到 1..pageCount；无效时回第 1 页。 */
    fun initialPageNumber(storedPageNumber: Int?, pageCount: Int): Int {
        if (pageCount <= 0) return 1
        val stored = storedPageNumber ?: return 1
        return if (stored in 1..pageCount) stored else 1
    }

    /** 1 基页码转 0 基索引并夹在有效区间内。 */
    fun pageIndexOf(pageNumber: Int, pageCount: Int): Int {
        if (pageCount <= 0) return 0
        return (pageNumber - 1).coerceIn(0, pageCount - 1)
    }

    /** 当前索引的上一页 / 下一页；边界处原地不动。 */
    fun previousPageIndex(pageIndex: Int, pageCount: Int): Int =
        (pageIndex - 1).coerceIn(0, (pageCount - 1).coerceAtLeast(0))

    fun nextPageIndex(pageIndex: Int, pageCount: Int): Int =
        (pageIndex + 1).coerceIn(0, (pageCount - 1).coerceAtLeast(0))

    /** 跳页输入：只接受纯数字且落在 1..pageCount；失败提示带当前总页数。 */
    fun parseJump(input: String, pageCount: Int): PdfJumpResult {
        val number = input.trim().toIntOrNull()
        val lastPage = jumpablePageCount(pageCount)
        return if (number != null && lastPage > 0 && number in 1..lastPage) {
            PdfJumpResult.Jump(number)
        } else {
            PdfJumpResult.Invalid("请输入 1–${lastPage.coerceAtLeast(1)}")
        }
    }

    /**
     * 跳页允许的最大页码：正常就是总页数；超过 [LARGE_DOCUMENT_PAGES] 的超大文档
     * 仍可翻页浏览，但跳页输入限制在该范围内（FR-R13-04）。
     */
    fun jumpablePageCount(pageCount: Int): Int = when {
        pageCount <= 0 -> 0
        pageCount > LARGE_DOCUMENT_PAGES -> LARGE_DOCUMENT_PAGES
        else -> pageCount
    }

    /** 问这一页的图片附件文件名：「文件名 · 第 N 页」。 */
    fun pageFileName(fileName: String, pageNumber: Int): String {
        val name = fileName.trim().ifBlank { "PDF" }
        return "$name · 第 $pageNumber 页"
    }

    /**
     * 附件 / 资料是否显示阅读入口：只认 PDF 且本地文件存在可读。
     *
     * 旧版本扫描件在导入时被删掉了原始 PDF，`localPath` 指向的页面图不是 PDF，
     * 这里自然不显示入口，也不报错。
     */
    fun canReadPdf(mimeType: String?, localPath: String?): Boolean {
        if (mimeType != "application/pdf") return false
        val path = localPath?.trim().orEmpty()
        if (path.isEmpty()) return false
        val file = java.io.File(path)
        return file.isFile && file.canRead()
    }

    /** 与 `DocumentTextDensity` 共用换行归一与截断规则。 */
    fun limitText(text: String, maxChars: Int): PdfTextSlice {
        val (limited, truncated) = DocumentTextDensity.limitText(text, maxChars)
        return PdfTextSlice(limited, truncated)
    }

    /**
     * 本页引用块：首行写明来源与页码，正文逐行加 `> `，保留段落。
     *
     * 文字为空时返回空串，调用方据此判定「没有文本层」，不会写一个空引用块进输入框。
     */
    fun buildPageQuote(
        fileName: String,
        pageNumber: Int,
        text: String,
        maxChars: Int = ASK_MAX_CHARS,
    ): PdfTextSlice {
        val slice = limitText(text, maxChars)
        if (slice.text.isBlank()) return PdfTextSlice("", false)
        val name = fileName.trim().ifBlank { "PDF" }
        val header = "> 《$name》第 $pageNumber 页："
        val body = slice.text.lines().joinToString("\n") { line -> "> $line" }
        return PdfTextSlice("$header\n$body", slice.truncated)
    }

    /** 「问这一页」写入输入框的完整草稿：引用块 + 空行 + 固定指令。 */
    fun buildPageAskPrompt(
        fileName: String,
        pageNumber: Int,
        text: String,
        maxChars: Int = ASK_MAX_CHARS,
    ): PdfTextSlice {
        val quote = buildPageQuote(fileName, pageNumber, text, maxChars)
        if (quote.text.isEmpty()) return quote
        return PdfTextSlice("${quote.text}\n\n请基于以上内容回答：", quote.truncated)
    }

    /** 点「问这一页」时该走哪条路。 */
    fun decideAsk(
        hasConversation: Boolean,
        hasTextLayer: Boolean,
        supportsVision: Boolean,
    ): PdfAskAction = when {
        !hasConversation -> PdfAskAction.NO_CONVERSATION
        hasTextLayer -> PdfAskAction.QUOTE_TEXT
        supportsVision -> PdfAskAction.ATTACH_IMAGE
        else -> PdfAskAction.NEED_VISION
    }

    /** 现有图片配额：单条最多 4 张、草稿总量 10 张（与附件管道保持一致）。 */
    fun imageLimit(
        imageCount: Int,
        maxPerMessage: Int,
        maxTotal: Int,
    ): PdfPageImageLimit = when {
        imageCount >= maxTotal -> PdfPageImageLimit.TOTAL
        imageCount >= maxPerMessage -> PdfPageImageLimit.PER_MESSAGE
        else -> PdfPageImageLimit.OK
    }
}
