package com.paperchat.data.attachments.office

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * R-10 单测用的最小 OOXML 包构造器。
 *
 * 在测试里用 [ZipOutputStream] 动态生成，不提交任何二进制测试资源。
 */
internal object OfficeFixtures {
    fun file(name: String): File {
        val dir = Files.createTempDirectory("paperchat-r10").toFile()
        dir.deleteOnExit()
        return File(dir, name)
    }

    fun zip(name: String, entries: Map<String, String>): File {
        val file = file(name)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            entries.forEach { (entryName, content) ->
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    fun raw(name: String, bytes: ByteArray): File = file(name).apply { writeBytes(bytes) }

    fun workbook(vararg sheets: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            "<sheets>" + sheets.joinToString("") + "</sheets></workbook>"

    fun sheetTag(
        name: String,
        relationId: String,
        sheetId: Int = 1,
        state: String? = null,
    ): String {
        val stateAttribute = state?.let { " state=\"$it\"" }.orEmpty()
        return """<sheet name="$name" sheetId="$sheetId" r:id="$relationId"$stateAttribute/>"""
    }

    fun relationships(vararg entries: Pair<String, String>): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            entries.joinToString("") { (id, target) ->
                """<Relationship Id="$id" """ +
                    """Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" """ +
                    """Target="$target"/>"""
            } +
            "</Relationships>"

    fun worksheet(body: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            body + "</worksheet>"

    fun sheetData(vararg rows: String): String =
        "<sheetData>" + rows.joinToString("") + "</sheetData>"

    fun row(index: Int, cells: String): String = """<row r="$index">$cells</row>"""

    fun sharedStrings(vararg items: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            items.joinToString("") + "</sst>"

    fun slide(vararg paragraphs: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
            """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
            "<p:cSld><p:spTree><p:sp><p:txBody>" +
            paragraphs.joinToString("") +
            "</p:txBody></p:sp></p:spTree></p:cSld></p:sld>"

    fun paragraph(vararg runs: String): String =
        "<a:p>" + runs.joinToString("") + "</a:p>"

    fun run(text: String): String = "<a:r><a:t>$text</a:t></a:r>"
}
