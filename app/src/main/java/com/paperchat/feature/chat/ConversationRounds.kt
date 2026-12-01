package com.paperchat.feature.chat

import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole

/**
 * R-16 回合导航的纯逻辑层。
 *
 * 消息在库里是扁平列表，没有「轮」这个实体；这里按「一条用户消息 + 其后到下一个用户消息
 * 之前的全部内容」现算回合，不写数据库、不改备份、不建索引。
 *
 * 与 R-03 查找一致：只覆盖当前活动分支**已加载**的窗口，更早的消息由调用方提示「加载更早」。
 * 所有函数都是纯函数，可直接在 JVM 单测里跑。
 */

/** 刻度带至少要有这么多轮才出现；少于这个数量，滚动本身比导航更省事。 */
internal const val RAIL_MIN_ROUNDS = 6

/** 面板行标题最多显示的字符数；与目录项保持同一口径。 */
internal const val ROUND_LABEL_MAX_LENGTH = 40

/** 跳转距离超过这个值就用瞬移 + 高亮，不再逐条动画（跨越几十条会组合所有中间项）。 */
internal const val ROUND_SMOOTH_SCROLL_MAX = 8

/**
 * 一轮对话。
 *
 * @param userMessageId 这一轮用户消息的 id，同时是跳转与选中态的唯一依据（不用下标，避免加载更早后错位）。
 * @param index 0 基序号，显示时 +1。
 * @param label 面板里的一行标题：首行纯文本，已去 Markdown 标记并截断。
 * @param isStreaming 这一轮的助手回答仍在生成；刻度上用较淡的描边表示「未落定」。
 */
internal data class ChatRound(
    val userMessageId: String,
    val index: Int,
    val label: String,
    val isStreaming: Boolean,
)

/** 附件的占位标签，与 `ConversationRepository.previewOfAttachments` 保持同一口径。 */
private const val ATTACHMENT_LABEL = "附件"

/**
 * 把消息列表切成回合。
 *
 * - 每条 [MessageRole.USER] 消息开启新一轮；用户消息之前的助手消息（理论上只有续写场景）
 *   不单独成轮，直接忽略，免得出现没有问题的空回合。
 * - 空白内容也算一轮：用户可能只发了附件，此时标题用「附件」。
 * - [streamingMessageId] 是正在生成的助手消息，落在哪一轮就给哪一轮打上 [ChatRound.isStreaming]。
 */
internal fun chatRounds(
    messages: List<MessageEntity>,
    streamingMessageId: String?,
): List<ChatRound> {
    val rounds = ArrayList<ChatRound>()
    var current: ChatRound? = null

    messages.forEach { message ->
        if (message.role == MessageRole.USER) {
            current?.let { rounds.add(it) }
            current = ChatRound(
                userMessageId = message.id,
                index = rounds.size,
                label = roundLabel(message.content),
                isStreaming = false,
            )
        } else if (message.id == streamingMessageId) {
            // 用户消息之前的助手消息不算任何一轮，本来就没有 current 可标记。
            val open = current ?: return@forEach
            current = open.copy(isStreaming = true)
        }
    }
    current?.let { rounds.add(it) }
    return rounds
}

/**
 * 面板行的标题：只取首行，去掉代码围栏、Markdown 前缀与强调标记，折叠空白后截断。
 *
 * 与 `ConversationRepository.previewOf` 同一套清洗规则，但这里只要第一行且更短：
 * 面板是一行省略的横条，多行内容没有意义。
 */
internal fun roundLabel(content: String): String {
    val firstLine = content.lineSequence()
        .asSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() }
        .orEmpty()
    if (firstLine.isEmpty()) return ATTACHMENT_LABEL
    if (firstLine.startsWith("```")) return "代码"

    val cleaned = firstLine
        .replace(CodeFenceInline, "代码")
        .replace(ImagePattern, "图片")
        .replace(LinkPattern, "$1")
        .replace(MarkdownPrefixPattern, "")
        .replace(MarkdownMarkPattern, "")
        .trim()
    val label = cleaned.ifBlank { firstLine }
    return truncateLabel(label, ROUND_LABEL_MAX_LENGTH)
}

/** 截断时不切断代理对，免得留下半个 emoji；超出加省略号。 */
internal fun truncateLabel(text: String, maxLength: Int): String {
    if (text.length <= maxLength) return text
    val cut = text.substring(0, maxLength - 1)
    return (if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut) + "…"
}

/**
 * 把「消息在列表里的位置」映射成回合下标。
 *
 * [messageOffset] 是消息相对正文起点的下标（调用方已扣掉列表头部的空状态 / 提示行）。
 * 落在两条用户消息之间时算它们之间那一轮；落在最后一条用户消息之后算最后一轮；
 * 落在第一条用户消息之前（理论上不存在）返回 `null`。
 */
