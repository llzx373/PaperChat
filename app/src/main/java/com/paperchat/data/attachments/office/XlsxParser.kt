package com.paperchat.data.attachments.office

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/**
 * FR-R10-03：OOXML 工作簿解析。
 *
 * 读取顺序：`xl/workbook.xml` 的工作表顺序与名称 → `xl/_rels/workbook.xml.rels` 的
 * `r:id` → 文件 → `xl/sharedStrings.xml` → 每张 `xl/worksheets/sheetN.xml`。工作表按
 * workbook 顺序输出，workbook 无法解析时回退按文件名数字顺序；隐藏表跳过，全部隐藏时
 * 回退第一张并提示。
 *
 * 不计算公式、不读样式、不解析图表 / 图片 / 批注；日期序列值按原始数字输出（文档明确的
 * 限制）。合并单元格只保留左上角值。
 */
object XlsxParser {
    private val SHEET_PATH = Regex("^xl/worksheets/sheet(\\d+)\\.xml$")
    private const val WORKBOOK_PATH = "xl/workbook.xml"
    private const val WORKBOOK_RELS_PATH = "xl/_rels/workbook.xml.rels"
    private const val SHARED_STRINGS_PATH = "xl/sharedStrings.xml"

    fun parse(file: File): ParsedOfficeDocument {
        val zip = OfficeZip.open(file)
        try {
            return try {
                parsePackage(zip)
            } catch (error: OfficeFormatException) {
                throw error
            } catch (_: IOException) {
                throw OfficeFormatException(OfficeMessages.UNREADABLE)
            }
        } finally {
            // 取消 / 异常时同样关闭 ZipFile（FR-R10-07）。
            runCatching { zip.close() }
        }
    }

    private fun parsePackage(zip: ZipFile): ParsedOfficeDocument {
        val budget = DecompressBudget()
        val declared = readWorkbook(zip, budget)
        val sharedStrings = readSharedStrings(zip, budget)
        val sheets = if (declared.isNotEmpty()) {
            val resolved = declared.mapIndexed { position, sheet ->
                if (sheet.path != null) {
                    sheet
                } else {
                    sheet.copy(path = inferredPath(zip, sheet, position))
                }
            }
            // workbook 能解析、但关系全部失效时，仍按文件名数字顺序回退。
            if (resolved.any { it.path != null && OfficeZip.hasEntry(zip, it.path) }) {
                resolved
            } else {
                fallbackSheets(zip)
            }
        } else {
            fallbackSheets(zip)
        }
        if (sheets.isEmpty()) throw OfficeFormatException(OfficeMessages.UNREADABLE)

        val notices = mutableListOf<String>()
        val visible = sheets.filterNot { it.hidden }
        val selected = if (visible.isEmpty()) {
            notices += "所有工作表均被隐藏，已读取第一张工作表"
            sheets.take(1)
        } else {
            visible
        }

        var truncated = false
        val limited = selected.take(OfficeLimits.MAX_WORKSHEETS)
        if (selected.size > limited.size) truncated = true

        var failed = 0
        var anyText = false
        val blocks = mutableListOf<String>()

        limited.forEach { sheet ->
            val path = sheet.path ?: run {
                failed++
                return@forEach
            }
            val render = try {
                readSheet(zip, path, sharedStrings, budget)
            } catch (error: OfficeFormatException) {
                // 解压超限是整份文档的问题，不降级成「N 个工作表无法读取」。
                if (error.message == OfficeMessages.TOO_LARGE) throw error
                failed++
                null
            } catch (error: Exception) {
                failed++
                null
            } ?: return@forEach

            if (render.rowTruncated || render.columnTruncated) truncated = true
            val table = render.table ?: return@forEach
            anyText = true
            blocks += "### 工作表：${sheet.name}\n\n$table"
        }

        if (failed > 0) notices += OfficeMessages.sheetFailures(failed)
        if (!anyText) {
            throw OfficeFormatException(
                if (failed == limited.size && limited.isNotEmpty()) {
                    OfficeMessages.UNREADABLE
                } else {
                    OfficeMessages.EMPTY
                },
            )
        }
        if (truncated) {
            notices += "[表格较大，仅保留前 ${limited.size} 张工作表、" +
                "每表 ${OfficeLimits.MAX_TABLE_ROWS} 行、${OfficeLimits.MAX_TABLE_COLUMNS} 列]"
        }

        return OfficeOutput.compose(
            body = blocks.joinToString("\n\n"),
            footers = notices,
            truncated = truncated,
        )
    }

