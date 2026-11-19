package com.paperchat.feature.chat

import com.paperchat.data.MessageEntity
import com.paperchat.ui.markdown.MdBlock
import com.paperchat.ui.markdown.MdInline

/**
 * R-03 会话内查找与长回答大纲的纯逻辑层。
 *
 * 这里只做「归一化 / 匹配 / 排序 / 标题展平」这类可以在 JVM 单测里直接跑的计算，
 * 不触碰 Compose 状态、协程调度与滚动；界面层（`ChatScreen`、`MessageItem`）只负责
 * 把结果搬到屏幕上。
 */

/** 查询长度上限（FR-R03-02）：超出截断，不提示。 */
internal const val FIND_QUERY_MAX_LENGTH = 128

/** 输入防抖（FR-R03-02）。 */
internal const val FIND_DEBOUNCE_MILLIS = 200L

/** 查找入口只在当前会话消息数 ≥ 8 时出现（FR-R03-01）。 */
internal const val FIND_ENTRY_MIN_MESSAGES = 8

/** 长回答目录的内容长度门槛（FR-R03-05）。 */
internal const val OUTLINE_MIN_CONTENT_LENGTH = 800

/** 长回答目录的顶层标题数量门槛（FR-R03-05）。 */
internal const val OUTLINE_MIN_HEADINGS = 3

/** 目录最多显示的标题数，其余折叠成一行说明（FR-R03-05）。 */
internal const val OUTLINE_MAX_ITEMS = 20

/** 目录项标题最多显示的字符数（FR-R03-05）。 */
internal const val OUTLINE_TITLE_MAX_LENGTH = 40

/**
 * 折叠连续空白：任何 Unicode 空白（含全角空格）都算，首尾空白直接去掉。
 *
 * 逐字符走一遍而不是 `Regex("\\s+")`：Java 的 `\s` 不含全角空格，中文输入里那很常见。
 */
internal fun collapseWhitespace(text: String): String {
    val builder = StringBuilder(text.length)
    var pendingSpace = false
    text.forEach { char ->
        if (char.isWhitespace()) {
            if (builder.isNotEmpty()) pendingSpace = true
        } else {
            if (pendingSpace) {
                builder.append(' ')
                pendingSpace = false
            }
            builder.append(char)
        }
    }
    return builder.toString()
}

/**
 * 查询归一化：trim + 折叠连续空白 + 大小写不敏感。
 *
 * 返回空串表示「不进入结果态」。大小写用无 locale 的 [String.lowercase]，避免土耳其语 i 之类的坑。
 */
internal fun normalizeFindQuery(raw: String): String = collapseWhitespace(raw).lowercase()

/** 输入上限：超出部分截断；不要切断代理对，免得留下半个 emoji。 */
internal fun clampFindQuery(raw: String): String {
    if (raw.length <= FIND_QUERY_MAX_LENGTH) return raw
    val cut = raw.substring(0, FIND_QUERY_MAX_LENGTH)
    return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
}

/** 一条可被查找的消息：只带 id 与 `content` 源文本。 */
internal data class FindTarget(
    val messageId: String,
    val content: String,
)

/** 一条命中：粒度是消息，[occurrences] 只用于说明「这条里出现了几次」。 */
internal data class FindHit(
    val messageId: String,
    val occurrences: Int,
)

/**
 * 从当前活动分支已加载的消息里挑出可查找的对象（FR-R03-03）。
 *
 * - 流式中的助手消息排除（[streamingMessageId]）。
 * - 空白内容没有匹配意义，直接跳过。
 * - 只取 `content`，`reasoning` / `error` / 引用来源 / 附件提取文本 / 澄清答案 / 摘要胶囊都不在这里。
 */
internal fun findTargets(
    messages: List<MessageEntity>,
    streamingMessageId: String?,
): List<FindTarget> = messages.mapNotNull { message ->
    if (message.id == streamingMessageId) return@mapNotNull null
    if (message.content.isBlank()) return@mapNotNull null
    FindTarget(messageId = message.id, content = message.content)
}

/**
 * 在当前已加载的消息里查找 [query]。
 *
 * 结果按 [targets] 的顺序（也就是消息在列表中的先后）排列，不按相关度；
 * 同一消息内多次命中只算一条，次数记在 [FindHit.occurrences]。
 */
internal fun findMessageHits(
    targets: List<FindTarget>,
    query: String,
): List<FindHit> {
    val needle = normalizeFindQuery(query)
    if (needle.isEmpty()) return emptyList()
    return targets.mapNotNull { target ->
        val occurrences = countOccurrences(normalizeFindQuery(target.content), needle)
        if (occurrences == 0) null else FindHit(target.messageId, occurrences)
    }
}

private fun countOccurrences(haystack: String, needle: String): Int {
    if (needle.isEmpty()) return 0
    var index = haystack.indexOf(needle)
    var count = 0
    while (index >= 0) {
        count += 1
        index = haystack.indexOf(needle, startIndex = index + needle.length)
    }
    return count
}

