package com.paperchat.data.history

import com.paperchat.data.CitationEntity
import com.paperchat.data.MessageRole
import com.paperchat.network.search.CitationParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * R-14：`history_search` 的一条候选消息（SQL 投影）。
 *
 * 只包含工具需要的字段：正文、角色、时间与会话标题快照；不带消息 ID / 路径 / Key 以外的内部信息，
 * 结果块里也不会出现 [messageId] 与 [conversationId]。
 */
data class HistorySearchRow(
    val messageId: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val conversationTitle: String,
)

/** 已提取片段、可以直接进入工具结果与引用行的一条历史命中。 */
data class HistoryHit(
    val messageId: String,
    val conversationId: String,
    val conversationTitle: String,
    val role: String,
    val createdAt: Long,
    val snippet: String,
)

/** 注册到本轮回答的历史来源：编号即 `[hN]` 里的 N。 */
data class IndexedHistoryHit(
    val index: Int,
    val hit: HistoryHit,
)

sealed interface HistoryQueryResult<out T> {
    data class Hit<T>(val value: T) : HistoryQueryResult<T>

    /** 超时或查询失败，统一降级为 `history_unavailable`。 */
    data object Unavailable : HistoryQueryResult<Nothing>
}

/**
 * R-14 的纯逻辑：查询词处理、片段提取、结果块拼接与 `[hN]` 编号注册。
 *
 * 这一层不碰 Room、不碰协程调度，JVM 单测可以直接覆盖；SQL 与 IO 在 [com.paperchat.data.ChatDao]
 * 与 `ChatViewModel` 里。
 */
object HistorySearch {
    const val MAX_QUERY_CHARS = 128
    const val SNIPPET_CHARS = 300
    const val MAX_PER_CONVERSATION = 2
    const val MAX_RESULTS = 5
    const val DEFAULT_LIMIT = 5
    const val MIN_LIMIT = 1
    const val MAX_RESULT_CHARS = 3_000
    const val MAX_SOURCES_PER_MESSAGE = 10
    const val MAX_QUERIES_PER_ROUND = 2
    const val TIMEOUT_MS = 2_000L

    /** SQL 先多取一些候选，再按「同会话最多 2 条」筛，避免单会话占满名额。 */
    const val FETCH_LIMIT = 40

    const val OPEN_TAG = "<history_results>"
    const val CLOSE_TAG = "</history_results>"

    private val whitespace = Regex("\\s+")
    private val historyMarker = Regex("\\[h(\\d{1,2})]")
    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun normalizeQuery(raw: String?): String? =
        raw?.trim()?.take(MAX_QUERY_CHARS)?.takeIf { it.isNotEmpty() }

    /**
     * 转义 LIKE 的元字符。[ChatDao] 用 `ESCAPE '\'`，所以 `\` 自身也要转义，
     * 否则用户输入 `\%` 会变成「转义百分号」而不是字面量 `\` 加通配符。
     */
    fun escapeLike(term: String): String = buildString(term.length + 8) {
        term.forEach { char ->
            when (char) {
                '\\', '%', '_' -> {
                    append('\\')
                    append(char)
                }

                else -> append(char)
            }
        }
    }

    /** 片段：首个命中前后共 [SNIPPET_CHARS] 字，折叠空白，首尾加 `…`。 */
    fun snippet(content: String, query: String): String {
        if (content.isEmpty()) return ""
        val collapsed = content.replace(whitespace, " ")
        val needle = query.trim()
        val hit = if (needle.isEmpty()) -1 else collapsed.indexOf(needle, ignoreCase = true)
        val start = if (hit < 0) {
            0
        } else {
            (hit - (SNIPPET_CHARS - needle.length) / 2).coerceAtLeast(0)
        }
        val end = (start + SNIPPET_CHARS).coerceAtMost(collapsed.length)
        return "…" + collapsed.substring(start, end).trim() + "…"
    }