internal fun roundIndexAtMessage(rounds: List<ChatRound>, messageIds: List<String>, messageOffset: Int): Int? {
    if (rounds.isEmpty() || messageIds.isEmpty()) return null
    if (messageOffset < 0) return null
    val clamped = messageOffset.coerceAtMost(messageIds.lastIndex)
    val positionById = HashMap<String, Int>(rounds.size)
    rounds.forEachIndexed { index, round -> positionById[round.userMessageId] = index }
    for (position in clamped downTo 0) {
        positionById[messageIds[position]]?.let { return it }
    }
    return null
}

/**
 * 当前回合下标：优先用视口第一条消息；视口停在输入区（最后一条消息之后）时算最后一轮。
 *
 * @param firstVisibleOffset 视口第一条消息相对正文起点的下标；不在正文范围时传 [Int.MAX_VALUE]。
 */
internal fun currentRoundIndex(
    rounds: List<ChatRound>,
    messageIds: List<String>,
    firstVisibleOffset: Int,
): Int {
    if (rounds.isEmpty()) return -1
    if (firstVisibleOffset == Int.MAX_VALUE) return rounds.lastIndex
    // 视口停在列表头部（「加载更早」或空状态那一行）时偏移会小于 0：
    // 这时读者看的就是开头，算第一轮；不能回退到最后一轮，否则滚到顶部刻度会跳到末尾。
    if (firstVisibleOffset < 0) return 0
    return roundIndexAtMessage(rounds, messageIds, firstVisibleOffset) ?: rounds.lastIndex
}

/** 远距离跳转用瞬移，近距离保留动画；结果只影响手感，不影响正确性。 */
internal fun shouldSmoothScroll(from: Int, to: Int): Boolean {
    if (from < 0 || to < 0) return false
    return kotlin.math.abs(to - from) <= ROUND_SMOOTH_SCROLL_MAX
}

/**
 * 刻度带的布局结果。
 *
 * @param stride 绘制步长：轮数太多、按最小间距也放不下时，每 [stride] 轮合并成一根刻度。
 * @param gapPx 相邻两根刻度之间的间距（像素）。
 * @param drawnCount 实际画出的刻度根数。
 */
internal data class TickLayout(
    val stride: Int,
    val gapPx: Float,
    val drawnCount: Int,
)

/**
 * 计算刻度带怎么摆。
 *
 * 先按每轮一根刻度试算间距：能落在 [gapMinPx, gapMaxPx] 内就用它。放不下时先压到
 * [gapMinPx]，仍然放不下就增大 [TickLayout.stride]（合并刻度），直到整列刻度装得下。
 * 因此无论多少轮，刻度都不会溢出可用高度——这是界面里唯一不能靠人眼保证的部分，
 * 所以单独抽成纯函数在 JVM 上验证。
 */
internal fun tickLayout(
    roundCount: Int,
    availableHeightPx: Float,
    tickHeightPx: Float,
    gapMinPx: Float,
    gapMaxPx: Float,
): TickLayout {
    if (roundCount <= 0) return TickLayout(stride = 1, gapPx = gapMaxPx, drawnCount = 0)
    if (roundCount == 1) return TickLayout(stride = 1, gapPx = gapMaxPx, drawnCount = 1)

    var stride = 1
    while (true) {
        val drawn = (roundCount + stride - 1) / stride
        if (drawn <= 1) return TickLayout(stride, gapMaxPx, drawn)
        // 保守按最高的那根算：当前轮比普通刻度高，混排时也不能挤出边界。
        val fit = (availableHeightPx - drawn * tickHeightPx) / (drawn - 1)
        if (fit >= gapMinPx) {
            return TickLayout(stride, fit.coerceIn(gapMinPx, gapMaxPx), drawn)
        }
        stride += 1
    }
}

private val CodeFenceInline = Regex("```[\\s\\S]*?```")
private val ImagePattern = Regex("!\\[[^]]*]\\([^)]*\\)")
private val LinkPattern = Regex("\\[([^]]+)]\\([^)]*\\)")

/**
 * 行首的 Markdown 块标记：标题、引用、无序列表、有序列表，可以连续出现多层。
 *
 * 有序列表要求「数字 + 句点 / 右括号 + 空白」，否则「2026 年的计划」「3 个方法」
 * 这类以数字开头的问题会被当成列表序号，把开头的数字一起吃掉。
 */
private val MarkdownPrefixPattern =
    Regex("^(?:(?:#{1,6}\\s+)|(?:>+\\s*)|(?:[-*+]\\s+)|(?:\\d{1,3}[.)]\\s+))+")
private val MarkdownMarkPattern = Regex("[*_`~]")