    private data class SheetRef(
        val name: String,
        val path: String?,
        val hidden: Boolean,
        val sheetId: Int? = null,
    )

    private data class SheetRender(
        val table: String?,
        val rowTruncated: Boolean,
        val columnTruncated: Boolean,
    )

    private fun readWorkbook(zip: ZipFile, budget: DecompressBudget): List<SheetRef> {
        val relationships = readRelationships(zip, budget)
        val reader = try {
            OfficeZip.openText(zip, WORKBOOK_PATH, OfficeLimits.MAX_XLSX_WORKBOOK_BYTES, budget)
        } catch (error: OfficeFormatException) {
            if (error.message == OfficeMessages.TOO_LARGE) throw error else return emptyList()
        } ?: return emptyList()

        val sheets = mutableListOf<SheetRef>()
        reader.use {
            XmlScanner(it).scan(object : XmlHandler {
                override fun startElement(name: String, attributes: Map<String, String>) {
                    if (name.xmlLocalName() != "sheet") return
                    val sheetName = attributes.xmlAttribute("name") ?: return
                    val state = attributes.xmlAttribute("state") ?: "visible"
                    val relation = attributes.xmlAttribute("id")
                    val sheetId = attributes.xmlAttribute("sheetId")?.toIntOrNull()
                    val target = relation?.let(relationships::get)
                    sheets += SheetRef(
                        name = sheetName,
                        path = target,
                        hidden = state != "visible",
                        sheetId = sheetId,
                    )
                }
            })
        }
        return sheets
    }

    private fun readRelationships(
        zip: ZipFile,
        budget: DecompressBudget,
    ): Map<String, String> {
        val reader = try {
            OfficeZip.openText(zip, WORKBOOK_RELS_PATH, OfficeLimits.MAX_XLSX_WORKBOOK_BYTES, budget)
        } catch (error: OfficeFormatException) {
            if (error.message == OfficeMessages.TOO_LARGE) throw error else return emptyMap()
        } ?: return emptyMap()

        val relationships = mutableMapOf<String, String>()
        reader.use {
            XmlScanner(it).scan(object : XmlHandler {
                override fun startElement(name: String, attributes: Map<String, String>) {
                    if (name.xmlLocalName() != "Relationship") return
                    if (attributes.xmlAttribute("TargetMode").equals("External", ignoreCase = true)) {
                        // 不跟随外部关系。
                        return
                    }
                    val id = attributes.xmlAttribute("Id") ?: return
                    val target = attributes.xmlAttribute("Target") ?: return
                    val resolved = OfficeTargets.resolve("xl", target) ?: return
                    relationships[id] = resolved
                }
            })
        }
        return relationships
    }

    private fun readSharedStrings(zip: ZipFile, budget: DecompressBudget): List<String> {
        val reader = try {
            OfficeZip.openText(
                zip,
                SHARED_STRINGS_PATH,
                OfficeLimits.MAX_XLSX_SHARED_STRINGS_BYTES,
                budget,
            )
        } catch (error: OfficeFormatException) {
            if (error.message == OfficeMessages.TOO_LARGE) throw error else return emptyList()
        } ?: return emptyList()

        val strings = mutableListOf<String>()
        val current = StringBuilder()
        var inItem = false
        var inPhonetic = false
        reader.use {
            XmlScanner(it).scan(object : XmlHandler {
                override fun startElement(name: String, attributes: Map<String, String>) {
                    when (name.xmlLocalName()) {
                        "si" -> {
                            inItem = true
                            current.setLength(0)
                        }
                        "rPh" -> inPhonetic = true
                    }
                }

                override fun text(content: String) {
                    if (inItem && !inPhonetic) current.append(content)
                }

                override fun endElement(name: String) {
                    when (name.xmlLocalName()) {
                        "rPh" -> inPhonetic = false
                        "si" -> {
                            if (inItem) strings += current.toString()
                            current.setLength(0)
                            inItem = false
                        }
                    }
                }
            })
        }
        return strings
    }

