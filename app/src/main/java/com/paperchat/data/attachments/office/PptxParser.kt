package com.paperchat.data.attachments.office

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/**
 * FR-R10-04：OOXML 演示文稿解析。
 *
 * 只读 `ppt/slides/slideN.xml` 并按数字顺序输出，最多 100 页；每页取 `<a:p>` 段落里的
 * `<a:t>` 文本，段落之间换行，空段落跳过。不读演讲者备注、批注、图表数据与嵌入对象——
 * 它们都在别的 part 里，白名单之外。空页保留「（本页无文字）」占位，避免页序错位。
 */
object PptxParser {
    private val SLIDE_PATH = Regex("^ppt/slides/slide(\\d+)\\.xml$")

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
            runCatching { zip.close() }
        }
    }

    private fun parsePackage(zip: ZipFile): ParsedOfficeDocument {
        val budget = DecompressBudget()
        val slides = listSlides(zip)
        if (slides.isEmpty()) throw OfficeFormatException(OfficeMessages.UNREADABLE)

        val limited = slides.take(OfficeLimits.MAX_SLIDES)
        val notices = mutableListOf<String>()
        var truncated = slides.size > limited.size
        var failed = 0
        var anyText = false
        val blocks = mutableListOf<String>()

        limited.forEachIndexed { index, path ->
            val paragraphText = try {
                readSlide(zip, path, budget)
            } catch (error: OfficeFormatException) {
                if (error.message == OfficeMessages.TOO_LARGE) throw error
                failed++
                null
            } catch (error: Exception) {
                failed++
                null
            } ?: return@forEachIndexed

            if (paragraphText.isNotBlank()) anyText = true
            val body = paragraphText.ifBlank { OfficeMessages.EMPTY_SLIDE }
            blocks += "### 第 ${index + 1} 页\n\n$body"
        }

        if (failed > 0) notices += OfficeMessages.slideFailures(failed)
        if (!anyText) {
            throw OfficeFormatException(
                if (failed == limited.size && limited.isNotEmpty()) {
                    OfficeMessages.UNREADABLE
                } else {
                    OfficeMessages.EMPTY
                },
            )
        }
        if (slides.size > limited.size) {
            notices += "[演示文稿较大，仅保留前 ${OfficeLimits.MAX_SLIDES} 页]"
        }

        return OfficeOutput.compose(
            body = blocks.joinToString("\n\n"),
            footers = notices,
            truncated = truncated,
        )
    }

    private fun listSlides(zip: ZipFile): List<String> = OfficeZip.entries(zip)
        .mapNotNull { entry ->
            if (!OfficeZip.isSafeEntryName(entry.name)) return@mapNotNull null
            val match = SLIDE_PATH.find(entry.name) ?: return@mapNotNull null
            val index = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            index to entry.name
        }
        .sortedBy { it.first }
        .map { it.second }

    private fun readSlide(
        zip: ZipFile,
        path: String,
        budget: DecompressBudget,
    ): String {
        val reader = OfficeZip.openText(zip, path, OfficeLimits.MAX_PPTX_SLIDE_BYTES, budget)
            ?: throw OfficeFormatException(OfficeMessages.UNREADABLE)

        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()
        var inParagraph = false
        var inText = false
        var inBreak = false

        reader.use {
            XmlScanner(it).scan(object : XmlHandler {
                override fun startElement(name: String, attributes: Map<String, String>) {
                    when (name.xmlLocalName()) {
                        "p" -> {
                            inParagraph = true
                            current.setLength(0)
                        }
                        "t" -> if (inParagraph) inText = true
                        "br" -> if (inParagraph) inBreak = true
                    }
                }

                override fun text(content: String) {
                    if (inText) current.append(content)
                }

                override fun endElement(name: String) {
                    when (name.xmlLocalName()) {
                        "t" -> inText = false
                        "br" -> if (inBreak) {
                            inBreak = false
                            current.append('\n')
                        }
                        "p" -> {
                            inParagraph = false
                            val line = current.toString().trim()
                            current.setLength(0)
                            if (line.isNotEmpty()) paragraphs += line
                        }
                    }
                }
            })
        }
        return paragraphs.joinToString("\n")
    }
}
