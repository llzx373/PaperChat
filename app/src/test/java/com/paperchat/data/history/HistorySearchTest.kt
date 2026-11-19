package com.paperchat.data.history

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class HistorySearchTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(text: String): Long =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun row(
        id: String,
        conversationId: String,
        content: String = "内容",
        role: String = "assistant",
        createdAt: Long = 1,
        title: String = "会话",
    ) = HistorySearchRow(
        messageId = id,
        conversationId = conversationId,
        role = role,
        content = content,
        createdAt = createdAt,
        conversationTitle = title,
    )

    @Test
    fun escapeLikeEscapesBackslashPercentAndUnderscore() {
        assertThat(HistorySearch.escapeLike("100%")).isEqualTo("100\\%")
        assertThat(HistorySearch.escapeLike("a_b")).isEqualTo("a\\_b")
        assertThat(HistorySearch.escapeLike("c\\d")).isEqualTo("c\\\\d")
        assertThat(HistorySearch.escapeLike("%_\\")).isEqualTo("\\%\\_\\\\")
        assertThat(HistorySearch.escapeLike("普通 文字")).isEqualTo("普通 文字")
    }

    @Test
    fun normalizeQueryTrimsAndCapsAt128Chars() {
        assertThat(HistorySearch.normalizeQuery("  Room 迁移  ")).isEqualTo("Room 迁移")
        assertThat(HistorySearch.normalizeQuery("   ")).isNull()
        assertThat(HistorySearch.normalizeQuery(null)).isNull()
        assertThat(HistorySearch.normalizeQuery("字".repeat(200))).hasLength(128)
    }

    @Test
    fun snippetKeepsContextAroundFirstHitAndCollapsesWhitespace() {
        val content = "开头\n\n".repeat(200) + "命中关键词在这里" + "\n".repeat(50) + "结尾".repeat(200)
        val snippet = HistorySearch.snippet(content, "命中关键词")

        assertThat(snippet).startsWith("…")
        assertThat(snippet).endsWith("…")
        assertThat(snippet).contains("命中关键词")
        assertThat(snippet).doesNotContain("\n")
        assertThat(snippet).doesNotContain("  ")
        // 首尾的省略号 + 300 字窗口。
        assertThat(snippet.length).isAtMost(HistorySearch.SNIPPET_CHARS + 2)
        assertThat(snippet.length).isAtLeast(HistorySearch.SNIPPET_CHARS - 2)
    }

    @Test
    fun snippetFallsBackToHeadWhenNothingMatches() {
        val snippet = HistorySearch.snippet("只有一点点文字", "找不到")
        assertThat(snippet).isEqualTo("…只有一点点文字…")
    }

    @Test
    fun timestampsAndRolesUseLocalFormat() {
        val timestamp = millis("2026-11-12T14:30:00")
        assertThat(HistorySearch.formatTimestamp(timestamp, zone)).isEqualTo("2026-11-12 14:30")
        assertThat(HistorySearch.roleLabel("user")).isEqualTo("用户")
        assertThat(HistorySearch.roleLabel("assistant")).isEqualTo("助手")
    }

    @Test
    fun selectKeepsTwoPerConversationFiveTotalAndSortsByTime() {
        val rows = listOf(
            row("m1", "c1", createdAt = 5),
            row("m2", "c1", createdAt = 4),
            row("m3", "c1", createdAt = 3),
            row("m4", "c2", createdAt = 6),
            row("m5", "c3", createdAt = 2),
            row("m6", "c4", createdAt = 1),
        )

        val selected = HistorySearch.select(rows, "内容", limit = 5, zone = zone)

        assertThat(selected.map { it.messageId })
            .containsExactly("m4", "m1", "m2", "m5", "m6")
            .inOrder()
        assertThat(selected.count { it.conversationId == "c1" }).isEqualTo(2)
    }

    @Test
    fun selectDeduplicatesMessagesAndCapsAtLimit() {
        val rows = listOf(
            row("m1", "c1", createdAt = 5),
            row("m1", "c1", createdAt = 5),
            row("m2", "c2", createdAt = 4),
            row("m3", "c3", createdAt = 3),
            row("m4", "c4", createdAt = 2),
            row("m5", "c5", createdAt = 1),
        )

        val selected = HistorySearch.select(rows, "内容", limit = 2, zone = zone)

        assertThat(selected.map { it.messageId }).containsExactly("m1", "m2").inOrder()
    }

    @Test
    fun resultsBlockWrapsEntriesWithSessionTimeAndRole() {
        val hits = listOf(
            HistoryHit(
                messageId = "m1",
                conversationId = "c1",
                conversationTitle = "论文阅读",
                role = "assistant",
                createdAt = millis("2026-11-12T14:30:00"),
                snippet = "…命中片段…",
            ),
            HistoryHit(
                messageId = "m2",
                conversationId = "c2",
                conversationTitle = "Room 迁移",
                role = "user",
                createdAt = millis("2026-11-08T09:12:00"),
                snippet = "…另一段…",
            ),
        )

        val block = HistorySearch.formatResults(hits, zone = zone)

        assertThat(block).startsWith("<history_results>\n")
        assertThat(block).endsWith("</history_results>")
        assertThat(block).contains("[h1] 会话：论文阅读 · 2026-11-12 14:30 · 助手")
        assertThat(block).contains("[h2] 会话：Room 迁移 · 2026-11-08 09:12 · 用户")
        assertThat(block).doesNotContain("m1")
        assertThat(block).doesNotContain("c1")
    }

    @Test
    fun indexedResultsKeepRegisteredNumbers() {
        val hits = listOf(
            IndexedHistoryHit(
                3,
                HistoryHit(
                    messageId = "m3",
                    conversationId = "c3",
                    conversationTitle = "第三次检索",
                    role = "assistant",
                    createdAt = millis("2026-11-12T14:30:00"),
                    snippet = "…片段…",
                ),
            ),
        )

        val block = HistorySearch.formatIndexedResults(hits, zone = zone)

        assertThat(block).contains("[h3] 会话：第三次检索")
        assertThat(block).doesNotContain("[h1]")
    }

    @Test
    fun resultsBlockStaysWithinCharBudget() {
        val hits = (1..5).map { index ->
            HistoryHit(
                messageId = "m$index",
                conversationId = "c$index",
                conversationTitle = "会话 $index",
                role = if (index % 2 == 0) "user" else "assistant",
                createdAt = millis("2026-11-12T14:30:00"),
                snippet = "…" + "片段".repeat(150) + "…",
            )
        }

        val full = HistorySearch.formatResults(hits, HistorySearch.MAX_RESULT_CHARS, zone)
        assertThat(full.length).isAtMost(HistorySearch.MAX_RESULT_CHARS)
        assertThat(full).contains("[h5]")

        val trimmed = HistorySearch.formatResults(hits, 200, zone)
        assertThat(trimmed.length).isAtMost(200)
        assertThat(trimmed).contains("[h1]")
        assertThat(trimmed).doesNotContain("[h5]")
    }

    @Test
    fun citedIndexesParseHistoryMarkersAndIgnoreCode() {
        val markdown = "见 [h1] 与 [h2]，网页是 [1]。\n```\n[h3]\n```\n行内 `[h4]` 不算。"

        assertThat(HistorySearch.citedIndexes(markdown)).containsExactly(1, 2).inOrder()
        assertThat(HistorySearch.citedIndexes("[h10] [h11]")).containsExactly(10, 11).inOrder()
        assertThat(HistorySearch.citedIndexes("[h2] [h2]")).containsExactly(2)
        assertThat(HistorySearch.citedIndexes("")).isEmpty()
    }

    @Test
    fun registryAccumulatesNumbersAndDeduplicates() {
        val context = HistorySourceContext()
        val first = context.register(
            listOf(
                hit("m1", "c1"),
                hit("m2", "c1"),
                hit("m3", "c1"),
            ),
        )
        assertThat(first.map { it.index }).containsExactly(1, 2).inOrder()
        assertThat(first.map { it.hit.messageId }).containsExactly("m1", "m2").inOrder()

        val second = context.register(listOf(hit("m4", "c2"), hit("m1", "c1")))
        assertThat(second.map { it.index }).containsExactly(3)
        assertThat(second.single().hit.messageId).isEqualTo("m4")
    }

    @Test
    fun registryCapsAtTenSourcesPerMessage() {
        val context = HistorySourceContext()
        val hits = (1..12).map { index -> hit("m$index", "c$index") }
        val registered = context.register(hits)

        assertThat(registered).hasSize(HistorySearch.MAX_SOURCES_PER_MESSAGE)
        assertThat(registered.last().index).isEqualTo(10)
        assertThat(context.register(listOf(hit("m99", "c99")))).isEmpty()
    }

    @Test
    fun registryIgnoresOutOfRangeAndWebCitations() {
        val context = HistorySourceContext()
        context.register(listOf(hit("m1", "c1"), hit("m2", "c2")))

        assertThat(context.cited("见 [h1] 与 [h2]").map { it.index }).containsExactly(1, 2).inOrder()
        assertThat(context.cited("见 [h3]")).isEmpty()
        assertThat(context.cited("见 [1]")).isEmpty()
    }

    @Test
    fun queryReturnsUnavailableOnTimeout() = runBlocking {
        val result = HistorySearch.query<Unit>(timeoutMs = 50) {
            delay(500)
        }

        assertThat(result).isEqualTo(HistoryQueryResult.Unavailable)
    }

    @Test
    fun queryReturnsUnavailableOnFailure() = runBlocking {
        val result = HistorySearch.query<Unit> { error("数据库坏了") }

        assertThat(result).isEqualTo(HistoryQueryResult.Unavailable)
    }

    @Test
    fun queryReturnsValueOnSuccess() = runBlocking {
        val result = HistorySearch.query { "ok" }

        assertThat(result).isEqualTo(HistoryQueryResult.Hit("ok"))
    }

    @Test
    fun citationTextSplitsSubtitleAndExcerpt() {
        val citation = com.paperchat.data.CitationEntity(
            id = "cit",
            messageId = "a1",
            idx = 2,
            title = "论文阅读",
            url = "",
            domain = null,
            snippet = "助手 · 2026-11-12 14:30\n…片段…",
            provider = "history",
            kind = com.paperchat.data.CitationKind.HISTORY,
        )

        assertThat(HistoryCitationText.subtitle(citation)).isEqualTo("助手 · 2026-11-12 14:30")
        assertThat(HistoryCitationText.excerpt(citation)).isEqualTo("…片段…")
        assertThat(HistoryCitationText.exportLine(citation))
            .isEqualTo("- [h2] 论文阅读（2026-11-12，助手）")
    }

    private fun hit(messageId: String, conversationId: String) = HistoryHit(
        messageId = messageId,
        conversationId = conversationId,
        conversationTitle = "会话 $conversationId",
        role = "assistant",
        createdAt = 1,
        snippet = "…片段…",
    )
}