    private fun inferredPath(zip: ZipFile, sheet: SheetRef, position: Int): String? {
        val candidates = buildList {
            sheet.sheetId?.let { add("xl/worksheets/sheet$it.xml") }
            add("xl/worksheets/sheet${position + 1}.xml")
        }
        return candidates.firstOrNull { OfficeZip.hasEntry(zip, it) }
    }

    private fun fallbackSheets(zip: ZipFile): List<SheetRef> = OfficeZip.entries(zip)
        .mapNotNull { entry ->
            if (!OfficeZip.isSafeEntryName(entry.name)) return@mapNotNull null
            val match = SHEET_PATH.find(entry.name) ?: return@mapNotNull null
            val index = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            index to entry.name
        }
        .sortedBy { it.first }
        .map { (index, path) ->
            SheetRef(name = "工作表 $index", path = path, hidden = false, sheetId = index)
        }

    private fun readSheet(
        zip: ZipFile,
        path: String,
        sharedStrings: List<String>,
        budget: DecompressBudget,
    ): SheetRender {
        val reader = OfficeZip.openText(zip, path, OfficeLimits.MAX_XLSX_SHEET_BYTES, budget)
            ?: throw OfficeFormatException(OfficeMessages.UNREADABLE)

        val rows = sortedMapOf<Int, MutableMap<Int, String>>()
        val merges = mutableListOf<IntArray>()
        var rowTruncated = false
        var columnTruncated = false

        var currentRow = -1
        var rowCells: MutableMap<Int, String>? = null
        var nextRow = 1
        var lastColumn = 0
        var cellColumn = 0
        var cellType = "n"
        var inValue = false
        var inFormula = false
        var inInline = false
        var inInlineText = false
        val value = StringBuilder()
        val formula = StringBuilder()
        val inline = StringBuilder()

        reader.use {
            XmlScanner(it).scan(object : XmlHandler {
                override fun startElement(name: String, attributes: Map<String, String>) {
                    when (name.xmlLocalName()) {
                        "row" -> {
                            currentRow = attributes.xmlAttribute("r")?.toIntOrNull() ?: nextRow
                            nextRow = currentRow + 1
                            rowCells = linkedMapOf()
                            lastColumn = 0
                        }
                        "c" -> {
                            cellColumn = columnIndex(attributes.xmlAttribute("r")) ?: (lastColumn + 1)
                            lastColumn = cellColumn
                            cellType = attributes.xmlAttribute("t") ?: "n"
                            value.setLength(0)
                            formula.setLength(0)
                            inline.setLength(0)
                        }
                        "v" -> inValue = true
                        "f" -> inFormula = true
                        "is" -> inInline = true
                        "t" -> if (inInline) inInlineText = true
                        "mergeCell" -> attributes.xmlAttribute("ref")?.let { ref ->
                            parseRange(ref)?.let(merges::add)
                        }
                    }
                }

                override fun text(content: String) {
                    when {
                        inValue -> value.append(content)
                        inFormula -> formula.append(content)
                        inInlineText -> inline.append(content)
                    }
                }

                override fun endElement(name: String) {
                    when (name.xmlLocalName()) {
                        "v" -> inValue = false
                        "f" -> inFormula = false
                        "t" -> inInlineText = false
                        "is" -> inInline = false
                        "c" -> {
                            val cells = rowCells ?: return
                            val resolved = resolveCell(
                                type = cellType,
                                value = value.toString(),
                                formula = formula.toString(),
                                inline = inline.toString(),
                                sharedStrings = sharedStrings,
                            )
                            if (cellColumn in 1..OfficeLimits.MAX_TABLE_COLUMNS) {
                                cells[cellColumn] = resolved
                            } else if (resolved.isNotBlank()) {
                                columnTruncated = true
                            }
                        }
                        "row" -> {
                            val cells = rowCells
                            if (cells != null && cells.values.any { it.isNotBlank() }) {
                                if (rows.size < OfficeLimits.MAX_TABLE_ROWS + 1) {
                                    rows[currentRow] = cells
                                } else {
                                    rowTruncated = true
                                }
                            }
                            rowCells = null
                        }
                    }
                }
            })
        }

        applyMerges(rows, merges)

        val ordered = rows.entries.filter { entry ->
            entry.value.values.any { it.isNotBlank() }
        }
        if (ordered.size > OfficeLimits.MAX_TABLE_ROWS + 1) rowTruncated = true
        val headerEntry = ordered.firstOrNull()
            ?: return SheetRender(table = null, rowTruncated = rowTruncated, columnTruncated = columnTruncated)

        val widest = ordered.maxOf { entry -> entry.value.keys.maxOrNull() ?: 1 }
        val columns = widest.coerceIn(1, OfficeLimits.MAX_TABLE_COLUMNS)
        val header = (1..columns).map { headerEntry.value[it].orEmpty() }
        val body = ordered.drop(1).take(OfficeLimits.MAX_TABLE_ROWS).map { entry ->
            (1..columns).map { entry.value[it].orEmpty() }
        }
        return SheetRender(
            table = MarkdownTable.render(header, body, columns),
            rowTruncated = rowTruncated,
            columnTruncated = columnTruncated,
        )
    }

