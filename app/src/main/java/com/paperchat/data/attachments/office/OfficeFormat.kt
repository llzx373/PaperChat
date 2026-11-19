package com.paperchat.data.attachments.office

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * R-10：CSV / XLSX / PPTX 提取结果的统一形状。
 *
 * [text] 是最终进入附件 `extractedText` 的文本；[truncated] 表示解析阶段已经按行 / 列 /
 * 工作表 / 页数或字数上限截断，导入时需要置 `textTruncated = true`；[notices] 是逐文件
 * 的结构性提示（部分工作表无法读取、全隐藏回退等），由 `AttachmentProcessor` 汇总进
 * 现有的 `attachmentNotice` 通道。
 */
data class ParsedOfficeDocument(
    val text: String,
    val truncated: Boolean = false,
    val notices: List<String> = emptyList(),
) {
    init {
        require(text.length <= OfficeLimits.MAX_TEXT_CHARS) {
            "office text exceeds ${OfficeLimits.MAX_TEXT_CHARS} chars"
        }
    }
}

/** 解析失败。message 直接进入导入失败列表，文案由 [OfficeMessages] 统一维护。 */
class OfficeFormatException(message: String) : Exception(message)

/** FR-R10-06 的失败与提示文案。 */
object OfficeMessages {
    const val ENCRYPTED = "文档已加密，无法读取"
    const val UNREADABLE = "文件格式无法解析"
    const val EMPTY = "文档中没有可读取的文字"
    const val TOO_LARGE = "文件内容过大"
    const val EMPTY_SLIDE = "（本页无文字）"
    const val TEXT_CUT_NOTE = "[内容较长，仅保留前 40,000 字]"

    fun sheetFailures(count: Int): String = "$count 个工作表无法读取"

    fun slideFailures(count: Int): String = "$count 页幻灯片无法读取"
}

/** R-10 的解析上限；与 [com.paperchat.data.attachments.AttachmentProcessor] 的 20MB 导入限制互补。 */
object OfficeLimits {
    const val MAX_TEXT_CHARS = 40_000
    const val MAX_TABLE_ROWS = 200
    const val MAX_TABLE_COLUMNS = 30
    const val MAX_WORKSHEETS = 5
    const val MAX_SLIDES = 100

    const val MAX_ZIP_TOTAL_BYTES = 64L * 1024 * 1024
    const val MAX_XLSX_WORKBOOK_BYTES = 4L * 1024 * 1024
    const val MAX_XLSX_SHEET_BYTES = 8L * 1024 * 1024
    const val MAX_XLSX_SHARED_STRINGS_BYTES = 12L * 1024 * 1024
    const val MAX_PPTX_SLIDE_BYTES = 4L * 1024 * 1024
}

/**
 * 文本解码，按 UTF-8 BOM → UTF-16 LE/BE BOM → 严格 UTF-8 → GB18030 的顺序判定。
 *
 * 与 `AttachmentProcessor.decodeText` 完全同源：TXT / Markdown 与 CSV 共用这一套顺序，
 * 保证同一份文件在两种入口下解码一致。
 */
object OfficeTextDecoder {
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("GB18030"))
        }
    }
}

/** Markdown 表格渲染：CSV 与 XLSX 共用，保证单元格转义规则一致。 */
object MarkdownTable {
    fun escape(cell: String): String = cell
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .trim()
        .replace("|", "\\|")
        .replace("\n", "<br>")

    fun render(header: List<String>, rows: List<List<String>>, columnCount: Int): String {
        val columns = columnCount.coerceIn(1, OfficeLimits.MAX_TABLE_COLUMNS)
        val builder = StringBuilder()
        builder.append('|')
        for (column in 0 until columns) {
            val raw = header.getOrNull(column)?.trim().orEmpty()
            val label = if (raw.isEmpty()) "列 ${column + 1}" else escape(raw)
            builder.append(' ').append(label).append(" |")
        }
        builder.append('\n').append('|')
        repeat(columns) { builder.append(" --- |") }
        rows.forEach { row ->
            builder.append('\n').append('|')
            for (column in 0 until columns) {
                builder.append(' ')
                    .append(escape(row.getOrNull(column).orEmpty()))
                    .append(" |")
            }
        }
        return builder.toString()
    }
}

/** 负责把正文与脚注拼在 40,000 字以内。 */
internal object OfficeOutput {
    fun compose(
        body: String,
        footers: List<String> = emptyList(),
        truncated: Boolean = false,
    ): ParsedOfficeDocument {
        val content = body.trimEnd()
        val notices = footers.filter { it.isNotBlank() }
        val plain = join(content, notices)
        if (plain.length <= OfficeLimits.MAX_TEXT_CHARS) {
            return ParsedOfficeDocument(plain, truncated, notices)
        }

        val allFooters = notices + OfficeMessages.TEXT_CUT_NOTE
        val footerText = allFooters.joinToString("\n")
        val room = (OfficeLimits.MAX_TEXT_CHARS - footerText.length - 2).coerceAtLeast(0)
        val cut = content.take(room).trimEnd()
        val text = join(cut, allFooters).take(OfficeLimits.MAX_TEXT_CHARS)
        return ParsedOfficeDocument(text, true, allFooters)
    }

    private fun join(content: String, footers: List<String>): String {
        if (footers.isEmpty()) return content
        if (content.isEmpty()) return footers.joinToString("\n")
        return content + "\n\n" + footers.joinToString("\n")
    }
}
