package com.paperchat.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ExcerptMarkdownTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val exportedAt = at(2026, 11, 19, 21, 30)

    @Test
    fun buildGroupsByDayAndKeepsSourceSnapshot() {
        val items = listOf(
            item(
                id = "e1",
                text = "注意力是稀缺资源。\n第二行",
                note = "关于写作",
                sourceTitle = "论文甲",
                createdAt = at(2026, 11, 19, 20, 12),
                sourceValid = true,
            ),
            item(
                id = "e2",
                text = "另一条\n摘抄",
                note = null,
                sourceTitle = "旧会话",
                createdAt = at(2026, 11, 19, 18, 0),
                sourceValid = false,
            ),
            item(
                id = "e3",
                text = "更早的一条",
                note = null,
                sourceTitle = "论文乙",
                createdAt = at(2026, 11, 18, 9, 5),
                sourceValid = true,
            ),
        )

        val markdown = ExcerptMarkdown.build(items, exportedAt, zone)

        assertThat(markdown).isEqualTo(
            """
            # 摘抄本

            导出于 2026-11-19 21:30

            ## 2026-11-19

            > 注意力是稀缺资源。
            > 第二行

            批注：关于写作

            —— 论文甲 · 2026-11-19 20:12

            > 另一条
            > 摘抄

            —— 旧会话 · 来源已删除

            ## 2026-11-18

            > 更早的一条

            —— 论文乙 · 2026-11-18 09:05
            """.trimIndent() + "\n",
        )
    }

    @Test
    fun buildKeepsExistingQuoteMarkersWithoutEscaping() {
        val markdown = ExcerptMarkdown.build(
            items = listOf(
                item(
                    id = "e1",
                    text = "> 已有的引用",
                    note = null,
                    sourceTitle = "论文甲",
                    createdAt = at(2026, 11, 19, 20, 12),
                    sourceValid = true,
                ),
            ),
            exportedAt = exportedAt,
            zone = zone,
        )

        assertThat(markdown).contains("> > 已有的引用")
        assertThat(markdown).doesNotContain("\\>")
    }

    @Test
    fun buildSortsNewestFirstAndOmitsInternalIds() {
        val markdown = ExcerptMarkdown.build(
            items = listOf(
                item(
                    id = "older-id",
                    text = "较早",
                    note = null,
                    sourceTitle = "论文甲",
                    createdAt = at(2026, 11, 17, 8, 0),
                    sourceValid = true,
                ),
                item(
                    id = "newer-id",
                    text = "较晚",
                    note = null,
                    sourceTitle = "论文甲",
                    createdAt = at(2026, 11, 19, 8, 0),
                    sourceValid = true,
                ),
            ),
            exportedAt = exportedAt,
            zone = zone,
        )

        assertThat(markdown.indexOf("较晚")).isLessThan(markdown.indexOf("较早"))
        assertThat(markdown).doesNotContain("older-id")
        assertThat(markdown).doesNotContain("newer-id")
        assertThat(markdown).doesNotContain("dedupe")
    }

    @Test
    fun buildWithNoExcerptsKeepsHeader() {
        val markdown = ExcerptMarkdown.build(emptyList(), exportedAt, zone)

        assertThat(markdown).isEqualTo("# 摘抄本\n\n导出于 2026-11-19 21:30\n")
    }

    @Test
    fun fileNameUsesExportDate() {
        assertThat(ExcerptMarkdown.fileName(exportedAt, zone)).isEqualTo("摘抄-20261119.md")
        assertThat(ExcerptMarkdown.fileName(at(2026, 1, 2, 0, 3), zone))
            .isEqualTo("摘抄-20260102.md")
    }

    private fun item(
        id: String,
        text: String,
        note: String?,
        sourceTitle: String,
        createdAt: Long,
        sourceValid: Boolean,
    ) = ExcerptExportItem(
        excerpt = ExcerptEntity(
            id = id,
            text = text,
            note = note,
            dedupeKey = ExcerptRules.dedupeKey("message-$id", text),
            conversationId = "conversation-$id",
            messageId = "message-$id",
            sourceTitle = sourceTitle,
            sourceRole = MessageRole.ASSISTANT,
            createdAt = createdAt,
            updatedAt = createdAt,
        ),
        sourceValid = sourceValid,
    )

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
}
