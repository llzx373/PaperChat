package com.paperchat.feature.chat

/**
 * R-01「划词动作层」的纯文本逻辑：引用块、指令拼接、输入框追加、菜单门控与截断提示。
 *
 * 这一层不依赖 Compose / Android / 协程，全部是纯函数，便于 JVM 单测；
 * 界面只负责取选区文本、调用这里生成草稿，再把结果写回 `ChatUiState.input`。
 */

/** 引用块字数上限；与消息级「引用」按钮（`ChatViewModel.quoteMessage`）共用同一数值。 */
const val SELECTION_QUOTE_MAX_CHARS = 600

/** 引用块行数上限。 */
const val SELECTION_QUOTE_MAX_LINES = 12

/**
 * 划词菜单里的五个动作，声明顺序即菜单顺序（摘抄、引用、解释、翻译、接着写）。
 *
 * [instruction] 为「引用块 + 空行 + 指令」里的固定指令；摘抄与引用不带指令。
 */
enum class SelectionAction(val label: String, val instruction: String? = null) {
    EXCERPT("摘抄"),
    QUOTE("引用"),
    EXPLAIN("解释", "请解释这段内容。"),
    TRANSLATE("翻译", "请翻译这段内容。"),
    CONTINUE("接着写", "请顺着这段内容继续写。"),
    ;

    /** 稳定的菜单项 key；用于系统文本菜单去重与测试断言。 */
    val key: String get() = "selection.${name.lowercase()}"
}

/** [buildQuoteBlock] 的结果：引用块文本，以及是否触发了字数 / 行数上限。 */
data class QuoteBlock(val text: String, val truncated: Boolean)

/**
 * 把选区文本转成 Markdown 引用块：每行前缀 `> `，行间不额外插入空行。
 *
 * 超过 [maxChars] 字时截取前 [maxChars] 字并追加 `…`；超过 [maxLines] 行时只保留前
 * [maxLines] 行，并补一行 `> …`。首尾空白先 trim，避免选到段首缩进时出现空引用行。
 */
fun buildQuoteBlock(
    text: String,
    maxChars: Int = SELECTION_QUOTE_MAX_CHARS,
    maxLines: Int = SELECTION_QUOTE_MAX_LINES,
): QuoteBlock {
    val normalized = text.trim()
    if (normalized.isEmpty()) return QuoteBlock("", false)
    val clipped = if (normalized.length > maxChars) normalized.take(maxChars) + "…" else normalized
    val lines = clipped.lines()
    val truncated = normalized.length > maxChars || lines.size > maxLines
    val body = if (lines.size > maxLines) {
        lines.take(maxLines).joinToString("\n") { line -> "> $line" } + "\n> …"
    } else {
        lines.joinToString("\n") { line -> "> $line" }
    }
    return QuoteBlock(body, truncated)
}

/** 只要引用块文本、不关心是否截断时的简写。 */
fun quoteBlock(
    text: String,
    maxChars: Int = SELECTION_QUOTE_MAX_CHARS,
    maxLines: Int = SELECTION_QUOTE_MAX_LINES,
): String = buildQuoteBlock(text, maxChars, maxLines).text

/**
 * 「引用块 + 空行 + 指令」；解释 / 翻译 / 接着写共用。
 *
 * 选区为空时只返回指令，避免出现空引用块；指令为空时只返回引用块。
 */
fun instructionDraft(
    text: String,
    instruction: String,
    maxChars: Int = SELECTION_QUOTE_MAX_CHARS,
    maxLines: Int = SELECTION_QUOTE_MAX_LINES,
): String {
    val quote = buildQuoteBlock(text, maxChars, maxLines).text
    val prompt = instruction.trim()
    return when {
        quote.isEmpty() -> prompt
        prompt.isEmpty() -> quote
        else -> "$quote\n\n$prompt"
    }
}

/** 某条动作写进输入框的草稿；摘抄不经过输入框，返回 null。 */
fun selectionDraft(
    action: SelectionAction,
    text: String,
    maxChars: Int = SELECTION_QUOTE_MAX_CHARS,
    maxLines: Int = SELECTION_QUOTE_MAX_LINES,
): String? = when (action) {
    SelectionAction.EXCERPT -> null
    SelectionAction.QUOTE -> quoteBlock(text, maxChars, maxLines)
    else -> action.instruction?.let { prompt -> instructionDraft(text, prompt, maxChars, maxLines) }
}

/**
 * 追加到输入框末尾：已有内容原样保留，与新增块之间空一行；输入框为空时块后留一空行，
 * 光标落在引用块下方，接着写不会黏在 `> ` 行尾。
 */
fun appendWithSpacing(existing: String, addition: String): String {
    val block = addition.trimEnd()
    if (block.isEmpty()) return existing
    val base = existing.trimEnd()
    return if (base.isBlank()) "$block\n\n" else "$base\n\n$block"
}

/**
 * 自定义菜单项的门控：该条消息流式中、澄清等待 / 判定中、正在编辑历史消息时全部隐藏。
 *
 * 无网络不在门控里——五个动作都是纯本地文本操作。
 */
fun selectionActionsEnabled(
    streaming: Boolean,
    clarifyActive: Boolean,
    editing: Boolean,
): Boolean = !streaming && !clarifyActive && !editing

/** 截断提示文案；未截断返回 null（不打扰用户）。 */
fun selectionTruncationNotice(
    text: String,
    maxChars: Int = SELECTION_QUOTE_MAX_CHARS,
    maxLines: Int = SELECTION_QUOTE_MAX_LINES,
): String? {
    val normalized = text.trim()
    if (normalized.isEmpty()) return null
    if (normalized.length > maxChars) return "选段较长，已截取前 $maxChars 字"
    val lines = normalized.lines()
    if (lines.size > maxLines) return "选段较长，已截取前 $maxLines 行"
    return null
}