    fun formatTimestamp(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(timeFormatter)

    fun roleLabel(role: String): String = when (role) {
        MessageRole.USER -> "用户"
        MessageRole.ASSISTANT -> "助手"
        else -> role
    }

    fun toHit(row: HistorySearchRow, query: String, zone: ZoneId = ZoneId.systemDefault()): HistoryHit =
        HistoryHit(
            messageId = row.messageId,
            conversationId = row.conversationId,
            conversationTitle = row.conversationTitle.ifBlank { "未命名会话" },
            role = row.role,
            createdAt = row.createdAt,
            snippet = snippet(row.content, query),
        )

    /**
     * 按消息时间倒序取结果：同一会话最多 [MAX_PER_CONVERSATION] 条、总数不超过
     * [limit] 与 [MAX_RESULTS] 的较小值；同一条消息只出现一次。
     */
    fun select(
        rows: List<HistorySearchRow>,
        query: String,
        limit: Int = DEFAULT_LIMIT,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<HistoryHit> {
        val total = limit.coerceIn(MIN_LIMIT, MAX_RESULTS)
        val seenMessages = mutableSetOf<String>()
        val perConversation = mutableMapOf<String, Int>()
        val selected = mutableListOf<HistoryHit>()
        rows.sortedWith(compareByDescending<HistorySearchRow> { it.createdAt }.thenBy { it.messageId })
            .forEach { row ->
                if (selected.size >= total) return@forEach
                if (!seenMessages.add(row.messageId)) return@forEach
                val used = perConversation[row.conversationId] ?: 0
                if (used >= MAX_PER_CONVERSATION) return@forEach
                perConversation[row.conversationId] = used + 1
                selected += toHit(row, query, zone)
            }
        return selected
    }

    fun formatHeader(index: Int, hit: HistoryHit, zone: ZoneId = ZoneId.systemDefault()): String =
        "[h$index] 会话：${hit.conversationTitle} · ${formatTimestamp(hit.createdAt, zone)} · " +
            roleLabel(hit.role)

    /**
     * 工具结果块。总长度（含首尾标签）不超过 [maxChars]；放不下的条目直接舍弃，
     * 不截半条以免模型把残缺片段当成原文。
     */
    fun formatResults(
        hits: List<HistoryHit>,
        maxChars: Int = MAX_RESULT_CHARS,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = formatIndexedResults(
        hits.mapIndexed { index, hit -> IndexedHistoryHit(index + 1, hit) },
        maxChars,
        zone,
    )

    /**
     * 同上，但按注册表里的真实 `[hN]` 编号输出：多次工具调用的编号累加，
     * 模型看到 `[h3]` 就必须能对应到第 3 条已注册来源。
     */
    fun formatIndexedResults(
        indexed: List<IndexedHistoryHit>,
        maxChars: Int = MAX_RESULT_CHARS,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val budget = maxChars - OPEN_TAG.length - CLOSE_TAG.length - 1
        if (budget <= 0) return OPEN_TAG + CLOSE_TAG
        val body = StringBuilder()
        for (entry in indexed.take(MAX_RESULTS)) {
            val header = formatHeader(entry.index, entry.hit, zone)
            val block = header + "\n" + entry.hit.snippet + "\n"
            val extra = if (body.isEmpty()) block else "\n$block"
            // 顺序敏感：一条放不下就停，后面的也不追加，避免结果被重新排序。
            if (body.length + extra.length > budget) {
                if (body.isEmpty()) {
                    // 第一条至少要留下编号与会话行；片段按剩余预算截断，保证结果块不超过上限。
                    val available = budget - header.length - 2
                    if (available > 0) {
                        val snippet = entry.hit.snippet
                        val cut = if (snippet.length <= available) {
                            snippet
                        } else {
                            snippet.take((available - 1).coerceAtLeast(0)) + "…"
                        }
                        body.append(header).append('\n').append(cut).append('\n')
                    }
                }
                break
            }
            body.append(extra)
        }
        if (body.isEmpty()) return OPEN_TAG + CLOSE_TAG
        return OPEN_TAG + "\n" + body + CLOSE_TAG
    }

    /** `[hN]` 编号：复用 [CitationParser] 的代码块屏蔽，越界与重复由调用方按注册表过滤。 */
    fun citedIndexes(markdown: String): List<Int> {
        if (markdown.isBlank()) return emptyList()
        val text = CitationParser.stripCode(markdown)
        return historyMarker.findAll(text)
            .mapNotNull { match -> match.groupValues[1].toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()
            .toList()
    }

    /**
     * 查询降级：`Dispatchers.IO` 上的查询包一层 [withTimeout]。
     * 超时或异常返回 [HistoryQueryResult.Unavailable]；协程取消必须继续抛出。
     */
    suspend fun <T> query(
        timeoutMs: Long = TIMEOUT_MS,
        block: suspend () -> T,
    ): HistoryQueryResult<T> = try {
        HistoryQueryResult.Hit(withTimeout(timeoutMs) { block() })
    } catch (timeout: TimeoutCancellationException) {
        HistoryQueryResult.Unavailable
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        HistoryQueryResult.Unavailable
    }
}

/** 引用行的 snippet 约定：第一行「角色 · 时间」，其余是片段。 */
object HistoryCitationText {
    fun snippet(hit: HistoryHit, zone: ZoneId = ZoneId.systemDefault()): String =
        "${HistorySearch.roleLabel(hit.role)} · ${HistorySearch.formatTimestamp(hit.createdAt, zone)}\n" +
            hit.snippet

    fun subtitle(citation: CitationEntity): String =
        citation.snippet.orEmpty().substringBefore('\n').trim()

    fun excerpt(citation: CitationEntity): String =
        citation.snippet.orEmpty().substringAfter('\n', "").trim()

    /** 导出：`- [h1] 会话标题（2026-11-12，助手）`；不含片段与内部 ID。 */
    fun exportLine(citation: CitationEntity): String {
        val subtitle = subtitle(citation)
        val role = subtitle.substringBefore(" · ").trim().ifBlank { "助手" }
        val date = subtitle.substringAfter(" · ", "").substringBefore(' ').trim()
        val title = citation.title.ifBlank { "历史会话" }
        return if (date.isEmpty()) {
            "- [h${citation.idx}] $title（$role）"
        } else {
            "- [h${citation.idx}] $title（$date，$role）"
        }
    }
}

/**
 * 本轮回答的历史来源注册表：编号跨工具调用累加，同一条消息只注册一次，
 * 同一会话最多 [HistorySearch.MAX_PER_CONVERSATION] 条，每条回答最多
 * [HistorySearch.MAX_SOURCES_PER_MESSAGE] 条。
 */
class HistorySourceContext {
    private val items = mutableListOf<HistoryHit>()
    private val indexByMessage = mutableMapOf<String, Int>()
    private val countByConversation = mutableMapOf<String, Int>()

    fun register(hits: List<HistoryHit>): List<IndexedHistoryHit> {
        val added = mutableListOf<IndexedHistoryHit>()
        hits.forEach { hit ->
            if (items.size >= HistorySearch.MAX_SOURCES_PER_MESSAGE) return@forEach
            if (indexByMessage.containsKey(hit.messageId)) return@forEach
            val used = countByConversation[hit.conversationId] ?: 0
            if (used >= HistorySearch.MAX_PER_CONVERSATION) return@forEach
            items += hit
            val index = items.size
            indexByMessage[hit.messageId] = index
            countByConversation[hit.conversationId] = used + 1
            added += IndexedHistoryHit(index, hit)
        }
        return added
    }

    fun cited(markdown: String): List<IndexedHistoryHit> = HistorySearch.citedIndexes(markdown)
        .mapNotNull { index -> items.getOrNull(index - 1)?.let { IndexedHistoryHit(index, it) } }

    fun size(): Int = items.size
}
