package com.paperchat.data.attachments.office

/**
 * FR-R10-02：RFC 4180 状态机 CSV / TSV 解析。
 *
 * 分隔符取前 10 行出现最多的一个（逗号 / 制表符 / 分号，平票按逗号）；引号包裹、字段内
 * 换行、`""` 转义、CRLF / LF / CR 都由状态机处理，不做 `split(",")`。解析结果按 Markdown
 * 表格输出：最多 200 数据行、30 列，超出截断并在文本末尾追加说明。
 */
object CsvParser {
    private const val DELIMITER_WINDOW_LINES = 10

    private val CANDIDATES = listOf(',', '\t', ';')

    fun parse(bytes: ByteArray): ParsedOfficeDocument {
        val text = OfficeTextDecoder.decode(bytes)
        if (text.isBlank()) throw OfficeFormatException(OfficeMessages.EMPTY)
        return parseText(text)
    }

    fun parseText(text: String): ParsedOfficeDocument {
        if (text.isBlank()) throw OfficeFormatException(OfficeMessages.EMPTY)
        val delimiter = detectDelimiter(text)

        val records = mutableListOf<List<String>>()
        var maxColumns = 0
        var rowTruncated = false

        val field = StringBuilder()
        val fields = mutableListOf<String>()
        var fieldStarted = false
        var inQuotes = false
        var index = 0

        fun endField() {
            fields.add(field.toString())
            field.setLength(0)
        }

        fun endRecord() {
            endField()
            fieldStarted = false
            val record = fields.toList()
            fields.clear()
            if (record.size == 1 && record[0].isEmpty()) return
            if (record.all { it.isBlank() }) return
            maxColumns = maxOf(maxColumns, record.size)
            if (records.size < OfficeLimits.MAX_TABLE_ROWS + 1) {
                records.add(record)
            } else {
                rowTruncated = true
            }
        }

        while (index < text.length) {
            val char = text[index]
            if (inQuotes) {
                if (char == '"') {
                    if (index + 1 < text.length && text[index + 1] == '"') {
                        field.append('"')
                        index += 2
                        continue
                    }
                    inQuotes = false
                    index++
                    continue
                }
                field.append(char)
                index++
                continue
            }
            when (char) {
                '"' -> {
                    inQuotes = true
                    fieldStarted = true
                    index++
                }
                delimiter -> {
                    endField()
                    fieldStarted = true
                    index++
                }
                '\r' -> {
                    endRecord()
                    index += if (index + 1 < text.length && text[index + 1] == '\n') 2 else 1
                }
                '\n' -> {
                    endRecord()
                    index++
                }
                else -> {
                    field.append(char)
                    fieldStarted = true
                    index++
                }
            }
        }
        // 文件末尾没有换行时仍然要收尾；纯空白末尾不额外产生一列。
        if (fieldStarted || field.isNotEmpty() || fields.isNotEmpty()) {
            endRecord()
        }

        if (records.isEmpty()) throw OfficeFormatException(OfficeMessages.EMPTY)

        val header = records.first()
        val body = records.drop(1)
        val columns = maxColumns.coerceIn(1, OfficeLimits.MAX_TABLE_COLUMNS)
        val truncated = rowTruncated || maxColumns > OfficeLimits.MAX_TABLE_COLUMNS

        val table = MarkdownTable.render(header, body, columns)
        val footer = if (truncated) {
            "[表格较大，仅保留前 ${body.size} 行、$columns 列]"
        } else {
            null
        }
        return OfficeOutput.compose(
            body = table,
            footers = listOfNotNull(footer),
            truncated = truncated,
        )
    }

    /**
     * 前 10 行里出现次数最多的分隔符；引号内的字符不计数，平票按逗号。
     */
    fun detectDelimiter(text: String): Char {
        val counts = IntArray(CANDIDATES.size)
        var inQuotes = false
        var lines = 0
        var index = 0
        while (index < text.length && lines < DELIMITER_WINDOW_LINES) {
            val char = text[index]
            if (char == '"') {
                inQuotes = !inQuotes
                index++
                continue
            }
            if (!inQuotes) {
                when (char) {
                    '\n' -> lines++
                    '\r' -> {
                        lines++
                        if (index + 1 < text.length && text[index + 1] == '\n') index++
                    }
                    else -> {
                        val candidate = CANDIDATES.indexOf(char)
                        if (candidate >= 0) counts[candidate]++
                    }
                }
            }
            index++
        }

        var best = 0
        for (candidate in 1 until counts.size) {
            if (counts[candidate] > counts[best]) best = candidate
        }
        return CANDIDATES[best]
    }
}
