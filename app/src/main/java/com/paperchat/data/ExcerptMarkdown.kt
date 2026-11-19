package com.paperchat.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ExcerptExport(
    val fileName: String,
    val markdown: String,
)

data class ExcerptExportItem(
    val excerpt: ExcerptEntity,
    val sourceValid: Boolean,
)

/**
 * 摘抄本导出成 Markdown：按天分节，每条先引用原文、再写批注、最后写来源行。
 *
 * 只输出用户能读到的内容，不带 ID、附件、封面或任何 Key；来源已删除时保留标题快照并标「来源已删除」。
 */
object ExcerptMarkdown {
    const val DELETED_SOURCE = "来源已删除"
    const val NOTE_PREFIX = "批注："

    private val exportedAtFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val sourceTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val headingFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val fileNameFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun build(
        items: List<ExcerptExportItem>,
        exportedAt: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sorted = items.sortedByDescending { it.excerpt.createdAt }
        val body = buildString {
            append("# 摘抄本\n\n")
            append("导出于 ").append(format(exportedAt, exportedAtFormatter, zone)).append("\n\n")
            var currentDay: String? = null
            sorted.forEach { item ->
                val day = format(item.excerpt.createdAt, headingFormatter, zone)
                if (day != currentDay) {
                    currentDay = day
                    append("## ").append(day).append("\n\n")
                }
                item.excerpt.text.lines().forEach { line ->
                    append("> ").append(line).append("\n")
                }
                append("\n")
                item.excerpt.note?.takeIf { it.isNotBlank() }?.let { note ->
                    append(NOTE_PREFIX).append(note).append("\n\n")
                }
                append("—— ").append(item.excerpt.sourceTitle).append(" · ")
                append(
                    if (item.sourceValid) {
                        format(item.excerpt.createdAt, sourceTimeFormatter, zone)
                    } else {
                        DELETED_SOURCE
                    },
                )
                append("\n\n")
            }
        }
        return body.trimEnd() + "\n"
    }

    fun fileName(exportedAt: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "摘抄-${format(exportedAt, fileNameFormatter, zone)}.md"

    private fun format(timestamp: Long, formatter: DateTimeFormatter, zone: ZoneId): String =
        Instant.ofEpochMilli(timestamp).atZone(zone).format(formatter)
}