    private fun resolveCell(
        type: String,
        value: String,
        formula: String,
        inline: String,
        sharedStrings: List<String>,
    ): String = when (type) {
        "s" -> sharedStrings.getOrNull(value.trim().toIntOrNull() ?: -1).orEmpty()
        "inlineStr" -> inline
        "str" -> value.ifBlank { formulaText(formula) }
        "b" -> when (value.trim()) {
            "1" -> "TRUE"
            "0" -> "FALSE"
            else -> value
        }
        "e" -> "#ERROR"
        "d" -> value
        else -> value.ifBlank { formulaText(formula) }
    }

    private fun formulaText(formula: String): String =
        if (formula.isBlank()) "" else "=$formula"

    /** 合并单元格只保留左上角，其余（即使 XML 里给了值）清空。 */
    private fun applyMerges(
        rows: Map<Int, MutableMap<Int, String>>,
        merges: List<IntArray>,
    ) {
        merges.forEach { range ->
            val minRow = range[0]
            val minColumn = range[1]
            val maxRow = range[2]
            val maxColumn = range[3]
            rows.forEach { (rowIndex, cells) ->
                if (rowIndex !in minRow..maxRow) return@forEach
                val covered = cells.keys.filter { column ->
                    column in minColumn..maxColumn && !(rowIndex == minRow && column == minColumn)
                }
                covered.forEach(cells::remove)
            }
        }
    }

    private fun parseRange(ref: String): IntArray? {
        val parts = ref.split(':')
        if (parts.size != 2) {
            val single = cellPosition(parts.firstOrNull().orEmpty()) ?: return null
            return intArrayOf(single[0], single[1], single[0], single[1])
        }
        val start = cellPosition(parts[0]) ?: return null
        val end = cellPosition(parts[1]) ?: return null
        return intArrayOf(
            minOf(start[0], end[0]),
            minOf(start[1], end[1]),
            maxOf(start[0], end[0]),
            maxOf(start[1], end[1]),
        )
    }

    private fun cellPosition(ref: String): IntArray? {
        var row = 0
        var column = 0
        var seenLetter = false
        ref.forEach { char ->
            when {
                char.isLetter() -> {
                    seenLetter = true
                    column = column * 26 + (char.uppercaseChar() - 'A' + 1)
                }
                char.isDigit() -> row = row * 10 + (char - '0')
                else -> return null
            }
        }
        if (!seenLetter || row <= 0 || column <= 0) return null
        return intArrayOf(row, column)
    }

    private fun columnIndex(ref: String?): Int? {
        if (ref.isNullOrBlank()) return null
        val letters = StringBuilder()
        ref.forEach { char ->
            if (char.isLetter()) letters.append(char) else return@forEach
        }
        if (letters.isEmpty()) return null
        var column = 0
        letters.forEach { char -> column = column * 26 + (char.uppercaseChar() - 'A' + 1) }
        return column
    }
}