/** 「下一个」：末尾循环回第一条（FR-R03-04）。 */
internal fun nextFindIndex(current: Int, count: Int): Int =
    if (count <= 0) 0 else (current + 1).mod(count)

/** 「上一个」：第一条循环到最后一条。 */
internal fun previousFindIndex(current: Int, count: Int): Int =
    if (count <= 0) 0 else (current - 1).mod(count)

/** 目录的一行：标题层级、展示用标题（最多 40 字）、完整标题、对应的顶层块下标（锚点）。 */
internal data class OutlineEntry(
    val level: Int,
    val title: String,
    val blockIndex: Int,
    /** 未截断的标题纯文本：目录项单行省略时，TalkBack 仍能朗读完整标题。 */
    val fullTitle: String,
)

/**
 * 一条消息的目录快照。
 *
 * [entries] 已按 [OUTLINE_MAX_ITEMS] 截断，[totalCount] 是截断前的标题总数；
 * 两者之差就是「其余 N 个标题未显示」里的 N。
 */
internal data class MessageOutline(
    val entries: List<OutlineEntry>,
    val totalCount: Int,
) {
    val hiddenCount: Int get() = (totalCount - entries.size).coerceAtLeast(0)
}

/** 按标题层级给出缩进（dp）：H1 0、H2 12、H3 24（FR-R03-05）。 */
internal fun outlineIndentDp(level: Int): Int = when (level) {
    1 -> 0
    2 -> 12
    else -> 24
}

/**
 * 取顶层 H1–H3 标题，按出现顺序。
 *
 * 只看 [blocks] 这一层：引用块、列表项里的标题嵌套在子块里，天然不会进入目录。
 * 空标题（展平后只剩空白）没有跳转意义，跳过。
 */
internal fun outlineEntries(blocks: List<MdBlock>): List<OutlineEntry> = buildList {
    blocks.forEachIndexed { index, block ->
        if (block !is MdBlock.Heading) return@forEachIndexed
        if (block.level !in 1..3) return@forEachIndexed
        val fullTitle = collapseWhitespace(flattenInlineText(block.inlines))
        if (fullTitle.isEmpty()) return@forEachIndexed
        add(
            OutlineEntry(
                level = block.level,
                title = truncateOutlineTitle(fullTitle),
                blockIndex = index,
                fullTitle = fullTitle,
            ),
        )
    }
}

/**
 * 目录的准入判定（FR-R03-05）：内容长度 ≥ 800 字、顶层 H1–H3 ≥ 3 个。
 *
 * 不满足时返回 null，调用方不渲染「目录 · N」按钮。
 */
internal fun messageOutline(contentLength: Int, blocks: List<MdBlock>): MessageOutline? {
    if (contentLength < OUTLINE_MIN_CONTENT_LENGTH) return null
    val entries = outlineEntries(blocks)
    if (entries.size < OUTLINE_MIN_HEADINGS) return null
    return MessageOutline(
        entries = entries.take(OUTLINE_MAX_ITEMS),
        totalCount = entries.size,
    )
}

/** 标题纯文本：展平 + 折叠空白 + 截断到 40 字（FR-R03-05 / FR-R03-06）。 */
internal fun outlineHeadingTitle(inlines: List<MdInline>): String =
    truncateOutlineTitle(collapseWhitespace(flattenInlineText(inlines)))

/** 超过 40 字时截到 39 字并补一个省略号，最终可见长度仍是 40。 */
internal fun truncateOutlineTitle(title: String): String =
    if (title.length <= OUTLINE_TITLE_MAX_LENGTH) {
        title
    } else {
        title.take(OUTLINE_TITLE_MAX_LENGTH - 1) + "…"
    }

/**
 * 把 [MdInline] 递归展平成纯文本（FR-R03-06）：
 * `Text` / `Code` 取原文，`Link` 取子节点，`Citation` 输出 `[n]`，`Math` 输出 LaTeX 源码，
 * `Break` 变空格，`Styled` 递归，`ImageRef` 退化为 alt。
 */
internal fun flattenInlineText(inlines: List<MdInline>): String {
    val builder = StringBuilder()
    appendFlatInlines(builder, inlines)
    return builder.toString()
}

private fun appendFlatInlines(builder: StringBuilder, inlines: List<MdInline>) {
    inlines.forEach { inline ->
        when (inline) {
            is MdInline.Text -> builder.append(inline.text)
            is MdInline.Code -> builder.append(inline.text)
            is MdInline.Math -> builder.append(inline.latex)
            is MdInline.Link -> appendFlatInlines(builder, inline.children)
            is MdInline.Citation -> builder.append('[').append(inline.index).append(']')
            is MdInline.Break -> builder.append(' ')
            is MdInline.ImageRef -> builder.append(inline.alt)
            is MdInline.Styled -> appendFlatInlines(builder, inline.children)
            // MdInline 是 sealed，但 Markdown.kt 里还有一个 private 的 HtmlTagInline；
            // 它只在解析内部短暂存在，不会出现在公开块列表里。
            else -> Unit
        }
    }
}
